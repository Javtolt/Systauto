import Foundation
import SystautoKit

/// Textos para enseñar los datos, en el idioma del iPhone.
enum Formato {
    static func importe(_ centimos: Int?, _ moneda: String?) -> String? {
        guard let centimos else { return nil }
        return Numeros.textoImporte(centimos, moneda: moneda ?? "EUR")
    }

    static func distancia(_ valor: Int?, _ unidad: UnidadDistancia) -> String? {
        guard let valor else { return nil }
        return "\(valor.formatted()) \(unidad == .km ? "km" : "mi")"
    }

    static func cantidad(_ milesimas: Int?, _ unidad: UnidadCantidad?) -> String? {
        guard let milesimas, let unidad else { return nil }
        return "\(Numeros.textoMilesimas(milesimas)) \(nombre(unidad))"
    }

    static func fecha(_ f: FechaDia) -> String {
        f.instante().formatted(date: .abbreviated, time: .omitted)
    }

    static func consumo(_ por100km: Double, _ unidad: Energia) -> String {
        let valor = por100km.formatted(.number.precision(.fractionLength(1)))
        return unidad == .kwh ? "\(valor) kWh/100 km" : "\(valor) l/100 km"
    }

    static func nombre(_ u: UnidadCantidad) -> String {
        switch u {
        case .l: "l"
        case .galUs: "gal (EE. UU.)"
        case .galUk: "gal (R. U.)"
        case .kwh: "kWh"
        }
    }

    static func nombre(_ t: TipoRegistro) -> String {
        switch t {
        case .mantenimiento: "Mantenimiento"
        case .reparacion: "Reparación"
        case .repostaje: "Repostaje"
        case .gasto: "Gasto"
        case .lectura: "Lectura de km"
        }
    }

    static func icono(_ t: TipoRegistro) -> String {
        switch t {
        case .mantenimiento: "wrench.and.screwdriver"
        case .reparacion: "hammer"
        case .repostaje: "fuelpump"
        case .gasto: "eurosign"
        case .lectura: "gauge.with.dots.needle.33percent"
        }
    }

    static func nombre(_ t: TipoAviso) -> String {
        switch t {
        case .mantenimiento: "Mantenimiento"
        case .itv: "ITV"
        case .seguro: "Seguro"
        case .impuesto: "Impuesto de circulación"
        case .otro: "Otro"
        }
    }

    static func nombre(_ c: Combustible) -> String {
        switch c {
        case .gasolina: "Gasolina"
        case .diesel: "Diésel"
        case .electrico: "Eléctrico"
        case .hibrido: "Híbrido"
        case .hibridoEnchufable: "Híbrido enchufable"
        case .glp: "GLP"
        case .gnc: "GNC"
        case .otro: "Otro"
        }
    }

    static func nombre(_ e: EstadoAviso) -> String {
        switch e {
        case .vencido: "Vencido"
        case .pronto: "Pronto"
        case .alDia: "Al día"
        }
    }

    /// Texto vacío o con solo espacios → `nil`, como lo trata el servidor.
    static func limpio(_ t: String) -> String? {
        let t = t.trimmingCharacters(in: .whitespacesAndNewlines)
        return t.isEmpty ? nil : t
    }
}
