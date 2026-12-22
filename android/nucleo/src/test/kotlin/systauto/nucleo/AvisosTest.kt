package systauto.nucleo

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Los mismos casos que las pruebas de `calcular_estado` del servidor. */
class AvisosTest {
    private fun dia(t: String) = LocalDate.parse(t)

    @Test
    fun porFecha() {
        val hoy = dia("2027-01-01")
        assertEquals(EstadoAviso.AL_DIA, EstadoAvisos.calcular(hoy, dia("2027-03-01"), 30, null, 1000, null))
        assertEquals(EstadoAviso.PRONTO, EstadoAvisos.calcular(hoy, dia("2027-01-31"), 30, null, 1000, null))
        // Vale hasta ese día incluido.
        assertEquals(EstadoAviso.PRONTO, EstadoAvisos.calcular(hoy, dia("2027-01-01"), 30, null, 1000, null))
        assertEquals(EstadoAviso.VENCIDO, EstadoAvisos.calcular(hoy, dia("2026-12-31"), 30, null, 1000, null))
    }

    @Test
    fun porDistancia() {
        val hoy = dia("2027-01-01")
        assertEquals(EstadoAviso.AL_DIA, EstadoAvisos.calcular(hoy, null, 30, 15_000, 1000, null))
        assertEquals(EstadoAviso.AL_DIA, EstadoAvisos.calcular(hoy, null, 30, 15_000, 1000, 13_999))
        assertEquals(EstadoAviso.PRONTO, EstadoAvisos.calcular(hoy, null, 30, 15_000, 1000, 14_000))
        assertEquals(EstadoAviso.VENCIDO, EstadoAvisos.calcular(hoy, null, 30, 15_000, 1000, 15_000))
    }

    @Test
    fun conLasDosMandaLoPeor() {
        val hoy = dia("2027-01-01")
        assertEquals(EstadoAviso.VENCIDO, EstadoAvisos.calcular(hoy, dia("2028-01-01"), 30, 15_000, 1000, 15_100))
        assertEquals(EstadoAviso.PRONTO, EstadoAvisos.calcular(hoy, dia("2027-01-15"), 30, 15_000, 1000, 2_000))
    }

    @Test
    fun odometroActualConMillasYKm() {
        val r = { km: Long, u: String -> Registro("x$km", "v", "lectura", dia("2027-01-01"), odometro = km, unidadDistancia = u) }
        // 10.000 mi = 16.093,44 km → 16.093 (sin decimales, como el servidor).
        assertEquals(16_093L, EstadoAvisos.odometroActual(listOf(r(15_000, "km"), r(10_000, "mi")), "km"))
        assertEquals(9_320L, EstadoAvisos.odometroActual(listOf(r(15_000, "km")), "mi"))
        assertEquals(null, EstadoAvisos.odometroActual(emptyList(), "km"))
    }
}
