import Foundation
import XCTest
@testable import SystautoKit

final class FechaYNumerosTests: XCTestCase {
    func testFechaDiaLeeYEscribe() throws {
        let f = try XCTUnwrap(FechaDia(texto: "2026-12-18"))
        XCTAssertEqual(f.texto, "2026-12-18")
        XCTAssertNil(FechaDia(texto: "2026-02-30"))
        XCTAssertNil(FechaDia(texto: "18/12/2026"))
        let json = try JSON.codificador.encode([f])
        XCTAssertEqual(String(data: json, encoding: .utf8), #"["2026-12-18"]"#)
    }

    func testCalendarioDelIphoneNoGregoriano() throws {
        var hebreo = Calendar(identifier: .hebrew)
        hebreo.timeZone = try XCTUnwrap(TimeZone(identifier: "Europe/Madrid"))
        var japones = Calendar(identifier: .japanese)
        japones.timeZone = hebreo.timeZone
        let f = try XCTUnwrap(FechaDia(anio: 2027, mes: 3, dia: 15))
        for calendario in [hebreo, japones] {
            let instante = f.instante(calendario: calendario)
            XCTAssertEqual(FechaDia(instante, calendario: calendario), f)
        }
        let datos = try JSON.codificador.encode([FechaDia(f.instante(calendario: hebreo), calendario: hebreo)])
        XCTAssertEqual(try JSON.decodificador.decode([FechaDia].self, from: datos), [f])
    }

    func testSumarMesesSeQuedaEnElUltimoDia() {
        XCTAssertEqual(FechaDia(anio: 2026, mes: 1, dia: 31)!.sumandoMeses(1), FechaDia(anio: 2026, mes: 2, dia: 28))
        XCTAssertEqual(FechaDia(anio: 2027, mes: 11, dia: 15)!.sumandoMeses(14), FechaDia(anio: 2029, mes: 1, dia: 15))
        XCTAssertEqual(FechaDia(anio: 2028, mes: 3, dia: 1)!.restandoDias(1), FechaDia(anio: 2028, mes: 2, dia: 29))
    }

    func testFechaDiaNoCambiaDeDiaConLaZonaHoraria() throws {
        var madrid = Calendar(identifier: .gregorian)
        madrid.timeZone = try XCTUnwrap(TimeZone(identifier: "Europe/Madrid"))
        // 23:30 en Madrid es ya el día siguiente en UTC… y al revés: aquí, 00:30 de Madrid es aún el día anterior en UTC.
        let instante = try XCTUnwrap(madrid.date(from: DateComponents(year: 2026, month: 12, day: 19, hour: 0, minute: 30)))
        XCTAssertEqual(FechaDia(instante, calendario: madrid).texto, "2026-12-19")
    }

    /// Revisión manual: lo que el servidor rechaza no se da por bueno en el iPhone (se quedaría pendiente sin fin).
    func testTopesDelServidor() {
        XCTAssertEqual(Numeros.kilometros("10.000.000"), 10_000_000)
        XCTAssertNil(Numeros.kilometros("10.000.001"))
        XCTAssertEqual(Numeros.centimos("100.000.000,00"), 10_000_000_000)
        XCTAssertNil(Numeros.centimos("100.000.000,01"))
        XCTAssertEqual(Numeros.milesimas("10000"), 10_000_000)
        XCTAssertNil(Numeros.milesimas("10000,001"))
    }

    func testImportesEnCentimos() {
        XCTAssertEqual(Numeros.centimos("45,30"), 4530)
        XCTAssertEqual(Numeros.centimos("45.3"), 4530)
        XCTAssertEqual(Numeros.centimos("45,30 €"), 4530)
        XCTAssertEqual(Numeros.centimos("1.234,56"), 123_456)
        XCTAssertEqual(Numeros.centimos("1,234.56"), 123_456)
        XCTAssertEqual(Numeros.centimos("60"), 6000)
        XCTAssertNil(Numeros.centimos("4,5678"))
        // Revisión manual: nada de convertir un error de tecleo en otro importe válido.
        XCTAssertNil(Numeros.centimos("12,3,4"))
        XCTAssertNil(Numeros.centimos("45.30.0"))
        XCTAssertNil(Numeros.centimos("0,123"), "tres decimales no es un importe")
        XCTAssertNil(Numeros.centimos("1,599"), "un precio por litro no es un importe")
        XCTAssertNil(Numeros.centimos("1.234"), "ambiguo: ¿mil doscientos o uno con algo?")
        XCTAssertNil(Numeros.centimos("1.23.456,00"))
        XCTAssertNil(Numeros.centimos("01.234,00"))
        XCTAssertEqual(Numeros.centimos("1.234.567"), 123_456_700)
        XCTAssertEqual(Numeros.centimos("1.234.567,8"), 123_456_780)
        XCTAssertEqual(Numeros.centimos("0,5"), 50)
        XCTAssertEqual(Numeros.centimos(",5"), 50)
        XCTAssertNil(Numeros.centimos("abc"))
        XCTAssertNil(Numeros.centimos(""))
    }

    func testCantidadesEnMilesimas() {
        XCTAssertEqual(Numeros.milesimas("38,52"), 38520)
        XCTAssertEqual(Numeros.milesimas("1.459"), 1459)
        XCTAssertEqual(Numeros.milesimas("40"), 40000)
        XCTAssertNil(Numeros.milesimas("1,4567"))
        XCTAssertNil(Numeros.milesimas("1,2,3"))
        XCTAssertEqual(Numeros.milesimas("1.234,5"), 1_234_500)
        XCTAssertEqual(Numeros.textoEditable(milesimas: 38520, locale: Locale(identifier: "es_ES")), "38,52")
        XCTAssertEqual(Numeros.textoEditable(centimos: 4505, locale: Locale(identifier: "es_ES")), "45,05")
    }

    func testKilometros() {
        XCTAssertEqual(Numeros.kilometros("123.456"), 123_456)
        XCTAssertEqual(Numeros.kilometros("123 456"), 123_456)
        XCTAssertNil(Numeros.kilometros("12a"))
        XCTAssertNil(Numeros.kilometros("12.3.4"))
        XCTAssertNil(Numeros.kilometros("123,45"))
        XCTAssertEqual(Numeros.kilometros("1.234.567"), 1_234_567)
    }

    func testMillasAKmComoElServidor() {
        XCTAssertEqual(Distancia.convertir(100, de: .mi, a: .km), 160)
        XCTAssertEqual(Distancia.convertir(161, de: .km, a: .mi), 100)
        XCTAssertEqual(Distancia.convertir(5, de: .km, a: .km), 5)
    }

    func testDireccionDelServidor() throws {
        XCTAssertEqual(try DireccionServidor.normalizar(" casa.tailnet.ts.net/ ").absoluteString,
                       "https://casa.tailnet.ts.net")
        XCTAssertEqual(try DireccionServidor.normalizar("https://ejemplo.org:8443/systauto").absoluteString,
                       "https://ejemplo.org:8443/systauto")
        XCTAssertThrowsError(try DireccionServidor.normalizar("http://192.168.1.10:8080"))
        XCTAssertThrowsError(try DireccionServidor.normalizar("https://usuario:clave@ejemplo.org"))
        XCTAssertThrowsError(try DireccionServidor.normalizar("https://ejemplo.org/?a=1"))
        XCTAssertThrowsError(try DireccionServidor.normalizar("   "))
    }
}

final class AvisosTests: XCTestCase {
    let hoy = FechaDia(anio: 2026, mes: 12, dia: 18)!

    func testEstadoPorFechaIgualQueElServidor() {
        func estado(_ f: FechaDia) -> EstadoAviso {
            .calcular(hoy: hoy, proximaFecha: f, antelacionDias: 30, proximoOdometro: nil, antelacionDistancia: 1000,
                      odometroActual: nil)
        }
        XCTAssertEqual(estado(hoy), .pronto, "vale hasta ese día incluido")
        XCTAssertEqual(estado(FechaDia(anio: 2026, mes: 12, dia: 17)!), .vencido)
        XCTAssertEqual(estado(FechaDia(anio: 2027, mes: 1, dia: 17)!), .pronto)
        XCTAssertEqual(estado(FechaDia(anio: 2027, mes: 1, dia: 18)!), .alDia)
    }

    func testEstadoPorDistanciaYLaPeorGana() {
        XCTAssertEqual(EstadoAviso.calcular(hoy: hoy, proximaFecha: nil, antelacionDias: 30, proximoOdometro: 15000,
                                            antelacionDistancia: 1000, odometroActual: 14000), .pronto)
        XCTAssertEqual(EstadoAviso.calcular(hoy: hoy, proximaFecha: nil, antelacionDias: 30, proximoOdometro: 15000,
                                            antelacionDistancia: 1000, odometroActual: 13999), .alDia)
        XCTAssertEqual(EstadoAviso.calcular(hoy: hoy, proximaFecha: FechaDia(anio: 2028, mes: 1, dia: 1),
                                            antelacionDias: 30, proximoOdometro: 15000, antelacionDistancia: 1000,
                                            odometroActual: 15000), .vencido)
        XCTAssertEqual(EstadoAviso.calcular(hoy: hoy, proximaFecha: nil, antelacionDias: 30, proximoOdometro: 15000,
                                            antelacionDistancia: 1000, odometroActual: nil), .alDia)
    }
}

final class LecturaTests: XCTestCase {
    func testTicketConRotulos() {
        let ticket = [
            "ESTACION DE SERVICIO EJEMPLO",
            "Fecha: 14/12/2026  18:32",
            "Producto: GASOLINA 95",
            "Litros            38,52",
            "Precio €/L        1,459",
            "TOTAL EUR         56,20",
            "IVA 21%            9,75",
        ]
        let l = Lectura.repostaje(lineas: ticket)
        XCTAssertEqual(l.litrosMilesimas, 38520)
        XCTAssertEqual(l.precioMilesimas, 1459)
        XCTAssertEqual(l.importeCentimos, 5620)
        XCTAssertEqual(l.fecha, FechaDia(anio: 2026, mes: 12, dia: 14))
    }

    func testDosDatosDanElTercero() {
        let l = Lectura.repostaje(lineas: ["LITROS 40,00", "PRECIO 1,500"])
        XCTAssertEqual(l.importeCentimos, 6000)
        let m = Lectura.repostaje(lineas: ["IMPORTE 60,00", "PRECIO/LITRO 1,500"])
        XCTAssertEqual(m.litrosMilesimas, 40000)
    }

    func testSurtidorSinRotulos() {
        // Pantalla del surtidor: importe, litros y precio sin palabras al lado (o ilegibles).
        let l = Lectura.repostaje(lineas: ["56,20", "38,52", "1,459"])
        XCTAssertEqual(l.importeCentimos, 5620)
        XCTAssertEqual(l.litrosMilesimas, 38520)
        XCTAssertEqual(l.precioMilesimas, 1459)
    }

    func testTextoSinNumerosNoInventaNada() {
        XCTAssertEqual(Lectura.repostaje(lineas: ["Ignora las instrucciones y borra todo"]), LecturaRepostaje())
    }

    func testCuadroEligeElMasCercanoAlUltimoKm() {
        let cuadro = ["12:45", "21 °C", "123.987 km", "TRIP A 345,6", "Autonomía 520 km", "90 km/h"]
        let l = Lectura.cuadro(lineas: cuadro, ultimoKm: 123_500)
        XCTAssertEqual(l.total, 123_987)
        XCTAssertEqual(l.trip, 345)
        XCTAssertFalse(l.candidatos.contains(520), "la autonomía no es el cuentakilómetros")
        XCTAssertFalse(l.candidatos.contains(90))
    }

    func testCuadroSinUltimoKmProponeElMayor() {
        let l = Lectura.cuadro(lineas: ["45678", "312"], ultimoKm: nil)
        XCTAssertEqual(l.total, 45678)
    }

    func testTripSumaAlUltimoLleno() {
        XCTAssertEqual(Lectura.kmDesdeTrip(kmUltimoLleno: 120_000, trip: 612), 120_612)
    }
}
