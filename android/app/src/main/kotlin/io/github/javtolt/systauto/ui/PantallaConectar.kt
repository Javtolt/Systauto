package io.github.javtolt.systauto.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.javtolt.systauto.Contenedor
import io.github.javtolt.systauto.Ocr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import systauto.nucleo.CodigoQr
import systauto.nucleo.FalloApi

/**
 * Entrar en tu servidor. Con `reentrar` (la sesión caducó), el servidor no se puede cambiar y lo pendiente se
 * conserva.
 */
@Composable
fun PantallaConectar(contenedor: Contenedor, reentrar: Boolean) {
    var servidor by rememberSaveable { mutableStateOf(contenedor.servidorGuardado.orEmpty()) }
    // Al volver a entrar, la cuenta es la de los datos del móvil: otra borraría lo pendiente.
    val emailFijo = if (reentrar) contenedor.emailGuardado else null
    var email by rememberSaveable { mutableStateOf(emailFijo.orEmpty()) }
    // La contraseña, solo en memoria: `rememberSaveable` la guardaría en el estado de la actividad.
    var contrasena by remember { mutableStateOf("") }
    var confirmarSalir by rememberSaveable { mutableStateOf(false) }
    var crearCuenta by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    // Sin guardar: si Android recrea la pantalla, lo que estaba en marcha se corta y los botones tienen que volver.
    var ocupado by remember { mutableStateOf(false) }
    val ambito = rememberCoroutineScope()

    val context = LocalContext.current
    // Se guarda: con la cámara abierta, Android puede cerrar la app para ahorrar memoria.
    var fotoQr by rememberSaveable { mutableStateOf<String?>(null) }

    fun intentar(entrar: suspend () -> Unit) {
        ocupado = true
        error = null
        ambito.launch {
            try {
                entrar()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Contenedor.OtraCuenta) {
                error = "Esa no es la cuenta de los datos de este móvil. Para entrar con otra, pulsa «Salir de esta cuenta»."
            } catch (e: IllegalArgumentException) {
                error = "Revisa la dirección del servidor. Tiene que ser https (por ejemplo, la de Tailscale)."
            } catch (e: FalloApi.NoAutenticado) {
                error = "Correo o contraseña incorrectos."
            } catch (e: FalloApi.SinConexion) {
                error = "No se llega al servidor. ¿Estás en casa o con Tailscale encendido?"
            } catch (e: FalloApi) {
                error = e.message
            } catch (e: Exception) {
                error = "Esa dirección no parece un servidor de Systauto."
            } finally {
                ocupado = false
            }
        }
    }

    fun entrar() = intentar {
        contenedor.entrar(servidor, email, contrasena, crearCuenta, soloMismaCuenta = reentrar)
    }

    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = fotoQr?.toUri()
        fotoQr = null
        if (!ok || uri == null) {
            Ocr.borrarFotos(context)
        } else {
            intentar {
                val texto = try {
                    Ocr.leerQr(context, uri)
                } finally {
                    // La foto lleva una llave de la cuenta: fuera en cuanto se lee.
                    Ocr.borrarFotos(context)
                }
                val qr = texto?.let(CodigoQr::deTexto)
                if (qr != null) {
                    contenedor.entrarConQr(qr, soloMismaCuenta = reentrar)
                } else {
                    error = if (texto == null) {
                        "No se ve ningún QR en la foto. Acércate hasta que casi la llene y repítela."
                    } else {
                        "Ese QR no es de Systauto."
                    }
                }
            }
        }
    }

    fun escanear() {
        val uri = Ocr.nuevaFoto(context)
        fotoQr = uri.toString()
        try {
            camara.launch(uri)
        } catch (e: ActivityNotFoundException) {
            fotoQr = null
            Ocr.borrarFotos(context)
            error = "Este móvil no tiene ninguna app de cámara."
        }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(32.dp))
            Text("Systauto", style = MaterialTheme.typography.displaySmall)
            Text(
                when {
                    reentrar -> "Tu sesión ha caducado. Vuelve a entrar: no se pierde nada de lo apuntado."
                    crearCuenta -> "Crea tu cuenta en tu servidor. La primera cuenta es la de administración."
                    else -> "Entra en tu servidor de Systauto."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = servidor,
                onValueChange = { servidor = it },
                label = { Text("Servidor") },
                placeholder = { Text("casa.tu-red.ts.net") },
                singleLine = true,
                enabled = !reentrar,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Correo") },
                singleLine = true,
                enabled = emailFijo == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = contrasena,
                onValueChange = { contrasena = it },
                label = { Text("Contraseña") },
                supportingText = if (crearCuenta) { { Text("Al menos 12 caracteres.") } } else null,
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = ::entrar,
                enabled = !ocupado && servidor.isNotBlank() && email.isNotBlank() && contrasena.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (crearCuenta) "Crear cuenta" else "Entrar") }
            if (!crearCuenta) {
                OutlinedButton(onClick = ::escanear, enabled = !ocupado, modifier = Modifier.fillMaxWidth()) {
                    Text("Entrar con un QR")
                }
                Text(
                    "En el ordenador, abre Systauto, pulsa «Conectar un móvil» y haz una foto al QR.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!reentrar) {
                TextButton(onClick = { crearCuenta = !crearCuenta }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (crearCuenta) "Ya tengo cuenta" else "Crear una cuenta")
                }
            } else {
                // Por si la cuenta ya no existe (borrada desde otro dispositivo) o se quiere usar otra.
                TextButton(onClick = { confirmarSalir = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Salir de esta cuenta")
                }
            }
        }
    }

    val porConfirmar by contenedor.porConfirmar.collectAsStateWithLifecycle()
    porConfirmar?.let { entrada ->
        AlertDialog(
            onDismissRequest = { if (!ocupado) contenedor.cancelarQr() },
            title = { Text("¿Entrar en esta cuenta?") },
            text = {
                Text(
                    "Cuenta: ${entrada.email}\nServidor: ${entrada.servidor}\n\n" +
                        "Entra solo si es la tuya: lo que apuntes en este móvil se guardará ahí.",
                )
            },
            confirmButton = {
                TextButton(onClick = { intentar { contenedor.confirmarQr() } }, enabled = !ocupado) { Text("Entrar") }
            },
            dismissButton = { TextButton(onClick = contenedor::cancelarQr, enabled = !ocupado) { Text("Cancelar") } },
        )
    }

    if (confirmarSalir) {
        val pendientes = contenedor.repo.value?.vista?.value?.pendientes ?: 0
        AlertDialog(
            onDismissRequest = { confirmarSalir = false },
            title = { Text("Salir de esta cuenta") },
            text = {
                Text(
                    "Se borran del móvil los datos de esta cuenta" +
                        if (pendientes > 0) {
                            " y $pendientes ${if (pendientes == 1) "cambio que aún no ha llegado" else "cambios que aún no han llegado"} al servidor: se perderán."
                        } else {
                            ". Lo que ya está en el servidor no se toca."
                        },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmarSalir = false
                    contenedor.salir()
                }) { Text("Salir", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmarSalir = false }) { Text("Cancelar") } },
        )
    }
}
