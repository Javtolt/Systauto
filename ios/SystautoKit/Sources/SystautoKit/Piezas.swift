import Foundation

/// El dibujo que lleva cada mantenimiento. Lo que no se reconoce lleva la aguja.
public enum Pieza: Sendable, Equatable {
    case itv, seguro, aceite, frenos, ruedas, bateria, aguja

    private static let palabras: [(String, Pieza)] = [
        ("aceite", .aceite), ("freno", .frenos), ("pastilla", .frenos), ("rueda", .ruedas), ("neumatico", .ruedas),
        ("cubierta", .ruedas), ("bateria", .bateria),
    ]

    /// Por el tipo del aviso y, si es un mantenimiento, por la primera palabra conocida de su título.
    public static func de(_ tipo: TipoAviso, titulo: String) -> Pieza {
        switch tipo {
        case .itv: return .itv
        case .seguro: return .seguro
        case .impuesto: return .aguja
        case .mantenimiento, .otro:
            let limpio = titulo.folding(options: [.diacriticInsensitive, .caseInsensitive],
                                        locale: Locale(identifier: "es")).lowercased()
            for palabra in limpio.split(whereSeparator: { !$0.isLetter && !$0.isNumber }) {
                if let conocida = palabras.first(where: { palabra.hasPrefix($0.0) }) { return conocida.1 }
            }
            return .aguja
        }
    }
}

/// Lo que falta para que toque, en lo que llegue antes: tiempo o distancia.
public enum Plazo: Equatable, Sendable {
    case vencido
    case dias(Int)
    case distancia(Int, UnidadDistancia)
    /// Aviso solo por distancia y sin km apuntados: no se sabe cuánto falta, solo a cuántos toca.
    case aLos(Int, UnidadDistancia)

    public func texto(locale: Locale = .current) -> String {
        func conUnidad(_ n: Int, _ u: UnidadDistancia) -> String {
            let f = NumberFormatter()
            f.numberStyle = .decimal
            f.locale = locale
            return "\(f.string(from: NSNumber(value: n)) ?? String(n)) \(u.rawValue)"
        }
        switch self {
        case .vencido: return "vencido"
        case .dias(let d):
            let meses = Int((Double(d) / 30.44).rounded())
            if d <= 0 { return "hoy" }
            if d == 1 { return "mañana" }
            if d <= 60 { return "en \(d) días" }
            return meses < 24 ? "en \(meses) meses" : "en \(meses / 12) años"
        case .distancia(let n, let u): return "en \(conUnidad(n, u))"
        case .aLos(let n, let u): return "a los \(conUnidad(n, u))"
        }
    }
}

/// Cuánto le queda a un aviso, para su dibujo. Es tiempo o distancia que falta, no una medida del desgaste real: por
/// eso el texto exacto va siempre al lado. El color sale de `estado`, nunca de `queda`.
public struct Resto: Identifiable, Equatable, Sendable {
    public let aviso: Aviso
    public let pieza: Pieza
    public let estado: EstadoAviso
    /// De 0 (toca) a 1 (recién hecho); `nil` si faltan los km para saberlo.
    public let queda: Double?
    public let plazo: Plazo

    public var id: UUID { aviso.id }

    /// Un dibujo vacío o roto solo significa «vencido»: lo que no lo está enseña al menos esto.
    public static let minimo = 0.04
    private static let diasSinRepetir = 365

    /// Reglas en `docs/diseno-apps.md`. `odometro` va en la unidad del aviso.
    public init(_ a: Aviso, odometro: Int?, hoy: FechaDia) {
        aviso = a
        pieza = Pieza.de(a.tipo, titulo: a.titulo)
        estado = EstadoAviso.calcular(
            hoy: hoy, proximaFecha: a.proximaFecha, antelacionDias: a.antelacionDias,
            proximoOdometro: a.proximoOdometro, antelacionDistancia: a.antelacionDistancia, odometroActual: odometro)

        var partes: [(Double, Plazo)] = []
        if let f = a.proximaFecha {
            let total = a.cadaMeses.map { f.sumandoMeses(-$0).dias(hasta: f) } ?? Self.diasSinRepetir
            let faltan = hoy.dias(hasta: f)
            partes.append((Self.parte(faltan, de: total), .dias(faltan)))
        }
        if let objetivo = a.proximoOdometro, let odometro {
            let total = a.cadaDistancia ?? (a.unidadDistancia == .mi ? 9_000 : 15_000)
            partes.append((Self.parte(objetivo - odometro, de: total), .distancia(objetivo - odometro, a.unidadDistancia)))
        }
        let manda = partes.min { $0.0 < $1.0 }
        if estado == .vencido {
            queda = 0
            plazo = .vencido
        } else if let manda {
            queda = max(manda.0, Self.minimo)
            plazo = manda.1
        } else {
            queda = nil
            plazo = .aLos(a.proximoOdometro ?? 0, a.unidadDistancia)
        }
    }

    private static func parte(_ faltan: Int, de total: Int) -> Double {
        min(max(Double(faltan) / Double(max(total, 1)), 0), 1)
    }

    /// Lo más urgente primero; dentro del mismo estado, lo que menos deja; sin datos, al final.
    public static func masUrgente(_ a: Resto, _ b: Resto) -> Bool {
        if a.estado != b.estado { return a.estado < b.estado }
        let qa = a.queda ?? 2, qb = b.queda ?? 2
        if qa != qb { return qa < qb }
        if a.aviso.titulo != b.aviso.titulo { return a.aviso.titulo < b.aviso.titulo }
        return a.id.uuidString < b.id.uuidString
    }
}

extension Copia {
    /// Avisos de un vehículo con lo que les queda, del más urgente al menos.
    public func restos(de vehiculo: UUID, hoy: FechaDia) -> [Resto] {
        avisos.filter { $0.vehiculoId == vehiculo }.map { a in
            let km = [odometroActual(de: vehiculo, en: a.unidadDistancia), a.ultimoOdometro].compactMap { $0 }.max()
            return Resto(a, odometro: km, hoy: hoy)
        }.sorted(by: Resto.masUrgente)
    }

    /// El vehículo que se enseña en grande si aún no se ha elegido ninguno: el que tenga lo más urgente.
    public func vehiculoMasUrgente(hoy: FechaDia) -> Vehiculo? {
        let primeros = vehiculos.compactMap { v in restos(de: v.id, hoy: hoy).first.map { (v, $0) } }
        return primeros.min { Resto.masUrgente($0.1, $1.1) }?.0 ?? vehiculos.first
    }

    /// Gasto del mes de `hoy` en todos los vehículos, un total por moneda: primero la de la cuenta y después por letra.
    public func gastoDelMes(hoy: FechaDia) -> [GastoMes] {
        var meses: [String: GastoMes] = [:]
        for r in registros where r.fecha.anio == hoy.anio && r.fecha.mes == hoy.mes {
            guard let c = r.importeCentimos, let m = r.moneda else { continue }
            var g = meses[m] ?? GastoMes(moneda: m)
            switch r.tipo {
            case .mantenimiento, .reparacion: g.mantenimiento += c
            case .repostaje: g.combustible += c
            case .gasto, .lectura: g.otros += c
            }
            meses[m] = g
        }
        let propia = cuenta?.moneda
        return meses.values.sorted {
            ($0.moneda == propia) != ($1.moneda == propia) ? $0.moneda == propia : $0.moneda < $1.moneda
        }
    }
}

/// Gasto de un mes en una moneda, en céntimos. Nunca se suman monedas distintas.
public struct GastoMes: Equatable, Identifiable, Sendable {
    public let moneda: String
    public var mantenimiento = 0
    public var combustible = 0
    public var otros = 0

    public var id: String { moneda }
    public var total: Int { mantenimiento + combustible + otros }
}

/// Lo que enseñan la aguja y la gráfica, en la unidad del último depósito (un híbrido enchufable tiene dos).
public struct ResumenConsumo: Equatable, Sendable {
    public let unidad: Energia
    public let ultimo: Double
    public let media: Double?
    public let ultimos: [Double]

    public static let depositos = 7

    public init(unidad: Energia, ultimo: Double, media: Double?, ultimos: [Double]) {
        self.unidad = unidad
        self.ultimo = ultimo
        self.media = media
        self.ultimos = ultimos
    }

    public init?(_ consumo: Consumo?) {
        // Sin orden estable en Swift: a igual fecha, manda el que llega después.
        guard let consumo else { return nil }
        let orden = consumo.tramos.enumerated()
            .sorted { ($0.element.hastaFecha, $0.offset) < ($1.element.hastaFecha, $1.offset) }.map(\.element)
        guard let ultimo = orden.last else { return nil }
        self.init(unidad: ultimo.unidad, ultimo: ultimo.por100km,
                  media: consumo.medias.first { $0.unidad == ultimo.unidad }?.por100km,
                  ultimos: orden.filter { $0.unidad == ultimo.unidad }.suffix(Self.depositos).map(\.por100km))
    }

    /// Final de la escala de la aguja: el primero de la lista en el que caben el último y la media.
    public var escala: Int {
        let finales = unidad == .kwh ? [30, 50, 100] : [12, 20, 30, 50]
        let mayor = max(ultimo, media ?? 0)
        return finales.first { mayor <= Double($0) } ?? finales[finales.count - 1]
    }
}

/// Avisos que se proponen a un vehículo que aún no tiene ninguno, con lo que rellena el formulario.
public struct Sugerencia: Equatable, Identifiable, Sendable {
    public let nombre: String
    public let tipo: TipoAviso
    public let titulo: String

    public var id: String { nombre }
    public var pieza: Pieza { Pieza.de(tipo, titulo: titulo) }

    public static func para(_ tipo: TipoVehiculo?) -> [Sugerencia] {
        let seguro = Sugerencia(nombre: "Seguro", tipo: .seguro, titulo: "Seguro")
        let frenos = Sugerencia(nombre: "Frenos", tipo: .mantenimiento, titulo: "Revisar los frenos")
        let ruedas = Sugerencia(nombre: "Ruedas", tipo: .mantenimiento, titulo: "Revisar las ruedas")
        switch tipo {
        case .bicicleta:
            return [frenos, ruedas, Sugerencia(nombre: "Cadena", tipo: .mantenimiento, titulo: "Engrasar la cadena")]
        case .patinete:
            return [seguro, frenos, ruedas]
        default:
            return [Sugerencia(nombre: "ITV", tipo: .itv, titulo: "ITV"), seguro,
                    Sugerencia(nombre: "Aceite", tipo: .mantenimiento, titulo: "Cambio de aceite")]
        }
    }
}
