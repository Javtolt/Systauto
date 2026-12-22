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

    /// Etiqueta de un campo de distancia en la unidad en que se guardará.
    static func campoDistancia(_ u: UnidadDistancia, total: Bool = false) -> String {
        switch u {
        case .km: total ? "Kilómetros totales" : "Kilómetros"
        case .mi: total ? "Millas totales" : "Millas"
        }
    }

    /// Etiqueta de un campo de cantidad en la unidad en que se guardará.
    static func campoCantidad(_ u: UnidadCantidad) -> String {
        switch u {
        case .l: "Litros"
        case .galUs: "Galones (EE. UU.)"
        case .galUk: "Galones (R. U.)"
        case .kwh: "kWh"
        }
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
        case .lectura: "speedometer"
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

    /// Cifra del consumo para enseñarla en grande, con un decimal («5,6»).
    static func cifra(_ por100km: Double) -> String {
        por100km.formatted(.number.precision(.fractionLength(1)))
    }

    static func unidadConsumo(_ unidad: Energia) -> String {
        unidad == .kwh ? "kWh/100 km" : "l/100 km"
    }

    /// Cuándo toca un aviso, en corto: «hoy», «en 12 días», «hace 3 días» o «en 1.700 km».
    static func cuando(_ aviso: Aviso) -> String? {
        if let f = aviso.proximaFecha {
            let cal = Calendar.current
            let dias = cal.dateComponents([.day], from: cal.startOfDay(for: Date()),
                                          to: cal.startOfDay(for: f.instante())).day ?? 0
            switch dias {
            case 0: return "hoy"
            case 1: return "mañana"
            case 2...: return "en \(dias) días"
            case -1: return "ayer"
            default: return "hace \(-dias) días"
            }
        }
        if let proximo = aviso.proximoOdometro, let actual = aviso.odometroActual {
            let unidad = aviso.unidadDistancia == .km ? "km" : "mi"
            let faltan = proximo - actual
            return faltan >= 0 ? "en \(faltan.formatted()) \(unidad)" : "pasado \((-faltan).formatted()) \(unidad)"
        }
        return nil
    }

    /// Texto vacío o con solo espacios → `nil`, como lo trata el servidor.
    static func limpio(_ t: String) -> String? {
        let t = t.trimmingCharacters(in: .whitespacesAndNewlines)
        return t.isEmpty ? nil : t
    }

    /// Si el texto (ya limpio) cabe en `max` caracteres, contados como el servidor (`chars()` de Rust).
    static func cabe(_ t: String, en max: Int, mayusculas: Bool = false) -> Bool {
        guard let t = limpio(t) else { return true }
        return (mayusculas ? t.uppercased() : t).unicodeScalars.count <= max
    }
}
