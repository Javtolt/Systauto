import Foundation

/// Un cambio hecho en el móvil que falta subir. Se guarda en orden y se sube en ese orden.
///
/// Todo lo que se crea lleva ya su UUID, puesto en el móvil: si la subida se corta y se repite, el servidor no lo
/// duplica.
public enum Cambio: Codable, Equatable, Sendable {
    case crearVehiculo(DatosVehiculo)
    case cambiarVehiculo(UUID, DatosVehiculo)
    case borrarVehiculo(UUID)
    case crearRegistro(vehiculo: UUID, DatosRegistro)
    case cambiarRegistro(UUID, DatosRegistro)
    case borrarRegistro(UUID)
    case crearAviso(vehiculo: UUID, DatosAviso)
    case cambiarAviso(UUID, DatosAviso)
    case borrarAviso(UUID)
    case avisoHecho(UUID, Hecho)

    /// El elemento al que afecta.
    public var objetivo: UUID {
        switch self {
        case .crearVehiculo(let d): d.id ?? UUID()
        case .crearRegistro(_, let d): d.id ?? UUID()
        case .crearAviso(_, let d): d.id ?? UUID()
        case .cambiarVehiculo(let id, _), .borrarVehiculo(let id), .cambiarRegistro(let id, _),
             .borrarRegistro(let id), .cambiarAviso(let id, _), .borrarAviso(let id), .avisoHecho(let id, _):
            id
        }
    }

    /// Texto para el usuario cuando el servidor lo rechaza.
    public var descripcion: String {
        switch self {
        case .crearVehiculo(let d): "Crear el vehículo «\(d.nombre)»"
        case .cambiarVehiculo(_, let d): "Cambiar el vehículo «\(d.nombre)»"
        case .borrarVehiculo: "Borrar un vehículo"
        case .crearRegistro(_, let d): "Apuntar \(d.titulo.map { "«\($0)»" } ?? "un registro") del \(d.fecha)"
        case .cambiarRegistro(_, let d): "Cambiar \(d.titulo.map { "«\($0)»" } ?? "un registro") del \(d.fecha)"
        case .borrarRegistro: "Borrar un registro"
        case .crearAviso(_, let d): "Crear el aviso «\(d.titulo)»"
        case .cambiarAviso(_, let d): "Cambiar el aviso «\(d.titulo)»"
        case .borrarAviso: "Borrar un aviso"
        case .avisoHecho: "Marcar un aviso como hecho"
        }
    }
}

/// Un cambio que el servidor rechazó. Se enseña al usuario; el dato del servidor es el que queda.
public struct Problema: Codable, Equatable, Identifiable, Sendable {
    public var id: UUID
    public var descripcion: String
    public var motivo: String

    public init(id: UUID = UUID(), descripcion: String, motivo: String) {
        self.id = id
        self.descripcion = descripcion
        self.motivo = motivo
    }
}

/// Copia completa de los datos del usuario en el móvil, más los cambios que faltan por subir.
///
/// Regla de la sincronización (decidida el 13 y el 16-dic): **manda el servidor y gana el último cambio**. Al
/// sincronizar se suben los cambios pendientes en orden y luego se descarga todo; lo descargado sustituye a la
/// copia, y encima se vuelven a aplicar solo los cambios que se hayan hecho mientras tanto.
public struct Copia: Codable, Equatable, Sendable {
    public var cuenta: Cuenta?
    public var vehiculos: [Vehiculo] = []
    public var registros: [Registro] = []
    public var avisos: [Aviso] = []
    public var consumos: [UUID: Consumo] = [:]
    public var pendientes: [Cambio] = []
    public var problemas: [Problema] = []
    public var ultimaSincronizacion: Date?
    /// Altas que ya salieron hacia el servidor sin confirmación: pueden estar guardadas allí aunque no llegara la
    /// respuesta. Sus altas pendientes no se juntan con cambios posteriores ni se anulan al borrar, porque el
    /// servidor no aplicaría los datos nuevos a algo que ya existe, o lo dejaría vivo. Se vacía al descargar todo.
    public var quizaEnServidor: Set<UUID> = []
    /// De quién es esta copia («servidor|correo»). Una copia de otra cuenta u otro servidor no se usa nunca: ni se
    /// enseña ni se suben sus cambios.
    public var dueno: String?

    public static func dueno(servidor: URL, email: String) -> String {
        "\(servidor.absoluteString)|\(email.lowercased())"
    }

    public init() {}

    /// Lo que hay que subir ahora. Desde este momento, sus altas pueden llegar al servidor aunque no llegue la
    /// respuesta, así que ya no se juntan con lo que se haga después.
    public mutating func empezarSincronizacion() -> [Cambio] {
        for c in pendientes where c.esAlta {
            quizaEnServidor.insert(c.objetivo)
        }
        return pendientes
    }

    // MARK: Consultas

    public func vehiculo(_ id: UUID) -> Vehiculo? {
        vehiculos.first { $0.id == id }
    }

    /// Registros de un vehículo, del más nuevo al más viejo (como los da el servidor).
    public func registros(de vehiculo: UUID) -> [Registro] {
        registros.filter { $0.vehiculoId == vehiculo }.sorted(by: Self.masNuevoPrimero)
    }

    public func avisos(de vehiculo: UUID? = nil) -> [Aviso] {
        avisos.filter { vehiculo == nil || $0.vehiculoId == vehiculo }.sorted(by: Self.ordenAvisos)
    }

    /// Lectura más alta del cuentakilómetros del vehículo, en `unidad`.
    public func odometroActual(de vehiculo: UUID, en unidad: UnidadDistancia) -> Int? {
        registros.lazy.filter { $0.vehiculoId == vehiculo }.compactMap { r -> Int? in
            guard let o = r.odometro else { return nil }
            return Distancia.convertir(o, de: r.unidadDistancia, a: unidad)
        }.max()
    }

    /// Km del último lleno pasados a `unidad`, para sumarle el trip (que el cuadro da en la unidad del vehículo).
    public func kmUltimoLleno(de vehiculo: UUID, en unidad: UnidadDistancia) -> Int? {
        guard let r = ultimoLleno(de: vehiculo), let o = r.odometro else { return nil }
        return Distancia.convertir(o, de: r.unidadDistancia, a: unidad)
    }

    /// Último repostaje con el depósito lleno y km apuntados (base para el trip).
    public func ultimoLleno(de vehiculo: UUID) -> Registro? {
        registros(de: vehiculo).first { $0.tipo == .repostaje && $0.depositoLleno == true && $0.odometro != nil }
    }

    // MARK: Cambios locales

    /// Aplica el cambio a la copia (para verlo al momento, sin esperar al servidor) y lo deja pendiente de subir.
    public mutating func hacer(_ cambio: Cambio, hoy: FechaDia) {
        // Primero a la cola: al borrar un vehículo hay que saber qué colgaba de él antes de quitarlo.
        encolar(cambio)
        aplicar(cambio)
        recalcularAvisos(hoy: hoy)
    }

    /// Efecto de un cambio en la copia, igual que lo haría el servidor.
    public mutating func aplicar(_ cambio: Cambio) {
        switch cambio {
        case .crearVehiculo(let d):
            guard let id = d.id, vehiculo(id) == nil else { return }
            vehiculos.append(Vehiculo(id: id, nombre: d.nombre, marca: d.marca, modelo: d.modelo, anio: d.anio,
                                      combustible: d.combustible,
                                      unidadDistancia: d.unidadDistancia ?? cuenta?.unidadDistancia ?? .km,
                                      matricula: d.matricula, bastidor: d.bastidor, permiso: .propietario))
            vehiculos.sort { $0.nombre.localizedCaseInsensitiveCompare($1.nombre) == .orderedAscending }

        case .cambiarVehiculo(let id, let d):
            guard let i = vehiculos.firstIndex(where: { $0.id == id }) else { return }
            vehiculos[i].nombre = d.nombre
            vehiculos[i].marca = d.marca
            vehiculos[i].modelo = d.modelo
            vehiculos[i].anio = d.anio
            vehiculos[i].combustible = d.combustible
            vehiculos[i].unidadDistancia = d.unidadDistancia ?? vehiculos[i].unidadDistancia
            vehiculos[i].matricula = d.matricula
            vehiculos[i].bastidor = d.bastidor

        case .borrarVehiculo(let id):
            vehiculos.removeAll { $0.id == id }
            registros.removeAll { $0.vehiculoId == id }
            avisos.removeAll { $0.vehiculoId == id }
            consumos[id] = nil

        case .crearRegistro(let vehiculoId, let d):
            guard let id = d.id, let v = vehiculo(vehiculoId), !registros.contains(where: { $0.id == id })
            else { return }
            var r = Registro(id: id, vehiculoId: vehiculoId, tipo: d.tipo, fecha: d.fecha,
                             unidadDistancia: d.unidadDistancia ?? v.unidadDistancia)
            rellenar(&r, con: d)
            registros.append(r)

        case .cambiarRegistro(let id, let d):
            guard let i = registros.firstIndex(where: { $0.id == id }) else { return }
            registros[i].tipo = d.tipo
            registros[i].fecha = d.fecha
            registros[i].unidadDistancia = d.unidadDistancia ?? registros[i].unidadDistancia
            rellenar(&registros[i], con: d)

        case .borrarRegistro(let id):
            registros.removeAll { $0.id == id }

        case .crearAviso(let vehiculoId, let d):
            guard let id = d.id, let v = vehiculo(vehiculoId), !avisos.contains(where: { $0.id == id })
            else { return }
            var a = Aviso(id: id, vehiculoId: vehiculoId, tipo: d.tipo, titulo: d.titulo,
                          unidadDistancia: d.unidadDistancia ?? v.unidadDistancia, antelacionDias: 30,
                          antelacionDistancia: 1000)
            rellenar(&a, con: d)
            avisos.append(a)

        case .cambiarAviso(let id, let d):
            guard let i = avisos.firstIndex(where: { $0.id == id }) else { return }
            avisos[i].tipo = d.tipo
            avisos[i].titulo = d.titulo
            avisos[i].unidadDistancia = d.unidadDistancia ?? avisos[i].unidadDistancia
            rellenar(&avisos[i], con: d)

        case .borrarAviso(let id):
            avisos.removeAll { $0.id == id }

        case .avisoHecho(let id, let h):
            // Lo mismo que hace el servidor (servidor/src/avisos.rs, `hecho`).
            guard let i = avisos.firstIndex(where: { $0.id == id }), avisos[i].seRepite,
                  avisos[i].cadaDistancia == nil || h.odometro != nil
            else { return }
            avisos[i].ultimaFecha = h.fecha
            avisos[i].ultimoOdometro = h.odometro
            avisos[i].proximaFecha = avisos[i].cadaMeses.map { h.fecha.sumandoMeses($0) }
            avisos[i].proximoOdometro = avisos[i].cadaDistancia.flatMap { c in h.odometro.map { $0 + c } }
        }
    }

    private func rellenar(_ r: inout Registro, con d: DatosRegistro) {
        r.titulo = d.titulo
        r.proveedor = d.proveedor
        r.notas = d.notas
        r.odometro = d.odometro
        r.importeCentimos = d.importeCentimos
        r.moneda = d.importeCentimos == nil ? nil : (d.moneda ?? r.moneda ?? cuenta?.moneda)
        r.cantidadMilesimas = d.cantidadMilesimas
        r.unidadCantidad = d.unidadCantidad
        r.depositoLleno = d.depositoLleno
    }

    private func rellenar(_ a: inout Aviso, con d: DatosAviso) {
        a.notas = d.notas
        a.proximaFecha = d.proximaFecha
        a.proximoOdometro = d.proximoOdometro
        a.cadaMeses = d.cadaMeses
        a.cadaDistancia = d.cadaDistancia
        a.antelacionDias = d.antelacionDias ?? 30
        a.antelacionDistancia = d.antelacionDistancia ?? 1000
    }

    /// Añade el cambio a la cola juntándolo con lo que ya había del mismo elemento, para no subir pasos inútiles:
    /// crear y luego cambiar es crear con los datos nuevos; crear y luego borrar es no hacer nada.
    mutating func encolar(_ cambio: Cambio) {
        let id = cambio.objetivo
        let intocable = quizaEnServidor.contains(id)
        func esCrear(_ c: Cambio) -> Bool {
            guard !intocable else { return false }
            switch c {
            case .crearVehiculo, .crearRegistro, .crearAviso: return c.objetivo == id
            default: return false
            }
        }
        func esCambiar(_ c: Cambio) -> Bool {
            switch c {
            case .cambiarVehiculo(let x, _), .cambiarRegistro(let x, _), .cambiarAviso(let x, _): x == id
            default: false
            }
        }

        switch cambio {
        case .cambiarVehiculo(_, var d):
            if let i = pendientes.firstIndex(where: esCrear), case .crearVehiculo(let previo) = pendientes[i] {
                d.id = previo.id
                pendientes[i] = .crearVehiculo(d)
                return
            }
        case .cambiarRegistro(_, var d):
            if let i = pendientes.firstIndex(where: esCrear), case .crearRegistro(let v, let previo) = pendientes[i] {
                d.id = previo.id
                pendientes[i] = .crearRegistro(vehiculo: v, d)
                return
            }
        case .cambiarAviso(_, var d):
            if let i = pendientes.firstIndex(where: esCrear), case .crearAviso(let v, let previo) = pendientes[i] {
                d.id = previo.id
                pendientes[i] = .crearAviso(vehiculo: v, d)
                return
            }
        case .borrarVehiculo, .borrarRegistro, .borrarAviso:
            // Lo que cuelga de un vehículo se borra con él en el servidor: sus cambios pendientes sobran.
            let hijos: Set<UUID> = if case .borrarVehiculo = cambio {
                Set(registros(deTodos: id) + avisosIds(de: id))
            } else { [] }
            let estabaSinSubir = pendientes.contains(where: esCrear)
            pendientes.removeAll { c in
                if intocable, c.objetivo == id, c.esAlta { return false }
                return c.objetivo == id || hijos.contains(c.objetivo) || c.vehiculoPadre == id
            }
            if estabaSinSubir { return }
        default:
            break
        }
        if esCambiar(cambio), let i = pendientes.firstIndex(where: esCambiar) {
            pendientes.remove(at: i)
        }
        pendientes.append(cambio)
    }

    private func registros(deTodos vehiculo: UUID) -> [UUID] {
        registros.filter { $0.vehiculoId == vehiculo }.map(\.id)
    }

    private func avisosIds(de vehiculo: UUID) -> [UUID] {
        avisos.filter { $0.vehiculoId == vehiculo }.map(\.id)
    }

    // MARK: Estado de los avisos sin conexión

    /// Recalcula `odometroActual` y `estado` de cada aviso con la copia local (lo mismo que el servidor).
    public mutating func recalcularAvisos(hoy: FechaDia) {
        for i in avisos.indices {
            let a = avisos[i]
            let deRegistros = odometroActual(de: a.vehiculoId, en: a.unidadDistancia)
            let actual = [deRegistros, a.ultimoOdometro].compactMap { $0 }.max()
            avisos[i].odometroActual = actual
            avisos[i].estado = EstadoAviso.calcular(
                hoy: hoy, proximaFecha: a.proximaFecha, antelacionDias: a.antelacionDias,
                proximoOdometro: a.proximoOdometro, antelacionDistancia: a.antelacionDistancia,
                odometroActual: actual)
        }
    }

    // MARK: Orden

    static func masNuevoPrimero(_ a: Registro, _ b: Registro) -> Bool {
        if a.fecha != b.fecha { return a.fecha > b.fecha }
        return (a.odometro ?? -1) > (b.odometro ?? -1)
    }

    /// Primero lo vencido, luego lo próximo; dentro de cada grupo, por fecha y por título (como el servidor).
    static func ordenAvisos(_ a: Aviso, _ b: Aviso) -> Bool {
        let ea = a.estado ?? .alDia, eb = b.estado ?? .alDia
        if ea != eb { return ea < eb }
        switch (a.proximaFecha, b.proximaFecha) {
        case let (x?, y?) where x != y: return x < y
        case (_?, nil): return true
        case (nil, _?): return false
        default: break
        }
        if a.titulo != b.titulo { return a.titulo < b.titulo }
        return a.id.uuidString < b.id.uuidString
    }
}

extension Cambio {
    var esAlta: Bool {
        switch self {
        case .crearVehiculo, .crearRegistro, .crearAviso: true
        default: false
        }
    }

    /// Vehículo del que cuelga un registro o aviso nuevo.
    var vehiculoPadre: UUID? {
        switch self {
        case .crearRegistro(let v, _), .crearAviso(let v, _): v
        default: nil
        }
    }
}

extension EstadoAviso {
    /// Copia de `calcular_estado` del servidor (servidor/src/avisos.rs). Por fecha: vencido al día siguiente de
    /// `proximaFecha` y pronto desde `antelacionDias` antes. Por distancia: vencido al llegar a `proximoOdometro` y
    /// pronto desde `antelacionDistancia` antes. Con las dos, manda la peor.
    public static func calcular(hoy: FechaDia, proximaFecha: FechaDia?, antelacionDias: Int, proximoOdometro: Int?,
                                antelacionDistancia: Int, odometroActual: Int?) -> EstadoAviso {
        var estados: [EstadoAviso] = []
        if let f = proximaFecha {
            let aviso = f.restandoDias(max(antelacionDias, 0))
            estados.append(hoy > f ? .vencido : hoy >= aviso ? .pronto : .alDia)
        }
        if let objetivo = proximoOdometro, let actual = odometroActual {
            if actual >= objetivo {
                estados.append(.vencido)
            } else if actual >= objetivo - antelacionDistancia {
                estados.append(.pronto)
            }
        }
        return estados.min() ?? .alDia
    }
}

/// Conversión de distancias en enteros (redondeo hacia abajo, como el servidor).
public enum Distancia {
    public static let kmPorMilla = Decimal(string: "1.609344")!

    public static func convertir(_ valor: Int, de: UnidadDistancia, a: UnidadDistancia) -> Int {
        if de == a { return valor }
        let v = Decimal(valor)
        var resultado = de == .mi ? v * kmPorMilla : v / kmPorMilla
        var abajo = Decimal()
        NSDecimalRound(&abajo, &resultado, 0, .down)
        return NSDecimalNumber(decimal: abajo).intValue
    }
}
