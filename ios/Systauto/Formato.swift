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

    static func nombre(_ t: TipoVehiculo) -> String {
        switch t {
        case .coche: "Coche"
        case .moto: "Moto"
        case .furgoneta: "Furgoneta"
        case .camion: "Camión"
        case .bicicleta: "Bicicleta"
        case .patinete: "Patinete"
        }
    }

    /// Lo que hay que saber de un vehículo que no es propio.
    static func permiso(_ p: Permiso) -> String? {
        switch p {
        case .propietario: nil
        case .edicion: "compartido"
        case .lectura: "solo lectura"
        }
    }

    /// Nombre corto para los huecos pequeños: el de la pieza o, si no tiene, el título del aviso.
    static func nombreCorto(_ r: Resto) -> String {
        switch r.pieza {
        case .itv: "ITV"
        case .seguro: "Seguro"
        case .aceite: "Aceite"
        case .frenos: "Frenos"
        case .ruedas: "Ruedas"
        case .bateria: "Batería"
        case .aguja: r.aviso.tipo == .impuesto ? "Impuesto" : r.aviso.titulo
        }
    }

    /// El plazo sin «en», para los huecos pequeños.
    static func plazoCorto(_ p: Plazo) -> String {
        let t = p.texto()
        return t.hasPrefix("en ") ? String(t.dropFirst(3)) : t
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
