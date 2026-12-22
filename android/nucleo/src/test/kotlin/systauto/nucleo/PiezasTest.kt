package systauto.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

/** Los mismos casos que `PiezasTests.swift` en iPhone. */
class PiezasTest {
    private val hoy = LocalDate.parse("2026-12-22")
    private fun dia(t: String) = LocalDate.parse(t)
    private fun aviso(
        titulo: String = "Cambio de aceite", tipo: String = "mantenimiento", fecha: String? = null, km: Long? = null,
        meses: Int? = null, cada: Long? = null, unidad: String = "km", id: String = titulo, vehiculo: String = "v",
    ) = Aviso(id, vehiculo, tipo, titulo, proximaFecha = fecha?.let(::dia), proximoOdometro = km, cadaMeses = meses,
        cadaDistancia = cada, unidadDistancia = unidad)

    @Test
    fun cadaAvisoConSuPieza() {
        assertEquals(Pieza.ITV, Pieza.de("itv", "Lo que sea"))
        assertEquals(Pieza.SEGURO, Pieza.de("seguro", "Póliza"))
        assertEquals(Pieza.ACEITE, Pieza.de("mantenimiento", "Cambio de ACEITE y filtros"))
        assertEquals(Pieza.FRENOS, Pieza.de("mantenimiento", "Discos y pastillas"))
        assertEquals(Pieza.FRENOS, Pieza.de("mantenimiento", "Líquido de frenos"))
        assertEquals(Pieza.RUEDAS, Pieza.de("otro", "Neumáticos de invierno"))
        assertEquals(Pieza.BATERIA, Pieza.de("mantenimiento", "Batería"))
        // Con varias manda la primera; lo desconocido y los impuestos, la aguja.
        assertEquals(Pieza.RUEDAS, Pieza.de("mantenimiento", "Ruedas y frenos"))
        assertEquals(Pieza.AGUJA, Pieza.de("mantenimiento", "Correa de distribución"))
        assertEquals(Pieza.AGUJA, Pieza.de("impuesto", "Rueda"))
    }

    @Test
    fun loQueQuedaPorFecha() {
        // De un año (365 días) quedan 73: la quinta parte.
        val r = Resto.de(aviso(fecha = "2027-03-05", meses = 12), null, hoy)
        assertEquals(0.2, r.queda!!, 0.001)
        assertEquals(Plazo.Dias(73), r.plazo)
        assertEquals("en 2 meses", r.plazo.texto)
        // Sin repetición se cuenta sobre un año, y más de un año es «lleno».
        assertEquals(0.2, Resto.de(aviso(tipo = "itv", fecha = "2027-03-05"), null, hoy).queda!!, 0.001)
        assertEquals(1.0, Resto.de(aviso(fecha = "2029-01-01"), null, hoy).queda!!, 0.0)
    }

    @Test
    fun loQueQuedaPorKm() {
        val r = Resto.de(aviso(km = 77_800, cada = 15_000), 74_800, hoy)
        assertEquals(0.2, r.queda!!, 0.001)
        assertEquals(Plazo.Distancia(3_000, "km"), r.plazo)
        assertEquals(EstadoAviso.AL_DIA, r.estado)
        assertEquals(1.0 / 9, Resto.de(aviso(km = 10_000, unidad = "mi"), 9_000, hoy).queda!!, 0.001)
    }

    @Test
    fun conLasDosMandaLaQueMenosDeje() {
        val a = aviso(fecha = "2027-12-22", meses = 12, km = 77_800, cada = 15_000)
        assertEquals(Plazo.Distancia(3_000, "km"), Resto.de(a, 74_800, hoy).plazo)
        assertEquals(Plazo.Dias(365), Resto.de(a, 62_800, hoy).plazo)
    }

    @Test
    fun vacioSoloSiHaVencido() {
        val vencido = Resto.de(aviso(fecha = "2026-12-21", meses = 12), null, hoy)
        assertEquals(0.0, vencido.queda!!, 0.0)
        assertEquals("vencido", vencido.plazo.texto)
        // El último día aún vale.
        val ultimo = Resto.de(aviso(fecha = "2026-12-22", meses = 12), null, hoy)
        assertEquals(EstadoAviso.PRONTO, ultimo.estado)
        assertEquals(Resto.MINIMO, ultimo.queda!!, 0.0)
        assertEquals("hoy", ultimo.plazo.texto)
        // Vencido por km aunque por fecha quede mucho.
        assertEquals(Plazo.Vencido, Resto.de(aviso(fecha = "2028-01-01", km = 100), 100, hoy).plazo)
    }

    @Test
    fun sinKmNoSeInventaNada() {
        val r = Resto.de(aviso(km = 77_800, cada = 15_000), null, hoy)
        assertNull(r.queda)
        assertEquals(Plazo.ALos(77_800, "km"), r.plazo)
        assertEquals(EstadoAviso.AL_DIA, r.estado)
    }

    @Test
    fun textos() {
        Locale.setDefault(Locale.forLanguageTag("es-ES"))
        assertEquals("mañana", Plazo.Dias(1).texto)
        assertEquals("en 60 días", Plazo.Dias(60).texto)
        assertEquals("en 2 meses", Plazo.Dias(61).texto)
        assertEquals("en 23 meses", Plazo.Dias(700).texto)
        assertEquals("en 2 años", Plazo.Dias(800).texto)
        assertEquals("en 17.000 km", Plazo.Distancia(17_000, "km").texto)
        assertEquals("a los 77.800 mi", Plazo.ALos(77_800, "mi").texto)
    }

    @Test
    fun ordenYVehiculoMasUrgente() {
        val copia = Copia(
            vehiculos = listOf(Vehiculo("a", "Coche"), Vehiculo("b", "Moto"), Vehiculo("c", "Nuevo")),
            registros = listOf(Registro("r", "a", "lectura", hoy, odometro = 74_800)),
            avisos = listOf(
                aviso("Correa", fecha = "2027-10-01", vehiculo = "a"),
                aviso("Aceite", km = 77_800, cada = 15_000, vehiculo = "a"),
                aviso("ITV", tipo = "itv", fecha = "2027-01-03", vehiculo = "a"),
                aviso("Ruedas", km = 40_000, vehiculo = "b"),
                aviso("Seguro", tipo = "seguro", fecha = "2026-12-01", vehiculo = "b"),
            ),
        )
        assertEquals(listOf("ITV", "Aceite", "Correa"), copia.restosDe("a", hoy).map { it.aviso.titulo })
        assertEquals(listOf("Seguro", "Ruedas"), copia.restosDe("b", hoy).map { it.aviso.titulo })
        assertEquals("b", copia.vehiculoMasUrgente(hoy)?.id)
        assertEquals("a", copia.copy(avisos = emptyList()).vehiculoMasUrgente(hoy)?.id)
        assertNull(Copia().vehiculoMasUrgente(hoy))
    }

    @Test
    fun consumoDelUltimoDeposito() {
        fun tramo(fecha: String, valor: Double, u: String = "l") = Tramo(dia(fecha), dia(fecha), 500.0, 30.0, u, valor)
        val tramos = (1..9).map { tramo("2026-10-0$it", it.toDouble()) }
        val c = ResumenConsumo.de(Consumo(tramos.reversed() + tramo("2026-09-01", 18.0, "kwh"), listOf(Media("kwh", 1.0, 1.0, 17.0), Media("l", 1.0, 1.0, 5.9))))!!
        assertEquals(listOf(3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 9.0), c.ultimos)
        assertEquals("l", c.unidad)
        assertEquals(5.9, c.media!!, 0.0)
        assertEquals(12, c.escala)
        assertEquals(20, c.copy(ultimo = 12.1).escala)
        assertEquals(20, c.copy(media = 15.0).escala)
        assertEquals(50, c.copy(ultimo = 80.0).escala)
        assertEquals(30, c.copy(unidad = "kwh", ultimo = 18.0).escala)
        // Un híbrido enchufable con dos el mismo día: vale el que llega después.
        val mismoDia = listOf(tramo("2026-10-05", 6.0), tramo("2026-10-05", 18.0, "kwh"))
        assertEquals("kwh", ResumenConsumo.de(Consumo(mismoDia))!!.unidad)
        assertEquals("l", ResumenConsumo.de(Consumo(mismoDia.reversed()))!!.unidad)
        assertNull(ResumenConsumo.de(Consumo()))
        assertNull(ResumenConsumo.de(null))
    }

    @Test
    fun gastoDelMesSinMezclarMonedas() {
        fun r(tipo: String, fecha: String, centimos: Long?, moneda: String? = "EUR") =
            Registro("$tipo$fecha$moneda", "v", tipo, dia(fecha), importeCentimos = centimos, moneda = moneda)
        val c = Copia(
            cuenta = Cuenta("u", "a@ejemplo.com", moneda = "EUR"),
            registros = listOf(
                r("repostaje", "2026-12-18", 6_110), r("mantenimiento", "2026-12-02", 5_000), r("reparacion", "2026-12-01", 3_150),
                r("gasto", "2026-12-31", 1_200), r("gasto", "2026-11-30", 9_999), r("gasto", "2025-12-10", 9_999),
                r("repostaje", "2026-12-05", 4_000, "CHF"), r("lectura", "2026-12-05", null, null),
            ),
        )
        assertEquals(listOf(GastoMes("EUR", 8_150, 6_110, 1_200), GastoMes("CHF", 0, 4_000, 0)), c.gastoDelMes(hoy))
        assertEquals(15_460, c.gastoDelMes(hoy).first().total)
        assertTrue(Copia().gastoDelMes(hoy).isEmpty())
    }

    @Test
    fun tiposDeVehiculo() {
        for (t in TiposVehiculo.todos) assertNotNull(t, IconoVehiculo.de(t))
        assertNull(IconoVehiculo.de(null))
        assertNull(IconoVehiculo.de("tractor"))
        assertTrue(TiposVehiculo.reposta(null) && TiposVehiculo.reposta("moto"))
        assertTrue(!TiposVehiculo.reposta("bicicleta") && !TiposVehiculo.reposta("patinete"))
        assertEquals(listOf("ITV", "Seguro", "Aceite"), Sugerencia.para(null).map { it.nombre })
        assertEquals(listOf(Pieza.FRENOS, Pieza.RUEDAS, Pieza.AGUJA), Sugerencia.para("bicicleta").map { it.pieza })
    }

    @Test
    fun cambiarUnVehiculoSinTipoNoLoBorra() {
        val c = Copia(vehiculos = listOf(Vehiculo("v", "Moto", tipo = "moto")))
        assertEquals("moto", Cambio.CambiarVehiculo("v", DatosVehiculo(nombre = "Otra")).aplicar(c).vehiculo("v")?.tipo)
        assertEquals("coche", Cambio.CambiarVehiculo("v", DatosVehiculo(nombre = "Otra", tipo = "coche")).aplicar(c).vehiculo("v")?.tipo)
    }
}
