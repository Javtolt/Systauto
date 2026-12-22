package systauto.nucleo

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Textos inventados con la forma de lo que devuelve el OCR (sin fotos ni tickets reales en el repositorio). */
class LecturaFotoTest {
    @Test
    fun surtidor_tresNumerosQueCuadran() {
        val texto = """
            IMPORTE
            72,50
            LITROS
            49,69
            PRECIO
            1,459
        """.trimIndent()
        val l = LecturaFoto.repostaje(texto)
        assertEquals(7250L, l.importeCentimos)
        assertEquals(49690L, l.cantidadMilesimas)
        assertEquals(1459L, l.precioMilesimas)
    }

    @Test
    fun ticket_conRuidoYFecha() {
        val texto = """
            ESTACION DE SERVICIO EJEMPLO
            C/ Inventada 12 - 28000
            17/12/2026 18:42 TICKET 0042
            SURTIDOR 3 GASOLEO A
            42,15 L x 1,529 EUR/L
            TOTAL 64,45 EUR
            IVA 21% 11,19
        """.trimIndent()
        val l = LecturaFoto.repostaje(texto)
        assertEquals(6445L, l.importeCentimos)
        assertEquals(42150L, l.cantidadMilesimas)
        assertEquals(1529L, l.precioMilesimas)
        assertEquals(LocalDate.of(2026, 12, 17), l.fecha)
    }

    @Test
    fun sinCuadrar_tiraDePalabras() {
        val texto = """
            Litros 30,00
            Total 50,00 €
        """.trimIndent()
        val l = LecturaFoto.repostaje(texto)
        assertEquals(5000L, l.importeCentimos)
        assertEquals(30000L, l.cantidadMilesimas)
        assertEquals(null, l.precioMilesimas)
    }

    @Test
    fun textoSinNada() {
        assertEquals(LecturaRepostaje(), LecturaFoto.repostaje("hola"))
    }

    @Test
    fun cuadro_proponeElMasCercanoPorEncimaDelUltimo() {
        val texto = """
            21:45
            123.456 km
            TRIP A 345.6
            19°C
            AUTONOMIA 560 km
        """.trimIndent()
        val km = LecturaFoto.kilometros(texto, 123_000)
        assertEquals(123_456L, km.first())
    }

    @Test
    fun cuadro_sinUltimoKm_elMayorPrimero() {
        assertEquals(listOf(84_210L, 560L), LecturaFoto.kilometros("84210\n560", null))
    }

    @Test
    fun trip() {
        assertEquals(10_345L, LecturaFoto.kmDesdeTrip(10_000, 345))
    }
}
