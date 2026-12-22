import Foundation
import XCTest
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
@testable import SystautoKit

/// Transporte que apunta las peticiones y responde lo que se le diga.
private final class TransporteApuntado: Transporte, @unchecked Sendable {
    var peticiones: [URLRequest] = []
    var codigo = 200
    var respuesta = Data()

    func enviar(_ p: URLRequest) async throws -> (Data, HTTPURLResponse) {
        peticiones.append(p)
        return (respuesta, HTTPURLResponse(url: p.url!, statusCode: codigo, httpVersion: nil, headerFields: nil)!)
    }
}

final class FotoVehiculoTests: XCTestCase {
    let id = UUID(uuidString: "8E1D7C1A-0000-4000-8000-000000000001")!

    func vehiculoJSON(foto: String?) -> Data {
        let url = foto.map { "\"\($0)\"" } ?? "null"
        return Data("""
        {"id":"\(id.uuidString.lowercased())","nombre":"Coche","marca":null,"modelo":null,"anio":null,
         "combustible":null,"unidad_distancia":"km","matricula":"0000XXX","bastidor":null,
         "creado_en":"2026-12-20T10:00:00Z","actualizado_en":"2026-12-20T10:00:00Z","permiso":"propietario",
         "foto_url":\(url),"foto_cambiada_en":\(foto == nil ? "null" : "\"2026-12-21T10:00:00Z\"")}
        """.utf8)
    }

    func testLeeLaFotoDelVehiculoYUnaCopiaAntiguaSinElla() throws {
        let v = try JSON.decodificador.decode(Vehiculo.self,
                                              from: vehiculoJSON(foto: "api/archivos/u/f.jpg?caduca=1&firma=ab"))
        XCTAssertEqual(v.fotoUrl, "api/archivos/u/f.jpg?caduca=1&firma=ab")
        XCTAssertEqual(v.fotoCambiadaEn, "2026-12-21T10:00:00Z")
        // Una copia guardada por una versión anterior de la app no trae esos campos.
        var sinCampos = try XCTUnwrap(JSONSerialization.jsonObject(with: vehiculoJSON(foto: nil)) as? [String: Any])
        sinCampos["foto_url"] = nil
        sinCampos["foto_cambiada_en"] = nil
        let viejo = try JSON.decodificador.decode(Vehiculo.self, from: JSONSerialization.data(withJSONObject: sinCampos))
        XCTAssertNil(viejo.fotoUrl)
    }

    func testSubeLaFotoComoJPEG() async throws {
        let t = TransporteApuntado()
        t.respuesta = vehiculoJSON(foto: "api/archivos/u/f.jpg?caduca=1&firma=ab")
        let cliente = ClienteAPI(servidor: URL(string: "https://casa.example/systauto")!, token: "secreto",
                                 transporte: t)
        let v = try await cliente.ponerFoto(id, jpeg: Data([0xFF, 0xD8, 0xFF]))
        XCTAssertEqual(v.fotoUrl, "api/archivos/u/f.jpg?caduca=1&firma=ab")
        let p = try XCTUnwrap(t.peticiones.first)
        XCTAssertEqual(p.httpMethod, "PUT")
        XCTAssertEqual(p.url?.path, "/systauto/api/vehiculos/\(id.uuidString.lowercased())/foto")
        XCTAssertEqual(p.value(forHTTPHeaderField: "Content-Type"), "image/jpeg")
        XCTAssertEqual(p.value(forHTTPHeaderField: "Authorization"), "Bearer secreto")
        XCTAssertEqual(p.httpBody, Data([0xFF, 0xD8, 0xFF]))
    }

    func testQuitarLaFotoAceptaRespuestaVacia() async throws {
        let t = TransporteApuntado()
        t.codigo = 204
        let cliente = ClienteAPI(servidor: URL(string: "https://casa.example")!, token: "secreto", transporte: t)
        try await cliente.quitarFoto(id)
        XCTAssertEqual(t.peticiones.first?.httpMethod, "DELETE")
    }

    func testSoloDescargaArchivosDelPropioServidor() async throws {
        let cliente = ClienteAPI(servidor: URL(string: "https://casa.example/systauto")!, token: "secreto")
        XCTAssertEqual(cliente.urlArchivo("api/archivos/u/f.jpg?caduca=1&firma=ab")?.absoluteString,
                       "https://casa.example/systauto/api/archivos/u/f.jpg?caduca=1&firma=ab")
        XCTAssertNil(cliente.urlArchivo("https://otro.example/api/archivos/u/f.jpg"))
        XCTAssertNil(cliente.urlArchivo("api/archivos/../../secreto"))
        XCTAssertNil(cliente.urlArchivo("api/vehiculos"))
        XCTAssertNil(cliente.urlArchivo("//otro.example/api/archivos/x"))

        let t = TransporteApuntado()
        t.respuesta = Data([1, 2, 3])
        let conTransporte = ClienteAPI(servidor: URL(string: "https://casa.example")!, token: "secreto", transporte: t)
        let datos = try await conTransporte.descargarArchivo("api/archivos/u/f.jpg?caduca=1&firma=ab")
        XCTAssertEqual(datos, Data([1, 2, 3]))
        // La firma es el permiso: la sesión no viaja con la descarga.
        XCTAssertNil(t.peticiones.first?.value(forHTTPHeaderField: "Authorization"))
    }

    func testLaCopiaCambiaLaFotoSinTocarLoPendiente() throws {
        var copia = Copia()
        copia.hacer(.crearVehiculo(DatosVehiculo(id: id, nombre: "Coche")), hoy: FechaDia(texto: "2026-12-22")!)
        var delServidor = try XCTUnwrap(copia.vehiculo(id))
        delServidor.nombre = "Otro nombre"
        delServidor.fotoUrl = "api/archivos/u/f.jpg?caduca=1&firma=ab"
        delServidor.fotoCambiadaEn = "2026-12-22T09:00:00Z"
        copia.ponerFoto(de: delServidor)
        XCTAssertEqual(copia.vehiculo(id)?.nombre, "Coche")
        XCTAssertEqual(copia.vehiculo(id)?.fotoCambiadaEn, "2026-12-22T09:00:00Z")
        copia.quitarFoto(de: id)
        XCTAssertNil(copia.vehiculo(id)?.fotoUrl)
    }
}
