import Foundation
import XCTest
@testable import SystautoKit

/// Los mismos casos que `PiezasTest.kt` en Android.
final class PiezasTests: XCTestCase {
    let hoy = FechaDia(texto: "2026-12-22")!
    let v = UUID()

    func aviso(_ titulo: String = "Cambio de aceite", tipo: TipoAviso = .mantenimiento, fecha: String? = nil,
               km: Int? = nil, meses: Int? = nil, cada: Int? = nil, unidad: UnidadDistancia = .km,
               vehiculo: UUID? = nil) -> Aviso {
        Aviso(id: UUID(), vehiculoId: vehiculo ?? v, tipo: tipo, titulo: titulo,
              proximaFecha: fecha.flatMap { FechaDia(texto: $0) }, proximoOdometro: km, cadaMeses: meses,
              cadaDistancia: cada, unidadDistancia: unidad, antelacionDias: 30, antelacionDistancia: 1000)
    }

    func testCadaAvisoConSuPieza() {
        XCTAssertEqual(Pieza.de(.itv, titulo: "Lo que sea"), .itv)
        XCTAssertEqual(Pieza.de(.seguro, titulo: "Póliza"), .seguro)
        XCTAssertEqual(Pieza.de(.mantenimiento, titulo: "Cambio de ACEITE y filtros"), .aceite)
        XCTAssertEqual(Pieza.de(.mantenimiento, titulo: "Discos y pastillas"), .frenos)
        XCTAssertEqual(Pieza.de(.mantenimiento, titulo: "Líquido de frenos"), .frenos)
        XCTAssertEqual(Pieza.de(.otro, titulo: "Neumáticos de invierno"), .ruedas)
        XCTAssertEqual(Pieza.de(.mantenimiento, titulo: "Batería"), .bateria)
        XCTAssertEqual(Pieza.de(.mantenimiento, titulo: "Ruedas y frenos"), .ruedas)
        XCTAssertEqual(Pieza.de(.mantenimiento, titulo: "Correa de distribución"), .aguja)
        XCTAssertEqual(Pieza.de(.impuesto, titulo: "Rueda"), .aguja)
    }

    func testDiasEntreFechas() {
        XCTAssertEqual(hoy.dias(hasta: hoy), 0)
        XCTAssertEqual(hoy.dias(hasta: FechaDia(texto: "2027-01-03")!), 12)
        XCTAssertEqual(FechaDia(texto: "2028-02-28")!.dias(hasta: FechaDia(texto: "2028-03-01")!), 2)
        XCTAssertEqual(FechaDia(texto: "2027-02-28")!.dias(hasta: FechaDia(texto: "2027-03-01")!), 1)
        XCTAssertEqual(FechaDia(texto: "2026-12-22")!.dias(hasta: FechaDia(texto: "2025-12-22")!), -365)
    }

    func testLoQueQuedaPorFecha() throws {
        let r = Resto(aviso(fecha: "2027-03-05", meses: 12), odometro: nil, hoy: hoy)
        XCTAssertEqual(try XCTUnwrap(r.queda), 0.2, accuracy: 0.001)
        XCTAssertEqual(r.plazo, .dias(73))
        XCTAssertEqual(r.plazo.texto(), "en 2 meses")
        XCTAssertEqual(try XCTUnwrap(Resto(aviso(tipo: .itv, fecha: "2027-03-05"), odometro: nil, hoy: hoy).queda), 0.2,
                       accuracy: 0.001)
        XCTAssertEqual(Resto(aviso(fecha: "2029-01-01"), odometro: nil, hoy: hoy).queda, 1)
    }

    func testLoQueQuedaPorKm() throws {
        let r = Resto(aviso(km: 77_800, cada: 15_000), odometro: 74_800, hoy: hoy)
        XCTAssertEqual(try XCTUnwrap(r.queda), 0.2, accuracy: 0.001)
        XCTAssertEqual(r.plazo, .distancia(3_000, .km))
        XCTAssertEqual(r.estado, .alDia)
        XCTAssertEqual(try XCTUnwrap(Resto(aviso(km: 10_000, unidad: .mi), odometro: 9_000, hoy: hoy).queda), 1.0 / 9,
                       accuracy: 0.001)
    }

    func testConLasDosMandaLaQueMenosDeje() {
        let a = aviso(fecha: "2027-12-22", km: 77_800, meses: 12, cada: 15_000)
        XCTAssertEqual(Resto(a, odometro: 74_800, hoy: hoy).plazo, .distancia(3_000, .km))
        XCTAssertEqual(Resto(a, odometro: 62_800, hoy: hoy).plazo, .dias(365))
    }

    func testVacioSoloSiHaVencido() {
        let vencido = Resto(aviso(fecha: "2026-12-21", meses: 12), odometro: nil, hoy: hoy)
        XCTAssertEqual(vencido.queda, 0)
        XCTAssertEqual(vencido.plazo.texto(), "vencido")
        let ultimo = Resto(aviso(fecha: "2026-12-22", meses: 12), odometro: nil, hoy: hoy)
        XCTAssertEqual(ultimo.estado, .pronto)
        XCTAssertEqual(ultimo.queda, Resto.minimo)
        XCTAssertEqual(ultimo.plazo.texto(), "hoy")
        XCTAssertEqual(Resto(aviso(fecha: "2028-01-01", km: 100), odometro: 100, hoy: hoy).plazo, .vencido)
    }

    func testSinKmNoSeInventaNada() {
        let r = Resto(aviso(km: 77_800, cada: 15_000), odometro: nil, hoy: hoy)
        XCTAssertNil(r.queda)
        XCTAssertEqual(r.plazo, .aLos(77_800, .km))
        XCTAssertEqual(r.estado, .alDia)
    }

    func testTextos() {
        let es = Locale(identifier: "es_ES")
        XCTAssertEqual(Plazo.dias(1).texto(), "mañana")
        XCTAssertEqual(Plazo.dias(60).texto(), "en 60 días")
        XCTAssertEqual(Plazo.dias(61).texto(), "en 2 meses")
        XCTAssertEqual(Plazo.dias(700).texto(), "en 23 meses")
        XCTAssertEqual(Plazo.dias(800).texto(), "en 2 años")
        XCTAssertEqual(Plazo.distancia(17_000, .km).texto(locale: es), "en 17.000 km")
        XCTAssertEqual(Plazo.aLos(77_800, .mi).texto(locale: es), "a los 77.800 mi")
    }

    func testOrdenYVehiculoMasUrgente() {
        let a = UUID(), b = UUID()
        var copia = Copia()
        XCTAssertNil(copia.vehiculoMasUrgente(hoy: hoy))
        copia.vehiculos = [Vehiculo(id: a, nombre: "Coche", unidadDistancia: .km, permiso: .propietario),
                           Vehiculo(id: b, nombre: "Moto", unidadDistancia: .km, permiso: .propietario)]
        XCTAssertEqual(copia.vehiculoMasUrgente(hoy: hoy)?.id, a)
        copia.registros = [Registro(id: UUID(), vehiculoId: a, tipo: .lectura, fecha: hoy, odometro: 74_800,
                                    unidadDistancia: .km)]
        copia.avisos = [
            aviso("Correa", fecha: "2027-10-01", vehiculo: a),
            aviso("Aceite", km: 77_800, cada: 15_000, vehiculo: a),
            aviso("ITV", tipo: .itv, fecha: "2027-01-03", vehiculo: a),
            aviso("Ruedas", km: 40_000, vehiculo: b),
            aviso("Seguro", tipo: .seguro, fecha: "2026-12-01", vehiculo: b),
        ]
        XCTAssertEqual(copia.restos(de: a, hoy: hoy).map(\.aviso.titulo), ["ITV", "Aceite", "Correa"])
        XCTAssertEqual(copia.restos(de: b, hoy: hoy).map(\.aviso.titulo), ["Seguro", "Ruedas"])
        XCTAssertEqual(copia.vehiculoMasUrgente(hoy: hoy)?.id, b)
    }

    func testConsumoDelUltimoDeposito() throws {
        func tramo(_ f: String, _ valor: Double, _ u: Energia = .litros) -> Tramo {
            let d = FechaDia(texto: f)!
            return Tramo(desde: UUID(), hasta: UUID(), desdeFecha: d, hastaFecha: d, distanciaKm: 500, cantidad: 30,
                         unidad: u, por100km: valor)
        }
        let tramos = (1...9).map { tramo("2026-10-0\($0)", Double($0)) }
        let medias = [Media(unidad: .kwh, distanciaKm: 1, cantidad: 1, por100km: 17),
                      Media(unidad: .litros, distanciaKm: 1, cantidad: 1, por100km: 5.9)]
        let c = try XCTUnwrap(ResumenConsumo(Consumo(tramos: tramos.reversed() + [tramo("2026-09-01", 18, .kwh)],
                                                     medias: medias)))
        XCTAssertEqual(c.ultimos, [3, 4, 5, 6, 7, 8, 9])
        XCTAssertEqual(c.unidad, .litros)
        XCTAssertEqual(c.media, 5.9)
        XCTAssertEqual(c.escala, 12)
        func escala(_ u: Energia, _ ultimo: Double, _ media: Double?) -> Int {
            ResumenConsumo(unidad: u, ultimo: ultimo, media: media, ultimos: []).escala
        }
        XCTAssertEqual(escala(.litros, 12.1, nil), 20)
        XCTAssertEqual(escala(.litros, 5, 15), 20)
        XCTAssertEqual(escala(.litros, 80, nil), 50)
        XCTAssertEqual(escala(.kwh, 18, nil), 30)
        XCTAssertNil(ResumenConsumo(Consumo(tramos: [], medias: [])))
        XCTAssertNil(ResumenConsumo(nil))
    }

    func testGastoDelMesSinMezclarMonedas() {
        func r(_ t: TipoRegistro, _ f: String, _ c: Int?, _ m: String? = "EUR") -> Registro {
            Registro(id: UUID(), vehiculoId: v, tipo: t, fecha: FechaDia(texto: f)!, unidadDistancia: .km,
                     importeCentimos: c, moneda: m)
        }
        var copia = Copia()
        XCTAssertTrue(copia.gastoDelMes(hoy: hoy).isEmpty)
        copia.cuenta = Cuenta(id: UUID(), email: "a@ejemplo.com", esAdmin: false, idioma: "es", moneda: "EUR",
                              unidadDistancia: .km)
        copia.registros = [
            r(.repostaje, "2026-12-18", 6_110), r(.mantenimiento, "2026-12-02", 5_000), r(.reparacion, "2026-12-01", 3_150),
            r(.gasto, "2026-12-31", 1_200), r(.gasto, "2026-11-30", 9_999), r(.gasto, "2025-12-10", 9_999),
            r(.repostaje, "2026-12-05", 4_000, "CHF"), r(.lectura, "2026-12-05", nil, nil),
        ]
        let g = copia.gastoDelMes(hoy: hoy)
        XCTAssertEqual(g, [GastoMes(moneda: "EUR", mantenimiento: 8_150, combustible: 6_110, otros: 1_200),
                           GastoMes(moneda: "CHF", mantenimiento: 0, combustible: 4_000, otros: 0)])
        XCTAssertEqual(g.first?.total, 15_460)
    }

    func testTiposDeVehiculo() {
        for t in TipoVehiculo.allCases {
            let i = IconoVehiculo.de(t)
            XCTAssertFalse(i.ruedas.isEmpty)
            for svg in [i.relleno, i.trazo] where !svg.isEmpty {
                // Cada orden del trazado se entiende: no se pierde ninguna.
                XCTAssertEqual(PasoTrazado.leer(svg).count, svg.filter { "MLCZ".contains($0) }.count, "\(t)")
            }
        }
        XCTAssertEqual(PasoTrazado.leer("M1 2L3.5 4C1 2 3 4 5 6Z"),
                       [.mover(1, 2), .linea(3.5, 4), .curva(1, 2, 3, 4, 5, 6), .cerrar])
        XCTAssertTrue(TipoVehiculo.moto.reposta)
        XCTAssertFalse(TipoVehiculo.bicicleta.reposta || TipoVehiculo.patinete.reposta)
        XCTAssertEqual(Sugerencia.para(nil).map(\.nombre), ["ITV", "Seguro", "Aceite"])
        XCTAssertEqual(Sugerencia.para(.bicicleta).map(\.pieza), [.frenos, .ruedas, .aguja])
    }
}
