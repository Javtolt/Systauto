import Foundation
import XCTest
@testable import SystautoKit
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Prueba contra un servidor de Systauto de verdad (Rust + Postgres), recién creado y sin cuentas. Solo corre con
/// `SYSTAUTO_PRUEBA_SERVIDOR=http://127.0.0.1:8090` (ver ios/README.md); si no, se salta.
final class ServidorRealTests: XCTestCase {
    func testTodoElCicloContraElServidor() async throws {
        guard let texto = ProcessInfo.processInfo.environment["SYSTAUTO_PRUEBA_SERVIDOR"],
              let url = URL(string: texto)
        else { throw XCTSkip("sin SYSTAUTO_PRUEBA_SERVIDOR") }
        let hoy = FechaDia.hoy()
        let email = "prueba-\(UUID().uuidString.prefix(8))@example.org"
        let contrasena = "una contraseña larga de prueba"

        // Alta de la cuenta (la primera de la instalación; la app no da de alta).
        var alta = URLRequest(url: url.appendingPathComponent("api/cuentas"))
        alta.httpMethod = "POST"
        alta.setValue("application/json", forHTTPHeaderField: "Content-Type")
        alta.httpBody = try JSONSerialization.data(withJSONObject: ["email": email, "contrasena": contrasena])
        let (_, respuesta) = try await TransporteURLSession().enviar(alta)
        XCTAssertEqual(respuesta.statusCode, 201, "¿el servidor de pruebas está recién creado?")

        var cliente = ClienteAPI(servidor: url)
        try await cliente.salud()
        do {
            _ = try await cliente.iniciarSesion(email: email, contrasena: "otra contraseña cualquiera")
            XCTFail("con la contraseña mala no debe entrar")
        } catch let error as ErrorAPI {
            guard case .noAutenticado = error else { return XCTFail("\(error)") }
        }
        cliente.token = try await cliente.iniciarSesion(email: email, contrasena: contrasena).token

        // Sin conexión: vehículo, dos llenos y un aviso; luego se sube todo de una vez.
        var copia = Copia()
        let v = UUID(), lleno1 = UUID(), lleno2 = UUID(), aviso = UUID()
        copia.hacer(.crearVehiculo(DatosVehiculo(id: v, nombre: "Coche de prueba", combustible: .gasolina)), hoy: hoy)
        copia.hacer(.crearRegistro(vehiculo: v, DatosRegistro(
            id: lleno1, tipo: .repostaje, fecha: hoy.restandoDias(20), odometro: 100_000, importeCentimos: 6000,
            cantidadMilesimas: 40000, unidadCantidad: .l, depositoLleno: true)), hoy: hoy)
        copia.hacer(.crearRegistro(vehiculo: v, DatosRegistro(
            id: lleno2, tipo: .repostaje, fecha: hoy, odometro: 100_600, importeCentimos: 5400,
            cantidadMilesimas: 36000, unidadCantidad: .l, depositoLleno: true)), hoy: hoy)
        copia.hacer(.crearAviso(vehiculo: v, DatosAviso(id: aviso, tipo: .mantenimiento, titulo: "Aceite",
                                                        proximoOdometro: 101_000, cadaDistancia: 15000)), hoy: hoy)
        XCTAssertEqual(copia.avisos.first?.estado, .pronto, "calculado sin conexión")

        var resultado = await Sincronizacion.sincronizar(pendientes: copia.pendientes, cliente: cliente, hoy: hoy)
        XCTAssertNil(resultado.error)
        XCTAssertEqual(resultado.problemas, [])
        copia.integrar(resultado, hoy: hoy)
        XCTAssertTrue(copia.pendientes.isEmpty)
        XCTAssertEqual(copia.vehiculos.map(\.id), [v])
        XCTAssertEqual(Set(copia.registros.map(\.id)), [lleno1, lleno2])
        XCTAssertEqual(copia.registros.first { $0.id == lleno2 }?.moneda, "EUR", "la moneda de la cuenta")
        XCTAssertEqual(copia.avisos.first?.estado, .pronto, "el servidor dice lo mismo")
        XCTAssertEqual(copia.avisos.first?.odometroActual, 100_600)
        // 36 l en 600 km = 6,0 l/100 km.
        XCTAssertEqual(try XCTUnwrap(copia.consumos[v]?.medias.first?.por100km), 6.0, accuracy: 0.01)

        // Subir lo mismo otra vez no duplica nada (la respuesta se perdió, por ejemplo).
        _ = await Sincronizacion.sincronizar(pendientes: [.crearRegistro(vehiculo: v, DatosRegistro(
            id: lleno2, tipo: .repostaje, fecha: hoy, odometro: 100_600))], cliente: cliente, hoy: hoy)
        let enServidor = try await cliente.registros(vehiculo: v)
        XCTAssertEqual(enServidor.count, 2)

        // Hecho, cambio y borrado, y otra vuelta.
        copia.hacer(.avisoHecho(aviso, Hecho(fecha: hoy, odometro: 100_600)), hoy: hoy)
        copia.hacer(.cambiarRegistro(lleno1, DatosRegistro(tipo: .repostaje, fecha: hoy.restandoDias(20),
                                                           titulo: "Lleno", odometro: 100_000,
                                                           cantidadMilesimas: 40000, unidadCantidad: .l,
                                                           depositoLleno: true)), hoy: hoy)
        let local = copia.avisos.first
        resultado = await Sincronizacion.sincronizar(pendientes: copia.pendientes, cliente: cliente, hoy: hoy)
        XCTAssertNil(resultado.error)
        copia.integrar(resultado, hoy: hoy)
        XCTAssertEqual(copia.avisos.first?.proximoOdometro, 115_600)
        XCTAssertEqual(copia.avisos.first?.proximoOdometro, local?.proximoOdometro, "el móvil calculó lo mismo")
        XCTAssertEqual(copia.registros.first { $0.id == lleno1 }?.titulo, "Lleno")
        XCTAssertNil(copia.registros.first { $0.id == lleno1 }?.importeCentimos, "un cambio sustituye entero")

        // Un cambio que el servidor rechaza (km imposibles) queda como problema y manda el servidor.
        copia.hacer(.cambiarRegistro(lleno2, DatosRegistro(tipo: .repostaje, fecha: hoy, odometro: 999_999_999)),
                    hoy: hoy)
        copia.integrar(await Sincronizacion.sincronizar(pendientes: copia.pendientes, cliente: cliente, hoy: hoy),
                       hoy: hoy)
        XCTAssertEqual(copia.problemas.count, 1)
        XCTAssertEqual(copia.registros.first { $0.id == lleno2 }?.odometro, 100_600)

        // Borrar el vehículo se lleva todo.
        copia.hacer(.borrarVehiculo(v), hoy: hoy)
        copia.integrar(await Sincronizacion.sincronizar(pendientes: copia.pendientes, cliente: cliente, hoy: hoy),
                       hoy: hoy)
        XCTAssertTrue(copia.vehiculos.isEmpty)
        XCTAssertTrue(copia.registros.isEmpty)
        XCTAssertTrue(copia.avisos.isEmpty)

        try await cliente.cerrarSesion()
        do {
            _ = try await cliente.yo()
            XCTFail("con la sesión cerrada no debe responder")
        } catch let error as ErrorAPI {
            guard case .noAutenticado = error else { return XCTFail("\(error)") }
        }

        // Borrar la cuenta: con la contraseña mala no hace nada; con la buena, se borra y ya no se puede entrar.
        cliente.token = try await cliente.iniciarSesion(email: email, contrasena: contrasena).token
        do {
            try await cliente.borrarCuenta(contrasena: "otra contraseña cualquiera")
            XCTFail("con la contraseña mala no debe borrar")
        } catch let error as ErrorAPI {
            guard case .prohibido = error else { return XCTFail("\(error)") }
        }
        _ = try await cliente.yo()
        try await cliente.borrarCuenta(contrasena: contrasena)
        do {
            _ = try await cliente.iniciarSesion(email: email, contrasena: contrasena)
            XCTFail("la cuenta borrada no debe poder entrar")
        } catch let error as ErrorAPI {
            guard case .noAutenticado = error else { return XCTFail("\(error)") }
        }
    }
}
