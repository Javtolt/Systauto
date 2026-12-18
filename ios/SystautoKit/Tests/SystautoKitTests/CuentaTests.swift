import Foundation
import XCTest
@testable import SystautoKit
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Responde siempre lo mismo y apunta la última petición.
private final class RespuestaFija: Transporte, @unchecked Sendable {
    let codigo: Int
    let cuerpo: String
    var ultima: URLRequest?

    init(_ codigo: Int, _ cuerpo: String = "") {
        self.codigo = codigo
        self.cuerpo = cuerpo
    }

    func enviar(_ p: URLRequest) async throws -> (Data, HTTPURLResponse) {
        ultima = p
        return (Data(cuerpo.utf8), HTTPURLResponse(url: p.url!, statusCode: codigo, httpVersion: nil, headerFields: nil)!)
    }
}

final class CuentaTests: XCTestCase {
    private let servidor = URL(string: "https://casa.example.org")!

    func testBorrarCuentaMandaLaContrasenaEnUnDelete() async throws {
        let transporte = RespuestaFija(204)
        let cliente = ClienteAPI(servidor: servidor, token: "secreto", transporte: transporte)
        try await cliente.borrarCuenta(contrasena: "la de siempre")

        let p = try XCTUnwrap(transporte.ultima)
        XCTAssertEqual(p.httpMethod, "DELETE")
        XCTAssertEqual(p.url?.path, "/api/yo")
        XCTAssertEqual(p.value(forHTTPHeaderField: "Authorization"), "Bearer secreto")
        let cuerpo = try XCTUnwrap(JSONSerialization.jsonObject(with: XCTUnwrap(p.httpBody)) as? [String: String])
        XCTAssertEqual(cuerpo, ["contrasena": "la de siempre"], "solo la contraseña: el servidor rechaza campos de más")
    }

    func testContrasenaMalaEsProhibido() async {
        let cliente = ClienteAPI(servidor: servidor, token: "secreto",
                                 transporte: RespuestaFija(403, #"{"error":"la contraseña no es correcta"}"#))
        do {
            try await cliente.borrarCuenta(contrasena: "otra")
            XCTFail("no debe dar la cuenta por borrada")
        } catch let error as ErrorAPI {
            XCTAssertEqual(error, .prohibido("la contraseña no es correcta"))
            XCTAssertEqual(error.mensaje, "La contraseña no es correcta")
        } catch {
            XCTFail("\(error)")
        }
    }

    func testDemasiadosIntentosNoEsUnFalloDelServidor() async {
        let cliente = ClienteAPI(servidor: servidor, token: "secreto",
                                 transporte: RespuestaFija(429, #"{"error":"demasiados intentos fallidos; prueba más tarde"}"#))
        do {
            try await cliente.borrarCuenta(contrasena: "otra")
            XCTFail("no debe dar la cuenta por borrada")
        } catch let error as ErrorAPI {
            XCTAssertEqual(error, .demasiadosIntentos)
            XCTAssertFalse(error.esDefinitivo, "en la cola de cambios, un 429 se reintenta más tarde")
        } catch {
            XCTFail("\(error)")
        }
    }
}
