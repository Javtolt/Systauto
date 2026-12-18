package io.github.javtolt.systauto.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import systauto.nucleo.EstadoAvisos
import systauto.nucleo.Numeros
import systauto.nucleo.Registro
import systauto.nucleo.TiposRegistro
import systauto.nucleo.Unidades
import systauto.nucleo.Vista
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** Un vehículo: resumen arriba y, debajo, sus registros o sus avisos. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaVehiculo(id: String, vista: Vista, acciones: Acciones) {
    val datos = vista.datos
    val v = datos.vehiculo(id)
    if (v == null) {
        // Borrado (aquí o desde otro sitio): vuelve atrás.
        LaunchedEffect(id) { acciones.nav.alInicio() }
        return
    }
    var pestana by rememberSaveable { mutableIntStateOf(0) }
    var elegirTipo by rememberSaveable { mutableStateOf(false) }
    val registros = datos.registrosDe(id)
    val hoy = LocalDate.now()
    val avisos = datos.avisosDe(id)
        .map { it to EstadoAvisos.estado(it, registros, hoy) }
        .sortedWith(compareBy({ it.second }, { it.first.proximaFecha }, { it.first.titulo }))

    Scaffold(
        topBar = {
            Barra(v.nombre, atras = acciones.nav::atras) {
                if (v.puedeEditar) {
                    IconButton(onClick = { acciones.nav.ir(Pantalla.EditarVehiculo(id)) }) {
                        Icon(Icons.Default.Edit, contentDescription = "Editar vehículo")
                    }
                }
            }
        },
        floatingActionButton = {
            if (v.puedeEditar) {
                FloatingActionButton(onClick = {
                    if (pestana == 0) elegirTipo = true else acciones.nav.ir(Pantalla.EditarAviso(id, null))
                }) {
                    Icon(Icons.Default.Add, contentDescription = if (pestana == 0) "Apuntar" else "Nuevo aviso")
                }
            }
        },
    ) { relleno ->
        PullToRefreshBox(
            isRefreshing = vista.sincronizando,
            onRefresh = acciones::sincronizar,
            modifier = Modifier.padding(relleno).fillMaxSize(),
        ) {
            LazyColumn(Modifier.fillMaxSize()) {
                item { LineaSincronizacion(vista) }
                item { Resumen(vista, id) }
                item {
                    Segmentos(
                        listOf("Registros", "Avisos"),
                        pestana,
                        { pestana = it },
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                if (pestana == 0) {
                    if (registros.isEmpty()) item { Vacio("Aún no hay nada apuntado.") }
                    items(registros, key = { it.id }) { r ->
                        FilaRegistro(r, Modifier.clickable(enabled = v.puedeEditar) {
                            acciones.nav.ir(Pantalla.EditarRegistro(id, r.id, r.tipo))
                        })
                    }
                } else {
                    if (avisos.isEmpty()) item { Vacio("Sin avisos. Añade la ITV, el seguro o el próximo cambio de aceite.") }
                    items(avisos, key = { it.first.id }) { (a, estado) ->
                        ListItem(
                            headlineContent = { Text(a.titulo) },
                            supportingContent = {
                                Text(
                                    listOfNotNull(
                                        nombreTipoAviso(a.tipo),
                                        a.proximaFecha?.let(::textoFecha),
                                        a.proximoOdometro?.let { Numeros.miles(it) + " " + Unidades.distancia(a.unidadDistancia) },
                                    ).joinToString(" · "),
                                )
                            },
                            trailingContent = { Text(nombreEstado(estado), color = colorEstado(estado)) },
                            modifier = Modifier.clickable(enabled = v.puedeEditar) {
                                acciones.nav.ir(Pantalla.EditarAviso(id, a.id))
                            },
                        )
                    }
                }
            }
        }
    }

    if (elegirTipo) {
        ModalBottomSheet(onDismissRequest = { elegirTipo = false }) {
            Column(Modifier.padding(bottom = 24.dp)) {
                TiposRegistro.todos.forEach { tipo ->
                    ListItem(
                        headlineContent = { Text(nombreTipoRegistro(tipo)) },
                        modifier = Modifier.clickable {
                            elegirTipo = false
                            acciones.nav.ir(Pantalla.EditarRegistro(id, null, tipo))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun Resumen(vista: Vista, id: String) {
    val datos = vista.datos
    val v = datos.vehiculo(id) ?: return
    val km = datos.kmActuales(id)
    val media = datos.consumos[id]?.medias?.firstOrNull()
    val ultimo = datos.consumos[id]?.tramos?.lastOrNull()
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Dato("Kilómetros", km?.let { Numeros.miles(it) + " " + Unidades.distancia(v.unidadDistancia) } ?: "—", Modifier.weight(1f))
        Dato(
            "Consumo medio",
            media?.let { decimal(it.por100km) + " " + unidadConsumo(it.unidad) } ?: "—",
            Modifier.weight(1f),
        )
        Dato(
            "Último tramo",
            ultimo?.let { decimal(it.por100km) + " " + unidadConsumo(it.unidad) } ?: "—",
            Modifier.weight(1f),
        )
    }
}

private fun unidadConsumo(u: String) = if (u == "kwh") "kWh/100" else "l/100"

/** Un consumo con un decimal y coma: es una medida, no dinero. */
private fun decimal(x: Double) = BigDecimal(x).setScale(1, RoundingMode.HALF_UP).toPlainString().replace('.', ',')

@Composable
private fun Dato(titulo: String, valor: String, modifier: Modifier) {
    Column(modifier) {
        Text(titulo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun Vacio(texto: String) {
    Text(
        texto,
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun FilaRegistro(r: Registro, modifier: Modifier) {
    val titulo = r.titulo ?: nombreTipoRegistro(r.tipo)
    val detalle = listOfNotNull(
        textoFecha(r.fecha),
        r.odometro?.let { Numeros.miles(it) + " " + Unidades.distancia(r.unidadDistancia) },
        r.cantidadMilesimas?.let { Numeros.textoMilesimas(it) + " " + Unidades.cantidad(r.unidadCantidad) },
        if (r.tipo == TiposRegistro.REPOSTAJE && r.depositoLleno == true) "lleno" else null,
    ).joinToString(" · ")
    val importe = r.importeCentimos
    ListItem(
        headlineContent = { Text(titulo) },
        supportingContent = { Text(detalle) },
        trailingContent = if (importe != null) {
            { Text(Numeros.importe(importe, r.moneda ?: "EUR")) }
        } else {
            null
        },
        modifier = modifier,
    )
}
