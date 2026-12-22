package io.github.javtolt.systauto.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import systauto.nucleo.Copia
import systauto.nucleo.EstadoAviso
import systauto.nucleo.GastoMes
import systauto.nucleo.IconoVehiculo
import systauto.nucleo.Numeros
import systauto.nucleo.Resto
import systauto.nucleo.ResumenConsumo
import systauto.nucleo.TiposVehiculo
import systauto.nucleo.Unidades
import systauto.nucleo.Vehiculo
import systauto.nucleo.Vista
import systauto.nucleo.gastoDelMes
import systauto.nucleo.restosDe
import systauto.nucleo.vehiculoMasUrgente
import java.time.LocalDate
import java.time.format.TextStyle

/**
 * El garaje: el vehículo elegido en grande, en un cuadro de instrumentos, y los demás en filas. Tocar una fila lo pone
 * en el cuadro; tocar el cuadro entra en el vehículo. Abajo, los botones de apuntar, siempre del vehículo elegido.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaInicio(vista: Vista, acciones: Acciones) {
    val datos = vista.datos
    val hoy = LocalDate.now()
    val guardado by acciones.contenedor.elegido.collectAsStateWithLifecycle()
    val elegido = guardado?.let(datos::vehiculo) ?: datos.vehiculoMasUrgente(hoy)
    val color by animateColorAsState(
        elegido?.let { colorVehiculo(it.id) } ?: MaterialTheme.colorScheme.background, tween(450), label = "fondo",
    )

    Scaffold(
        modifier = Modifier.fondoVehiculo(color),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = { Text("Garaje", style = MaterialTheme.typography.headlineLarge) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                actions = {
                    IconButton(onClick = { acciones.nav.ir(Pantalla.Ajustes) }) {
                        Icon(Icons.Default.Settings, contentDescription = "Ajustes", tint = MaterialTheme.colorScheme.onBackground)
                    }
                    FilledIconButton(
                        onClick = { acciones.nav.ir(Pantalla.EditarVehiculo(null)) },
                        shape = CircleShape,
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Añadir vehículo")
                    }
                },
            )
        },
        bottomBar = { if (elegido != null && elegido.puedeEditar) BotonesApuntar(elegido, acciones) },
    ) { relleno ->
        PullToRefreshBox(
            isRefreshing = vista.sincronizando,
            onRefresh = acciones::sincronizar,
            modifier = Modifier.padding(relleno).fillMaxSize(),
        ) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "sincronizacion") { LineaSincronizacion(vista) }
                if (elegido == null) {
                    item(key = "vacio") {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text(
                                if (vista.sincronizadoEn == null && vista.sincronizando) "Cargando…" else "Añade tu primer vehículo con el botón +.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    item(key = "cuadro") {
                        AnimatedContent(
                            elegido.id,
                            transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) },
                            label = "cuadro",
                        ) { id ->
                            datos.vehiculo(id)?.let { CuadroVehiculo(it, datos, hoy, acciones) }
                        }
                    }
                    val otros = datos.vehiculos.filter { it.id != elegido.id }
                    if (otros.isNotEmpty()) {
                        item(key = "otros") {
                            TarjetaGaraje {
                                otros.forEachIndexed { i, v ->
                                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    FilaVehiculo(v, datos, hoy, rememberFotoVehiculo(v, acciones)) { acciones.contenedor.elegir(v.id) }
                                }
                            }
                        }
                    }
                    item(key = "gasto") { GastoDelMes(datos, hoy) }
                }
            }
        }
    }
}

/** Tarjeta algo transparente, para que se note el color del fondo. */
@Composable
private fun TarjetaGaraje(contenido: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = .86f)),
        content = contenido,
    )
}

@Composable
private fun CuadroVehiculo(v: Vehiculo, datos: Copia, hoy: LocalDate, acciones: Acciones) {
    val restos = datos.restosDe(v.id, hoy)
    val consumo = ResumenConsumo.de(datos.consumos[v.id]).takeIf { TiposVehiculo.reposta(v.tipo) }
    val abrir = { acciones.contenedor.elegir(v.id); acciones.nav.ir(Pantalla.Vehiculo(v.id)) }
    PanelOscuro(alPulsar = abrir) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    v.nombre,
                    color = Cuadro.texto,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                v.matricula?.takeIf { it.isNotBlank() }?.let { Placa(it, Modifier.padding(start = 10.dp), Cuadro.texto) }
            }
            Spacer(Modifier.height(12.dp))

            // En el centro, el consumo; lo que no reposta enseña ahí su aviso más urgente.
            val enGrande = restos.firstOrNull().takeIf { !TiposVehiculo.reposta(v.tipo) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(138.dp), contentAlignment = Alignment.Center) {
                    val icono = IconoVehiculo.de(v.tipo)
                    when {
                        enGrande != null -> DibujoPieza(enGrande, 96.dp)
                        !TiposVehiculo.reposta(v.tipo) && icono != null ->
                            DibujoVehiculo(icono, 116.dp, Cuadro.texto, Modifier.padding(vertical = 8.dp))
                        else -> Column {
                            AgujaConsumo(consumo)
                            if (consumo != null) EscalaAguja(consumo.escala)
                        }
                    }
                }
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    when {
                        enGrande != null -> {
                            Text("Lo próximo", color = Cuadro.gris, style = MaterialTheme.typography.bodySmall)
                            Text(
                                enGrande.aviso.titulo,
                                color = Cuadro.texto,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(enGrande.plazo.texto, color = colorEnCuadro(enGrande.estado), style = MaterialTheme.typography.titleMedium)
                        }
                        restos.isEmpty() && consumo == null -> {
                            Text("¿Qué le toca?", color = Cuadro.texto, style = MaterialTheme.typography.titleLarge)
                            Text("Pon una fecha o unos km y te avisa.", color = Cuadro.gris, style = MaterialTheme.typography.bodySmall)
                        }
                        consumo == null -> {
                            Text("Sin consumo aún", color = Cuadro.texto, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Sale con dos repostajes llenando el depósito y apuntando los km.",
                                color = Cuadro.gris,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        else -> UltimoDeposito(consumo)
                    }
                }
            }

            val pequenos = (if (enGrande != null) restos.drop(1) else restos).take(3)
            if (pequenos.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(top = 12.dp), color = Cuadro.borde)
                Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pequenos.forEach { r -> AvisoPequeno(r, Modifier.weight(1f)) }
                    repeat(3 - pequenos.size) { Spacer(Modifier.weight(1f)) }
                }
                HorizontalDivider(color = Cuadro.borde)
            } else if (restos.isEmpty() && v.puedeEditar) {
                BotonesSugerencia(v, acciones, Modifier.padding(top = 14.dp))
            }

            Row(Modifier.padding(top = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                val km = datos.kmActuales(v.id)
                Box(Modifier.weight(1f)) {
                    if (km != null) {
                        Rodillos(km, Unidades.distancia(v.unidadDistancia))
                    } else {
                        Text("Sin km apuntados", color = Cuadro.gris, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row(
                    Modifier.clip(CircleShape).background(Cuadro.boton).padding(start = 13.dp, end = 5.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Abrir", color = Cuadro.texto, style = MaterialTheme.typography.labelLarge)
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = Cuadro.texto,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/** Principio y final de la escala, bajo la aguja. */
@Composable
fun EscalaAguja(final: Int) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("0", color = Cuadro.gris, fontSize = 11.sp)
        Text("$final", color = Cuadro.gris, fontSize = 11.sp)
    }
}

@Composable
private fun UltimoDeposito(c: ResumenConsumo) {
    Text(if (c.unidad == "kwh") "Última carga" else "Último depósito", color = Cuadro.gris, style = MaterialTheme.typography.bodySmall)
    Text(
        textoConsumo(c.ultimo),
        color = Cuadro.texto,
        fontSize = 40.sp,
        lineHeight = 44.sp,
        letterSpacing = (-1).sp,
        style = MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.ExtraBold,
    )
    Text(unidadConsumo(c.unidad) + " km", color = Cuadro.gris, style = MaterialTheme.typography.bodySmall)
    c.media?.let {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(Cuadro.texto))
            Text(
                "media " + textoConsumo(it),
                color = Cuadro.gris,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

@Composable
private fun AvisoPequeno(r: Resto, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        DibujoPieza(r, 36.dp)
        Column(Modifier.padding(start = 7.dp)) {
            Text(
                nombreCorto(r),
                color = Cuadro.texto,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                r.plazo.texto.removePrefix("en "),
                color = colorEnCuadro(r.estado),
                fontSize = 12.sp,
                lineHeight = 15.sp,
                letterSpacing = 0.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FilaVehiculo(v: Vehiculo, datos: Copia, hoy: LocalDate, foto: ImageBitmap?, alPulsar: () -> Unit) {
    val primero = datos.restosDe(v.id, hoy).firstOrNull()
    val km = datos.kmActuales(v.id)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Ver en grande", onClick = alPulsar)
            .padding(start = 10.dp, end = 16.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MiniVehiculo(v, foto)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(v.nombre, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detalle = listOfNotNull(
                km?.let { Numeros.miles(it) + " " + Unidades.distancia(v.unidadDistancia) },
                if (v.permiso == "lectura") "solo lectura" else if (!v.esPropietario) "compartido" else null,
            ).joinToString(" · ")
            if (detalle.isNotEmpty()) {
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        Column(Modifier.width(112.dp), horizontalAlignment = Alignment.End) {
            val color = colorEstado(primero?.estado ?: EstadoAviso.AL_DIA)
            Text(
                primero?.let(::nombreCorto) ?: "Sin avisos",
                color = color,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (primero != null) Text(primero.plazo.texto, color = color, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
    }
}

/** Lo gastado este mes entre todos los vehículos: un total por moneda, sin sumar nunca monedas distintas. */
@Composable
private fun GastoDelMes(datos: Copia, hoy: LocalDate) {
    val gastos = datos.gastoDelMes(hoy).ifEmpty { listOf(GastoMes(datos.cuenta?.moneda ?: "EUR", 0, 0, 0)) }
    TarjetaGaraje {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            gastos.forEachIndexed { i, g ->
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            if (i == 0) {
                                Text(
                                    hoy.month.getDisplayName(TextStyle.FULL, LocalConfiguration.current.locales[0]).replaceFirstChar { it.uppercase() },
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                if (datos.vehiculos.size > 1) {
                                    Text(
                                        "todos los vehículos",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        Text(Numeros.importe(g.total, g.moneda), style = MaterialTheme.typography.headlineSmall.cifra())
                    }
                    RepartoGasto(g)
                }
            }
        }
    }
}

@Composable
private fun RepartoGasto(g: GastoMes) {
    val partes = listOf(
        Triple("Mantenimiento", g.mantenimiento, Systauto.estilo.acento),
        Triple("Combustible", g.combustible, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f)),
        Triple("Otros", g.otros, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .3f)),
    ).filter { it.second > 0 }
    if (partes.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        partes.forEach { (_, centimos, color) ->
            Box(Modifier.weight(centimos.toFloat()).height(8.dp).clip(CircleShape).background(color))
        }
    }
    Column(Modifier.padding(top = 6.dp)) {
        partes.forEach { (nombre, centimos, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(color))
                Text(
                    nombre,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(start = 7.dp),
                )
                Text(
                    Numeros.importe(centimos, g.moneda),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
