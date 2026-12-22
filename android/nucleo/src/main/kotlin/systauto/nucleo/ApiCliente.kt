package systauto.nucleo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Por qué falló una llamada a la API. */
sealed class FalloApi(mensaje: String) : Exception(mensaje) {
    /** No se llega al servidor (sin red, fuera de casa sin Tailscale, servidor apagado). Se reintenta luego. */
    class SinConexion(causa: IOException) : FalloApi("No se puede llegar al servidor") {
        init { initCause(causa) }
    }

    /** Sesión caducada, cerrada o credenciales incorrectas: hay que volver a entrar. */
    class NoAutenticado(texto: String) : FalloApi(texto)

    /** El servidor ha dicho que no (400, 403, 404, 409…). El texto es el suyo, corto y sin datos. */
    class Rechazado(val codigo: Int, texto: String) : FalloApi(texto)

    /** Demasiados intentos fallidos con la contraseña (429): hay que esperar un rato. */
    class DemasiadosIntentos : FalloApi("Demasiados intentos fallidos. Prueba dentro de un rato.")

    /** Fallo del servidor (5xx) o respuesta que no se entiende. Se reintenta luego. */
    class Servidor(val codigo: Int) : FalloApi("El servidor ha fallado ($codigo)")
}

/**
 * Cliente de la API de Systauto. Una instancia por servidor; el token de sesión se pasa en cada llamada que lo
 * necesita. Nunca escribe en el log ni el token ni el contenido de las peticiones (llevan datos personales).
 */
class ApiCliente(
    servidor: String,
    private val http: OkHttpClient = clienteHttpPorDefecto(),
    permitirHttp: Boolean = false,
) {
    val base: HttpUrl = normalizarServidor(servidor, permitirHttp)
        ?: throw IllegalArgumentException("Dirección de servidor no válida")

    companion object {
        private val TIPO_JSON = "application/json; charset=utf-8".toMediaType()

        fun clienteHttpPorDefecto(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            // Sin seguir redirecciones: una 307/308 reenviaría la contraseña o los datos a otra dirección (y quizá
            // sin HTTPS). Una redirección se trata como fallo del servidor: no se pierde nada y se reintenta luego.
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        /**
         * Dirección del servidor tal como la escribe el usuario («casa.tail1234.ts.net», «https://…:8080»). Sin
         * esquema, se pone `https://`. `http://` solo se admite si `permitirHttp` (pruebas en el emulador): Android
         * bloquea el tráfico sin cifrar y las contraseñas no deben viajar en claro.
         */
        fun normalizarServidor(texto: String, permitirHttp: Boolean = false): HttpUrl? {
            val t = texto.trim().trimEnd('/')
            if (t.isEmpty()) return null
            val conEsquema = if (t.contains("://")) t else "https://$t"
            val url = conEsquema.toHttpUrlOrNull() ?: return null
            if (url.scheme == "http" && !permitirHttp) return null
            if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.query != null || url.fragment != null) {
                return null
            }
            // Con «/» al final, para que las rutas de la API cuelguen de ella aunque el servidor viva en una subruta.
            return url.newBuilder().encodedPath(url.encodedPath.trimEnd('/') + "/").build()
        }
    }

    suspend fun crearCuenta(credenciales: Credenciales): Cuenta =
        llamar("POST", "api/cuentas", null, JsonApi.encodeToString(credenciales))
            .let { JsonApi.decodeFromString(it!!) }

    suspend fun iniciarSesion(credenciales: Credenciales): NuevaSesion =
        llamar("POST", "api/sesiones", null, JsonApi.encodeToString(credenciales))
            .let { JsonApi.decodeFromString(it!!) }

    suspend fun cerrarSesion(token: String) {
        llamar("DELETE", "api/sesiones/actual", token, null)
    }

    suspend fun yo(token: String): Cuenta = JsonApi.decodeFromString(llamar("GET", "api/yo", token, null)!!)

    /**
     * Borra la cuenta en el servidor, con todos sus vehículos y lo que cuelga de ellos. Pide la contraseña otra vez:
     * si no es la buena, `Rechazado(403)`; tras varios fallos, `DemasiadosIntentos`. No se puede deshacer.
     */
    suspend fun borrarCuenta(token: String, contrasena: String) {
        llamar("DELETE", "api/yo", token, buildJsonObject { put("contrasena", contrasena) }.toString())
    }

    suspend fun vehiculos(token: String): List<Vehiculo> =
        JsonApi.decodeFromString(llamar("GET", "api/vehiculos", token, null)!!)

    suspend fun registros(token: String, vehiculoId: String): List<Registro> =
        JsonApi.decodeFromString(llamar("GET", "api/vehiculos/$vehiculoId/registros", token, null)!!)

    suspend fun avisos(token: String, vehiculoId: String, hoy: LocalDate): List<Aviso> =
        JsonApi.decodeFromString(llamar("GET", "api/vehiculos/$vehiculoId/avisos?hoy=$hoy", token, null)!!)

    suspend fun consumo(token: String, vehiculoId: String): Consumo =
        JsonApi.decodeFromString(llamar("GET", "api/vehiculos/$vehiculoId/consumo", token, null)!!)

    /**
     * Llamada cruda: método, ruta relativa (sin `/` delante) y cuerpo JSON. Devuelve el cuerpo de la respuesta
     * (`null` si no tiene). La usa también la sincronización para mandar los cambios pendientes.
     */
    suspend fun llamar(metodo: String, ruta: String, token: String?, cuerpo: String?): String? =
        withContext(Dispatchers.IO) {
            val url = base.resolve(ruta) ?: throw IllegalArgumentException("ruta no válida")
            val peticion = Request.Builder()
                .url(url)
                .method(metodo, cuerpo?.toRequestBody(TIPO_JSON))
                .header("Accept", "application/json")
                .apply { if (token != null) header("Authorization", "Bearer $token") }
                .build()
            val respuesta = try {
                http.newCall(peticion).execute()
            } catch (e: IOException) {
                throw FalloApi.SinConexion(e)
            }
            respuesta.use { r ->
                val texto = try {
                    r.body.string()
                } catch (e: IOException) {
                    throw FalloApi.SinConexion(e)
                }
                when {
                    r.isSuccessful -> texto.ifEmpty { null }
                    r.code == 401 -> throw FalloApi.NoAutenticado(textoDeError(texto) ?: "Vuelve a iniciar sesión")
                    r.code == 429 -> throw FalloApi.DemasiadosIntentos()
                    r.code in 400..499 && r.code != 408 && r.code != 429 ->
                        throw FalloApi.Rechazado(r.code, textoDeError(texto) ?: "Petición rechazada (${r.code})")
                    else -> throw FalloApi.Servidor(r.code)
                }
            }
        }

    /** El servidor responde los errores como `{"error": "texto"}`. */
    private fun textoDeError(cuerpo: String): String? = runCatching {
        JsonApi.parseToJsonElement(cuerpo).jsonObject["error"]?.jsonPrimitive?.content
    }.getOrNull()?.take(200)
}
