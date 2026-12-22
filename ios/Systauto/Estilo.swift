import SwiftUI
import SystautoKit

/// Colores y piezas del diseño (docs/diseno-apps.md). Casi blanco y negro; el color solo donde hay que mirar.
enum Estilo {
    /// Lo que se mide (barra del último tramo, consumo calculado): verde azulado en claro, ámbar en oscuro.
    static let acento = Color(claro: 0x0E7C6B, oscuro: 0xF5A524)
    /// El color de un aviso sobre una tarjeta normal; sobre el cuadro oscuro, `Cuadro.color`.
    static func color(_ e: EstadoAviso) -> Color {
        switch e {
        case .vencido: Color(claro: 0xC8372D, oscuro: 0xFF6961)
        case .pronto: Color(claro: 0xA34A06, oscuro: 0xF5A524)
        case .alDia: Color(claro: 0x5F6066, oscuro: 0xB4B5BB)
        }
    }

    /// Fondo de las tarjetas sobre el gris agrupado del sistema.
    static let tarjeta = Color(.secondarySystemGroupedBackground)

    /// Paleta fija de vehículos, igual en claro y en oscuro. El orden importa: Android usa la misma.
    static let paletaVehiculos: [UInt32] = [0x2B50D8, 0xB8432F, 0x2F6B4F, 0x6B4FD8, 0xB7791F, 0x1F6F8B]

    /// Color de un vehículo, estable entre dispositivos porque sale de su id (`ColorVehiculo`, con pruebas).
    static func color(de vehiculo: UUID) -> Color {
        Color(hex: paletaVehiculos[ColorVehiculo.indice(vehiculo) % paletaVehiculos.count])
    }
}

extension Color {
    init(hex: UInt32) {
        self.init(red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255,
                  blue: Double(hex & 0xFF) / 255)
    }

    init(claro: UInt32, oscuro: UInt32) {
        self.init(uiColor: UIColor { rasgos in
            UIColor(Color(hex: rasgos.userInterfaceStyle == .dark ? oscuro : claro))
        })
    }
}

/// Colores del cuadro de instrumentos. Es oscuro siempre, así que no cambian con el modo del iPhone.
enum Cuadro {
    static let fondo = LinearGradient(colors: [Color(hex: 0x26292F).opacity(0.94), Color(hex: 0x0E0F12).opacity(0.96)],
                                      startPoint: .top, endPoint: .bottom)
    static let borde = Color.white.opacity(0.1)
    static let boton = Color(hex: 0x3A3E47)
    static let gris = Color(hex: 0xB4B5BB)
    static let barra = Color(hex: 0x565A63)
    static let ambar = Color(hex: 0xF5A524)
    static let rojo = Color(hex: 0xFF6961)

    static func color(_ e: EstadoAviso) -> Color {
        switch e {
        case .vencido: rojo
        case .pronto: ambar
        case .alDia: gris
        }
    }
}

/// Matrícula en una placa pequeña con borde.
struct PlacaMatricula: View {
    let texto: String
    var color: Color = .primary

    var body: some View {
        Text(texto)
            .font(.footnote.weight(.bold).monospacedDigit())
            .tracking(0.8)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .overlay(RoundedRectangle(cornerRadius: 6).strokeBorder(color, lineWidth: 1.5))
            .accessibilityLabel("Matrícula \(texto)")
    }
}

/// Botón principal: relleno del color del texto (negro en claro, blanco en oscuro).
struct BotonPrincipal: ButtonStyle {
    @Environment(\.isEnabled) private var activo

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.headline)
            .frame(maxWidth: .infinity, minHeight: 54)
            .foregroundStyle(Color(.systemBackground))
            .background(.primary, in: RoundedRectangle(cornerRadius: 18))
            .opacity(activo ? (configuration.isPressed ? 0.8 : 1) : 0.35)
    }
}

/// Opción grande para una pregunta de una sola respuesta (repostaje en pasos).
struct OpcionGrande: View {
    let titulo: String
    let elegida: Bool
    let accion: () -> Void

    var body: some View {
        Button(action: accion) {
            HStack {
                Text(titulo).font(.title3.weight(.bold))
                Spacer()
                if elegida {
                    Image(systemName: "checkmark.circle.fill").font(.title2)
                }
            }
            .padding(18)
            .frame(maxWidth: .infinity)
            .background(Estilo.tarjeta, in: RoundedRectangle(cornerRadius: 18))
            .overlay(RoundedRectangle(cornerRadius: 18)
                .strokeBorder(elegida ? Color.primary : Color(.separator), lineWidth: elegida ? 2 : 1))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(elegida ? .isSelected : [])
    }
}

/// Título de un formulario con el vehículo debajo: con varios, se ve en cuál se está apuntando.
struct TituloConVehiculo: View {
    let titulo: String
    let vehiculo: Vehiculo

    var body: some View {
        VStack(spacing: 0) {
            Text(titulo).font(.headline)
            Text(vehiculo.nombre).font(.caption).foregroundStyle(.secondary)
        }
        .lineLimit(1)
        .accessibilityElement(children: .combine)
    }
}
