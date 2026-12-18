import Foundation
import XCTest
@testable import SystautoKit
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Servidor falso en memoria: responde a las rutas de la API como el de verdad (lo justo para estas pruebas).
final class ServidorFalso: Transporte, @unchecked Sendable {
    private let cerrojo = NSLock()
    var vehiculos: [[String: Any]] = []
    var registros: [[String: Any]] = []
    var peticiones: [String] = []
    /// Si se pone, la petición número N (desde 0) falla sin conexión.
    var sinConexionEn: Int?
    /// Si se pone, la petición número N se procesa pero la respuesta «se pierde».
    var perderRespuestaEn: Int?
    var rechazar: Set<String> = []

    func enviar(_ p: URLRequest) async throws -> (Data, HTTPURLResponse) {
        try procesar(p)
    }

    private func procesar(_ p: URLRequest) throws -> (Data, HTTPURLResponse) {
        cerrojo.lock()
        defer { cerrojo.unlock() }
        let metodo = p.httpMethod ?? "GET"
        let ruta = p.url?.path ?? ""
        let n = peticiones.count
        peticiones.append("\(metodo) \(ruta)")
        if sinConexionEn == n { throw URLError(.notConnectedToInternet) }
        XCTAssertEqual(p.value(forHTTPHeaderField: "Authorization"), "Bearer secreto")
        let cuerpo = p.httpBody.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] } ?? [:]
        let partes = ruta.split(separator: "/").map(String.init)  // ["api", ...]
        let id = partes.count > 2 ? partes[2] : ""
        let forma = partes.enumerated().map { $0.offset == 2 ? "*" : $0.element }.joined(separator: "/")

        func responde(_ codigo: Int, _ json: Any) -> (Data, HTTPURLResponse) {
            let datos = (try? JSONSerialization.data(withJSONObject: json)) ?? Data()
            return (datos, HTTPURLResponse(url: p.url!, statusCode: codigo, httpVersion: nil, headerFields: nil)!)
        }
        if rechazar.contains("\(metodo) \(ruta)") { return responde(400, ["error": "no vale"]) }
        let respuesta = responder(metodo, forma, id, cuerpo, responde)
        if perderRespuestaEn == n { throw URLError(.networkConnectionLost) }
        return respuesta
    }

    private func responder(_ metodo: String, _ forma: String, _ id: String, _ cuerpo: [String: Any],
                           _ responde: (Int, Any) -> (Data, HTTPURLResponse)) -> (Data, HTTPURLResponse) {

        switch (metodo, forma) {
        case ("GET", "api/yo"):
            return responde(200, ["id": UUID().uuidString, "email": "prueba@example.org", "es_admin": true,
                                  "idioma": "es", "moneda": "EUR", "unidad_distancia": "km",
                                  "creado_en": "2026-12-18T10:00:00.123456Z"])
        case ("GET", "api/vehiculos"):
            return responde(200, vehiculos)
        case ("POST", "api/vehiculos"):
            let id = (cuerpo["id"] as? String)?.lowercased() ?? UUID().uuidString.lowercased()
            if let existente = vehiculos.first(where: { $0["id"] as? String == id }) {
                return responde(200, existente)
            }
            var v = cuerpo
            v["id"] = id
            v["unidad_distancia"] = cuerpo["unidad_distancia"] ?? "km"
            v["permiso"] = "propietario"
            v["creado_en"] = "2026-12-18T10:00:00Z"
            v["actualizado_en"] = "2026-12-18T10:00:00Z"
            vehiculos.append(v)
            return responde(201, v)
        case ("DELETE", "api/vehiculos/*"):
            guard vehiculos.contains(where: { $0["id"] as? String == id }) else { return responde(404, ["error": "no encontrado"]) }
            vehiculos.removeAll { $0["id"] as? String == id }
            registros.removeAll { $0["vehiculo_id"] as? String == id }
            return responde(204, [String: Any]())
        case ("GET", "api/vehiculos/*/registros"):
            return responde(200, registros.filter { $0["vehiculo_id"] as? String == id })
        case ("POST", "api/vehiculos/*/registros"):
            let v = id
            guard vehiculos.contains(where: { $0["id"] as? String == v }) else { return responde(404, ["error": "no encontrado"]) }
            let id = (cuerpo["id"] as? String)?.lowercased() ?? UUID().uuidString.lowercased()
            if let existente = registros.first(where: { $0["id"] as? String == id }) { return responde(200, existente) }
            var r = cuerpo
            r["id"] = id
            r["vehiculo_id"] = v
            r["unidad_distancia"] = cuerpo["unidad_distancia"] ?? "km"
            registros.append(r)
            return responde(201, r)
        case ("PUT", "api/registros/*"):
            guard let i = registros.firstIndex(where: { $0["id"] as? String == id }) else {
                return responde(404, ["error": "no encontrado"])
            }
            var r = cuerpo
            r["id"] = id
            r["vehiculo_id"] = registros[i]["vehiculo_id"]
            r["unidad_distancia"] = cuerpo["unidad_distancia"] ?? registros[i]["unidad_distancia"]
            registros[i] = r
            return responde(200, r)
        case ("GET", "api/vehiculos/*/consumo"):
            return responde(200, ["tramos": [], "medias": []])
        case ("PUT", "api/vehiculos/*"):
            guard let i = vehiculos.firstIndex(where: { $0["id"] as? String == id }) else {
                return responde(404, ["error": "no encontrado"])
            }
            vehiculos[i]["nombre"] = cuerpo["nombre"]
            return responde(200, vehiculos[i])
        case ("GET", "api/avisos"):
            return responde(200, [Any]())
        default:
            return responde(404, ["error": "no encontrado"])
        }
    }
}

final class SincronizacionTests: XCTestCase {
    let hoy = FechaDia(anio: 2026, mes: 12, dia: 18)!
    var servidor: ServidorFalso!
    var cliente: ClienteAPI!

    override func setUp() {
        servidor = ServidorFalso()
        cliente = ClienteAPI(servidor: URL(string: "https://casa.example.org")!, token: "secreto", transporte: servidor)
    }

    func nuevoVehiculo(_ copia: inout Copia, _ nombre: String = "Golf") -> UUID {
        let id = UUID()
        copia.hacer(.crearVehiculo(DatosVehiculo(id: id, nombre: nombre)), hoy: hoy)
        return id
    }

    func testSinConexionSeVeYSeApuntaAlMomento() {
        var copia = Copia()
        let v = nuevoVehiculo(&copia)
        let r = UUID()
        copia.hacer(.crearRegistro(vehiculo: v, DatosRegistro(id: r, tipo: .repostaje, fecha: hoy, odometro: 1000,
                                                               importeCentimos: 5000, cantidadMilesimas: 35000,
                                                               unidadCantidad: .l, depositoLleno: true)), hoy: hoy)
        XCTAssertEqual(copia.vehiculos.map(\.nombre), ["Golf"])
        XCTAssertEqual(copia.registros(de: v).first?.id, r)
        XCTAssertEqual(copia.ultimoLleno(de: v)?.odometro, 1000)
        XCTAssertEqual(copia.pendientes.count, 2)
    }

    func testCrearYCambiarSeJuntanCrearYBorrarSeAnulan() {
        var copia = Copia()
        let v = nuevoVehiculo(&copia)
        copia.hacer(.cambiarVehiculo(v, DatosVehiculo(nombre: "Golf GTI")), hoy: hoy)
        XCTAssertEqual(copia.pendientes, [.crearVehiculo(DatosVehiculo(id: v, nombre: "Golf GTI"))])

        let r = UUID()
        copia.hacer(.crearRegistro(vehiculo: v, DatosRegistro(id: r, tipo: .gasto, fecha: hoy)), hoy: hoy)
        copia.hacer(.borrarVehiculo(v), hoy: hoy)
        XCTAssertEqual(copia.pendientes, [], "nunca llegó al servidor: no hay nada que subir")
        XCTAssertTrue(copia.registros.isEmpty)
    }

    func testDosCambiosSeguidosSoloSubeElUltimo() {
        var copia = Copia()
        let v = UUID()
        copia.vehiculos = [Vehiculo(id: v, nombre: "Golf", unidadDistancia: .km, permiso: .propietario)]
        copia.hacer(.cambiarVehiculo(v, DatosVehiculo(nombre: "A")), hoy: hoy)
        copia.hacer(.cambiarVehiculo(v, DatosVehiculo(nombre: "B")), hoy: hoy)
        XCTAssertEqual(copia.pendientes, [.cambiarVehiculo(v, DatosVehiculo(nombre: "B"))])
    }

    func testBorrarUnVehiculoSubidoQuitaLosCambiosDeLoQueColgabaDeEl() {
        var copia = Copia()
        let v = UUID(), r = UUID()
        copia.vehiculos = [Vehiculo(id: v, nombre: "Golf", unidadDistancia: .km, permiso: .propietario)]
        copia.registros = [Registro(id: r, vehiculoId: v, tipo: .gasto, fecha: hoy, unidadDistancia: .km)]
        copia.hacer(.cambiarRegistro(r, DatosRegistro(tipo: .gasto, fecha: hoy, titulo: "Lavado")), hoy: hoy)
        copia.hacer(.borrarVehiculo(v), hoy: hoy)
        XCTAssertEqual(copia.pendientes, [.borrarVehiculo(v)])
    }

    func testSubeEnOrdenYDescargaTodo() async {
        var copia = Copia()
        let v = nuevoVehiculo(&copia)
        copia.hacer(.crearRegistro(vehiculo: v, DatosRegistro(id: UUID(), tipo: .repostaje, fecha: hoy,
                                                               odometro: 1000)), hoy: hoy)
        let resultado = await Sincronizacion.sincronizar(pendientes: copia.pendientes, cliente: cliente, hoy: hoy)
        XCTAssertNil(resultado.error)
        XCTAssertEqual(resultado.procesados.count, 2)
        XCTAssertEqual(Array(servidor.peticiones.prefix(2)),
                       ["POST /api/vehiculos", "POST /api/vehiculos/\(v.uuidString.lowercased())/registros"])
        copia.integrar(resultado, hoy: hoy)
        XCTAssertTrue(copia.pendientes.isEmpty)
        XCTAssertEqual(copia.vehiculos.map(\.id), [v])
        XCTAssertEqual(copia.registros.count, 1)
        XCTAssertNotNil(copia.consumos[v])
        XCTAssertEqual(copia.cuenta?.moneda, "EUR")
        XCTAssertNotNil(copia.ultimaSincronizacion)
    }

    func testSubirDosVecesNoDuplica() async {
        var copia = Copia()
        _ = nuevoVehiculo(&copia)
        // La primera vez se corta justo después de que el servidor lo guarde (la respuesta no llega).
        _ = await Sincronizacion.sincronizar(pendientes: copia.pendientes, cliente: cliente, hoy: hoy)
        _ = await Sincronizacion.sincronizar(pendientes: copia.pendientes, cliente: cliente, hoy: hoy)
        XCTAssertEqual(servidor.vehiculos.count, 1)
    }

    func testSinConexionNoPierdeNadaYSigueEnOrden() async {
        var copia = Copia()
        _ = nuevoVehiculo(&copia, "Uno")
        _ = nuevoVehiculo(&copia, "Dos")
        servidor.sinConexionEn = 1
        let resultado = await Sincronizacion.sincronizar(pendientes: copia.pendientes, cliente: cliente, hoy: hoy)
        XCTAssertEqual(resultado.error, .sinConexion)
        XCTAssertNil(resultado.descarga)
        copia.integrar(resultado, hoy: hoy)
        XCTAssertEqual(copia.pendientes.count, 1, "el segundo queda para la próxima")
        XCTAssertEqual(copia.vehiculos.count, 2, "la copia local sigue teniendo los dos")
    }

    func testLoRechazadoSeApuntaYMandaElServidor() async {
        var copia = Copia()
        let v = nuevoVehiculo(&copia)
        servidor.rechazar = ["POST /api/vehiculos/\(v.uuidString.lowercased())/registros"]
        copia.hacer(.crearRegistro(vehiculo: v, DatosRegistro(id: UUID(), tipo: .gasto, fecha: hoy)), hoy: hoy)
        let resultado = await Sincronizacion.sincronizar(pendientes: copia.pendientes, cliente: cliente, hoy: hoy)
        copia.integrar(resultado, hoy: hoy)
        XCTAssertEqual(copia.problemas.map(\.motivo), ["No vale"])
        XCTAssertTrue(copia.registros.isEmpty, "manda el servidor")
        XCTAssertTrue(copia.pendientes.isEmpty)
    }

    func testBorradoEnOtroSitioDesapareceAlDescargar() async {
        var copia = Copia()
        _ = nuevoVehiculo(&copia)
        copia.integrar(await Sincronizacion.sincronizar(pendientes: copia.pendientes, cliente: cliente, hoy: hoy),
                       hoy: hoy)
        servidor.vehiculos = []  // lo borra la web
        copia.integrar(await Sincronizacion.sincronizar(pendientes: [], cliente: cliente, hoy: hoy), hoy: hoy)
        XCTAssertTrue(copia.vehiculos.isEmpty)
    }

    func testBorrarAlgoQueYaNoExisteCuentaComoHecho() async {
        let resultado = await Sincronizacion.sincronizar(pendientes: [.borrarVehiculo(UUID())], cliente: cliente,
                                                         hoy: hoy)
        XCTAssertEqual(resultado.procesados.count, 1)
        XCTAssertTrue(resultado.problemas.isEmpty)
    }

    func testCambioHechoMientrasSubeNoSePierde() async {
        var copia = Copia()
        let v = nuevoVehiculo(&copia)
        let enviados = copia.pendientes
        let resultado = await Sincronizacion.sincronizar(pendientes: enviados, cliente: cliente, hoy: hoy)
        // Mientras subía, el usuario le cambió el nombre: el «crear» pendiente cambió de datos.
        copia.hacer(.cambiarVehiculo(v, DatosVehiculo(nombre: "Golf GTI")), hoy: hoy)
        copia.integrar(resultado, hoy: hoy)
        XCTAssertEqual(copia.vehiculo(v)?.nombre, "Golf GTI")
        guard case .cambiarVehiculo(let id, let d)? = copia.pendientes.first else {
            return XCTFail("debe subir como cambio, no como alta: \(copia.pendientes)")
        }
        XCTAssertEqual(id, v)
        XCTAssertEqual(d.nombre, "Golf GTI")
    }

    func testCopiaSeGuardaYSeLeeIgual() throws {
        var copia = Copia()
        let v = nuevoVehiculo(&copia)
        copia.consumos[v] = Consumo(tramos: [], medias: [Media(unidad: .litros, distanciaKm: 500, cantidad: 30,
                                                                por100km: 6)])
        let datos = try JSON.codificador.encode(copia)
        XCTAssertEqual(try JSON.decodificador.decode(Copia.self, from: datos), copia)
    }

    func testConsumoDelServidorSeLee() throws {
        let json = #"{"tramos":[{"desde":"8d1c0d5e-4b8e-4b0e-9a33-1d7b1d3f0001","hasta":"8d1c0d5e-4b8e-4b0e-9a33-1d7b1d3f0002","desde_fecha":"2026-11-01","hasta_fecha":"2026-11-20","distancia_km":612.0,"cantidad":38.52,"unidad":"l","por_100km":6.29}],"medias":[{"unidad":"l","distancia_km":612.0,"cantidad":38.52,"por_100km":6.29}]}"#
        let c = try JSON.decodificador.decode(Consumo.self, from: Data(json.utf8))
        XCTAssertEqual(c.medias.first?.por100km, 6.29)
        XCTAssertEqual(c.tramos.first?.hastaFecha.texto, "2026-11-20")
    }

    func testAvisoHechoCalculaElSiguienteSinConexion() {
        var copia = Copia()
        let v = nuevoVehiculo(&copia)
        let a = UUID()
        copia.hacer(.crearAviso(vehiculo: v, DatosAviso(id: a, tipo: .mantenimiento, titulo: "Aceite",
                                                        proximaFecha: FechaDia(anio: 2026, mes: 6, dia: 1),
                                                        proximoOdometro: 15000, cadaMeses: 12,
                                                        cadaDistancia: 15000)), hoy: hoy)
        XCTAssertEqual(copia.avisos.first?.estado, .vencido)
        copia.hacer(.avisoHecho(a, Hecho(fecha: hoy, odometro: 15200)), hoy: hoy)
        XCTAssertEqual(copia.avisos.first?.proximaFecha, FechaDia(anio: 2027, mes: 12, dia: 18))
        XCTAssertEqual(copia.avisos.first?.proximoOdometro, 30200)
        XCTAssertEqual(copia.avisos.first?.estado, .alDia)
    }
}

/// Casos en que el alta salió pero no llegó la respuesta (señalados por el hilo de Android).
final class AltaSinRespuestaTests: XCTestCase {
    let hoy = FechaDia(anio: 2026, mes: 12, dia: 18)!

    func preparar() async -> (ServidorFalso, ClienteAPI, Copia, UUID) {
        let servidor = ServidorFalso()
        let cliente = ClienteAPI(servidor: URL(string: "https://casa.example.org")!, token: "secreto",
                                 transporte: servidor)
        var copia = Copia()
        let v = UUID()
        copia.hacer(.crearVehiculo(DatosVehiculo(id: v, nombre: "Golf")), hoy: hoy)
        // El servidor lo guarda, pero la respuesta no llega: para el móvil es «sin conexión».
        servidor.perderRespuestaEn = 0
        let r = await Sincronizacion.sincronizar(pendientes: copia.empezarSincronizacion(), cliente: cliente, hoy: hoy)
        XCTAssertEqual(r.error, .sinConexion)
        copia.integrar(r, hoy: hoy)
        XCTAssertEqual(servidor.vehiculos.count, 1)
        return (servidor, cliente, copia, v)
    }

    func testCambiarDespuesNoSePierde() async {
        var (servidor, cliente, copia, v) = await preparar()
        copia.hacer(.cambiarVehiculo(v, DatosVehiculo(nombre: "Golf GTI")), hoy: hoy)
        copia.integrar(await Sincronizacion.sincronizar(pendientes: copia.empezarSincronizacion(), cliente: cliente,
                                                        hoy: hoy), hoy: hoy)
        XCTAssertEqual(servidor.vehiculos.first?["nombre"] as? String, "Golf GTI")
        XCTAssertEqual(copia.vehiculo(v)?.nombre, "Golf GTI")
        XCTAssertTrue(copia.quizaEnServidor.isEmpty)
        _ = servidor
    }

    func testBorrarDespuesNoLoResucita() async {
        var (servidor, cliente, copia, v) = await preparar()
        copia.hacer(.borrarVehiculo(v), hoy: hoy)
        XCTAssertEqual(copia.pendientes.count, 2, "el alta y el borrado")
        copia.integrar(await Sincronizacion.sincronizar(pendientes: copia.empezarSincronizacion(), cliente: cliente,
                                                        hoy: hoy), hoy: hoy)
        XCTAssertTrue(servidor.vehiculos.isEmpty)
        XCTAssertTrue(copia.vehiculos.isEmpty)
        _ = servidor
    }

    func testHechoRepetidoDaLoMismo() {
        // «Hecho» calcula desde la fecha y los km que se mandan, no desde el aviso anterior: repetirlo no adelanta
        // el aviso dos veces (servidor/src/avisos.rs, `hecho`). Aquí, la misma regla en la copia local.
        var copia = Copia()
        let v = UUID(), a = UUID()
        copia.hacer(.crearVehiculo(DatosVehiculo(id: v, nombre: "Golf")), hoy: hoy)
        copia.hacer(.crearAviso(vehiculo: v, DatosAviso(id: a, tipo: .mantenimiento, titulo: "Aceite",
                                                        proximaFecha: hoy, cadaMeses: 12)), hoy: hoy)
        copia.aplicar(.avisoHecho(a, Hecho(fecha: hoy)))
        let una = copia.avisos.first
        copia.aplicar(.avisoHecho(a, Hecho(fecha: hoy)))
        XCTAssertEqual(copia.avisos.first, una)
    }
}

/// Fallos que Codex encontró en Android (PR 10), comprobados aquí.
final class FallosDeAndroidTests: XCTestCase {
    let hoy = FechaDia(anio: 2026, mes: 12, dia: 18)!

    func testLaCopiaDeOtraCuentaNoSeLee() throws {
        let carpeta = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: carpeta, withIntermediateDirectories: true)
        let almacen = AlmacenCopia(url: carpeta.appendingPathComponent("copia.json"))
        let casa = URL(string: "https://casa.example.org")!
        var copia = Copia()
        copia.dueno = Copia.dueno(servidor: casa, email: "A@example.org")
        copia.hacer(.crearVehiculo(DatosVehiculo(id: UUID(), nombre: "De A")), hoy: hoy)
        try almacen.guardar(copia)

        XCTAssertNotNil(almacen.leer(dueno: Copia.dueno(servidor: casa, email: "a@example.org")))
        XCTAssertNil(almacen.leer(dueno: Copia.dueno(servidor: casa, email: "b@example.org")),
                     "ni sus datos ni sus cambios pendientes")
        XCTAssertNil(almacen.leer(dueno: Copia.dueno(servidor: casa, email: "a@example.org")),
                     "y se ha borrado del iPhone")
    }

    func testLoAceptadoSigueVisibleSiSeCortaLaDescarga() async {
        let servidor = ServidorFalso()
        let cliente = ClienteAPI(servidor: URL(string: "https://casa.example.org")!, token: "secreto",
                                 transporte: servidor)
        var copia = Copia()
        let v = UUID()
        copia.hacer(.crearVehiculo(DatosVehiculo(id: v, nombre: "Golf")), hoy: hoy)
        servidor.sinConexionEn = 1  // el alta llega; la descarga (GET /api/yo) se corta
        let r = await Sincronizacion.sincronizar(pendientes: copia.empezarSincronizacion(), cliente: cliente, hoy: hoy)
        XCTAssertEqual(r.error, .sinConexion)
        copia.integrar(r, hoy: hoy)
        XCTAssertTrue(copia.pendientes.isEmpty, "ya está en el servidor")
        XCTAssertEqual(copia.vehiculo(v)?.nombre, "Golf", "y se sigue viendo")
    }

    func testElTripSeSumaEnLaUnidadDelVehiculo() {
        var copia = Copia()
        let v = UUID()
        copia.vehiculos = [Vehiculo(id: v, nombre: "Mustang", unidadDistancia: .km, permiso: .propietario)]
        // El último lleno se apuntó cuando el vehículo iba en millas.
        copia.registros = [Registro(id: UUID(), vehiculoId: v, tipo: .repostaje, fecha: hoy, odometro: 1000,
                                    unidadDistancia: .mi, depositoLleno: true)]
        XCTAssertEqual(copia.kmUltimoLleno(de: v, en: .km), 1609)
        XCTAssertEqual(copia.kmUltimoLleno(de: v, en: .mi), 1000)
    }
}
