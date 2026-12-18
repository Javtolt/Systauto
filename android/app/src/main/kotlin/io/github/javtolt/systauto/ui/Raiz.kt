package io.github.javtolt.systauto.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.javtolt.systauto.Contenedor
import systauto.nucleo.Cambio
import systauto.nucleo.Vista

/** Pantallas de la app. Pocas y planas: inicio, un vehículo y los formularios. */
sealed interface Pantalla {
    data object Inicio : Pantalla
    data object Ajustes : Pantalla
    data class Vehiculo(val id: String) : Pantalla
    data class EditarVehiculo(val id: String?) : Pantalla
    data class EditarRegistro(val vehiculoId: String, val registroId: String?, val tipo: String) : Pantalla
    data class EditarAviso(val vehiculoId: String, val avisoId: String?) : Pantalla
}

/** Pila de pantallas; sobrevive al girar el móvil. */
class Navegacion : ViewModel() {
    val pila = mutableStateListOf<Pantalla>(Pantalla.Inicio)
    val actual get() = pila.last()

    fun ir(p: Pantalla) {
        pila.add(p)
    }

    fun atras() {
        if (pila.size > 1) pila.removeAt(pila.lastIndex)
    }

    /** Tras borrar un vehículo: vuelve al inicio. */
    fun alInicio() {
        pila.clear()
        pila.add(Pantalla.Inicio)
    }
}

/** Lo que necesita cada pantalla: los datos y las acciones. */
class Acciones(
    val contenedor: Contenedor,
    val nav: Navegacion,
) {
    fun cambiar(c: Cambio) = contenedor.cambiar(c)
    fun sincronizar() = contenedor.sincronizar()
}

@Composable
fun Raiz(contenedor: Contenedor) {
    val repo by contenedor.repo.collectAsStateWithLifecycle()
    val nav: Navegacion = viewModel()
    val r = repo
    if (r == null) {
        PantallaConectar(contenedor, reentrar = false)
        return
    }
    val vista: Vista by r.vista.collectAsStateWithLifecycle()
    if (vista.sesionCaducada) {
        PantallaConectar(contenedor, reentrar = true)
        return
    }
    val acciones = Acciones(contenedor, nav)
    BackHandler(enabled = nav.pila.size > 1) { nav.atras() }
    when (val p = nav.actual) {
        Pantalla.Inicio -> PantallaInicio(vista, acciones)
        Pantalla.Ajustes -> PantallaAjustes(vista, acciones)
        is Pantalla.Vehiculo -> PantallaVehiculo(p.id, vista, acciones)
        is Pantalla.EditarVehiculo -> FormVehiculo(p.id, vista, acciones)
        is Pantalla.EditarRegistro -> FormRegistro(p, vista, acciones)
        is Pantalla.EditarAviso -> FormAviso(p, vista, acciones)
    }
}
