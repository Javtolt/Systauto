package io.github.javtolt.systauto.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import systauto.nucleo.Aviso
import systauto.nucleo.Copia
import systauto.nucleo.EstadoAviso
import systauto.nucleo.EstadoAvisos
import systauto.nucleo.Numeros
import systauto.nucleo.Unidades
import systauto.nucleo.Vehiculo
import systauto.nucleo.Vista
import java.time.LocalDate

/** Inicio: una tarjeta por vehículo con su consumo, su aviso más cercano y sus kilómetros. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaInicio(vista: Vista, acciones: Acciones) {
    val datos = vista.datos
    val hoy = LocalDate.now()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Barra("Vehículos") {
                IconButton(onClick = { acciones.nav.ir(Pantalla.Ajustes) }) {
                    Icon(Icons.Default.Settings, contentDescription = "Ajustes")
                }
                FilledIconButton(
                    onClick = { acciones.nav.ir(Pantalla.EditarVehiculo(null)) },
                    shape = CircleShape,
                    modifier = Modifier.padding(end = 8.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Añadir vehículo")
                }
            }
        },
    ) { relleno ->
        PullToRefreshBox(
            isRefreshing = vista.sincronizando,
            onRefresh = acciones::sincronizar,
            modifier = Modifier.padding(relleno).fillMaxSize(),
        ) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item { LineaSincronizacion(vista) }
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
                items(datos.vehiculos, key = { it.id }) { v ->
                    TarjetaVehiculo(v, datos, hoy, rememberFotoVehiculo(v, acciones)) { acciones.nav.ir(Pantalla.Vehiculo(v.id)) }
                }
            }
        }
    }
}

/**
 * Tarjeta de un vehículo. La foto es opcional: si la tiene, ocupa la franja de arriba; sin foto, la tarjeta empieza
 * por el nombre.
 */
@Composable
fun TarjetaVehiculo(v: Vehiculo, datos: Copia, hoy: LocalDate, foto: ImageBitmap? = null, alPulsar: () -> Unit) {
    val media = datos.consumos[v.id]?.medias?.firstOrNull()
    val km = datos.kmActuales(v.id)
    val avisos = datos.avisosDe(v.id)
    val proximo = avisoMasCercano(avisos, datos, hoy)
    Tarjeta(alPulsar = alPulsar) {
        if (foto != null) {
            Image(
                foto,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(140.dp),
            )
        }
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Punto(v.id)
                Spacer(Modifier.width(8.dp))
                Text(
                    v.nombre,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                v.matricula?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.width(8.dp))
                    Placa(it)
                }
            }
            val detalle = listOfNotNull(
                listOfNotNull(v.marca, v.modelo).joinToString(" ").ifBlank { null },
                if (v.permiso == "lectura") "solo lectura" else if (!v.esPropietario) "compartido" else null,
            ).joinToString(" · ")
            if (detalle.isNotEmpty()) {
                Text(detalle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (media != null) {
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 12.dp)) {
                    Text(textoConsumo(media.por100km), style = MaterialTheme.typography.displaySmall)
                    Text(
                        " " + unidadConsumo(media.unidad) + " km de media",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val (texto, color) = if (proximo == null) {
                // Sin nada apuntado no se sabe si está al día.
                (if (avisos.isEmpty()) "Sin avisos" else "Todo al día") to MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                val (aviso, estado) = proximo
                (aviso.titulo + " · " + cuando(aviso)) to colorEstado(estado)
            }
            Text(texto, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (km != null) {
                Text(
                    Numeros.miles(km) + " " + Unidades.distancia(v.unidadDistancia),
                    style = MaterialTheme.typography.bodyMedium.cifra(),
                )
            }
        }
    }
}

/** El aviso que vence o está cerca más urgente; null si todo está al día. */
fun avisoMasCercano(avisos: List<Aviso>, datos: Copia, hoy: LocalDate): Pair<Aviso, EstadoAviso>? =
    avisos.asSequence()
        .map { it to EstadoAvisos.estado(it, datos.registrosDe(it.vehiculoId), hoy) }
        .filter { it.second != EstadoAviso.AL_DIA }
        .sortedWith(compareBy({ it.second }, { it.first.proximaFecha }))
        .firstOrNull()

/** Cuándo toca un aviso: la fecha, los km o las dos cosas. */
fun cuando(a: Aviso): String = listOfNotNull(
    a.proximaFecha?.let(::textoFecha),
    a.proximoOdometro?.let { Numeros.miles(it) + " " + Unidades.distancia(a.unidadDistancia) },
).joinToString(" · ")
