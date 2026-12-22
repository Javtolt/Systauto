package io.github.javtolt.systauto

import android.app.Application
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import systauto.nucleo.AlmacenArchivo
import systauto.nucleo.ApiCliente
import systauto.nucleo.Cambio
import systauto.nucleo.CodigoQr
import systauto.nucleo.Credenciales
import systauto.nucleo.FalloApi
import systauto.nucleo.NuevaSesion
import systauto.nucleo.Repositorio
import systauto.nucleo.Vehiculo
import java.io.File

class SystautoApp : Application() {
    lateinit var contenedor: Contenedor
        private set

    override fun onCreate() {
        super.onCreate()
        contenedor = Contenedor(this)
    }
}

/**
 * Lo que vive mientras vive la app: la sesión guardada y los datos de esa sesión. Sincroniza al abrir la app, tras
 * cada cambio y cuando vuelve la conexión (por ejemplo, al llegar a casa o encender Tailscale).
 */
class Contenedor(private val app: Application) {
    private val guarda = GuardaSesion(app)
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _repo = MutableStateFlow<Repositorio?>(null)
    val repo: StateFlow<Repositorio?> = _repo.asStateFlow()

    /** Servidor de la última sesión, para no tener que escribirlo otra vez. */
    val servidorGuardado: String? get() = guarda.servidor

    /** Correo de la cuenta cuyos datos tiene el móvil (para volver a entrar con la misma tras caducar la sesión). */
    val emailGuardado: String? get() = _repo.value?.vista?.value?.datos?.cuenta?.email

    /** Al volver a entrar tras caducar la sesión se ha usado otra cuenta: no se toca nada de lo del móvil. */
    class OtraCuenta : Exception("Esa no es la cuenta de los datos de este móvil.")

    /** Lo que recuerda la pantalla entre una vez y otra. Nada de datos: solo un id y un «ya leído». */
    private val recuerdos = app.getSharedPreferences("pantalla", Application.MODE_PRIVATE)
    private val _elegido = MutableStateFlow(recuerdos.getString("elegido", null))

    /** El vehículo que se enseña en grande en el garaje. */
    val elegido: StateFlow<String?> = _elegido.asStateFlow()

    fun elegir(vehiculoId: String) {
        _elegido.value = vehiculoId
        recuerdos.edit().putString("elegido", vehiculoId).apply()
    }

    private val _piezasExplicadas = MutableStateFlow(recuerdos.getBoolean("piezas", false))

    /** Si ya se ha leído qué significan los dibujos de las piezas. */
    val piezasExplicadas: StateFlow<Boolean> = _piezasExplicadas.asStateFlow()

    fun piezasLeidas() {
        _piezasExplicadas.value = true
        recuerdos.edit().putBoolean("piezas", true).apply()
    }

    private fun olvidarElegido() {
        _elegido.value = null
        recuerdos.edit().remove("elegido").apply()
    }

    private val archivo get() = File(app.filesDir, "copia.json")

    init {
        // Fotos de la cámara que quedaran de una vez anterior (la app se cerró a mitad).
        Ocr.borrarFotosViejas(app)
        val servidor = guarda.servidor
        val token = guarda.token
        val cuentaId = guarda.cuentaId
        if (servidor != null && token != null && cuentaId != null) {
            // Una dirección guardada que ya no vale (no debería pasar) solo obliga a entrar otra vez.
            try {
                abrir(api(servidor), token, cuentaId)
            } catch (e: IllegalArgumentException) {
                guarda.olvidarToken()
            }
        }
        app.getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    sincronizar()
                }
            },
        )
    }

    private fun api(servidor: String) = ApiCliente(servidor, permitirHttp = BuildConfig.DEBUG)

    /** Abre los datos de una sesión. Si la copia guardada es de otra cuenta u otro servidor, el repositorio la borra. */
    private fun abrir(api: ApiCliente, token: String, cuentaId: String) {
        _repo.value = Repositorio(AlmacenArchivo(archivo), api, token, cuentaId)
    }

    /**
     * Entra (o crea la cuenta y entra). Si ya había datos de esta misma cuenta (sesión caducada), se conservan con lo
     * pendiente; si son de otra cuenta u otro servidor, se borran del móvil antes. Con `soloMismaCuenta` (volver a
     * entrar tras caducar la sesión), otra cuenta no vale: lanza `OtraCuenta` y no se borra nada.
     */
    suspend fun entrar(servidor: String, email: String, contrasena: String, crearCuenta: Boolean, soloMismaCuenta: Boolean = false) {
        val api = api(servidor)
        val credenciales = Credenciales(email.trim(), contrasena)
        if (crearCuenta) api.crearCuenta(credenciales)
        usarSesion(api, api.iniciarSesion(credenciales), soloMismaCuenta)
    }

    /** Entra con el QR de «Conectar un móvil» de la web. Lo demás, igual que con correo y contraseña. */
    suspend fun entrarConQr(qr: CodigoQr, soloMismaCuenta: Boolean) {
        val api = api(qr.servidor)
        // Antes de gastar el código: con otro servidor no puede ser la misma cuenta.
        if (soloMismaCuenta && guarda.servidor != api.base.toString()) throw OtraCuenta()
        usarSesion(api, api.canjearCodigo(qr.codigo), soloMismaCuenta)
    }

    private suspend fun usarSesion(api: ApiCliente, sesion: NuevaSesion, soloMismaCuenta: Boolean) {
        val cuenta = api.yo(sesion.token)
        val actual = _repo.value
        val mismaCuenta = actual != null && guarda.servidor == api.base.toString() && guarda.cuentaId == cuenta.id
        if (soloMismaCuenta && !mismaCuenta) {
            runCatching { api.cerrarSesion(sesion.token) }
            throw OtraCuenta()
        }
        // La sesión nueva se guarda antes de cambiar nada: si no se puede guardar, todo sigue como estaba.
        guarda.guardar(api.base.toString(), sesion.token, cuenta.id)
        if (actual != null && mismaCuenta) {
            actual.renovarSesion(sesion.token)
        } else {
            actual?.cerrarSesion() // borra la copia vieja antes de abrir la nueva
            abrir(api, sesion.token, cuenta.id)
        }
        sincronizar()
    }

    fun sincronizar() {
        val r = _repo.value ?: return
        ambito.launch { r.sincronizar() }
    }

    private val _fallo = MutableStateFlow<String?>(null)

    /** Un cambio que no se pudo guardar en el móvil, para avisar (el formulario se queda abierto). */
    val fallo: StateFlow<String?> = _fallo.asStateFlow()

    fun olvidarFallo() {
        _fallo.value = null
    }

    /**
     * Apunta un cambio. Solo cuando ya está escrito en el archivo se llama a `despues` (cerrar el formulario): si no
     * se puede guardar (por ejemplo, sin espacio), se avisa y no se da por hecho.
     */
    fun cambiar(cambio: Cambio, despues: () -> Unit) {
        val r = _repo.value ?: return
        ambito.launch {
            try {
                r.apuntar(cambio)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _fallo.value = "No se ha podido guardar en el móvil. ¿Queda espacio libre? El cambio no se ha apuntado."
                return@launch
            }
            despues()
            r.sincronizar()
        }
    }

    /**
     * Pone (con `uri`) o quita (sin ella) la foto del vehículo. Solo con conexión: devuelve `null` si ha ido bien o el
     * texto del fallo para enseñarlo.
     */
    suspend fun cambiarFoto(vehiculoId: String, uri: Uri?): String? {
        val r = _repo.value ?: return null
        return try {
            if (uri != null) {
                val jpeg = try {
                    FotosVehiculo.jpeg(app, uri)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    return "No se ha podido leer la foto."
                }
                r.ponerFoto(vehiculoId, jpeg)
            } else {
                r.quitarFoto(vehiculoId)
                FotosVehiculo.olvidar(app, vehiculoId)
            }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: FalloApi.SinConexion) {
            "No se llega al servidor. La foto solo se puede cambiar con conexión."
        } catch (e: FalloApi) {
            e.message
        } catch (e: Repositorio.SinSubir) {
            e.message
        } catch (e: Exception) {
            "No se ha podido guardar en el móvil."
        }
    }

    /** Foto del vehículo para la tarjeta: de la caché o, si no está, del servidor. `null` si no tiene o no se puede. */
    suspend fun foto(v: Vehiculo): Bitmap? {
        val cambiadaEn = v.fotoCambiadaEn ?: return null
        val r = _repo.value ?: return null
        val bytes = FotosVehiculo.leer(app, v.id, cambiadaEn) ?: try {
            r.bajarFoto(v)?.also { FotosVehiculo.guardar(app, v.id, cambiadaEn, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Sin conexión o dirección caducada: se ve sin foto y la próxima sincronización trae otra dirección.
            null
        } ?: return null
        return FotosVehiculo.imagen(bytes)
    }

    fun olvidarRechazados() {
        val r = _repo.value ?: return
        ambito.launch { r.olvidarRechazados() }
    }

    /**
     * Borra la cuenta en el servidor y, solo si el servidor lo confirma, todo lo de este móvil: copia, cambios sin
     * mandar, fotos temporales, dirección del servidor y sesión. Si falla, lanza el `FalloApi` y no toca nada.
     */
    suspend fun borrarCuenta(contrasena: String) {
        val r = _repo.value ?: return
        // En el ámbito de la app, no en el de la pantalla: si se sale de ella a mitad, el servidor puede haber borrado
        // ya la cuenta y lo del móvil tiene que borrarse igual.
        ambito.async {
            r.borrarCuenta(contrasena) {
                guarda.olvidarTodo()
                Ocr.borrarFotos(app)
                FotosVehiculo.olvidarTodas(app)
                olvidarElegido()
                if (_repo.value === r) _repo.value = null
            }
        }.await()
    }

    /** Cierra la sesión y borra los datos del móvil (lo pendiente se pierde: la pantalla avisa antes). */
    fun salir() {
        Ocr.borrarFotos(app)
        FotosVehiculo.olvidarTodas(app)
        olvidarElegido()
        val r = _repo.value ?: return
        guarda.olvidarToken()
        // La copia se borra antes de volver a la pantalla de entrar, para que una sesión nueva no la vea.
        ambito.launch {
            r.cerrarSesion { if (_repo.value === r) _repo.value = null }
        }
    }
}
