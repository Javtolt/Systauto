import Foundation
import XCTest
@testable import SystautoKit
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

private final class ServidorDeCodigos: Transporte, @unchecked Sendable {
    var ultima: URLRequest?

    func enviar(_ p: URLRequest) async throws -> (Data, HTTPURLResponse) {
        ultima = p
        let bueno = ultima?.httpBody.map { String(decoding: $0, as: UTF8.self).contains("0123") } == true
        let cuerpo = bueno ? #"{"token":"nuevo","caduca_en":"2027-01-01T10:00:00Z"}"#
            : #"{"error":"el código no es válido o ha caducado"}"#
        return (Data(cuerpo.utf8),
                HTTPURLResponse(url: p.url!, statusCode: bueno ? 201 : 400, httpVersion: nil, headerFields: nil)!)
    }
}

final class CodigoQrTests: XCTestCase {
    private let codigo = String(repeating: "0123456789abcdef", count: 4)

    func testLeeElServidorYElCodigo() throws {
        let qr = try XCTUnwrap(CodigoQr(texto: "systauto://conectar?servidor=https%3A%2F%2Fcasa.example.org%2Fsystauto&codigo=\(codigo)"))
        XCTAssertEqual(qr.servidor, "https://casa.example.org/systauto")
        XCTAssertEqual(qr.codigo, codigo)
    }

    func testRechazaLoQueNoEsUnQrDeSystauto() {
        for malo in ["", "https://ejemplo.com", "https://ejemplo.com?servidor=a&codigo=\(codigo)",
                     "systauto://otra?servidor=a&codigo=\(codigo)", "systauto://conectar?codigo=\(codigo)",
                     "systauto://conectar?servidor=&codigo=\(codigo)", "systauto://conectar?servidor=a&codigo=corto",
                     "systauto://conectar?servidor=a&servidor=b&codigo=\(codigo)",
                     "systauto://conectar?servidor=a&codigo=\(codigo.uppercased())"] {
            XCTAssertNil(CodigoQr(texto: malo), malo)
        }
    }

    func testCanjeaElCodigoSinMandarSesion() async throws {
        let transporte = ServidorDeCodigos()
        let cliente = ClienteAPI(servidor: URL(string: "https://casa.example.org/systauto")!, transporte: transporte)
        let sesion = try await cliente.canjear(codigo: codigo)
        XCTAssertEqual(sesion.token, "nuevo")
        let p = try XCTUnwrap(transporte.ultima)
        XCTAssertEqual(p.httpMethod, "POST")
        XCTAssertEqual(p.url?.path, "/systauto/api/vinculos/canjear")
        XCTAssertNil(p.value(forHTTPHeaderField: "Authorization"))
        let cuerpo = try XCTUnwrap(JSONSerialization.jsonObject(with: XCTUnwrap(p.httpBody)) as? [String: String])
        XCTAssertEqual(cuerpo, ["codigo": codigo])
    }

    func testUnCodigoGastadoNoAbreSesion() async {
        let cliente = ClienteAPI(servidor: URL(string: "https://casa.example.org")!, transporte: ServidorDeCodigos())
        do {
            _ = try await cliente.canjear(codigo: "gastado")
            XCTFail("no debe abrir sesión")
        } catch {
            XCTAssertEqual(error as? ErrorAPI, .noValida("el código no es válido o ha caducado"))
        }
    }
}
