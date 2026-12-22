package systauto.nucleo

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Servidor de mentira, en memoria, que responde como el de verdad en lo que importa a la sincronización: crear con
 * el id del móvil no duplica, cambiar pisa, borrar lo que no está da 404 y un token caducado da 401.
 */
private class ServidorFalso {
    val vehiculos = linkedMapOf<String, JsonObject>()
    val registros = linkedMapOf<String, JsonObject>()
    /** El único aviso que hay, del vehículo de su `vehiculo_id`. */
    var aviso: JsonObject? = null
    val hechos = mutableListOf<JsonObject>()
    var sinRed = false
    /** Servidor anterior al tipo de vehículo: rechaza los campos que no conoce, como el de verdad. */
    var antiguo = false
    /** Guarda la siguiente petición pero la respuesta «se pierde» por el camino. */
    var perderRespuesta = false
    /** Tras la siguiente escritura aceptada, se corta la red (la descarga de después falla). */
    var cortarTrasEscribir = false
    var tokenValido = "bueno"
    var contrasena = "la buena"
    /** Responde 429 a la siguiente petición (demasiados intentos). */
    var limitar = false
    val peticiones = mutableListOf<String>()
    /** Se ejecuta una vez al llegar la siguiente petición (antes de responderla). */
    var alLlegar: (() -> Unit)? = null

    private fun resp(chain: Interceptor.Chain, codigo: Int, cuerpo: String) = Response.Builder()
        .request(chain.request())
        .protocol(Protocol.HTTP_1_1)
        .code(codigo)
        .message("x")
        .body(cuerpo.toResponseBody("application/json".toMediaType()))
        .build()

    val interceptor = Interceptor { chain ->
        if (sinRed) throw IOException("sin red")
        val p = chain.request()
        alLlegar?.also { alLlegar = null }?.invoke()
        val ruta = p.url.encodedPath
        peticiones += "${p.method} $ruta"
        if (p.header("Authorization") != "Bearer $tokenValido") return@Interceptor resp(chain, 401, """{"error":"sesión caducada"}""")
        val cuerpo = p.body?.let { b -> Buffer().also { b.writeTo(it) }.readUtf8() }
        val json = cuerpo?.let { JsonApi.parseToJsonElement(it).jsonObject }
        val partes = ruta.trim('/').split('/')
        val r: Response = when {
            limitar -> resp(chain, 429, """{"error":"demasiados intentos fallidos; prueba más tarde"}""").also { limitar = false }
            ruta == "/api/yo" && p.method == "DELETE" ->
                if (json?.keys == setOf("contrasena") && json["contrasena"]!!.jsonPrimitive.content == contrasena) {
                    vehiculos.clear()
                    registros.clear()
                    tokenValido = "ninguno" // las sesiones se borran con la cuenta
                    resp(chain, 204, "")
                } else {
                    resp(chain, 403, """{"error":"la contraseña no es correcta"}""")
                }
            ruta == "/api/yo" -> resp(chain, 200, """{"id":"u1","email":"a@ejemplo.com"}""")
            antiguo && "vehiculos" in partes && json?.containsKey("tipo") == true && partes.size <= 3 ->
                resp(chain, 422, """{"error":"campo desconocido"}""")
            ruta == "/api/vehiculos" && p.method == "GET" ->
                resp(chain, 200, vehiculos.values.joinToString(",", "[", "]"))
            ruta == "/api/vehiculos" && p.method == "POST" -> {
                val id = json!!["id"]!!.jsonPrimitive.content
                if (json["nombre"]!!.jsonPrimitive.content.isBlank()) {
                    resp(chain, 400, """{"error":"falta el nombre"}""")
                } else {
                    vehiculos.putIfAbsent(id, JsonObject(json + ("permiso" to JsonPrimitive("propietario"))))
                    resp(chain, 201, vehiculos[id].toString())
                }
            }
            partes.size == 3 && partes[1] == "vehiculos" && p.method == "DELETE" ->
                if (vehiculos.remove(partes[2]) != null) resp(chain, 204, "") else resp(chain, 404, """{"error":"no encontrado"}""")
            partes.size == 3 && partes[1] == "vehiculos" && p.method == "PUT" ->
                if (vehiculos.containsKey(partes[2])) {
                    vehiculos[partes[2]] = JsonObject(json!! + ("id" to JsonPrimitive(partes[2])) + ("permiso" to JsonPrimitive("propietario")))
                    resp(chain, 200, vehiculos[partes[2]].toString())
                } else {
                    resp(chain, 404, """{"error":"no encontrado"}""")
                }
            partes.size == 4 && partes[3] == "registros" && p.method == "GET" ->
                resp(chain, 200, registros.values.filter { it["vehiculo_id"]!!.jsonPrimitive.content == partes[2] }
                    .joinToString(",", "[", "]"))
            partes.size == 4 && partes[3] == "registros" && p.method == "POST" -> {
                if (!vehiculos.containsKey(partes[2])) {
                    resp(chain, 404, """{"error":"no encontrado"}""")
                } else {
                    val id = json!!["id"]!!.jsonPrimitive.content
                    registros.putIfAbsent(id, JsonObject(json + ("vehiculo_id" to JsonPrimitive(partes[2]))))
                    resp(chain, 201, registros[id].toString())
                }
            }
            partes.size == 4 && partes[3] == "avisos" ->
                resp(chain, 200, listOfNotNull(aviso).filter { it["vehiculo_id"]!!.jsonPrimitive.content == partes[2] }.toString())
            partes.size == 3 && partes[1] == "avisos" && p.method == "GET" -> resp(chain, 200, aviso.toString())
            partes.size == 4 && partes[3] == "hecho" ->
                if (antiguo && json!!.containsKey("unidad_distancia")) {
                    resp(chain, 422, """{"error":"campo desconocido"}""")
                } else {
                    hechos += json!!
                    resp(chain, 200, aviso.toString())
                }
            partes.size == 4 && partes[3] == "consumo" -> resp(chain, 200, """{"tramos":[],"medias":[]}""")
            else -> resp(chain, 404, """{"error":"no encontrado"}""")
        }
        if (cortarTrasEscribir && p.method != "GET") {
            cortarTrasEscribir = false
            sinRed = true
        }
        if (perderRespuesta && p.method != "GET") {
            perderRespuesta = false
            throw IOException("respuesta perdida")
        }
        r
    }
}

private class AlmacenMemoria : Almacen {
    var texto: String? = null
    /** Simula el móvil sin espacio: escribir falla. */
    var lleno = false
    override fun leer() = texto
    override fun escribir(texto: String) {
        if (lleno) throw IOException("sin espacio")
        this.texto = texto
    }
    var apartado: String? = null
    override fun borrar() { texto = null }
    override fun apartar(texto: String) { apartado = texto }
    override fun borrarTodo() {
        texto = null
        apartado = null
    }
}

class RepositorioTest {
    private val servidor = ServidorFalso()
    private val almacen = AlmacenMemoria()
    private val api = ApiCliente(
        "https://casa.ejemplo",
        OkHttpClient.Builder().addInterceptor(servidor.interceptor).build(),
    )
    private val reloj = Clock.fixed(Instant.parse("2027-01-01T10:00:00Z"), ZoneOffset.UTC)
    private fun repo(token: String = "bueno", cuenta: String = "u1") = Repositorio(almacen, api, token, cuenta, reloj)
    private val coche = DatosVehiculo(id = "11111111-1111-1111-1111-111111111111", nombre = "Coche")

    @Test
    fun sinConexion_seVeAlMomentoYSeMandaAlVolver() = runTest {
        val r = repo()
        servidor.sinRed = true
        r.apuntar(Cambio.CrearVehiculo(coche))
        r.sincronizar()
        assertEquals(listOf("Coche"), r.vista.value.datos.vehiculos.map { it.nombre })
        assertEquals(1, r.vista.value.pendientes)
        assertTrue(r.vista.value.sinConexion)

        servidor.sinRed = false
        r.sincronizar()
        assertEquals(0, r.vista.value.pendientes)
        assertFalse(r.vista.value.sinConexion)
        assertEquals(setOf(coche.id), servidor.vehiculos.keys)
        assertEquals(listOf("Coche"), r.vista.value.datos.vehiculos.map { it.nombre })
    }

    @Test
    fun respuestaPerdida_alReintentarNoDuplica() = runTest {
        val r = repo()
        r.apuntar(Cambio.CrearVehiculo(coche))
        val registro = DatosRegistro(id = "r1", tipo = "repostaje", fecha = LocalDate.of(2027, 1, 1), cantidadMilesimas = 40_000, unidadCantidad = "l")
        r.apuntar(Cambio.CrearRegistro(coche.id!!, registro))
        servidor.perderRespuesta = true
        r.sincronizar() // el servidor guarda el vehículo, pero el móvil no se entera
        assertEquals(2, r.vista.value.pendientes)
        r.sincronizar()
        assertEquals(0, r.vista.value.pendientes)
        assertEquals(1, servidor.vehiculos.size)
        assertEquals(1, servidor.registros.size)
        assertEquals(2, servidor.peticiones.count { it == "POST /api/vehiculos" })
    }

    @Test
    fun loBorradoDesdeOtroSitio_desapareceDelMovil() = runTest {
        val r = repo()
        r.apuntar(Cambio.CrearVehiculo(coche))
        r.sincronizar()
        servidor.vehiculos.clear()
        r.sincronizar()
        assertTrue(r.vista.value.datos.vehiculos.isEmpty())
    }

    @Test
    fun cambioRechazado_saleDeLaColaYSeAvisa() = runTest {
        val r = repo()
        r.apuntar(Cambio.CrearVehiculo(DatosVehiculo(id = "22222222-2222-2222-2222-222222222222", nombre = " ")))
        r.apuntar(Cambio.CrearVehiculo(coche))
        r.sincronizar()
        assertEquals(0, r.vista.value.pendientes)
        assertEquals(1, r.vista.value.rechazados.size)
        assertTrue(r.vista.value.rechazados[0].contains("falta el nombre"))
        assertEquals(setOf(coche.id), servidor.vehiculos.keys)
        r.olvidarRechazados()
        assertTrue(r.vista.value.rechazados.isEmpty())
    }

    @Test
    fun servidorAntiguo_guardaElVehiculoSinTipoYAvisa() = runTest {
        servidor.antiguo = true
        val r = repo()
        r.apuntar(Cambio.CrearVehiculo(coche.copy(tipo = "moto")))
        r.sincronizar()
        assertEquals(0, r.vista.value.pendientes)
        assertEquals(setOf(coche.id), servidor.vehiculos.keys)
        assertEquals(null, r.vista.value.datos.vehiculos.single().tipo)
        assertTrue(r.vista.value.rechazados.single().contains("actualízalo"))

        // Con el servidor al día, el tipo se guarda.
        servidor.antiguo = false
        r.apuntar(Cambio.CambiarVehiculo(coche.id!!, coche.copy(id = null, tipo = "moto")))
        r.sincronizar()
        assertEquals("moto", r.vista.value.datos.vehiculos.single().tipo)
    }

    @Test
    fun borrarLoQueYaNoEsta_noEsUnError() = runTest {
        val r = repo()
        r.apuntar(Cambio.BorrarVehiculo("33333333-3333-3333-3333-333333333333", "Viejo"))
        r.sincronizar()
        assertEquals(0, r.vista.value.pendientes)
        assertTrue(r.vista.value.rechazados.isEmpty())
    }

    @Test
    fun sesionCaducada_guardaLoPendiente() = runTest {
        val r = repo(token = "caducado")
        r.apuntar(Cambio.CrearVehiculo(coche))
        r.sincronizar()
        assertTrue(r.vista.value.sesionCaducada)
        assertEquals(1, r.vista.value.pendientes)
        r.renovarSesion("bueno")
        r.sincronizar()
        assertFalse(r.vista.value.sesionCaducada)
        assertEquals(0, r.vista.value.pendientes)
    }

    @Test
    fun loPendienteSobreviveAlCerrarLaApp() = runTest {
        servidor.sinRed = true
        repo().apuntar(Cambio.CrearVehiculo(coche))
        val otra = repo()
        assertEquals(1, otra.vista.value.pendientes)
        assertEquals(listOf("Coche"), otra.vista.value.datos.vehiculos.map { it.nombre })
    }

    @Test
    fun loPendienteSeVeEncimaDeLaCopiaDelServidor() = runTest {
        val r = repo()
        r.apuntar(Cambio.CrearVehiculo(coche))
        r.sincronizar()
        servidor.sinRed = true
        r.apuntar(Cambio.CambiarVehiculo(coche.id!!, coche.copy(id = null, nombre = "Coche de diario")))
        r.sincronizar()
        assertEquals("Coche de diario", r.vista.value.datos.vehiculos.single().nombre)
        servidor.sinRed = false
        r.sincronizar()
        assertEquals("Coche de diario", servidor.vehiculos[coche.id]!!["nombre"]!!.jsonPrimitive.content)
    }

    @Test
    fun cerrarSesion_borraLaCopiaDelMovil() = runTest {
        val r = repo()
        r.apuntar(Cambio.CrearVehiculo(coche))
        almacen.apartado = "copia vieja que no se pudo leer"
        r.cerrarSesion()
        assertEquals(null, almacen.texto)
        assertEquals(null, almacen.apartado)
        assertTrue(r.vista.value.datos.vehiculos.isEmpty())
    }

    @Test
    fun borrarCuenta_conLaContrasenaBuena_borraServidorYMovil() = runTest {
        val r = repo()
        r.apuntar(Cambio.CrearVehiculo(coche))
        r.sincronizar()
        almacen.apartado = "copia vieja que no se pudo leer"
        servidor.sinRed = true
        r.apuntar(Cambio.CambiarVehiculo(coche.id!!, coche.copy(id = null, nombre = "Sin mandar")))
        servidor.sinRed = false
        var avisado = false
        r.borrarCuenta("la buena") { avisado = true }
        assertTrue(avisado)
        assertTrue(servidor.vehiculos.isEmpty())
        assertEquals(null, almacen.texto)
        assertEquals(null, almacen.apartado)
        assertEquals(Vista(), r.vista.value)
        // Una sincronización que llegue tarde no vuelve a escribir nada en el móvil.
        r.sincronizar()
        assertEquals(null, almacen.texto)
    }

    @Test
    fun borrarCuenta_conLaContrasenaMala_noTocaNada() = runTest {
        val r = repo()
        r.apuntar(Cambio.CrearVehiculo(coche))
        r.sincronizar()
        val antes = almacen.texto
        try {
            r.borrarCuenta("otra")
            fail("con la contraseña mala no debe borrar")
        } catch (e: FalloApi.Rechazado) {
            assertEquals(403, e.codigo)
            assertEquals("la contraseña no es correcta", e.message)
        }
        assertEquals(antes, almacen.texto)
        assertEquals(1, servidor.vehiculos.size)
        assertEquals(listOf("Coche"), r.vista.value.datos.vehiculos.map { it.nombre })
    }

    @Test
    fun borrarCuenta_sinConexionODemasiadosIntentos_noTocaNada() = runTest {
        val r = repo()
        r.apuntar(Cambio.CrearVehiculo(coche))
        r.sincronizar()
        val antes = almacen.texto
        servidor.sinRed = true
        assertTrue(runCatching { r.borrarCuenta("la buena") }.exceptionOrNull() is FalloApi.SinConexion)
        servidor.sinRed = false
        servidor.limitar = true
        assertTrue(runCatching { r.borrarCuenta("la buena") }.exceptionOrNull() is FalloApi.DemasiadosIntentos)
        assertEquals(antes, almacen.texto)
        assertEquals(1, servidor.vehiculos.size)
    }

    @Test
    fun aceptadoPeroSinDescarga_noDesaparece() = runTest {
        val r = repo()
        r.apuntar(Cambio.CrearVehiculo(coche))
        servidor.cortarTrasEscribir = true
        r.sincronizar()
        assertEquals(0, r.vista.value.pendientes)
        assertEquals(listOf("Coche"), r.vista.value.datos.vehiculos.map { it.nombre })
        // Y sigue ahí al volver a abrir la app sin conexión.
        assertEquals(listOf("Coche"), repo().vista.value.datos.vehiculos.map { it.nombre })
    }

    @Test
    fun laCopiaDeOtraCuentaNoSeUsa() = runTest {
        servidor.sinRed = true
        repo(cuenta = "u1").apuntar(Cambio.CrearVehiculo(coche))
        val otra = repo(cuenta = "u2")
        assertEquals(0, otra.vista.value.pendientes)
        assertTrue(otra.vista.value.datos.vehiculos.isEmpty())
        assertEquals(null, almacen.texto)
    }

    @Test
    fun laCopiaDeOtroServidorNoSeUsa() = runTest {
        servidor.sinRed = true
        repo().apuntar(Cambio.CrearVehiculo(coche))
        val otroApi = ApiCliente("https://otro.ejemplo", OkHttpClient.Builder().addInterceptor(servidor.interceptor).build())
        val otra = Repositorio(almacen, otroApi, "bueno", "u1", reloj)
        assertEquals(0, otra.vista.value.pendientes)
        assertEquals(null, almacen.texto)
    }

    @Test
    fun direccionDelServidor() {
        assertEquals("https://casa.ts.net/", ApiCliente.normalizarServidor("casa.ts.net")?.toString())
        assertEquals("https://casa.ts.net:8443/systauto/", ApiCliente.normalizarServidor("https://casa.ts.net:8443/systauto/")?.toString())
        assertEquals(null, ApiCliente.normalizarServidor("http://casa.local"))
        assertEquals("http://10.0.2.2:8080/", ApiCliente.normalizarServidor("http://10.0.2.2:8080", permitirHttp = true)?.toString())
        // En pruebas, HTTP solo por Tailscale (ya cifra): nunca por la wifi ni por internet, ni en la versión de tienda.
        for (bien in listOf("http://100.64.0.1:8080", "http://100.127.255.254:8080", "http://casa.red-1234.ts.net:8080")) {
            assertEquals("$bien/", ApiCliente.normalizarServidor(bien, permitirHttp = true)?.toString())
            assertEquals(null, ApiCliente.normalizarServidor(bien))
        }
        for (mal in listOf("http://192.168.1.10:8080", "http://100.63.0.1", "http://100.128.0.1", "http://casa.ejemplo", "http://ts.net.ejemplo", "http://100.64.0.1.ejemplo")) {
            assertEquals(mal, null, ApiCliente.normalizarServidor(mal, permitirHttp = true))
        }
        assertEquals(null, ApiCliente.normalizarServidor("https://yo:clave@casa.ts.net"))
        assertEquals(null, ApiCliente.normalizarServidor(""))
    }

    @Test
    fun sinEspacio_elCambioNoSeDaPorGuardado() = runTest {
        val r = repo()
        almacen.lleno = true
        val fallo = runCatching { r.apuntar(Cambio.CrearVehiculo(coche)) }.exceptionOrNull()
        assertTrue(fallo is IOException)
        // Ni en pantalla ni en la cola: el formulario sigue abierto y no se pierde nada en silencio.
        assertEquals(0, r.vista.value.pendientes)
        assertTrue(r.vista.value.datos.vehiculos.isEmpty())
        almacen.lleno = false
        r.sincronizar()
        assertTrue(servidor.vehiculos.isEmpty())
    }

    @Test
    fun un401DelTokenViejo_noPideEntrarOtraVez() = runTest {
        val r = repo(token = "viejo")
        // Mientras la petición con el token viejo va de camino, el usuario vuelve a entrar.
        servidor.alLlegar = { r.renovarSesion("bueno") }
        r.sincronizar()
        assertFalse(r.vista.value.sesionCaducada)
        r.sincronizar()
        assertFalse(r.vista.value.sesionCaducada)
        // Y un 401 del token que está en uso sí la pide.
        servidor.tokenValido = "otro"
        r.sincronizar()
        assertTrue(r.vista.value.sesionCaducada)
    }

    @Test
    fun noSigueRedirecciones() {
        val http = ApiCliente.clienteHttpPorDefecto()
        assertFalse(http.followRedirects)
        assertFalse(http.followSslRedirects)
    }

    private suspend fun hechoEnKmConElAvisoEnMillas(alPreguntar: ServidorFalso.() -> Unit = {}): Pair<ServidorFalso, Repositorio> {
        val s = ServidorFalso().apply { antiguo = true }
        s.vehiculos["v1"] = JsonApi.parseToJsonElement("""{"id":"v1","nombre":"Coche","permiso":"propietario"}""").jsonObject
        fun aviso(unidad: String) = JsonApi.parseToJsonElement(
            """{"id":"a1","vehiculo_id":"v1","tipo":"mantenimiento","titulo":"Aceite","cada_distancia":10000,"proximo_odometro":50000,"unidad_distancia":"$unidad"}""",
        ).jsonObject
        s.aviso = aviso("km")
        val r = Repositorio(AlmacenMemoria(), ApiCliente("https://casa.ejemplo", OkHttpClient.Builder().addInterceptor(s.interceptor).build()), "bueno", "u1")
        r.sincronizar()
        // Se apunta sin conexión, en km; mientras tanto, desde la web, el aviso pasa a millas.
        r.apuntar(Cambio.MarcarHecho("a1", "Aceite", Hecho(LocalDate.of(2027, 1, 1), 16_094, "km")))
        s.aviso = aviso("mi")
        s.alPreguntar()
        r.sincronizar()
        return s to r
    }

    @Test
    fun hecho_unServidorAntiguoLoRecibeEnLaUnidadQueTieneElAviso() = runTest {
        val (s, r) = hechoEnKmConElAvisoEnMillas()
        assertEquals(1, s.hechos.size)
        assertEquals("10000", s.hechos[0]["odometro"]!!.jsonPrimitive.content)
        assertFalse(s.hechos[0].containsKey("unidad_distancia"))
        assertEquals(0, r.vista.value.pendientes)
        assertTrue(r.vista.value.rechazados.isEmpty())
    }

    @Test
    fun hecho_siSeCortaAlPreguntarLaUnidadSigueEnLaCola() = runTest {
        val (s, r) = hechoEnKmConElAvisoEnMillas { alLlegar = { sinRed = true } }
        assertTrue(s.hechos.isEmpty())
        assertEquals(1, r.vista.value.pendientes)
        s.sinRed = false
        r.sincronizar()
        assertEquals("10000", s.hechos.single()["odometro"]!!.jsonPrimitive.content)
        assertEquals(0, r.vista.value.pendientes)
    }
}
