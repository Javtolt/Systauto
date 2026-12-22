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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import systauto.nucleo.Cambio
import systauto.nucleo.DatosAviso
import systauto.nucleo.Hecho
import systauto.nucleo.Numeros
import systauto.nucleo.Repositorio
import systauto.nucleo.TiposAviso
import systauto.nucleo.Unidades
import systauto.nucleo.Vista
import java.time.LocalDate

/** Crear o cambiar un aviso, y marcarlo como hecho si se repite (también sin conexión). */
@Composable
fun FormAviso(p: Pantalla.EditarAviso, vista: Vista, acciones: Acciones) {
    val datos = vista.datos
    val v = datos.vehiculo(p.vehiculoId)
    if (v == null) {
        // Borrado (aquí o desde otro sitio): vuelve al inicio en vez de dejar la pantalla en blanco.
        LaunchedEffect(p.vehiculoId) { acciones.nav.alInicio() }
        return
    }
    val antes = p.avisoId?.let { id -> datos.avisos.firstOrNull { it.id == id } }
    if (p.avisoId != null && antes == null) {
        NoDisponible("Aviso", "Este aviso ya no existe: se ha borrado, quizá en otro dispositivo.", acciones.nav::atras)
        return
    }

    var tipo by rememberSaveable { mutableStateOf(antes?.tipo ?: p.sugerencia?.tipo ?: "mantenimiento") }
    var titulo by rememberSaveable { mutableStateOf(antes?.titulo ?: p.sugerencia?.titulo.orEmpty()) }
    var fecha by rememberSaveable { mutableStateOf(antes?.proximaFecha) }
    var km by rememberSaveable { mutableStateOf(antes?.proximoOdometro?.toString().orEmpty()) }
    var cadaMeses by rememberSaveable { mutableStateOf(antes?.cadaMeses?.toString().orEmpty()) }
    var cadaKm by rememberSaveable { mutableStateOf(antes?.cadaDistancia?.toString().orEmpty()) }
    var notas by rememberSaveable { mutableStateOf(antes?.notas.orEmpty()) }
    var errores by remember { mutableStateOf(mapOf<String, String>()) }
    var borrar by rememberSaveable { mutableStateOf(false) }
    var hecho by rememberSaveable { mutableStateOf(false) }
    val unidad = Unidades.distancia(antes?.unidadDistancia ?: v.unidadDistancia)

    fun guardar() {
        val e = mutableMapOf<String, String>()
        val tituloFinal = titulo.trim().ifEmpty { if (tipo == "mantenimiento" || tipo == "otro") "" else nombreTipoAviso(tipo) }
        if (tituloFinal.isEmpty()) e["titulo"] = "Pon qué toca (por ejemplo, «Cambio de aceite»)."
        if (tituloFinal.length > 200) e["titulo"] = "Hasta 200 caracteres."
        val kmNum = km.takeIf { it.isNotBlank() }?.let(Numeros::entero)
        if (km.isNotBlank() && (kmNum == null || kmNum > 10_000_000)) e["km"] = "Km no válidos."
        if (fecha == null && kmNum == null && e["km"] == null) e["km"] = "Pon una fecha, unos km o las dos cosas."
        val meses = cadaMeses.takeIf { it.isNotBlank() }?.toIntOrNull()
        if (cadaMeses.isNotBlank() && (meses == null || meses !in 1..240)) e["meses"] = "De 1 a 240 meses."
        if (meses != null && fecha == null) e["meses"] = "Para repetir por meses hace falta la próxima fecha."
        val cada = cadaKm.takeIf { it.isNotBlank() }?.let(Numeros::entero)
        if (cadaKm.isNotBlank() && (cada == null || cada !in 1..1_000_000)) e["cadaKm"] = "De 1 a 1.000.000."
        if (cada != null && kmNum == null) e["cadaKm"] = "Para repetir por km hacen falta los próximos km."
        if (notas.trim().length > 5000) e["notas"] = "Hasta 5.000 caracteres."
        errores = e
        if (e.isNotEmpty()) return
        val d = DatosAviso(
            tipo = tipo,
            titulo = tituloFinal,
            notas = notas.trim().ifEmpty { null },
            proximaFecha = fecha,
            proximoOdometro = kmNum,
            cadaMeses = meses,
            cadaDistancia = cada,
            unidadDistancia = antes?.unidadDistancia ?: v.unidadDistancia,
            antelacionDias = antes?.antelacionDias,
            antelacionDistancia = antes?.antelacionDistancia,
        )
        if (antes == null) {
            acciones.cambiar(Cambio.CrearAviso(v.id, d.copy(id = Repositorio.nuevoId()))) { acciones.nav.atras() }
        } else {
            acciones.cambiar(Cambio.CambiarAviso(antes.id, d)) { acciones.nav.atras() }
        }
    }

    Scaffold(
        topBar = {
            Barra(if (antes == null) "Nuevo aviso" else "Aviso", atras = acciones.nav::atras, subtitulo = v.nombre) {
                if (antes != null) {
                    IconButton(onClick = { borrar = true }) { Icon(Icons.Default.Delete, contentDescription = "Borrar") }
                }
            }
        },
    ) { relleno ->
        Column(
            Modifier.padding(relleno).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Opciones(TiposAviso.todos.map { it to nombreTipoAviso(it) }, tipo) { tipo = it }
            Campo(titulo, { titulo = it }, if (tipo == "mantenimiento") "Qué toca" else "Título (opcional)", error = errores["titulo"])
            Text("Cuándo toca: una fecha, unos km o lo que llegue antes.", style = MaterialTheme.typography.bodySmall)
            CampoFecha(fecha, { fecha = it }, "Fecha", opcional = true)
            Campo(km, { km = it }, "A los", teclado = KeyboardType.Number, sufijo = unidad, error = errores["km"])
            Text("Repetir (opcional)", style = MaterialTheme.typography.bodySmall)
            Campo(cadaMeses, { cadaMeses = it.filter(Char::isDigit).take(3) }, "Cada", teclado = KeyboardType.Number, sufijo = "meses", error = errores["meses"])
            Campo(cadaKm, { cadaKm = it }, "Cada", teclado = KeyboardType.Number, sufijo = unidad, error = errores["cadaKm"])
            Campo(notas, { notas = it }, "Notas", unaLinea = false, error = errores["notas"])
            Button(onClick = ::guardar, modifier = Modifier.padding(top = 8.dp)) { Text("Guardar") }
            if (antes != null && antes.seRepite) {
                OutlinedButton(onClick = { hecho = true }) { Text("Marcar como hecho") }
            }
        }
    }

    if (borrar && antes != null) {
        ConfirmarBorrado(
            "Se borra el aviso «${antes.titulo}».",
            alConfirmar = {
                borrar = false
                acciones.cambiar(Cambio.BorrarAviso(antes.id, antes.titulo)) { acciones.nav.atras() }
            },
            alCancelar = { borrar = false },
        )
    }

    if (hecho && antes != null) {
        var fechaHecho by rememberSaveable { mutableStateOf(LocalDate.now()) }
        // En la unidad del aviso (que puede no ser la del vehículo), como el servidor.
        var kmHecho by rememberSaveable { mutableStateOf(datos.kmDelAviso(antes)?.toString().orEmpty()) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { hecho = false },
            title = { Text("Marcar como hecho") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("El siguiente se calcula desde esta vez, con la repetición del aviso.")
                    CampoFecha(fechaHecho, { if (it != null) fechaHecho = it }, "Hecho el")
                    Campo(kmHecho, { kmHecho = it }, "A los", teclado = KeyboardType.Number, sufijo = unidad)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val kmNum = kmHecho.takeIf { it.isNotBlank() }?.let(Numeros::entero)
                    when {
                        kmHecho.isNotBlank() && (kmNum == null || kmNum > 9_000_000) -> error = "Km no válidos."
                        antes.cadaDistancia != null && kmNum == null -> error = "Este aviso se repite por km: escribe los km."
                        else -> {
                            hecho = false
                            acciones.cambiar(Cambio.MarcarHecho(antes.id, antes.titulo, Hecho(fechaHecho, kmNum, antes.unidadDistancia))) {
                                acciones.nav.atras()
                            }
                        }
                    }
                }) { Text("Hecho") }
            },
            dismissButton = { TextButton(onClick = { hecho = false }) { Text("Cancelar") } },
        )
    }
}
