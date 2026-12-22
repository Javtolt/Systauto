package io.github.javtolt.systauto.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import systauto.nucleo.EstadoAvisos
import systauto.nucleo.Numeros
import systauto.nucleo.Registro
import systauto.nucleo.TiposRegistro
import systauto.nucleo.Tramo
import systauto.nucleo.Unidades
import systauto.nucleo.Vista
import java.time.LocalDate

/**
 * Ficha de un vehículo: el consumo en grande con los últimos tramos, lo próximo y los últimos apuntes. Abajo, fijos,
 * los dos botones de siempre: Repostar y Apuntar gasto.
 */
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
    var elegirTipo by rememberSaveable { mutableStateOf(false) }
    var subiendoFoto by remember { mutableStateOf(false) }
    val registros = datos.registrosDe(id)
    val hoy = LocalDate.now()
    val avisos = datos.avisosDe(id)
        .map { it to EstadoAvisos.estado(it, registros, hoy) }
        .sortedWith(compareBy({ it.second }, { it.first.proximaFecha }, { it.first.titulo }))

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Barra("", atras = acciones.nav::atras) {
                if (v.puedeEditar) {
                    IconButton(onClick = { acciones.nav.ir(Pantalla.EditarVehiculo(id)) }) {
                        Icon(Icons.Default.Edit, contentDescription = "Editar vehículo")
                    }
                    MenuFotoVehiculo(v, acciones) { subiendoFoto = it }
                }
            }
        },
        bottomBar = {
            if (v.puedeEditar) {
                Row(
                    Modifier
                        .background(MaterialTheme.colorScheme.background)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        onClick = { acciones.nav.ir(Pantalla.EditarRegistro(id, null, TiposRegistro.REPOSTAJE)) },
                        modifier = Modifier.weight(1f).height(52.dp),
                    ) { Text("Repostar") }
                    OutlinedButton(
                        onClick = { elegirTipo = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                        modifier = Modifier.weight(1f).height(52.dp),
                    ) { Text("Apuntar gasto") }
                }
            }
        },
    ) { relleno ->
        PullToRefreshBox(
            isRefreshing = vista.sincronizando,
            onRefresh = acciones::sincronizar,
            modifier = Modifier.padding(relleno).fillMaxSize(),
        ) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                item {
                    Row(
                        Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Punto(v.id)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            v.nombre,
                            style = MaterialTheme.typography.headlineLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        v.matricula?.takeIf { it.isNotBlank() }?.let {
                            Spacer(Modifier.width(10.dp))
                            Placa(it)
                        }
                    }
                }
                if (subiendoFoto) {
                    item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) }
                }
                item { LineaSincronizacion(vista) }
                item { Resumen(vista, id) }

                item {
                    Seccion("Próximo") {
                        if (v.puedeEditar) {
                            TextButton(onClick = { acciones.nav.ir(Pantalla.EditarAviso(id, null)) }) { Text("Añadir") }
                        }
                    }
                }
                item {
                    Tarjeta {
                        if (avisos.isEmpty()) {
                            Vacio("Sin avisos. Añade la ITV, el seguro o el próximo cambio de aceite.")
                        }
                        avisos.forEachIndexed { i, (a, estado) ->
                            if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            ListItem(
                                headlineContent = { Text(a.titulo) },
                                supportingContent = {
                                    // «Seguro · Seguro» no: el tipo solo si el título no lo dice ya.
                                    val tipo = nombreTipoAviso(a.tipo).takeIf { !it.equals(a.titulo, ignoreCase = true) }
                                    Text(listOfNotNull(tipo, cuando(a).ifEmpty { null }).joinToString(" · "))
                                },
                                trailingContent = { Text(nombreEstado(estado), color = colorEstado(estado)) },
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.clickable(enabled = v.puedeEditar) {
                                    acciones.nav.ir(Pantalla.EditarAviso(id, a.id))
                                },
                            )
                        }
                    }
                }

                item { Seccion("Últimos apuntes") }
                if (registros.isEmpty()) {
                    item { Tarjeta { Vacio("Aún no hay nada apuntado.") } }
                } else {
                    item {
                        Tarjeta {
                            registros.forEachIndexed { i, r ->
                                if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                                FilaRegistro(r, Modifier.clickable(enabled = v.puedeEditar) {
                                    acciones.nav.ir(Pantalla.EditarRegistro(id, r.id, r.tipo))
                                })
                            }
                        }
                    }
                }
            }
        }
    }

    if (elegirTipo) {
        ModalBottomSheet(onDismissRequest = { elegirTipo = false }) {
            Column(Modifier.padding(bottom = 24.dp)) {
                TiposRegistro.todos.filter { it != TiposRegistro.REPOSTAJE }.forEach { tipo ->
                    ListItem(
                        headlineContent = { Text(nombreTipoRegistro(tipo)) },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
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

/** Consumo medio en grande (en el color de acento), último tramo, km y barras de los seis últimos tramos. */
@Composable
private fun Resumen(vista: Vista, id: String) {
    val datos = vista.datos
    val v = datos.vehiculo(id) ?: return
    val km = datos.kmActuales(id)
    val consumo = datos.consumos[id]
    val media = consumo?.medias?.firstOrNull()
    val tramos = consumo?.tramos.orEmpty().filter { media == null || it.unidad == media.unidad }.takeLast(6)
    val ultimo = tramos.lastOrNull()
    Tarjeta {
        Column(Modifier.padding(16.dp)) {
            Text("Consumo medio", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    media?.let { textoConsumo(it.por100km) } ?: "—",
                    style = MaterialTheme.typography.displaySmall,
                    color = if (media != null) Systauto.estilo.acento else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (media != null) {
                    Text(
                        " " + unidadConsumo(media.unidad) + " km",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }
            if (media == null) {
                Text(
                    "Sale con dos repostajes llenando el depósito y apuntando los km.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Dato("Último tramo", ultimo?.let { textoConsumo(it.por100km) + " " + unidadConsumo(it.unidad) } ?: "—")
                    Spacer(Modifier.height(8.dp))
                    Dato("Cuentakilómetros", km?.let { Numeros.miles(it) + " " + Unidades.distancia(v.unidadDistancia) } ?: "—")
                }
                if (tramos.size > 1) Barras(tramos)
            }
        }
    }
}

/** Barras de los últimos tramos; la última, en el color de acento. */
@Composable
private fun Barras(tramos: List<Tramo>) {
    val maximo = tramos.maxOf { it.por100km }.takeIf { it > 0 } ?: return
    Row(
        Modifier.height(56.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        tramos.forEachIndexed { i, t ->
            val alto = (t.por100km / maximo).toFloat().coerceIn(0.15f, 1f)
            Box(
                Modifier
                    .width(10.dp)
                    .fillMaxHeight(alto)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (i == tramos.lastIndex) Systauto.estilo.acento else MaterialTheme.colorScheme.outline),
            )
        }
    }
}

@Composable
private fun Dato(titulo: String, valor: String) {
    Text(titulo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(valor, style = MaterialTheme.typography.titleMedium.cifra())
}

@Composable
fun Vacio(texto: String) {
    Text(
        texto,
        modifier = Modifier.fillMaxWidth().padding(20.dp),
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
            { Text(Numeros.importe(importe, r.moneda ?: "EUR"), style = MaterialTheme.typography.bodyLarge.cifra()) }
        } else {
            null
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier,
    )
}
