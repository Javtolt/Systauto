package systauto.nucleo

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class CambiosTest {
    private val coche = Vehiculo(id = "v1", nombre = "Coche")
    private val aceite = Aviso(
        id = "a1", vehiculoId = "v1", tipo = "mantenimiento", titulo = "Aceite",
        proximaFecha = LocalDate.of(2027, 1, 31), proximoOdometro = 15_000, cadaMeses = 12, cadaDistancia = 15_000,
    )
    private val copia = Copia(vehiculos = listOf(coche), avisos = listOf(aceite))

    @Test
    fun marcarHecho_comoElServidor() {
        val c = Cambio.MarcarHecho("a1", "Aceite", Hecho(LocalDate.of(2027, 1, 31), 14_800)).aplicar(copia)
        val a = c.avisos.single()
        // Fin de mes: 31-ene + 1 mes = 28-feb, igual que en Postgres.
        assertEquals(LocalDate.of(2028, 1, 31), a.proximaFecha)
        assertEquals(29_800L, a.proximoOdometro)
        assertEquals(LocalDate.of(2027, 1, 31), a.ultimaFecha)
        assertEquals(14_800L, a.ultimoOdometro)
        val mensual = Cambio.MarcarHecho("a1", "x", Hecho(LocalDate.of(2027, 1, 31), 1))
            .aplicar(copia.copy(avisos = listOf(aceite.copy(cadaMeses = 1))))
        assertEquals(LocalDate.of(2027, 2, 28), mensual.avisos.single().proximaFecha)
    }

    @Test
    fun marcarHecho_enOtraUnidad_seGuardaEnLaDelAviso() {
        // El aviso va en km; la lectura se escribió en millas (el aviso cambió de unidad antes de sincronizar).
        val c = Cambio.MarcarHecho("a1", "Aceite", Hecho(LocalDate.of(2027, 1, 31), 10_000, "mi")).aplicar(copia)
        assertEquals(16_093L, c.avisos.single().ultimoOdometro)
        assertEquals(31_093L, c.avisos.single().proximoOdometro)
        assertEquals(
            """{"fecha":"2027-01-31","odometro":10000,"unidad_distancia":"mi"}""",
            Cambio.MarcarHecho("a1", "Aceite", Hecho(LocalDate.of(2027, 1, 31), 10_000, "mi")).peticion().cuerpo,
        )
    }

    @Test
    fun kmDelAviso_enSuUnidadYConLaUltimaVez() {
        // Vehículo en km con una lectura de 20.000 km; aviso en millas hecho a los 13.000 mi.
        val r = Registro("r1", "v1", "lectura", LocalDate.of(2027, 1, 1), odometro = 20_000, unidadDistancia = "km")
        val enMillas = aceite.copy(unidadDistancia = "mi", ultimoOdometro = 13_000)
        val datos = Copia(vehiculos = listOf(coche), registros = listOf(r), avisos = listOf(enMillas))
        assertEquals(13_000L, datos.kmDelAviso(enMillas))
        assertEquals(12_427L, datos.kmDelAviso(enMillas.copy(ultimoOdometro = null)))
    }

    @Test
    fun marcarHecho_repetidoDaLoMismo() {
        val h = Cambio.MarcarHecho("a1", "Aceite", Hecho(LocalDate.of(2027, 3, 1), 14_800))
        assertEquals(h.aplicar(copia), h.aplicar(h.aplicar(copia)))
    }

    @Test
    fun marcarHecho_sinKmEnUnoPorDistancia_noCambiaNada() {
        assertEquals(copia, Cambio.MarcarHecho("a1", "Aceite", Hecho(LocalDate.of(2027, 3, 1))).aplicar(copia))
    }

    @Test
    fun borrarVehiculo_quitaSusRegistrosYAvisos() {
        val r = Registro("r1", "v1", "lectura", LocalDate.of(2027, 1, 1), odometro = 10)
        val c = Cambio.BorrarVehiculo("v1", "Coche").aplicar(copia.copy(registros = listOf(r)))
        assertEquals(Copia(), c)
    }

    @Test
    fun crearRegistro_conLosValoresPorDefectoDelServidor() {
        val d = DatosRegistro(id = "r1", tipo = "gasto", fecha = LocalDate.of(2027, 1, 1), importeCentimos = 1000)
        val r = Cambio.CrearRegistro("v1", d).aplicar(copia.copy(cuenta = Cuenta("u", "a@ejemplo.com", moneda = "GBP")))
            .registros.single()
        assertEquals("GBP", r.moneda)
        assertEquals("km", r.unidadDistancia)
    }

    @Test
    fun elMismoDia_ordenaPorKmDeVerdad() {
        val dia = LocalDate.of(2027, 3, 1)
        fun lleno(id: String, km: Long, unidad: String) = Registro(
            id = id, vehiculoId = "v1", tipo = TiposRegistro.REPOSTAJE, fecha = dia, odometro = km,
            unidadDistancia = unidad, depositoLleno = true,
        )
        // 6.300 mi son unos 10.138 km: va después de los 10.000 km aunque la cifra sea menor.
        val c = copia.copy(registros = listOf(lleno("km", 10_000, "km"), lleno("mi", 6_300, "mi")))
        assertEquals("mi", c.ultimoLleno("v1")?.id)
    }
}
