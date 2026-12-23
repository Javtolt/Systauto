import PhotosUI
import SwiftUI
import SystautoKit
import UIKit

/// Fotos de los vehículos en la caché del iPhone. La ruta firmada del servidor caduca a los 15 minutos, así que la foto
/// se guarda por `fotoCambiadaEn`: mientras no cambie, no se vuelve a descargar. La caché no va a las copias de
/// seguridad y se borra al salir de la cuenta.
enum FotosVehiculo {
    /// Lado mayor de lo que se sube; el servidor reduce a 1600 px de todas formas.
    static let ladoMaximo: CGFloat = 1600

    /// La foto en JPEG, reducida. `jpegData` convierte también las HEIC, que el servidor rechaza.
    static func jpeg(_ imagen: UIImage) -> Data? {
        let lado = max(imagen.size.width, imagen.size.height)
        let escala = lado > ladoMaximo ? ladoMaximo / lado : 1
        let tamano = CGSize(width: (imagen.size.width * escala).rounded(), height: (imagen.size.height * escala).rounded())
        let formato = UIGraphicsImageRendererFormat()
        formato.scale = 1
        formato.opaque = true
        let reducida = UIGraphicsImageRenderer(size: tamano, format: formato).image { _ in
            imagen.draw(in: CGRect(origin: .zero, size: tamano))
        }
        return reducida.jpegData(compressionQuality: 0.8)
    }

    private static var carpeta: URL? {
        FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first?
            .appendingPathComponent("fotos-vehiculos", isDirectory: true)
    }

    private static func archivo(_ vehiculo: Vehiculo) -> URL? {
        guard let cambiada = vehiculo.fotoCambiadaEn else { return nil }
        let marca = cambiada.filter { $0.isLetter || $0.isNumber }
        return carpeta?.appendingPathComponent("\(vehiculo.id.uuidString)-\(marca).jpg")
    }

    static func leer(_ vehiculo: Vehiculo) -> UIImage? {
        guard vehiculo.fotoUrl != nil, let url = archivo(vehiculo), let datos = try? Data(contentsOf: url) else {
            return nil
        }
        return UIImage(data: datos)
    }

    /// Guarda la foto descargada (si es una imagen) y borra las anteriores de ese vehículo.
    static func guardar(_ datos: Data, de vehiculo: Vehiculo) -> UIImage? {
        guard let imagen = UIImage(data: datos) else { return nil }
        olvidar(vehiculo.id)
        if let carpeta, let url = archivo(vehiculo) {
            try? FileManager.default.createDirectory(at: carpeta, withIntermediateDirectories: true)
            try? datos.write(to: url, options: [.atomic, .completeFileProtection])
        }
        return imagen
    }

    static func olvidar(_ id: UUID) {
        guard let carpeta, let nombres = try? FileManager.default.contentsOfDirectory(atPath: carpeta.path) else {
            return
        }
        for nombre in nombres where nombre.hasPrefix(id.uuidString) {
            try? FileManager.default.removeItem(at: carpeta.appendingPathComponent(nombre))
        }
    }

    /// Borra las fotos de los vehículos que ya no están o que ya no tienen foto (`conFoto`: los que sí).
    static func podar(conFoto: Set<UUID>) {
        guard let carpeta, let nombres = try? FileManager.default.contentsOfDirectory(atPath: carpeta.path) else {
            return
        }
        for nombre in nombres where !conFoto.contains(where: { nombre.hasPrefix($0.uuidString) }) {
            try? FileManager.default.removeItem(at: carpeta.appendingPathComponent(nombre))
        }
    }

    static func olvidarTodas() {
        if let carpeta { try? FileManager.default.removeItem(at: carpeta) }
    }
}

/// La foto del vehículo a todo lo ancho, para la cabecera de su ficha. Sin foto, no ocupa nada.
struct FotoVehiculo: View {
    let vehiculo: Vehiculo
    let alto: CGFloat

    @State private var imagen: UIImage?

    var body: some View {
        Group {
            if vehiculo.fotoUrl != nil {
                ZStack {
                    Color(.tertiarySystemFill)
                    if let imagen {
                        Image(uiImage: imagen).resizable().scaledToFill()
                    }
                }
                .frame(height: alto)
                .frame(maxWidth: .infinity)
                .clipped()
                .accessibilityLabel("Foto de \(vehiculo.nombre)")
            }
        }
        .cargarFoto(de: vehiculo, en: $imagen)
    }
}

extension View {
    /// Trae la foto del vehículo, de la caché o del servidor.
    func cargarFoto(de vehiculo: Vehiculo, en imagen: Binding<UIImage?>) -> some View {
        modifier(CargarFoto(vehiculo: vehiculo, imagen: imagen))
    }
}

private struct CargarFoto: ViewModifier {
    @EnvironmentObject private var libreta: Libreta
    let vehiculo: Vehiculo
    @Binding var imagen: UIImage?
    /// De qué vehículo es la que se ve: la vista puede pasar a enseñar otro.
    @State private var mostrado: UUID?

    func body(content: Content) -> some View {
        // Se vuelve a pedir cuando cambia la foto (o llega una ruta nueva tras sincronizar sin tenerla aún).
        content.task(id: "\(vehiculo.id)|\(vehiculo.fotoCambiadaEn ?? "")|\(vehiculo.fotoUrl ?? "")") {
            // De otro vehículo no se deja puesta mientras llega la suya; una anterior del mismo, sí.
            if vehiculo.fotoUrl == nil || mostrado != vehiculo.id { imagen = nil }
            mostrado = vehiculo.id
            guard vehiculo.fotoUrl != nil, let nueva = await libreta.foto(de: vehiculo) else { return }
            // Si mientras tanto ha cambiado el vehículo o la foto, manda la petición nueva.
            guard !Task.isCancelled else { return }
            imagen = nueva
        }
    }
}

/// Opciones de la foto para el menú de la ficha: hacerla, elegirla de la fototeca o quitarla.
struct MenuFotoVehiculo: View {
    let vehiculo: Vehiculo
    @Binding var haciendoFoto: Bool
    @Binding var elegida: PhotosPickerItem?
    @Binding var quitando: Bool

    var body: some View {
        Section("Foto") {
            Button(vehiculo.fotoUrl == nil ? "Hacer foto" : "Hacer otra foto", icono: "camera") { haciendoFoto = true }
            PhotosPicker(selection: $elegida, matching: .images) {
                Label("Elegir de Fotos", systemImage: "photo.on.rectangle")
            }
            if vehiculo.fotoUrl != nil {
                Button("Quitar foto", icono: "trash", role: .destructive) { quitando = true }
            }
        }
    }
}

extension Libreta {
    /// Pone (con imagen) o quita (sin ella) la foto. Devuelve el motivo si no se pudo.
    func cambiarFoto(_ id: UUID, imagen: UIImage?) async -> String? {
        do {
            if let imagen { try await ponerFoto(id, imagen: imagen) } else { try await quitarFoto(id) }
            return nil
        } catch {
            return error.localizedDescription
        }
    }
}
