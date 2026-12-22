import Foundation

/// Guarda la copia local en un archivo JSON. En iPhone, con protección completa: cifrado mientras el teléfono está
/// bloqueado (matrículas, bastidores y gastos son datos personales).
public struct AlmacenCopia: Sendable {
    public let url: URL

    public init(url: URL) {
        self.url = url
    }

    /// `Application Support/Systauto/copia.json` del usuario.
    public static func predeterminado() throws -> AlmacenCopia {
        var carpeta = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask,
                                                  appropriateFor: nil, create: true)
            .appendingPathComponent("Systauto", isDirectory: true)
        try FileManager.default.createDirectory(at: carpeta, withIntermediateDirectories: true)
        // Fuera de las copias de iCloud: matrículas, bastidores y gastos no salen del iPhone. Si se pierde el
        // teléfono, todo está en el servidor.
        var valores = URLResourceValues()
        valores.isExcludedFromBackup = true
        try? carpeta.setResourceValues(valores)
        return AlmacenCopia(url: carpeta.appendingPathComponent("copia.json"))
    }

    /// La copia de `dueno` (ver `Copia.dueno`). `nil` si no hay, si es de otra cuenta u otro servidor (se borra) o
    /// si no se puede leer. Una copia que no se puede leer no se borra: se aparta a `copia.danada.json`, porque puede
    /// tener cambios sin subir.
    public func leer(dueno: String) -> Copia? {
        guard let datos = try? Data(contentsOf: url) else { return nil }
        guard let copia = try? JSON.decodificador.decode(Copia.self, from: datos) else {
            let apartada = self.apartada
            try? FileManager.default.removeItem(at: apartada)
            try? FileManager.default.moveItem(at: url, to: apartada)
            return nil
        }
        guard copia.dueno == dueno else {
            borrar()
            return nil
        }
        return copia
    }

    public func guardar(_ copia: Copia) throws {
        let datos = try JSON.codificador.encode(copia)
        #if os(iOS)
        try datos.write(to: url, options: [.atomic, .completeFileProtection])
        #else
        try datos.write(to: url, options: .atomic)
        #endif
    }

    /// Donde se aparta una copia que no se pudo leer.
    public var apartada: URL { url.deletingLastPathComponent().appendingPathComponent("copia.danada.json") }

    /// Borra la copia y la apartada (lleva los mismos datos personales): al cerrar sesión, al borrar la cuenta y al
    /// cambiar de cuenta.
    public func borrar() {
        try? FileManager.default.removeItem(at: url)
        try? FileManager.default.removeItem(at: apartada)
    }
}
