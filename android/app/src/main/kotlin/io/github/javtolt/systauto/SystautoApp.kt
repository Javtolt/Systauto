package io.github.javtolt.systauto

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import systauto.nucleo.AlmacenArchivo
import systauto.nucleo.ApiCliente
import systauto.nucleo.Cambio
import systauto.nucleo.Credenciales
import systauto.nucleo.Hecho
import systauto.nucleo.Repositorio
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

    private val archivo get() = File(app.filesDir, "copia.json")

    init {
        val servidor = guarda.servidor
        val token = guarda.token
        if (servidor != null && token != null) {
            runCatching { abrir(api(servidor), token) }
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

    private fun abrir(api: ApiCliente, token: String) {
        _repo.value = Repositorio(AlmacenArchivo(archivo), api, token)
    }

    /**
     * Entra (o crea la cuenta y entra). Si ya había datos de esta misma cuenta (sesión caducada), se conservan con lo
     * pendiente; si son de otra cuenta u otro servidor, se borran del móvil antes.
     */
    suspend fun entrar(servidor: String, email: String, contrasena: String, crearCuenta: Boolean) {
        val api = api(servidor)
        val credenciales = Credenciales(email.trim(), contrasena)
        if (crearCuenta) api.crearCuenta(credenciales)
        val sesion = api.iniciarSesion(credenciales)
        val cuenta = api.yo(sesion.token)
        val actual = _repo.value
        val mismaCuenta = actual != null && guarda.servidor == api.base.toString() &&
            actual.vista.value.datos.cuenta?.id.let { it == null || it == cuenta.id }
        if (actual != null && mismaCuenta) {
            actual.renovarSesion(sesion.token)
        } else {
            actual?.cerrarSesion() // borra la copia vieja antes de abrir la nueva
            abrir(api, sesion.token)
        }
        guarda.guardar(api.base.toString(), sesion.token)
        sincronizar()
    }

    fun sincronizar() {
        val r = _repo.value ?: return
        ambito.launch { r.sincronizar() }
    }

    fun cambiar(cambio: Cambio) {
        val r = _repo.value ?: return
        ambito.launch {
            r.apuntar(cambio)
            r.sincronizar()
        }
    }

    fun olvidarRechazados() {
        val r = _repo.value ?: return
        ambito.launch { r.olvidarRechazados() }
    }

    /** Necesita conexión. Lanza el fallo para enseñarlo en pantalla. */
    suspend fun marcarHecho(avisoId: String, hecho: Hecho) {
        _repo.value?.marcarHecho(avisoId, hecho)
    }

    /** Cierra la sesión y borra los datos del móvil (lo pendiente se pierde: la pantalla avisa antes). */
    fun salir() {
        val r = _repo.value ?: return
        guarda.olvidarToken()
        // La copia se borra antes de volver a la pantalla de entrar, para que una sesión nueva no la vea.
        ambito.launch {
            r.cerrarSesion { if (_repo.value === r) _repo.value = null }
        }
    }
}
