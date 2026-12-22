package io.github.javtolt.systauto.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import systauto.nucleo.Numeros
import systauto.nucleo.Registro
import systauto.nucleo.Resto
import systauto.nucleo.ResumenConsumo
import systauto.nucleo.TiposRegistro
import systauto.nucleo.TiposVehiculo
import systauto.nucleo.Unidades
import systauto.nucleo.Vehiculo
import systauto.nucleo.Vista
import systauto.nucleo.restosDe
import java.time.LocalDate

/**
 * El vehículo por dentro: su foto de fondo, el combustible con su aguja y su gráfica, y cada aviso con su pieza.
 * Debajo, los últimos apuntes. Abajo, fijos, los mismos botones de apuntar que en el garaje.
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
    var subiendoFoto by remember { mutableStateOf(false) }
    val registros = datos.registrosDe(id)
    val restos = datos.restosDe(id, LocalDate.now())
    val foto = rememberFotoVehiculo(v, acciones)
    val lista = rememberLazyListState()

    Box(Modifier.fondoVehiculo(colorVehiculo(id))) {
        if (foto != null) {
            Image(
                foto,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ALTO_FOTO.dp)
                    .graphicsLayer {
                        // Sube con la lista y se funde con el fondo por abajo.
                        translationY = if (lista.firstVisibleItemIndex == 0) -lista.firstVisibleItemScrollOffset.toFloat() else -size.height
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        drawRect(Brush.verticalGradient(.45f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                    },
            )
        }
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                TopAppBar(
                    title = {},
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                    navigationIcon = {
                        Redondo {
                            IconButton(onClick = acciones.nav::atras) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás")
                            }
                        }
                    },
                    actions = { if (v.puedeEditar) Redondo { MenuVehiculo(v, acciones) { subiendoFoto = it } } },
                )
            },
            bottomBar = { if (v.puedeEditar) BotonesApuntar(v, acciones) },
        ) { relleno ->
            PullToRefreshBox(
                isRefreshing = vista.sincronizando,
                onRefresh = acciones::sincronizar,
                modifier = Modifier.padding(relleno).fillMaxSize(),
            ) {
                LazyColumn(Modifier.fillMaxSize(), state = lista, contentPadding = PaddingValues(bottom = 20.dp)) {
                    item(key = "cabecera") {
                        Column(Modifier.padding(top = if (foto != null) 76.dp else 0.dp)) {
                            Cabecera(v, datos.kmActuales(id))
                            if (subiendoFoto) {
                                LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp))
                            }
                            LineaSincronizacion(vista)
                        }
                    }
                    if (TiposVehiculo.reposta(v.tipo)) {
                        item(key = "combustible") {
                            Combustible(v, ResumenConsumo.de(datos.consumos[id]), Modifier.padding(horizontal = 16.dp, vertical = 5.dp))
                        }
                    }
                    item(key = "piezas") { Piezas(v, restos, acciones) }
                    item(key = "apuntes") { Seccion("Últimos apuntes") }
                    item(key = "registros") {
                        Tarjeta {
                            if (registros.isEmpty()) Vacio("Aún no hay nada apuntado.")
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
}

private const val ALTO_FOTO = 280

/** Fondo redondo para que los botones se lean encima de la foto. */
@Composable
private fun Redondo(contenido: @Composable () -> Unit) {
    Box(
        Modifier.padding(horizontal = 8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background.copy(alpha = .55f)),
    ) { contenido() }
}

@Composable
private fun Cabecera(v: Vehiculo, km: Long?) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(v.nombre, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val detalle = listOfNotNull(
                km?.let { Numeros.miles(it) + " " + Unidades.distancia(v.unidadDistancia) },
                listOfNotNull(v.marca, v.modelo).joinToString(" ").ifBlank { null },
                if (v.permiso == "lectura") "solo lectura" else if (!v.esPropietario) "compartido" else null,
            ).joinToString(" · ")
            if (detalle.isNotEmpty()) Text(detalle, style = MaterialTheme.typography.titleSmall)
        }
        v.matricula?.takeIf { it.isNotBlank() }?.let { Placa(it, Modifier.padding(start = 10.dp)) }
    }
}

/** La aguja con el último depósito y las barras de los últimos siete. */
@Composable
private fun Combustible(v: Vehiculo, c: ResumenConsumo?, modifier: Modifier) {
    PanelOscuro(modifier) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            val electrico = c?.unidad == "kwh" || (c == null && v.combustible == "electrico")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Linea(IconoLinea.SURTIDOR, 18.dp, Cuadro.texto)
                Text(
                    if (electrico) "Electricidad" else "Combustible",
                    color = Cuadro.texto,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 7.dp),
                )
            }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.width(138.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    AgujaConsumo(c)
                    if (c != null) {
                        EscalaAguja(c.escala)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(textoConsumo(c.ultimo), color = Cuadro.texto, style = MaterialTheme.typography.headlineSmall.cifra())
                            Text(
                                " " + unidadConsumo(c.unidad) + " km",
                                color = Cuadro.gris,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(16.dp))
                if (c == null) {
                    Text(
                        "El consumo sale con dos repostajes llenando el depósito y apuntando los km.",
                        color = Cuadro.gris,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
                    )
                } else {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Barras(c.ultimos)
                        val n = c.ultimos.size
                        Text(
                            (if (n == 1) "tu primer depósito" else "últimos $n depósitos") + (c.media?.let { " · media " + textoConsumo(it) } ?: ""),
                            color = Cuadro.gris,
                            fontSize = 11.sp,
                            letterSpacing = 0.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Una barra por depósito, desde cero y con su cifra encima; la última, en ámbar. */
@Composable
private fun Barras(valores: List<Double>) {
    val maximo = valores.maxOrNull()?.takeIf { it > 0 } ?: return
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
        valores.forEachIndexed { i, x ->
            val ultima = i == valores.lastIndex
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    textoConsumo(x),
                    color = if (ultima) Cuadro.texto else Cuadro.gris,
                    fontSize = 10.sp,
                    letterSpacing = 0.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                )
                Box(
                    Modifier
                        .padding(top = 3.dp)
                        .fillMaxWidth()
                        .height((56 * x / maximo).coerceAtLeast(3.0).dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (ultima) Cuadro.ambar else Cuadro.barra),
                )
            }
        }
    }
}

/** Los avisos, de tres en tres, cada uno con su pieza. Tocar uno lo abre: ahí se cambia o se marca como hecho. */
@Composable
private fun Piezas(v: Vehiculo, restos: List<Resto>, acciones: Acciones) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (restos.isEmpty()) {
            PanelOscuro {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        if (v.puedeEditar) "¿Qué le toca?" else "Sin avisos",
                        color = Cuadro.texto,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (v.puedeEditar) {
                        Text(
                            "Pon una fecha o unos km y te avisa.",
                            color = Cuadro.gris,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(bottom = 14.dp),
                        )
                        BotonesSugerencia(v, acciones)
                    }
                }
            }
            if (!v.puedeEditar) return@Column
        }
        val celdas: List<Resto?> = if (v.puedeEditar) restos + null else restos
        celdas.chunked(3).forEach { fila ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                fila.forEach { r ->
                    val abrir = { acciones.nav.ir(Pantalla.EditarAviso(v.id, r?.aviso?.id)) }
                    PanelOscuro(Modifier.weight(1f).fillMaxHeight(), alPulsar = if (v.puedeEditar) abrir else null) {
                        if (r != null) Celda(r) else CeldaNueva()
                    }
                }
                repeat(3 - fila.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        val leidas by acciones.contenedor.piezasExplicadas.collectAsStateWithLifecycle()
        if (restos.isNotEmpty() && !leidas) {
            Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Los dibujos enseñan el tiempo o los km que faltan. No miden el desgaste real.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = acciones.contenedor::piezasLeidas) { Text("Entendido") }
            }
        }
    }
}

@Composable
private fun Celda(r: Resto) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 13.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DibujoPieza(r, 68.dp)
        Text(
            r.aviso.titulo,
            color = Cuadro.texto,
            fontSize = 14.sp,
            lineHeight = 17.sp,
            letterSpacing = 0.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            r.plazo.texto,
            color = colorEnCuadro(r.estado),
            fontSize = 12.5.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CeldaNueva() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 13.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(68.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Add, contentDescription = null, tint = Cuadro.gris, modifier = Modifier.size(30.dp))
        }
        Text(
            "Añadir aviso",
            color = Cuadro.gris,
            fontSize = 14.sp,
            letterSpacing = 0.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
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
