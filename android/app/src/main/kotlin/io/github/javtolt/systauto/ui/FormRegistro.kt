package io.github.javtolt.systauto.ui

import android.net.Uri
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
    val v = datos.vehiculo(p.vehiculoId) ?: return
    val antes = p.registroId?.let { id -> datos.registros.firstOrNull { it.id == id } }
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
    var esTrip by rememberSaveable { mutableStateOf(false) }
    var tripACero by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var candidatosKm by remember { mutableStateOf(listOf<Long>()) }
    var leyendo by rememberSaveable { mutableStateOf(false) }
    var avisoFoto by rememberSaveable { mutableStateOf<String?>(null) }
    var fotoCamara by rememberSaveable { mutableStateOf<String?>(null) }
    var queFoto by rememberSaveable { mutableStateOf("ticket") }
    var errores by remember { mutableStateOf(mapOf<String, String>()) }
    var borrar by rememberSaveable { mutableStateOf(false) }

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
        if (ok && uri != null) leerFoto(uri)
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
            camara.launch(uri)
        }
    }

    /** Km totales que se guardarán: los escritos o, con el trip, los del último lleno más el trip. */
    fun kmTotales(): Long? {
        if (!esTrip) return Numeros.entero(km)
        val trip = Numeros.decimal(km)?.setScale(0, RoundingMode.FLOOR)?.toLong() ?: return null
        return if (tripACero == true && kmUltimoLleno != null) LecturaFoto.kmDesdeTrip(kmUltimoLleno, trip) else null
    }

    fun guardar() {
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
        if (odometro != null && odometro > 10_000_000) e["km"] = "Demasiados km."
        if (tipo == TiposRegistro.LECTURA && odometro == null && e["km"] == null) e["km"] = "Escribe los km."
        val importeC = importe.takeIf { it.isNotBlank() }?.let { Numeros.centimos(it) }
        if (importe.isNotBlank() && importeC == null) e["importe"] = "Importe no válido."
        val cantidadM = cantidad.takeIf { it.isNotBlank() }?.let { Numeros.milesimas(it) }
        if (cantidad.isNotBlank() && (cantidadM == null || cantidadM <= 0)) e["cantidad"] = "Cantidad no válida."
        if (tipo == TiposRegistro.REPOSTAJE && lleno == null) e["lleno"] = "Dinos si has llenado el depósito."
        if (titulo.length > 200) e["titulo"] = "Hasta 200 caracteres."
        if (proveedor.length > 200) e["proveedor"] = "Hasta 200 caracteres."
        if (notas.length > 5000) e["notas"] = "Hasta 5000 caracteres."
        errores = e
        if (e.isNotEmpty()) return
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
            acciones.cambiar(Cambio.CrearRegistro(v.id, datosRegistro.copy(id = Repositorio.nuevoId())))
        } else {
            acciones.cambiar(Cambio.CambiarRegistro(antes.id, datosRegistro))
        }
        acciones.nav.atras()
    }

    Scaffold(
        topBar = {
            Barra(nombreTipoRegistro(tipo), atras = acciones.nav::atras) {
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
            Opciones(TiposRegistro.todos.map { it to nombreTipoRegistro(it) }, tipo) { tipo = it }
            CampoFecha(fecha, { if (it != null) fecha = it }, "Fecha")

            if (tipo == TiposRegistro.REPOSTAJE) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotonFoto("Foto del ticket", activo = !leyendo) { pedirFoto("ticket", it) }
                    BotonFoto("Foto del cuadro", activo = !leyendo) { pedirFoto("cuadro", it) }
                }
                if (leyendo) Text("Leyendo la foto…", style = MaterialTheme.typography.bodySmall)
                avisoFoto?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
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
            if (tipo == TiposRegistro.REPOSTAJE) {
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
                Text("¿Has llenado el depósito?", modifier = Modifier.padding(top = 8.dp))
                Segmentos(listOf("Sí", "No"), when (lleno) { true -> 0; false -> 1; null -> null }, { lleno = it == 0 })
                errores["lleno"]?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Campo(proveedor, { proveedor = it }, "Gasolinera", error = errores["proveedor"])
            } else if (tipo != TiposRegistro.LECTURA) {
                Campo(proveedor, { proveedor = it }, if (tipo == TiposRegistro.GASTO) "Dónde" else "Taller", error = errores["proveedor"])
            }
            Campo(notas, { notas = it }, "Notas", unaLinea = false, error = errores["notas"])
            Button(onClick = ::guardar, enabled = !leyendo, modifier = Modifier.padding(top = 8.dp)) { Text("Guardar") }
        }
    }

    if (borrar && antes != null) {
        ConfirmarBorrado(
            "Se borra este registro del ${textoFecha(antes.fecha)}.",
            alConfirmar = {
                borrar = false
                acciones.cambiar(Cambio.BorrarRegistro(antes.id, antes.fecha))
                acciones.nav.atras()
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
        OutlinedButton(onClick = { menu = true }, enabled = activo) { Text(texto) }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Hacer foto") }, onClick = { menu = false; alElegir(false) })
            DropdownMenuItem(text = { Text("Elegir de la galería") }, onClick = { menu = false; alElegir(true) })
        }
    }
}
