package io.github.javtolt.systauto.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import systauto.nucleo.Cambio
import systauto.nucleo.DatosVehiculo
import systauto.nucleo.Repositorio
import systauto.nucleo.Vista
import java.time.LocalDate

/** Crear o cambiar un vehículo. Solo el nombre es obligatorio. */
@Composable
fun FormVehiculo(id: String?, vista: Vista, acciones: Acciones) {
    val antes = id?.let { vista.datos.vehiculo(it) }
    if (id != null && antes == null) {
        NoDisponible("Vehículo", "Este vehículo ya no existe: se ha borrado, quizá en otro dispositivo.", acciones.nav::atras)
        return
    }
    var nombre by rememberSaveable { mutableStateOf(antes?.nombre.orEmpty()) }
    var marca by rememberSaveable { mutableStateOf(antes?.marca.orEmpty()) }
    var modelo by rememberSaveable { mutableStateOf(antes?.modelo.orEmpty()) }
    var anio by rememberSaveable { mutableStateOf(antes?.anio?.toString().orEmpty()) }
    var combustible by rememberSaveable { mutableStateOf(antes?.combustible) }
    var millas by rememberSaveable { mutableStateOf(antes?.unidadDistancia == "mi") }
    var matricula by rememberSaveable { mutableStateOf(antes?.matricula.orEmpty()) }
    var bastidor by rememberSaveable { mutableStateOf(antes?.bastidor.orEmpty()) }
    var errores by remember { mutableStateOf(mapOf<String, String>()) }
    var borrar by rememberSaveable { mutableStateOf(false) }

    fun guardar() {
        val e = mutableMapOf<String, String>()
        if (nombre.isBlank()) e["nombre"] = "Ponle un nombre (por ejemplo, «Coche de diario»)."
        if (nombre.trim().length > 100) e["nombre"] = "Hasta 100 caracteres."
        val anioNum = anio.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
        if (anio.isNotBlank() && (anioNum == null || anioNum !in 1886..LocalDate.now().year + 2)) e["anio"] = "Año no válido."
        if (marca.trim().length > 100) e["marca"] = "Hasta 100 caracteres."
        if (modelo.trim().length > 100) e["modelo"] = "Hasta 100 caracteres."
        // En mayúsculas, como las guarda el servidor (alguna letra crece al pasarla).
        if (matricula.trim().uppercase().length > 20) e["matricula"] = "Hasta 20 caracteres."
        if (bastidor.trim().uppercase().length > 32) e["bastidor"] = "Hasta 32 caracteres."
        errores = e
        if (e.isNotEmpty()) return
        val datos = DatosVehiculo(
            nombre = nombre.trim(),
            marca = marca.trim().ifEmpty { null },
            modelo = modelo.trim().ifEmpty { null },
            anio = anioNum,
            combustible = combustible,
            unidadDistancia = if (millas) "mi" else "km",
            matricula = matricula.trim().ifEmpty { null },
            bastidor = bastidor.trim().ifEmpty { null },
        )
        if (antes == null) {
            acciones.cambiar(Cambio.CrearVehiculo(datos.copy(id = Repositorio.nuevoId()))) { acciones.nav.atras() }
        } else {
            acciones.cambiar(Cambio.CambiarVehiculo(antes.id, datos)) { acciones.nav.atras() }
        }
    }

    Scaffold(
        topBar = {
            Barra(if (antes == null) "Nuevo vehículo" else "Editar vehículo", atras = acciones.nav::atras) {
                if (antes?.esPropietario == true) {
                    IconButton(onClick = { borrar = true }) { Icon(Icons.Default.Delete, contentDescription = "Borrar") }
                }
            }
        },
    ) { relleno ->
        Column(
            Modifier.padding(relleno).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Campo(nombre, { nombre = it }, "Nombre", error = errores["nombre"])
            Campo(marca, { marca = it }, "Marca", error = errores["marca"])
            Campo(modelo, { modelo = it }, "Modelo", error = errores["modelo"])
            Campo(anio, { anio = it.filter(Char::isDigit).take(4) }, "Año", teclado = KeyboardType.Number, error = errores["anio"])
            Text("Combustible")
            Opciones(combustibles, combustible) { combustible = if (combustible == it) null else it }
            Segmentos(listOf("Kilómetros", "Millas"), if (millas) 1 else 0, { millas = it == 1 })
            Campo(matricula, { matricula = it }, "Matrícula", error = errores["matricula"])
            Campo(bastidor, { bastidor = it }, "Bastidor", error = errores["bastidor"])
            Button(onClick = ::guardar, modifier = Modifier.padding(top = 8.dp)) { Text("Guardar") }
        }
    }

    if (borrar && antes != null) {
        ConfirmarBorrado(
            "Se borra «${antes.nombre}» con todos sus registros y avisos, también para quien lo comparta contigo.",
            alConfirmar = {
                borrar = false
                acciones.cambiar(Cambio.BorrarVehiculo(antes.id, antes.nombre)) { acciones.nav.alInicio() }
            },
            alCancelar = { borrar = false },
        )
    }
}
