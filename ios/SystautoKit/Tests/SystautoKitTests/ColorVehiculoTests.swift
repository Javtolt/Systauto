import Foundation
import XCTest
@testable import SystautoKit

final class ColorVehiculoTests: XCTestCase {
    func testIndiceSaleDeLosOchoPrimerosHexadecimales() throws {
        let a = try XCTUnwrap(UUID(uuidString: "0000000A-0000-4000-8000-000000000000"))
        XCTAssertEqual(ColorVehiculo.indice(a), 4) // 10 % 6
        let b = try XCTUnwrap(UUID(uuidString: "FFFFFFFF-FFFF-4FFF-BFFF-FFFFFFFFFFFF"))
        XCTAssertEqual(ColorVehiculo.indice(b), 3) // 4294967295 % 6
        // Mayúsculas o minúsculas, el mismo color.
        XCTAssertEqual(ColorVehiculo.indice(texto: "0000000a-0000-4000-8000-000000000000"), 4)
    }

    func testTextoIlegibleDaElPrimero() {
        XCTAssertEqual(ColorVehiculo.indice(texto: ""), 0)
        XCTAssertEqual(ColorVehiculo.indice(texto: "zzzzzzzz-0000"), 0)
    }
}
