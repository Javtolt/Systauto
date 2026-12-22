package systauto.nucleo

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Entrar con el QR de la web. */
class CodigoQrTest {
    private val codigo = "0123456789abcdef".repeat(4)
    private val texto = "systauto://conectar?servidor=http%3A%2F%2F100.64.0.1%3A8480&codigo=$codigo"

    @Test
    fun `lee el servidor y el codigo`() {
        val qr = CodigoQr.deTexto(texto)!!
        assertEquals("http://100.64.0.1:8480", qr.servidor)
        assertEquals(codigo, qr.codigo)
    }

    @Test
    fun `rechaza lo que no es un QR de Systauto`() {
        for (
        malo in listOf(
            "", "https://ejemplo.com", "https://ejemplo.com?servidor=a&codigo=$codigo",
            "systauto://otra?servidor=a&codigo=$codigo", "systauto://conectar?codigo=$codigo",
            "systauto://conectar?servidor=&codigo=$codigo", "systauto://conectar?servidor=a&codigo=corto",
            "systauto://conectar?servidor=a&servidor=b&codigo=$codigo",
            "systauto://conectar?servidor=a&codigo=${codigo.uppercase()}",
        )
        ) assertNull(malo, CodigoQr.deTexto(malo))
    }

    @Test
    fun `encuentra el QR en una imagen y no lo inventa`() {
        val matriz = QRCodeWriter().encode(texto, BarcodeFormat.QR_CODE, 400, 400)
        // En medio de una foto más grande, gris y algo oscura.
        val ancho = 900
        val alto = 700
        val pixeles = IntArray(ancho * alto) { 0xFF606060.toInt() }
        for (y in 0 until 400) for (x in 0 until 400) {
            pixeles[(y + 150) * ancho + x + 250] = if (matriz[x, y]) 0xFF202020.toInt() else 0xFFC0C0C0.toInt()
        }
        assertEquals(texto, CodigoQr.leerImagen(pixeles, ancho, alto))
        assertNull(CodigoQr.leerImagen(IntArray(ancho * alto) { 0xFF606060.toInt() }, ancho, alto))
    }

    @Test
    fun `canjea el codigo sin mandar ninguna sesion`() = runTest {
        var peticion: Request? = null
        var codigoHttp = 201
        val http = OkHttpClient.Builder().addInterceptor(
            Interceptor { chain ->
                peticion = chain.request()
                val cuerpo = if (codigoHttp == 201) {
                    """{"token":"nuevo","caduca_en":"2027-01-01T10:00:00Z"}"""
                } else {
                    """{"error":"el código no es válido o ha caducado"}"""
                }
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(codigoHttp).message("x")
                    .body(cuerpo.toResponseBody("application/json".toMediaType())).build()
            },
        ).build()
        val api = ApiCliente("https://casa.example.org/systauto", http)
        assertEquals("nuevo", api.canjearCodigo(codigo).token)
        assertEquals("POST", peticion!!.method)
        assertEquals("/systauto/api/vinculos/canjear", peticion!!.url.encodedPath)
        assertNull(peticion!!.header("Authorization"))
        assertEquals("""{"codigo":"$codigo"}""", Buffer().also { peticion!!.body!!.writeTo(it) }.readUtf8())

        codigoHttp = 400
        try {
            api.canjearCodigo(codigo)
            fail("un código gastado no abre sesión")
        } catch (e: FalloApi.Rechazado) {
            assertTrue(e.message!!.contains("caducado"))
        }
    }
}
