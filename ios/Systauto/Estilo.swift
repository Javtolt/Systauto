import SwiftUI
import SystautoKit

/// Colores y piezas del diseño «E · Limpia» (docs/diseno-apps.md). Casi blanco y negro; el color solo donde hay que mirar.
enum Estilo {
    /// Lo que se mide (barra del último tramo, consumo calculado): verde azulado en claro, ámbar en oscuro.
    static let acento = Color(claro: 0x0E7C6B, oscuro: 0xF5A524)
    /// Avisos que vencen o están cerca.
    static let aviso = Color(claro: 0xB45309, oscuro: 0xF5A524)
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

/// Punto con el color del vehículo, junto a su nombre.
struct PuntoVehiculo: View {
    let id: UUID
    var tamano: CGFloat = 12

    var body: some View {
        Circle().fill(Estilo.color(de: id)).frame(width: tamano, height: tamano)
            .accessibilityHidden(true)
    }
}

/// Matrícula en una placa pequeña con borde.
struct PlacaMatricula: View {
    let texto: String

    var body: some View {
        Text(texto)
            .font(.footnote.weight(.bold).monospacedDigit())
            .tracking(0.8)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .overlay(RoundedRectangle(cornerRadius: 6).strokeBorder(.primary, lineWidth: 1.5))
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

/// Botón secundario: fondo de tarjeta con borde fino.
struct BotonSecundario: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.headline)
            .frame(maxWidth: .infinity, minHeight: 54)
            .foregroundStyle(.primary)
            .background(Estilo.tarjeta, in: RoundedRectangle(cornerRadius: 18))
            .overlay(RoundedRectangle(cornerRadius: 18).strokeBorder(Color(.separator)))
            .opacity(configuration.isPressed ? 0.7 : 1)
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

/// Barras de los últimos tramos de consumo; la última, en el color de acento.
struct BarrasConsumo: View {
    let valores: [Double]

    var body: some View {
        let maximo = valores.max() ?? 1
        HStack(alignment: .bottom, spacing: 6) {
            ForEach(Array(valores.enumerated()), id: \.offset) { i, v in
                RoundedRectangle(cornerRadius: 3)
                    .fill(i == valores.count - 1 ? Estilo.acento : Color(.systemFill))
                    .frame(height: max(6, 40 * v / maximo))
            }
        }
        .frame(height: 40, alignment: .bottom)
        .accessibilityHidden(true)
    }
}
