package systauto.nucleo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Foto del vehículo: subirla en JPEG, quitarla y bajarla solo de este servidor, sin mandar la sesión. */
class FotoVehiculoTest {
    private val id = "11111111-1111-1111-1111-111111111111"
    private val peticiones = mutableListOf<Request>()
    private val cuerpos = mutableListOf<ByteArray>()
    private var sinRed = false
    private var enServidor = false
    private var foto: String? = null
    /** Se llama con cada petición, antes de responderla. */
    private var antesDe: ((String) -> Unit)? = null
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)

    private fun vehiculoJson() = buildString {
        append("""{"id":"$id","nombre":"Coche","permiso":"propietario"""")
        foto?.let { append(""","foto_url":"$it","foto_cambiada_en":"2027-01-01T10:00:00Z"""") }
        append("}")
    }

    private val interceptor = Interceptor { chain ->
        if (sinRed) throw IOException("sin red")
        val p = chain.request()
        peticiones += p
        cuerpos += p.body?.let { b -> Buffer().also { b.writeTo(it) }.readByteArray() } ?: ByteArray(0)
        val ruta = p.url.encodedPath.removePrefix("/systauto")
        antesDe?.invoke("${p.method} $ruta")
        fun resp(codigo: Int, cuerpo: String = "", tipo: String = "application/json") = Response.Builder()
            .request(p).protocol(Protocol.HTTP_1_1).code(codigo).message("x")
            .body(cuerpo.toResponseBody(tipo.toMediaType())).build()
        when {
            ruta.startsWith("/api/archivos/") ->
                if (p.url.queryParameter("firma") == "buena") resp(200, "JPEG", "image/jpeg") else resp(403, """{"error":"caducada"}""")
            p.header("Authorization") != "Bearer bueno" -> resp(401, """{"error":"sesión caducada"}""")
            ruta == "/api/yo" -> resp(200, """{"id":"u1","email":"a@ejemplo.com"}""")
            ruta == "/api/vehiculos" && p.method == "GET" -> resp(200, if (enServidor) "[${vehiculoJson()}]" else "[]")
            ruta == "/api/vehiculos" && p.method == "POST" -> { enServidor = true; resp(201, vehiculoJson()) }
            ruta == "/api/vehiculos/$id/foto" && p.method == "PUT" -> {
                foto = "api/archivos/u1/f.jpg?caduca=1&firma=buena"
                resp(200, vehiculoJson())
            }
            ruta == "/api/vehiculos/$id/foto" && p.method == "DELETE" -> { foto = null; resp(204) }
            ruta.endsWith("/registros") || ruta.endsWith("/avisos") -> resp(200, "[]")
            ruta.endsWith("/consumo") -> resp(200, """{"tramos":[],"medias":[]}""")
            else -> resp(404, """{"error":"no encontrado"}""")
        }
    }

    private val api = ApiCliente("https://casa.ejemplo/systauto", OkHttpClient.Builder().addInterceptor(interceptor).build())

    private class AlmacenMemoria : Almacen {
        var texto: String? = null
        override fun leer() = texto
        override fun escribir(texto: String) { this.texto = texto }
        override fun borrar() { texto = null }
    }

    private val almacen = AlmacenMemoria()
    private fun repo() = Repositorio(almacen, api, "bueno", "u1")

    @Test
    fun seLeeLaFotoDelServidorYSinFotoEsNull() {
        val con = JsonApi.decodeFromString<Vehiculo>("""{"id":"a","nombre":"x","foto_url":"api/archivos/u/f.jpg?firma=1","foto_cambiada_en":"2027-01-01T10:00:00Z"}""")
        assertEquals("api/archivos/u/f.jpg?firma=1", con.fotoUrl)
        assertEquals("2027-01-01T10:00:00Z", con.fotoCambiadaEn)
        val sin = JsonApi.decodeFromString<Vehiculo>("""{"id":"a","nombre":"x"}""")
        assertNull(sin.fotoUrl)
    }

    @Test
    fun ponerFoto_mandaJpegConSesionYLaGuarda() = runTest {
        enServidor = true
        val r = repo()
        r.sincronizar()
        r.ponerFoto(id, jpeg)
        val put = peticiones.last { it.method == "PUT" }
        assertEquals("/systauto/api/vehiculos/$id/foto", put.url.encodedPath)
        assertEquals("image/jpeg", put.body!!.contentType().toString())
        assertEquals("Bearer bueno", put.header("Authorization"))
        assertArrayEquals(jpeg, cuerpos[peticiones.indexOf(put)])
        assertEquals(foto, r.vista.value.datos.vehiculo(id)!!.fotoUrl)

        // Cambiar los datos del vehículo no quita la foto (la foto no va en esos datos).
        r.apuntar(Cambio.CambiarVehiculo(id, DatosVehiculo(nombre = "Coche rojo")))
        assertEquals(foto, r.vista.value.datos.vehiculo(id)!!.fotoUrl)

        r.quitarFoto(id)
        assertEquals("DELETE", peticiones.last { it.url.encodedPath.endsWith("/foto") }.method)
        assertNull(r.vista.value.datos.vehiculo(id)!!.fotoUrl)
    }

    @Test
    fun vehiculoCreadoSinConexion_seSubeAntesDeLaFoto() = runTest {
        val r = repo()
        sinRed = true
        r.apuntar(Cambio.CrearVehiculo(DatosVehiculo(id = id, nombre = "Coche")))
        try {
            r.ponerFoto(id, jpeg)
            fail("sin conexión no se puede")
        } catch (e: Repositorio.SinSubir) {
            // bien: sigue pendiente y sin foto
        }
        assertEquals(1, r.vista.value.pendientes)

        sinRed = false
        r.ponerFoto(id, jpeg)
        val orden = peticiones.map { "${it.method} ${it.url.encodedPath.removePrefix("/systauto")}" }
        assertTrue(orden.indexOf("POST /api/vehiculos") < orden.indexOf("PUT /api/vehiculos/$id/foto"))
        assertEquals(0, r.vista.value.pendientes)
        assertEquals(foto, r.vista.value.datos.vehiculo(id)!!.fotoUrl)
    }

    @Test
    fun sesionCaducadaAlPonerFoto_loAvisa() = runTest {
        enServidor = true
        val r = Repositorio(almacen, api, "bueno", "u1")
        r.sincronizar()
        val caducado = Repositorio(AlmacenMemoria().also { it.texto = almacen.texto }, api, "viejo", "u1")
        try {
            caducado.ponerFoto(id, jpeg)
            fail("debe fallar")
        } catch (e: FalloApi.NoAutenticado) {
            assertTrue(caducado.vista.value.sesionCaducada)
        }
    }

    @Test
    fun urlArchivo_soloDeEsteServidor() {
        assertEquals(
            "https://casa.ejemplo/systauto/api/archivos/u1/f.jpg?caduca=1&firma=x",
            api.urlArchivo("api/archivos/u1/f.jpg?caduca=1&firma=x").toString(),
        )
        for (mala in listOf(
            "https://otro.ejemplo/api/archivos/u1/f.jpg",
            "//otro.ejemplo/api/archivos/u1/f.jpg",
            "/api/archivos/u1/f.jpg",
            "api/archivos/../vehiculos",
            "api/archivos/u1/f.jpg#x",
            "api/archivos\\..\\x",
            "api/vehiculos",
        )) {
            assertNull(mala, api.urlArchivo(mala))
        }
    }

    @Test
    fun descargarArchivo_sinSesionYCaducadaEsRechazo() = runTest {
        assertArrayEquals("JPEG".toByteArray(), api.descargarArchivo("api/archivos/u1/f.jpg?caduca=1&firma=buena"))
        assertNull(peticiones.last().header("Authorization"))
        try {
            api.descargarArchivo("api/archivos/u1/f.jpg?caduca=1&firma=vieja")
            fail("caducada")
        } catch (e: FalloApi.Rechazado) {
            assertEquals(403, e.codigo)
        }
    }

    @Test
    fun unaDescargaEmpezadaAntesNoPisaLaFotoNueva() = runBlocking {
        enServidor = true
        val r = repo()
        r.sincronizar()
        // La descarga ya trae la lista de vehículos (sin foto) y se queda a medias en los registros.
        val aMedias = CountDownLatch(1)
        val seguir = CountDownLatch(1)
        antesDe = {
            if (it.endsWith("/registros") && aMedias.count > 0) {
                aMedias.countDown()
                seguir.await(5, TimeUnit.SECONDS)
            }
        }
        val descarga = launch(Dispatchers.Default) { r.sincronizar() }
        aMedias.await(5, TimeUnit.SECONDS)
        val subida = launch(Dispatchers.Default) { r.ponerFoto(id, jpeg) }
        delay(200)
        seguir.countDown()
        descarga.join()
        subida.join()
        assertEquals(foto, r.vista.value.datos.vehiculo(id)!!.fotoUrl)
        assertTrue(foto != null)
    }

    @Test
    fun laFotoEsperaALaSincronizacionQueYaEstaSubiendoElVehiculo() = runBlocking {
        val r = repo()
        r.apuntar(Cambio.CrearVehiculo(DatosVehiculo(id = id, nombre = "Coche")))
        val aMedias = CountDownLatch(1)
        val seguir = CountDownLatch(1)
        antesDe = {
            if (it == "POST /api/vehiculos") {
                aMedias.countDown()
                seguir.await(5, TimeUnit.SECONDS)
            }
        }
        val alta = launch(Dispatchers.Default) { r.sincronizar() }
        aMedias.await(5, TimeUnit.SECONDS)
        // Antes daba `SinSubir`: la sincronización en marcha aún no había terminado.
        val subida = async(Dispatchers.Default) { runCatching { r.ponerFoto(id, jpeg) } }
        delay(200)
        seguir.countDown()
        alta.join()
        assertNull(subida.await().exceptionOrNull())
        assertEquals(foto, r.vista.value.datos.vehiculo(id)!!.fotoUrl)
    }
}
