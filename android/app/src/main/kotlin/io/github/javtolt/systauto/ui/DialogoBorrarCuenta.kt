package io.github.javtolt.systauto.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.javtolt.systauto.Contenedor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import systauto.nucleo.FalloApi

/**
 * Borrar la cuenta (lo exigen Google Play y App Store): explica qué se pierde y pide la contraseña. Si el servidor lo
 * confirma, se borra también todo lo del móvil y la app vuelve a la pantalla de entrar.
 */
@Composable
fun DialogoBorrarCuenta(contenedor: Contenedor, pendientes: Int, cerrar: () -> Unit) {
    // `remember`, no `rememberSaveable`: la contraseña no se guarda en el estado de la actividad.
    var contrasena by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var borrando by remember { mutableStateOf(false) }
    val ambito = rememberCoroutineScope()

    fun borrar() {
        borrando = true
        error = null
        ambito.launch {
            try {
                contenedor.borrarCuenta(contrasena)
                cerrar()
            } catch (e: CancellationException) {
                throw e
            } catch (e: FalloApi.SinConexion) {
                error = "No se llega a tu servidor. Hace falta conexión para borrar la cuenta."
            } catch (e: FalloApi.NoAutenticado) {
                error = "La sesión ya no vale. Vuelve a entrar y repítelo."
            } catch (e: FalloApi) {
                error = e.message?.replaceFirstChar { it.uppercase() }
            } catch (e: Exception) {
                error = "No se ha podido borrar la cuenta."
            } finally {
                borrando = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!borrando) cerrar() },
        title = { Text("¿Borrar la cuenta?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Se borrarán para siempre tu cuenta, tus vehículos con todos sus registros, avisos y gastos, y la " +
                        "copia de este móvil. No se puede deshacer.",
                )
                Text(
                    "Los vehículos que compartes con otras personas también desaparecerán para ellas. Los que otros " +
                        "comparten contigo siguen siendo suyos." +
                        if (pendientes > 0) " Hay $pendientes cambio(s) sin mandar que también se perderán." else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = contrasena,
                    onValueChange = { contrasena = it },
                    label = { Text("Contraseña") },
                    singleLine = true,
                    enabled = !borrando,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = ::borrar, enabled = contrasena.isNotEmpty() && !borrando) {
                Text(if (borrando) "Borrando…" else "Borrar cuenta", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = cerrar, enabled = !borrando) { Text("Cancelar") } },
    )
}
