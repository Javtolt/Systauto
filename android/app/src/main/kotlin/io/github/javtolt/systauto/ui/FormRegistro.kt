package io.github.javtolt.systauto.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.mutableIntStateOf
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.javtolt.systauto.Ocr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import systauto.nucleo.Cambio
import systauto.nucleo.DatosRegistro
import systauto.nucleo.EstadoAvisos
import systauto.nucleo.LecturaFoto
import systauto.nucleo.Numeros
import systauto.nucleo.Repositorio
import systauto.nucleo.TiposRegistro
import systauto.nucleo.Unidades
import systauto.nucleo.Vista
import java.math.RoundingMode
import java.time.LocalDate

/**
 * Apuntar o cambiar un registro. El repostaje puede rellenarse con fotos (ticket o surtidor, y cuadro), siguiendo
 * `docs/repostaje-con-fotos.md`: lo leído siempre se enseña para confirmarlo, y el trip solo cuenta si el usuario
 * dice que lo puso a cero en el último lleno.
 */
@Composable
fun FormRegistro(p: Pantalla.EditarRegistro, vista: Vista, acciones: Acciones) {
    val datos = vista.datos
    val v = datos.vehiculo(p.vehiculoId)
    if (v == null) {
        // Borrado (aquí o desde otro sitio): vuelve al inicio en vez de dejar la pantalla en blanco.
        LaunchedEffect(p.vehiculoId) { acciones.nav.alInicio() }
        return
    }
    val antes = p.registroId?.let { id -> datos.registros.firstOrNull { it.id == id } }
    if (p.registroId != null && antes == null) {
        NoDisponible("Registro", "Este registro ya no existe: se ha borrado, quizá en otro dispositivo.", acciones.nav::atras)
        return
    }
    val context = LocalContext.current
    val ambito = rememberCoroutineScope()

    var tipo by rememberSaveable { mutableStateOf(antes?.tipo ?: p.tipo) }
    var fecha by rememberSaveable { mutableStateOf(antes?.fecha ?: LocalDate.now()) }
    var titulo by rememberSaveable { mutableStateOf(antes?.titulo.orEmpty()) }
    var proveedor by rememberSaveable { mutableStateOf(antes?.proveedor.orEmpty()) }
    var notas by rememberSaveable { mutableStateOf(antes?.notas.orEmpty()) }
    var km by rememberSaveable { mutableStateOf(antes?.odometro?.toString().orEmpty()) }
    var importe by rememberSaveable { mutableStateOf(antes?.importeCentimos?.let(Numeros::textoCentimos).orEmpty()) }
    var cantidad by rememberSaveable { mutableStateOf(antes?.cantidadMilesimas?.let(Numeros::textoMilesimas).orEmpty()) }
    var lleno by rememberSaveable { mutableStateOf(antes?.depositoLleno) }
    // Un repostaje guardado sin ese dato puede seguir sin él; en uno nuevo hay que decirlo.
    val puedeNoSaberse = antes?.tipo == TiposRegistro.REPOSTAJE && antes.depositoLleno == null
    var esTrip by rememberSaveable { mutableStateOf(false) }
    var tripACero by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var candidatosKm by remember { mutableStateOf(listOf<Long>()) }
    // Sin guardar: si Android recrea la pantalla, la lectura se corta y el botón no puede quedarse apagado.
    var leyendo by remember { mutableStateOf(false) }
    var avisoFoto by rememberSaveable { mutableStateOf<String?>(null) }
    var fotoCamara by rememberSaveable { mutableStateOf<String?>(null) }
    var queFoto by rememberSaveable { mutableStateOf("ticket") }
    var errores by remember { mutableStateOf(mapOf<String, String>()) }
    var borrar by rememberSaveable { mutableStateOf(false) }
    // Un repostaje nuevo se apunta en tres pasos: ticket, cuadro y «¿has llenado?» (docs/diseno-apps.md).
    val asistente = antes == null && p.tipo == TiposRegistro.REPOSTAJE
    var paso by rememberSaveable { mutableIntStateOf(0) }

    val unidadDist = Unidades.distancia(antes?.unidadDistancia ?: v.unidadDistancia)
    val unidadCantidad = antes?.unidadCantidad ?: Unidades.cantidadPara(v.combustible)
    val moneda = antes?.moneda ?: datos.cuenta?.moneda ?: "EUR"
    // Último lleno con km de este vehículo (sin contar este mismo registro), pasado a la unidad en que se guardará.
    val ultimoLleno = datos.registrosDe(v.id)
        .firstOrNull { it.id != antes?.id && it.tipo == TiposRegistro.REPOSTAJE && it.depositoLleno == true && it.odometro != null }
    val kmUltimoLleno = ultimoLleno?.let { EstadoAvisos.convertir(it.odometro!!, it.unidadDistancia, antes?.unidadDistancia ?: v.unidadDistancia) }

    fun leerFoto(uri: Uri) {
        leyendo = true
        avisoFoto = null
        ambito.launch {
            try {
                val texto = Ocr.leer(context, uri)
                if (queFoto == "cuadro") {
                    val lista = LecturaFoto.kilometros(texto, if (esTrip) null else datos.kmActuales(v.id))
                    candidatosKm = lista.take(3)
                    avisoFoto = if (lista.isEmpty()) {
                        "No se ha encontrado ningún número. Escribe los km."
                    } else {
                        km = lista.first().toString()
                        "Revisa los km: en el cuadro salen varios números."
                    }
                } else {
                    val l = LecturaFoto.repostaje(texto)
                    l.cantidadMilesimas?.let { cantidad = Numeros.textoMilesimas(it) }
                    l.importeCentimos?.let { importe = Numeros.textoCentimos(it) }
                    l.fecha?.takeIf { !it.isAfter(LocalDate.now()) }?.let { fecha = it }
                    avisoFoto = if (l.cantidadMilesimas == null && l.importeCentimos == null) {
                        "No se han encontrado litros ni importe. Escríbelos a mano."
                    } else {
                        "Leído de la foto: revísalo antes de guardar."
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                avisoFoto = "No se ha podido leer la foto."
            } finally {
                leyendo = false
                Ocr.borrarFotos(context)
            }
        }
    }

    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = fotoCamara?.toUri()
        // Si se cancela la cámara, el archivo vacío (o a medias) no se queda en el móvil.
        if (ok && uri != null) leerFoto(uri) else Ocr.borrarFotos(context)
    }
    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) leerFoto(uri)
    }

    fun pedirFoto(que: String, deGaleria: Boolean) {
        queFoto = que
        if (deGaleria) {
            galeria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } else {
            val uri = Ocr.nuevaFoto(context)
            fotoCamara = uri.toString()
            try {
                camara.launch(uri)
            } catch (e: ActivityNotFoundException) {
                Ocr.borrarFotos(context)
                avisoFoto = "Este móvil no tiene ninguna app de cámara."
            }
        }
    }

    /** Km totales que se guardarán: los escritos o, con el trip, los del último lleno más el trip. */
    fun kmTotales(): Long? {
        if (!esTrip) return Numeros.entero(km)
        val trip = Numeros.decimal(km)?.setScale(0, RoundingMode.FLOOR)
            ?.let { runCatching { it.longValueExact() }.getOrNull() }
            ?.takeIf { it >= 0 } ?: return null
        return if (tripACero == true && kmUltimoLleno != null) LecturaFoto.kmDesdeTrip(kmUltimoLleno, trip) else null
    }

    /** Errores de todo el formulario, por campo. */
    fun validar(): Map<String, String> {
        val e = mutableMapOf<String, String>()
        val odometro = kmTotales()
        if (km.isNotBlank() && odometro == null) {
            e["km"] = when {
                !esTrip -> "Escribe solo el número de km."
                kmUltimoLleno == null -> "No hay un lleno anterior con km: apunta los km totales."
                tripACero != true -> "Sin el trip a cero en el último lleno no se sabe el total: apunta los km totales."
                else -> "Escribe solo el número del trip."
            }
        }
        if (odometro != null && odometro !in 0..10_000_000) e["km"] = "Demasiados km."
        if (tipo == TiposRegistro.LECTURA && odometro == null && e["km"] == null) e["km"] = "Escribe los km."
        val importeC = importe.takeIf { it.isNotBlank() }?.let { Numeros.centimos(it) }
        if (importe.isNotBlank() && (importeC == null || importeC !in 0..10_000_000_000)) e["importe"] = "Importe no válido."
        val cantidadM = cantidad.takeIf { it.isNotBlank() }?.let { Numeros.milesimas(it) }
        if (cantidad.isNotBlank() && (cantidadM == null || cantidadM !in 1..10_000_000)) e["cantidad"] = "Cantidad no válida."
        if (tipo == TiposRegistro.REPOSTAJE && lleno == null && !puedeNoSaberse) e["lleno"] = "Dinos si has llenado el depósito."
        if (titulo.length > 200) e["titulo"] = "Hasta 200 caracteres."
        if (proveedor.length > 200) e["proveedor"] = "Hasta 200 caracteres."
        if (notas.length > 5000) e["notas"] = "Hasta 5000 caracteres."
        return e
    }

    /** En el asistente, pasa al siguiente paso si los campos de este están bien. */
    fun siguiente() {
        val propios = when (paso) {
            0 -> setOf("cantidad", "importe", "proveedor")
            else -> setOf("km")
        }
        errores = validar().filterKeys { it in propios }
        if (errores.isEmpty()) {
            paso++
            avisoFoto = null
            candidatosKm = emptyList()
        }
    }

    fun guardar() {
        val e = validar()
        errores = e
        if (e.isNotEmpty()) {
            // En el asistente, vuelve al primer paso que tenga un error.
            if (asistente) {
                paso = when {
                    e.keys.any { it in setOf("cantidad", "importe", "proveedor") } -> 0
                    "km" in e -> 1
                    else -> 2
                }
            }
            return
        }
        val odometro = kmTotales()
        val importeC = importe.takeIf { it.isNotBlank() }?.let { Numeros.centimos(it) }
        val cantidadM = cantidad.takeIf { it.isNotBlank() }?.let { Numeros.milesimas(it) }
        val esRepostaje = tipo == TiposRegistro.REPOSTAJE
        val datosRegistro = DatosRegistro(
            tipo = tipo,
            fecha = fecha,
            titulo = titulo.trim().ifEmpty { null }.takeIf { tipo != TiposRegistro.LECTURA },
            proveedor = proveedor.trim().ifEmpty { null }.takeIf { tipo != TiposRegistro.LECTURA },
            notas = notas.trim().ifEmpty { null },
            odometro = odometro,
            unidadDistancia = antes?.unidadDistancia ?: v.unidadDistancia,
            importeCentimos = importeC.takeIf { tipo != TiposRegistro.LECTURA },
            moneda = moneda.takeIf { importeC != null && tipo != TiposRegistro.LECTURA },
            cantidadMilesimas = cantidadM.takeIf { esRepostaje },
            unidadCantidad = unidadCantidad.takeIf { esRepostaje && cantidadM != null },
            depositoLleno = lleno.takeIf { esRepostaje },
        )
        if (antes == null) {
            acciones.cambiar(Cambio.CrearRegistro(v.id, datosRegistro.copy(id = Repositorio.nuevoId()))) { acciones.nav.atras() }
        } else {
            acciones.cambiar(Cambio.CambiarRegistro(antes.id, datosRegistro)) { acciones.nav.atras() }
        }
    }

    BackHandler(enabled = asistente && paso > 0) { paso-- }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Barra(
                if (asistente) "Repostaje" else nombreTipoRegistro(tipo),
                atras = { if (asistente && paso > 0) paso-- else acciones.nav.atras() },
                subtitulo = v.nombre,
            ) {
                if (antes != null) {
                    IconButton(onClick = { borrar = true }) { Icon(Icons.Default.Delete, contentDescription = "Borrar") }
                }
            }
        },
        bottomBar = {
            Box(
                Modifier
                    .background(MaterialTheme.colorScheme.background)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Button(
                    onClick = { if (asistente && paso < 2) siguiente() else guardar() },
                    enabled = !leyendo,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text(
                        when {
                            !asistente -> "Guardar"
                            paso < 2 -> "Siguiente"
                            else -> "Guardar repostaje"
                        },
                    )
                }
            }
        },
    ) { relleno ->
        Column(
            Modifier.padding(relleno).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val textoFoto: @Composable () -> Unit = {
                if (leyendo) Text("Leyendo la foto…", style = MaterialTheme.typography.bodySmall)
                avisoFoto?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            val campoKm: @Composable () -> Unit = {
                Campo(
                    km,
                    { km = it },
                    if (esTrip) "Trip" else "Kilómetros del cuadro",
                    teclado = KeyboardType.Decimal,
                    sufijo = unidadDist,
                    error = errores["km"],
                )
                if (candidatosKm.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        candidatosKm.forEach { c -> AssistChip(onClick = { km = c.toString() }, label = { Text(Numeros.miles(c)) }) }
                    }
                }
            }
            val trip: @Composable () -> Unit = {
                Segmentos(listOf("Km totales", "Trip"), if (esTrip) 1 else 0, { esTrip = it == 1 })
                if (esTrip) {
                    if (ultimoLleno == null || kmUltimoLleno == null) {
                        Text("No hay un lleno anterior con km. Apunta los km totales.", color = MaterialTheme.colorScheme.error)
                    } else {
                        Text("¿Pusiste el trip a cero en el último lleno (${textoFecha(ultimoLleno.fecha)}, ${Numeros.miles(kmUltimoLleno)} $unidadDist)?")
                        Segmentos(listOf("Sí", "No"), when (tripACero) { true -> 0; false -> 1; null -> null }, { tripACero = it == 0 })
                        when (tripACero) {
                            true -> kmTotales()?.let { Text("Km totales: ${Numeros.miles(it)} $unidadDist") }
                            false -> Text("Entonces apunta los km totales del cuadro.", color = MaterialTheme.colorScheme.error)
                            null -> {}
                        }
                    }
                }
            }

            if (asistente) {
                LinearProgressIndicator(
                    progress = { (paso + 1) / 3f },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    drawStopIndicator = {},
                )
                Text("Paso ${paso + 1} de 3", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                when (paso) {
                    0 -> {
                        Text("Ticket o surtidor", style = MaterialTheme.typography.headlineMedium)
                        BotonFoto("Foto del ticket o del surtidor", activo = !leyendo) { pedirFoto("ticket", it) }
                        textoFoto()
                        Campo(cantidad, { cantidad = it }, "Cantidad", teclado = KeyboardType.Decimal, sufijo = Unidades.cantidad(unidadCantidad), error = errores["cantidad"])
                        Campo(importe, { importe = it }, "Importe", teclado = KeyboardType.Decimal, sufijo = moneda, error = errores["importe"])
                        CampoFecha(fecha, { if (it != null) fecha = it }, "Fecha")
                        Campo(proveedor, { proveedor = it }, "Gasolinera", error = errores["proveedor"])
                    }
                    1 -> {
                        Text("Cuadro", style = MaterialTheme.typography.headlineMedium)
                        BotonFoto("Foto del cuadro", activo = !leyendo) { pedirFoto("cuadro", it) }
                        textoFoto()
                        trip()
                        campoKm()
                    }
                    else -> {
                        Text("¿Has llenado el depósito?", style = MaterialTheme.typography.headlineMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OpcionGrande("Sí, lleno", lleno == true, Modifier.weight(1f)) { lleno = true }
                            OpcionGrande("No", lleno == false, Modifier.weight(1f)) { lleno = false }
                        }
                        errores["lleno"]?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        Text(
                            "Solo con el depósito lleno se puede calcular el consumo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text("Resumen", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
                        Tarjeta(margen = 0.dp) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                LineaResumen("Cantidad", cantidad.ifBlank { null }?.let { "$it ${Unidades.cantidad(unidadCantidad)}" })
                                LineaResumen("Importe", importe.ifBlank { null }?.let { "$it $moneda" })
                                LineaResumen("Fecha", textoFecha(fecha))
                                LineaResumen("Kilómetros", kmTotales()?.let { "${Numeros.miles(it)} $unidadDist" })
                                LineaResumen("Gasolinera", proveedor.ifBlank { null })
                            }
                        }
                    }
                }
            } else {
                if (antes != null) Opciones(TiposRegistro.todos.map { it to nombreTipoRegistro(it) }, tipo) { tipo = it }
                CampoFecha(fecha, { if (it != null) fecha = it }, "Fecha")

                if (tipo == TiposRegistro.REPOSTAJE) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BotonFoto("Foto del ticket", activo = !leyendo) { pedirFoto("ticket", it) }
                        BotonFoto("Foto del cuadro", activo = !leyendo) { pedirFoto("cuadro", it) }
                    }
                    textoFoto()
                    Campo(cantidad, { cantidad = it }, "Cantidad", teclado = KeyboardType.Decimal, sufijo = Unidades.cantidad(unidadCantidad), error = errores["cantidad"])
                } else if (tipo != TiposRegistro.LECTURA) {
                    Campo(
                        titulo,
                        { titulo = it },
                        if (tipo == TiposRegistro.GASTO) "Concepto" else "Qué se ha hecho",
                        error = errores["titulo"],
                    )
                }
                if (tipo != TiposRegistro.LECTURA) {
                    Campo(importe, { importe = it }, "Importe", teclado = KeyboardType.Decimal, sufijo = moneda, error = errores["importe"])
                }
                campoKm()
                if (tipo == TiposRegistro.REPOSTAJE) {
                    trip()
                    Text("¿Has llenado el depósito?", modifier = Modifier.padding(top = 8.dp))
                    Segmentos(
                        if (puedeNoSaberse) listOf("Sí", "No", "No lo sé") else listOf("Sí", "No"),
                        when (lleno) { true -> 0; false -> 1; null -> if (puedeNoSaberse) 2 else null },
                        { lleno = when (it) { 0 -> true; 1 -> false; else -> null } },
                    )
                    errores["lleno"]?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Campo(proveedor, { proveedor = it }, "Gasolinera", error = errores["proveedor"])
                } else if (tipo != TiposRegistro.LECTURA) {
                    Campo(proveedor, { proveedor = it }, if (tipo == TiposRegistro.GASTO) "Dónde" else "Taller", error = errores["proveedor"])
                }
                Campo(notas, { notas = it }, "Notas", unaLinea = false, error = errores["notas"])
            }
        }
    }

    if (borrar && antes != null) {
        ConfirmarBorrado(
            "Se borra este registro del ${textoFecha(antes.fecha)}.",
            alConfirmar = {
                borrar = false
                acciones.cambiar(Cambio.BorrarRegistro(antes.id, antes.fecha)) { acciones.nav.atras() }
            },
            alCancelar = { borrar = false },
        )
    }
}

/** Botón de foto: cámara o, desde el menú, una foto ya hecha. */
@Composable
private fun BotonFoto(texto: String, activo: Boolean, alElegir: (deGaleria: Boolean) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { menu = true },
            enabled = activo,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        ) { Text(texto) }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Hacer foto") }, onClick = { menu = false; alElegir(false) })
            DropdownMenuItem(text = { Text("Elegir de la galería") }, onClick = { menu = false; alElegir(true) })
        }
    }
}

/** Una respuesta grande de sí o no: rellena si está elegida, con borde si no. */
@Composable
private fun OpcionGrande(texto: String, elegida: Boolean, modifier: Modifier, alPulsar: () -> Unit) {
    if (elegida) {
        Button(onClick = alPulsar, modifier = modifier.height(64.dp)) { Text(texto, style = MaterialTheme.typography.titleMedium) }
    } else {
        OutlinedButton(
            onClick = alPulsar,
            modifier = modifier.height(64.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        ) { Text(texto, style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun LineaResumen(nombre: String, valor: String?) {
    Row {
        Text(nombre, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(valor ?: "—", style = MaterialTheme.typography.bodyLarge.cifra())
    }
}
