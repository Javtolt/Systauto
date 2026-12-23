package io.github.javtolt.systauto.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import io.github.javtolt.systauto.Ocr
import kotlinx.coroutines.launch
import systauto.nucleo.TiposRegistro
import systauto.nucleo.Vehiculo

/**
 * Foto del vehículo para su tarjeta. Mientras se baja una versión nueva se sigue viendo la anterior; sin foto, `null`.
 * Se vuelve a intentar cuando cambia la dirección firmada (cada sincronización trae una nueva).
 */
@Composable
fun rememberFotoVehiculo(v: Vehiculo, acciones: Acciones): ImageBitmap? {
    var foto by remember(v.id) { mutableStateOf<ImageBitmap?>(null) }
    var version by remember(v.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(v.id, v.fotoCambiadaEn, v.fotoUrl) {
        val cambiadaEn = v.fotoCambiadaEn
        // Sin foto no hay dirección; `fotoCambiadaEn` puede seguir puesta, porque quitarla también es un cambio.
        if (cambiadaEn == null || v.fotoUrl == null) {
            foto = null
            version = null
            acciones.contenedor.olvidarFoto(v.id)
            return@LaunchedEffect
        }
        if (version == cambiadaEn && foto != null) return@LaunchedEffect
        acciones.contenedor.foto(v)?.let {
            foto = it.asImageBitmap()
            version = cambiadaEn
        }
    }
    return foto
}

/**
 * Botón «Más» del vehículo: apuntar los km, editarlo y lo de su foto (hacerla, elegirla de la galería o quitarla). Solo con conexión: mientras
 * se sube la foto, `alSubir(true)`; si falla, se avisa con el texto del fallo.
 */
@Composable
fun MenuVehiculo(v: Vehiculo, acciones: Acciones, alSubir: (Boolean) -> Unit) {
    val context = LocalContext.current
    val ambito = rememberCoroutineScope()
    var abierto by remember { mutableStateOf(false) }
    var quitar by rememberSaveable { mutableStateOf(false) }
    var fallo by rememberSaveable { mutableStateOf<String?>(null) }
    var fotoCamara by rememberSaveable { mutableStateOf<String?>(null) }

    fun cambiar(uri: Uri?) {
        alSubir(true)
        ambito.launch {
            try {
                fallo = acciones.contenedor.cambiarFoto(v.id, uri)
            } finally {
                Ocr.borrarFotos(context)
                alSubir(false)
            }
        }
    }

    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = fotoCamara?.toUri()
        if (ok && uri != null) cambiar(uri) else Ocr.borrarFotos(context)
    }
    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) cambiar(uri)
    }

    // En una caja, para que el menú salga pegado al botón.
    Box {
        IconButton(onClick = { abierto = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "Más")
        }
        DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            DropdownMenuItem(
                text = { Text("Apuntar los km") },
                onClick = {
                    abierto = false
                    acciones.nav.ir(Pantalla.EditarRegistro(v.id, null, TiposRegistro.LECTURA))
                },
            )
            DropdownMenuItem(
                text = { Text("Editar vehículo") },
                onClick = {
                    abierto = false
                    acciones.nav.ir(Pantalla.EditarVehiculo(v.id))
                },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(if (v.fotoUrl == null) "Hacer foto" else "Hacer otra foto") },
                onClick = {
                    abierto = false
                    val uri = Ocr.nuevaFoto(context)
                    fotoCamara = uri.toString()
                    try {
                        camara.launch(uri)
                    } catch (e: ActivityNotFoundException) {
                        Ocr.borrarFotos(context)
                        fallo = "Este móvil no tiene ninguna app de cámara."
                    }
                },
            )
            DropdownMenuItem(
                text = { Text("Elegir de la galería") },
                onClick = {
                    abierto = false
                    galeria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
            )
            if (v.fotoUrl != null) {
                DropdownMenuItem(
                    text = { Text("Quitar foto") },
                    onClick = {
                        abierto = false
                        quitar = true
                    },
                )
            }
        }
    }

    if (quitar) {
        AlertDialog(
            onDismissRequest = { quitar = false },
            text = { Text("¿Quitar la foto de «${v.nombre}»?") },
            confirmButton = {
                TextButton(onClick = {
                    quitar = false
                    cambiar(null)
                }) { Text("Quitar") }
            },
            dismissButton = { TextButton(onClick = { quitar = false }) { Text("Cancelar") } },
        )
    }
    fallo?.let { texto ->
        AlertDialog(
            onDismissRequest = { fallo = null },
            title = { Text("No se ha podido cambiar la foto") },
            text = { Text(texto) },
            confirmButton = { TextButton(onClick = { fallo = null }) { Text("Aceptar") } },
        )
    }
}
