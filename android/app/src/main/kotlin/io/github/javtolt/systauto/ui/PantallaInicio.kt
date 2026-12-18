package io.github.javtolt.systauto.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import systauto.nucleo.EstadoAviso
import systauto.nucleo.EstadoAvisos
import systauto.nucleo.Numeros
import systauto.nucleo.Unidades
import systauto.nucleo.Vista

/** Inicio: lo que toca pronto (si hay algo) y tus vehículos. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaInicio(vista: Vista, acciones: Acciones) {
    val datos = vista.datos
    val hoy = java.time.LocalDate.now()
    val avisos = datos.avisos
        .map { it to EstadoAvisos.estado(it, datos.registrosDe(it.vehiculoId), hoy) }
        .filter { it.second != EstadoAviso.AL_DIA }
        .sortedWith(compareBy({ it.second }, { it.first.proximaFecha }))

    Scaffold(
        topBar = {
            Barra("Systauto") {
                IconButton(onClick = { acciones.nav.ir(Pantalla.Ajustes) }) {
                    Icon(Icons.Default.Settings, contentDescription = "Ajustes")
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { acciones.nav.ir(Pantalla.EditarVehiculo(null)) }) {
                Icon(Icons.Default.Add, contentDescription = "Añadir vehículo")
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
                if (avisos.isNotEmpty()) {
                    item { Seccion("Toca pronto") }
                    items(avisos, key = { "a" + it.first.id }) { (aviso, estado) ->
                        val v = datos.vehiculo(aviso.vehiculoId)
                        ListItem(
                            headlineContent = { Text(aviso.titulo) },
                            supportingContent = {
                                Text(
                                    listOfNotNull(
                                        v?.nombre,
                                        aviso.proximaFecha?.let(::textoFecha),
                                        aviso.proximoOdometro?.let { Numeros.miles(it) + " " + Unidades.distancia(aviso.unidadDistancia) },
                                    ).joinToString(" · "),
                                )
                            },
                            trailingContent = { Text(nombreEstado(estado), color = colorEstado(estado)) },
                            modifier = Modifier.clickable {
                                if (v?.puedeEditar == true) {
                                    acciones.nav.ir(Pantalla.EditarAviso(aviso.vehiculoId, aviso.id))
                                } else if (v != null) {
                                    acciones.nav.ir(Pantalla.Vehiculo(v.id))
                                }
                            },
                        )
                    }
                }
                item { Seccion("Vehículos") }
                if (datos.vehiculos.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text(
                                if (vista.sincronizadoEn == null && vista.sincronizando) "Cargando…" else "Añade tu primer vehículo con el botón +.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                items(datos.vehiculos, key = { "v" + it.id }) { v ->
                    val km = datos.kmActuales(v.id)
                    ListItem(
                        headlineContent = { Text(v.nombre) },
                        supportingContent = {
                            val detalle = listOfNotNull(
                                listOfNotNull(v.marca, v.modelo).joinToString(" ").ifBlank { null },
                                km?.let { Numeros.miles(it) + " " + Unidades.distancia(v.unidadDistancia) },
                                if (v.permiso == "lectura") "solo lectura" else if (!v.esPropietario) "compartido" else null,
                            ).joinToString(" · ")
                            if (detalle.isNotEmpty()) Text(detalle)
                        },
                        modifier = Modifier.clickable { acciones.nav.ir(Pantalla.Vehiculo(v.id)) },
                    )
                }
            }
        }
    }
}

@Composable
fun Seccion(titulo: String) {
    Text(
        titulo,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}
