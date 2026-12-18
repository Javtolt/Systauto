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
}

/** Lo que se guarda en el móvil: la última copia del servidor y la cola de cambios aún sin mandar. */
@Serializable
data class EstadoGuardado(
    val servidor: Copia = Copia(),
    val pendientes: List<Cambio> = emptyList(),
    /** Cambios que el servidor rechazó (y que por tanto no se guardaron), para enseñárselo al usuario. */
    val rechazados: List<String> = emptyList(),
    val sincronizadoEn: Instante? = null,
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

    private fun cargar(): EstadoGuardado {
        val texto = almacen.leer() ?: return EstadoGuardado()
        return runCatching { JsonLocal.decodeFromString<EstadoGuardado>(texto) }.getOrElse {
            almacen.apartar(texto)
            EstadoGuardado()
        }
    }

    private fun vistaDe(g: EstadoGuardado, anterior: Vista = Vista()) = anterior.copy(
        datos = g.pendientes.fold(g.servidor) { copia, cambio -> cambio.aplicar(copia) },
        pendientes = g.pendientes.size,
        rechazados = g.rechazados,
        sincronizadoEn = g.sincronizadoEn,
    )

    /** Cambia lo guardado, lo escribe en el archivo y actualiza la vista. */
    private suspend fun guardar(cambiar: (EstadoGuardado) -> EstadoGuardado) = cerrojo.withLock {
        if (cerrado) return@withLock
        guardado = cambiar(guardado)
        almacen.escribir(JsonLocal.encodeToString(guardado))
        _vista.update { vistaDe(guardado, it) }
    }

    fun hoy(): LocalDate = LocalDate.now(reloj)

    /** Apunta un cambio: se ve al momento y se manda en la próxima sincronización. */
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
        try {
            do {
                otraVez = false
                _vista.update { it.copy(sincronizando = true) }
                val bien = try {
                    mandarPendientes()
                    bajarCopia()
                    true
                } catch (e: FalloApi.NoAutenticado) {
                    _vista.update { it.copy(sesionCaducada = true) }
                    false
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Sin conexión, fallo del servidor o una respuesta que no se entiende: se reintenta luego.
                    _vista.update { it.copy(sinConexion = true) }
                    false
                }
                if (bien) _vista.update { it.copy(sinConexion = false) }
            } while (bien && otraVez)
        } finally {
            _vista.update { it.copy(sincronizando = false) }
            cerrojoSincronizar.unlock()
        }
    }

    /** Manda los cambios en orden. Si se corta (sin conexión), lanza el fallo y los que faltan siguen en la cola. */
    private suspend fun mandarPendientes() {
        while (true) {
            val cambio = cerrojo.withLock { guardado.pendientes.firstOrNull() } ?: return
            val p = cambio.peticion()
            val rechazo: String? = try {
                api.llamar(p.metodo, p.ruta, token, p.cuerpo)
                null
            } catch (e: FalloApi.Rechazado) {
                // Borrar algo que ya no está (o que ya no es tuyo) es como haberlo borrado.
                if (cambio.esBorrado && e.codigo == 404) null else "No se guardó ${cambio.descripcion}: ${e.message}"
            }
            // Hecho o rechazado (manda el servidor), sale de la cola. Se quita por identidad: delante no hay otro.
            guardar { g ->
                g.copy(
                    pendientes = if (g.pendientes.firstOrNull() === cambio) g.pendientes.drop(1) else g.pendientes - cambio,
                    rechazados = if (rechazo != null) (g.rechazados + rechazo).takeLast(20) else g.rechazados,
                )
            }
        }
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

    /**
     * Marca un aviso como hecho. Necesita conexión: el servidor calcula el siguiente y repetirlo lo adelantaría dos
     * veces. Antes manda lo pendiente (por si el aviso se creó sin conexión) y después baja la copia.
     */
    suspend fun marcarHecho(avisoId: String, hecho: Hecho) {
        cerrojoSincronizar.withLock {
            mandarPendientes()
            api.hecho(token, avisoId, hecho, hoy())
        }
        sincronizar()
    }

    /**
     * Cierra la sesión: primero borra la copia del móvil (y no vuelve a escribir nada), después avisa al servidor si
     * puede. Lo pendiente se pierde; la pantalla lo avisa antes.
     */
    suspend fun cerrarSesion(alBorrar: () -> Unit = {}) {
        cerrojo.withLock {
            cerrado = true
            guardado = EstadoGuardado()
            almacen.borrar()
            _vista.value = Vista()
        }
        alBorrar()
        runCatching { api.cerrarSesion(token) }
    }
}
