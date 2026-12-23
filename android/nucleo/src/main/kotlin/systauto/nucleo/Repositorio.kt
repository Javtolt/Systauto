package systauto.nucleo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** Dónde se guarda la copia local: un archivo en Android, memoria en las pruebas. */
interface Almacen {
    fun leer(): String?
    fun escribir(texto: String)
    fun borrar()

    /** Guarda aparte una copia que no se pudo leer (por ejemplo, de otra versión), para no perder lo pendiente. */
    fun apartar(texto: String) {}

    /** Borra la copia y todo lo que haya dejado aparte o a medias (al borrar la cuenta no debe quedar nada). */
    fun borrarTodo() = borrar()
}

/** Archivo privado de la app. Se escribe en uno temporal y se renombra, para no dejarlo a medias si se corta. */
class AlmacenArchivo(private val archivo: File) : Almacen {
    override fun leer(): String? = archivo.takeIf { it.exists() }?.readText()

    override fun escribir(texto: String) {
        val temporal = File(archivo.parentFile, archivo.name + ".tmp")
        temporal.writeText(texto)
        if (!temporal.renameTo(archivo)) {
            archivo.delete()
            check(temporal.renameTo(archivo)) { "no se pudo guardar la copia local" }
        }
    }

    override fun borrar() {
        archivo.delete()
    }

    override fun apartar(texto: String) {
        File(archivo.parentFile, archivo.name + ".no-leido").writeText(texto)
    }

    override fun borrarTodo() {
        archivo.delete()
        File(archivo.parentFile, archivo.name + ".tmp").delete()
        File(archivo.parentFile, archivo.name + ".no-leido").delete()
    }
}

/** Lo que se guarda en el móvil: la última copia del servidor y la cola de cambios aún sin mandar. */
@Serializable
data class EstadoGuardado(
    val servidor: Copia = Copia(),
    val pendientes: List<Cambio> = emptyList(),
    /** Cambios que el servidor rechazó (y que por tanto no se guardaron), para enseñárselo al usuario. */
    val rechazados: List<String> = emptyList(),
    val sincronizadoEn: Instante? = null,
    /** De quién es esta copia: servidor y cuenta. */
    val servidorUrl: String? = null,
    val cuentaId: String? = null,
)

/** Lo que ve la pantalla. */
data class Vista(
    /** La copia del servidor con los cambios pendientes encima. */
    val datos: Copia = Copia(),
    val pendientes: Int = 0,
    val rechazados: List<String> = emptyList(),
    val sincronizadoEn: Instant? = null,
    val sincronizando: Boolean = false,
    /** La última vez que se intentó no se llegó al servidor. */
    val sinConexion: Boolean = false,
    /** El servidor ha dicho que la sesión ya no vale: hay que volver a entrar (sin perder lo pendiente). */
    val sesionCaducada: Boolean = false,
)

/**
 * Datos de una sesión: copia completa en el móvil y sincronización con el servidor. Manda el servidor: lo que se
 * ve es su última copia con los cambios aún pendientes encima, y al sincronizar primero se mandan los cambios, en
 * orden, y después se baja todo de nuevo (así también se entera de lo borrado desde otro sitio). Si dos personas
 * cambian lo mismo, gana el último cambio que llega.
 */
class Repositorio(
    private val almacen: Almacen,
    private val api: ApiCliente,
    private var token: String,
    /** Cuenta de la sesión. La copia guardada solo se usa si es de esta cuenta en este servidor. */
    private val cuentaId: String,
    private val reloj: Clock = Clock.systemDefaultZone(),
) {
    private val cerrojo = Mutex()
    private val cerrojoSincronizar = Mutex()
    @Volatile private var otraVez = false
    /** Tras cerrar la sesión no se escribe nada más (una sincronización a medias no debe volver a guardar datos). */
    @Volatile private var cerrado = false
    private var guardado: EstadoGuardado = cargar()
    private val _vista = MutableStateFlow(vistaDe(guardado))
    val vista: StateFlow<Vista> = _vista.asStateFlow()

    companion object {
        private val JsonLocal = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
            classDiscriminator = "clase"
        }

        fun nuevoId(): String = UUID.randomUUID().toString()
    }

    /**
     * Lee la copia guardada. Si es de otra cuenta o de otro servidor (por ejemplo, el token no se pudo leer y se
     * entra con otra cuenta), se borra: nunca se enseñan ni se mandan datos de una sesión a otra.
     */
    private fun cargar(): EstadoGuardado {
        val propia = EstadoGuardado(servidorUrl = api.base.toString(), cuentaId = cuentaId)
        val texto = almacen.leer() ?: return propia
        val leida = runCatching { JsonLocal.decodeFromString<EstadoGuardado>(texto) }.getOrElse {
            almacen.apartar(texto)
            return propia
        }
        if (leida.servidorUrl != propia.servidorUrl || leida.cuentaId != cuentaId) {
            almacen.borrarTodo()
            return propia
        }
        return leida
    }

    private fun vistaDe(g: EstadoGuardado, anterior: Vista = Vista()) = anterior.copy(
        datos = g.pendientes.fold(g.servidor) { copia, cambio -> cambio.aplicar(copia) },
        pendientes = g.pendientes.size,
        rechazados = g.rechazados,
        sincronizadoEn = g.sincronizadoEn,
    )

    /**
     * Cambia lo guardado: primero lo escribe en el archivo y solo después lo da por bueno. Si no se puede escribir
     * (sin espacio), lanza el fallo y nada cambia, ni en memoria ni en pantalla.
     */
    private suspend fun guardar(cambiar: (EstadoGuardado) -> EstadoGuardado) = cerrojo.withLock {
        if (cerrado) return@withLock
        val nuevo = cambiar(guardado)
        almacen.escribir(JsonLocal.encodeToString(nuevo))
        guardado = nuevo
        _vista.update { vistaDe(guardado, it) }
    }

    fun hoy(): LocalDate = LocalDate.now(reloj)

    /** Apunta un cambio: se ve al momento y se manda en la próxima sincronización. Lanza el fallo si no se guarda. */
    suspend fun apuntar(cambio: Cambio) = guardar { it.copy(pendientes = it.pendientes + cambio) }

    suspend fun olvidarRechazados() = guardar { it.copy(rechazados = emptyList()) }

    /** Nuevo token tras volver a iniciar sesión, sin perder la copia ni lo pendiente. */
    fun renovarSesion(nuevo: String) {
        token = nuevo
        _vista.update { it.copy(sesionCaducada = false) }
    }

    /**
     * Manda lo pendiente y baja la copia del servidor. Si ya hay una sincronización en marcha, esta se repite al
     * terminar (para no dejar fuera un cambio apuntado a mitad). Sin conexión no falla: lo deja para la próxima.
     */
    suspend fun sincronizar() {
        if (!cerrojoSincronizar.tryLock()) {
            otraVez = true
            return
        }
        var bienAlFinal = false
        try {
            do {
                otraVez = false
                // Un 401 de un token viejo (ya renovado mientras tanto) no debe pedir otra vez la contraseña.
                val tokenUsado = token
                _vista.update { it.copy(sincronizando = true) }
                val bien = try {
                    mandarPendientes()
                    bajarCopia()
                    true
                } catch (e: FalloApi.NoAutenticado) {
                    if (token == tokenUsado) _vista.update { it.copy(sesionCaducada = true) }
                    false
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Sin conexión, fallo del servidor o una respuesta que no se entiende: se reintenta luego.
                    _vista.update { it.copy(sinConexion = true) }
                    false
                }
                if (bien) _vista.update { it.copy(sinConexion = false) }
                bienAlFinal = bien
            } while (bien && otraVez)
        } finally {
            _vista.update { it.copy(sincronizando = false) }
            cerrojoSincronizar.unlock()
        }
        // Alguien pidió sincronizar justo entre la última vuelta y soltar el cerrojo: no se le deja fuera.
        if (bienAlFinal && otraVez) sincronizar()
    }

    /** Manda los cambios en orden. Si se corta (sin conexión), lanza el fallo y los que faltan siguen en la cola. */
    private suspend fun mandarPendientes() {
        while (true) {
            val cambio = cerrojo.withLock { guardado.pendientes.firstOrNull() } ?: return
            // Lo que ha quedado guardado en el servidor (`null` si lo ha rechazado) y lo que hay que contarle al usuario.
            var aceptado: Cambio? = cambio
            val aviso: String? = try {
                mandar(cambio)
                null
            } catch (e: FalloApi.Rechazado) {
                if (e.codigo == 422) {
                    // Un servidor anterior a un campo rechaza el cambio entero: se manda como lo entiende él.
                    try {
                        val otro = paraServidorAntiguo(cambio) ?: throw e
                        mandar(otro)
                        if (otro is Cambio.MarcarHecho) {
                            // A la copia de aquí pasa el original, que lleva su unidad.
                            null
                        } else {
                            aceptado = otro
                            "Tu servidor es antiguo y no guarda el tipo de vehículo: actualízalo y vuelve a elegirlo."
                        }
                    } catch (e: FalloApi.Rechazado) {
                        aceptado = null
                        "No se guardó ${cambio.descripcion}: ${e.message}"
                    }
                } else if (cambio.esBorrado && e.codigo == 404) {
                    // Borrar algo que ya no está (o que ya no es tuyo) es como haberlo borrado.
                    null
                } else {
                    aceptado = null
                    "No se guardó ${cambio.descripcion}: ${e.message}"
                }
            }
            // Hecho o rechazado (manda el servidor), sale de la cola. Se quita por identidad: delante no hay otro. Si
            // se aceptó, pasa a la copia del servidor, para que no desaparezca si la descarga de después se corta.
            guardar { g ->
                g.copy(
                    servidor = aceptado?.aplicar(g.servidor) ?: g.servidor,
                    pendientes = if (g.pendientes.firstOrNull() === cambio) g.pendientes.drop(1) else g.pendientes - cambio,
                    rechazados = if (aviso != null) (g.rechazados + aviso).takeLast(20) else g.rechazados,
                )
            }
        }
    }

    /** El mismo cambio sin lo que un servidor antiguo no conoce, o `null` si no lleva nada de eso. */
    private suspend fun paraServidorAntiguo(cambio: Cambio): Cambio? {
        if (cambio !is Cambio.MarcarHecho) return cambio.sinTipoDeVehiculo()
        val unidad = cambio.hecho.unidadDistancia ?: return null
        // Sin la unidad, el servidor da los km por buenos en la que tenga ahora el aviso, que pudo cambiar desde que
        // se apuntó: hay que preguntársela y pasarlos a ella.
        val actual = api.aviso(token, cambio.avisoId).unidadDistancia
        val km = cambio.hecho.odometro?.let { EstadoAvisos.convertir(it, unidad, actual) }
        return cambio.copy(hecho = cambio.hecho.copy(odometro = km, unidadDistancia = null))
    }

    private suspend fun mandar(cambio: Cambio) {
        val p = cambio.peticion()
        api.llamar(p.metodo, p.ruta, token, p.cuerpo)
    }

    /** Baja todo: la cuenta, los vehículos y, de cada uno, registros, avisos y consumo. */
    private suspend fun bajarCopia() {
        val hoy = hoy()
        val cuenta = api.yo(token)
        val vehiculos = api.vehiculos(token)
        val registros = mutableListOf<Registro>()
        val avisos = mutableListOf<Aviso>()
        val consumos = mutableMapOf<String, Consumo>()
        for (v in vehiculos) {
            try {
                registros += api.registros(token, v.id)
                avisos += api.avisos(token, v.id, hoy)
                consumos[v.id] = api.consumo(token, v.id)
            } catch (e: FalloApi.Rechazado) {
                // Borrado o dejado de compartir mientras tanto: ya no sale en la próxima.
                if (e.codigo != 404) throw e
            }
        }
        val copia = Copia(cuenta, vehiculos, registros, avisos, consumos)
        guardar { it.copy(servidor = copia, sincronizadoEn = Instant.now(reloj)) }
    }

    /** El vehículo aún no está en el servidor (creado sin conexión y sin sincronizar): no se le puede poner foto. */
    class SinSubir : Exception("El vehículo aún no se ha guardado en el servidor. Prueba cuando haya conexión.")

    /**
     * Pone la foto del vehículo. Solo con conexión: no entra en la cola de cambios (una foto pesa y no tiene sentido
     * guardarla a medias). Si el vehículo se creó sin conexión, antes se sincroniza. Lanza el `FalloApi` si falla.
     */
    suspend fun ponerFoto(vehiculoId: String, jpeg: ByteArray) {
        asegurarEnServidor(vehiculoId)
        sinSincronizarAlaVez {
            val v = conSesion { api.ponerFoto(token, vehiculoId, jpeg) }
            cambiarFotoGuardada(vehiculoId, v.fotoUrl, v.fotoCambiadaEn)
        }
    }

    /** Quita la foto del vehículo (solo con conexión). */
    suspend fun quitarFoto(vehiculoId: String) {
        asegurarEnServidor(vehiculoId)
        sinSincronizarAlaVez {
            conSesion { api.quitarFoto(token, vehiculoId) }
            cambiarFotoGuardada(vehiculoId, null, null)
        }
    }

    /** Baja la foto de un vehículo por su ruta firmada; `null` si no tiene. */
    suspend fun bajarFoto(v: Vehiculo): ByteArray? = v.fotoUrl?.let { api.descargarArchivo(it) }

    private suspend fun asegurarEnServidor(vehiculoId: String) {
        if (estaEnServidor(vehiculoId)) return
        sincronizar()
        // Si ya había una en marcha, la llamada de arriba no espera: se espera a que termine (y se repita).
        cerrojoSincronizar.withLock {}
        if (!estaEnServidor(vehiculoId)) throw SinSubir()
    }

    /**
     * Cambia la foto sin que haya una sincronización a la vez: una descarga empezada antes traería la foto vieja y
     * pisaría la nueva al terminar. Lo que se pida sincronizar mientras tanto se hace al acabar.
     */
    private suspend fun sinSincronizarAlaVez(hacer: suspend () -> Unit) {
        try {
            cerrojoSincronizar.withLock { hacer() }
        } finally {
            if (otraVez) sincronizar()
        }
    }

    private suspend fun estaEnServidor(vehiculoId: String) = cerrojo.withLock {
        guardado.servidor.vehiculo(vehiculoId) != null
    }

    private suspend fun <T> conSesion(llamada: suspend () -> T): T {
        val tokenUsado = token
        return try {
            llamada()
        } catch (e: FalloApi.NoAutenticado) {
            if (token == tokenUsado) _vista.update { it.copy(sesionCaducada = true) }
            throw e
        }
    }

    private suspend fun cambiarFotoGuardada(vehiculoId: String, url: String?, cambiadaEn: String?) = guardar { g ->
        g.copy(
            servidor = g.servidor.copy(
                vehiculos = g.servidor.vehiculos.map {
                    if (it.id == vehiculoId) it.copy(fotoUrl = url, fotoCambiadaEn = cambiadaEn) else it
                },
            ),
        )
    }

    /**
     * Borra la cuenta en el servidor y, solo si el servidor lo confirma, todo lo del móvil (copia, cambios sin mandar y
     * lo que se apartó). Si falla (contraseña mala, sin conexión, sesión caducada…), lanza el `FalloApi` y no toca
     * nada del móvil. Después no se vuelve a escribir nada.
     */
    suspend fun borrarCuenta(contrasena: String, alBorrar: () -> Unit = {}) {
        api.borrarCuenta(token, contrasena)
        cerrojo.withLock {
            cerrado = true
            guardado = EstadoGuardado(servidorUrl = api.base.toString(), cuentaId = cuentaId)
            almacen.borrarTodo()
            _vista.value = Vista()
        }
        alBorrar()
    }

    /**
     * Cierra la sesión: primero borra la copia del móvil (y no vuelve a escribir nada), después avisa al servidor si
     * puede. Lo pendiente se pierde; la pantalla lo avisa antes.
     */
    suspend fun cerrarSesion(alBorrar: () -> Unit = {}) {
        cerrojo.withLock {
            cerrado = true
            guardado = EstadoGuardado(servidorUrl = api.base.toString(), cuentaId = cuentaId)
            // También lo apartado y el temporal: llevan los mismos datos.
            almacen.borrarTodo()
            _vista.value = Vista()
        }
        alBorrar()
        try {
            api.cerrarSesion(token)
        } catch (e: FalloApi) {
            // Sin conexión o ya caducada: la sesión caduca sola en el servidor.
        }
    }
}
