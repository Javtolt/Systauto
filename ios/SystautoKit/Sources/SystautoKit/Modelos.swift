import Foundation

// Lo que devuelve la API (servidor/src/*.rs). Los nombres siguen a los del servidor; en JSON van en snake_case y
// la conversión la hacen `JSON.codificador` y `JSON.decodificador`. Importes en céntimos y cantidades en milésimas:
// nunca coma flotante para dinero.

public enum Combustible: String, Codable, CaseIterable, Sendable {
    case gasolina, diesel, electrico, hibrido
    case hibridoEnchufable = "hibrido_enchufable"
    case glp, gnc, otro
}

public enum TipoVehiculo: String, Codable, CaseIterable, Sendable {
    case coche, moto, furgoneta, camion, bicicleta, patinete

    /// Una bici o un patinete no repostan: ni consumo ni botón de repostaje.
    public var reposta: Bool { self != .bicicleta && self != .patinete }
}

public enum UnidadDistancia: String, Codable, CaseIterable, Sendable {
    case km, mi
}

public enum UnidadCantidad: String, Codable, CaseIterable, Sendable {
    case l
    case galUs = "gal_us"
    case galUk = "gal_uk"
    case kwh
}

public enum Permiso: String, Codable, Sendable {
    case lectura, edicion, propietario

    public var puedeEditar: Bool { self != .lectura }
}

public enum TipoRegistro: String, Codable, CaseIterable, Sendable {
    case mantenimiento, reparacion, repostaje, gasto, lectura
}

public enum TipoAviso: String, Codable, CaseIterable, Sendable {
    case mantenimiento, itv, seguro, impuesto, otro
}

/// Orden: lo vencido primero.
public enum EstadoAviso: String, Codable, Comparable, Sendable {
    case vencido
    case pronto
    case alDia = "al_dia"

    private var orden: Int {
        switch self {
        case .vencido: 0
        case .pronto: 1
        case .alDia: 2
        }
    }

    public static func < (a: EstadoAviso, b: EstadoAviso) -> Bool { a.orden < b.orden }
}

public struct Cuenta: Codable, Equatable, Sendable {
    public var id: UUID
    public var email: String
    public var esAdmin: Bool
    public var idioma: String
    public var moneda: String
    public var unidadDistancia: UnidadDistancia
}

public struct NuevaSesion: Codable, Sendable {
    public var token: String
    public var caducaEn: String
}

public struct Vehiculo: Codable, Identifiable, Equatable, Sendable {
    public var id: UUID
    public var nombre: String
    public var marca: String?
    public var modelo: String?
    public var anio: Int?
    public var combustible: Combustible?
    public var unidadDistancia: UnidadDistancia
    public var matricula: String?
    public var bastidor: String?
    /// Marcas de tiempo del servidor; `nil` en lo creado en el móvil que aún no se ha subido.
    public var creadoEn: String?
    public var actualizadoEn: String?
    public var permiso: Permiso
    /// Ruta firmada para descargar la foto (`api/archivos/...`), o `nil` si no tiene. Caduca a los 15 minutos: cada
    /// sincronización trae una nueva. La foto se guarda en caché por `fotoCambiadaEn`, no por la ruta.
    public var fotoUrl: String? = nil
    public var fotoCambiadaEn: String? = nil
    /// `nil` si no se ha indicado o si el servidor es anterior a este campo.
    public var tipo: TipoVehiculo? = nil
}

public struct Registro: Codable, Identifiable, Equatable, Sendable {
    public var id: UUID
    public var vehiculoId: UUID
    public var tipo: TipoRegistro
    public var fecha: FechaDia
    public var titulo: String?
    public var proveedor: String?
    public var notas: String?
    public var odometro: Int?
    public var unidadDistancia: UnidadDistancia
    public var importeCentimos: Int?
    public var moneda: String?
    public var cantidadMilesimas: Int?
    public var unidadCantidad: UnidadCantidad?
    public var depositoLleno: Bool?
    public var creadoEn: String?
    public var actualizadoEn: String?
}

public struct Aviso: Codable, Identifiable, Equatable, Sendable {
    public var id: UUID
    public var vehiculoId: UUID
    public var tipo: TipoAviso
    public var titulo: String
    public var notas: String?
    public var proximaFecha: FechaDia?
    public var proximoOdometro: Int?
    public var cadaMeses: Int?
    public var cadaDistancia: Int?
    public var unidadDistancia: UnidadDistancia
    public var antelacionDias: Int
    public var antelacionDistancia: Int
    public var ultimaFecha: FechaDia?
    public var ultimoOdometro: Int?
    public var odometroActual: Int?
    /// Lo calcula el servidor con la fecha que le manda la app; la copia local lo recalcula sin conexión.
    public var estado: EstadoAviso?
    public var creadoEn: String?
    public var actualizadoEn: String?

    /// Si «hecho» calcula el siguiente. Uno sin repetición (la ITV) se cambia a mano.
    public var seRepite: Bool { cadaMeses != nil || cadaDistancia != nil }
}

public enum Energia: String, Codable, Sendable {
    case litros = "l"
    case kwh
}

public struct Tramo: Codable, Equatable, Sendable {
    public var desde: UUID
    public var hasta: UUID
    public var desdeFecha: FechaDia
    public var hastaFecha: FechaDia
    public var distanciaKm: Double
    public var cantidad: Double
    public var unidad: Energia
    public var por100km: Double

    // `convertFromSnakeCase` pasa «por_100km» a «por100Km» (pone en mayúscula la letra tras el número).
    enum CodingKeys: String, CodingKey {
        case desde, hasta, desdeFecha, hastaFecha, distanciaKm, cantidad, unidad
        case por100km = "por100Km"
    }
}

public struct Media: Codable, Equatable, Sendable {
    public var unidad: Energia
    public var distanciaKm: Double
    public var cantidad: Double
    public var por100km: Double

    enum CodingKeys: String, CodingKey {
        case unidad, distanciaKm, cantidad
        case por100km = "por100Km"
    }
}

/// Consumo de lleno a lleno (`GET /api/vehiculos/{id}/consumo`). Son medidas, no dinero.
public struct Consumo: Codable, Equatable, Sendable {
    public var tramos: [Tramo]
    public var medias: [Media]
}

// MARK: - Lo que se manda

/// Cuerpo de `POST /api/vehiculos` y `PUT /api/vehiculos/{id}`. El servidor rechaza campos de más.
public struct DatosVehiculo: Codable, Equatable, Sendable {
    public var id: UUID?
    public var nombre: String
    public var marca: String?
    public var modelo: String?
    public var anio: Int?
    public var combustible: Combustible?
    public var unidadDistancia: UnidadDistancia?
    public var matricula: String?
    public var bastidor: String?
    public var tipo: TipoVehiculo?

    public init(id: UUID? = nil, nombre: String, marca: String? = nil, modelo: String? = nil, anio: Int? = nil,
                combustible: Combustible? = nil, unidadDistancia: UnidadDistancia? = nil,
                matricula: String? = nil, bastidor: String? = nil, tipo: TipoVehiculo? = nil) {
        self.id = id
        self.nombre = nombre
        self.marca = marca
        self.modelo = modelo
        self.anio = anio
        self.combustible = combustible
        self.unidadDistancia = unidadDistancia
        self.matricula = matricula
        self.bastidor = bastidor
        self.tipo = tipo
    }

    public init(_ v: Vehiculo) {
        self.init(nombre: v.nombre, marca: v.marca, modelo: v.modelo, anio: v.anio, combustible: v.combustible,
                  unidadDistancia: v.unidadDistancia, matricula: v.matricula, bastidor: v.bastidor, tipo: v.tipo)
    }
}

public struct DatosRegistro: Codable, Equatable, Sendable {
    public var id: UUID?
    public var tipo: TipoRegistro
    public var fecha: FechaDia
    public var titulo: String?
    public var proveedor: String?
    public var notas: String?
    public var odometro: Int?
    public var unidadDistancia: UnidadDistancia?
    public var importeCentimos: Int?
    public var moneda: String?
    public var cantidadMilesimas: Int?
    public var unidadCantidad: UnidadCantidad?
    public var depositoLleno: Bool?

    public init(id: UUID? = nil, tipo: TipoRegistro, fecha: FechaDia, titulo: String? = nil,
                proveedor: String? = nil, notas: String? = nil, odometro: Int? = nil,
                unidadDistancia: UnidadDistancia? = nil, importeCentimos: Int? = nil, moneda: String? = nil,
                cantidadMilesimas: Int? = nil, unidadCantidad: UnidadCantidad? = nil, depositoLleno: Bool? = nil) {
        self.id = id
        self.tipo = tipo
        self.fecha = fecha
        self.titulo = titulo
        self.proveedor = proveedor
        self.notas = notas
        self.odometro = odometro
        self.unidadDistancia = unidadDistancia
        self.importeCentimos = importeCentimos
        self.moneda = moneda
        self.cantidadMilesimas = cantidadMilesimas
        self.unidadCantidad = unidadCantidad
        self.depositoLleno = depositoLleno
    }

    /// Sin moneda si no hay importe ni unidad si no hay cantidad: el servidor exige que vayan juntos.
    public var normalizado: DatosRegistro {
        var d = self
        if d.importeCentimos == nil { d.moneda = nil }
        if d.cantidadMilesimas == nil { d.unidadCantidad = nil }
        return d
    }

    public init(_ r: Registro) {
        self.init(tipo: r.tipo, fecha: r.fecha, titulo: r.titulo, proveedor: r.proveedor, notas: r.notas,
                  odometro: r.odometro, unidadDistancia: r.unidadDistancia, importeCentimos: r.importeCentimos,
                  moneda: r.moneda, cantidadMilesimas: r.cantidadMilesimas, unidadCantidad: r.unidadCantidad,
                  depositoLleno: r.depositoLleno)
    }
}

public struct DatosAviso: Codable, Equatable, Sendable {
    public var id: UUID?
    public var tipo: TipoAviso
    public var titulo: String
    public var notas: String?
    public var proximaFecha: FechaDia?
    public var proximoOdometro: Int?
    public var cadaMeses: Int?
    public var cadaDistancia: Int?
    public var unidadDistancia: UnidadDistancia?
    public var antelacionDias: Int?
    public var antelacionDistancia: Int?

    public init(id: UUID? = nil, tipo: TipoAviso, titulo: String, notas: String? = nil,
                proximaFecha: FechaDia? = nil, proximoOdometro: Int? = nil, cadaMeses: Int? = nil,
                cadaDistancia: Int? = nil, unidadDistancia: UnidadDistancia? = nil, antelacionDias: Int? = nil,
                antelacionDistancia: Int? = nil) {
        self.id = id
        self.tipo = tipo
        self.titulo = titulo
        self.notas = notas
        self.proximaFecha = proximaFecha
        self.proximoOdometro = proximoOdometro
        self.cadaMeses = cadaMeses
        self.cadaDistancia = cadaDistancia
        self.unidadDistancia = unidadDistancia
        self.antelacionDias = antelacionDias
        self.antelacionDistancia = antelacionDistancia
    }

    public init(_ a: Aviso) {
        self.init(tipo: a.tipo, titulo: a.titulo, notas: a.notas, proximaFecha: a.proximaFecha,
                  proximoOdometro: a.proximoOdometro, cadaMeses: a.cadaMeses, cadaDistancia: a.cadaDistancia,
                  unidadDistancia: a.unidadDistancia, antelacionDias: a.antelacionDias,
                  antelacionDistancia: a.antelacionDistancia)
    }
}

/// Cuerpo de `POST /api/avisos/{id}/hecho`.
public struct Hecho: Codable, Equatable, Sendable {
    public var fecha: FechaDia
    public var odometro: Int?
    /// En qué unidad van los km: la del aviso cuando se apuntó, que puede cambiar antes de que esto llegue al
    /// servidor. Sin ella (colas de una versión anterior), se entienden en la que tenga el aviso.
    public var unidadDistancia: UnidadDistancia?

    public init(fecha: FechaDia, odometro: Int? = nil, unidadDistancia: UnidadDistancia? = nil) {
        self.fecha = fecha
        self.odometro = odometro
        self.unidadDistancia = unidadDistancia
    }
}

/// Codificador y decodificador de la API y de la copia local (snake_case en JSON).
public enum JSON {
    public static var codificador: JSONEncoder {
        let e = JSONEncoder()
        e.keyEncodingStrategy = .convertToSnakeCase
        e.dateEncodingStrategy = .iso8601
        return e
    }

    public static var decodificador: JSONDecoder {
        let d = JSONDecoder()
        d.keyDecodingStrategy = .convertFromSnakeCase
        d.dateDecodingStrategy = .iso8601
        return d
    }
}
