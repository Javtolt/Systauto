package io.github.javtolt.systauto.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import systauto.nucleo.Vista

/** Servidor, cuenta, estado de la sincronización, cerrar sesión y borrar la cuenta. */
@Composable
fun PantallaAjustes(vista: Vista, acciones: Acciones) {
    var salir by rememberSaveable { mutableStateOf(false) }
    var borrarCuenta by rememberSaveable { mutableStateOf(false) }
    Scaffold(topBar = { Barra("Ajustes", atras = acciones.nav::atras) }) { relleno ->
        Column(
            Modifier.padding(relleno).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Dato("Servidor", acciones.contenedor.servidorGuardado ?: "—")
            Dato("Cuenta", vista.datos.cuenta?.email ?: "—")
            Dato(
                "Sincronización",
                when {
                    vista.sincronizando -> "Sincronizando…"
                    vista.sinConexion -> "Sin conexión con tu servidor"
                    vista.sincronizadoEn != null -> "Al día (" + hace(vista.sincronizadoEn!!) + ")"
                    else -> "Aún no se ha sincronizado"
                } + if (vista.pendientes > 0) ". ${vista.pendientes} cambio(s) sin mandar." else "",
            )
            OutlinedButton(onClick = acciones::sincronizar, enabled = !vista.sincronizando) { Text("Sincronizar ahora") }

            if (vista.rechazados.isNotEmpty()) {
                Text("El servidor no aceptó estos cambios", style = MaterialTheme.typography.titleSmall)
                vista.rechazados.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                TextButton(onClick = acciones.contenedor::olvidarRechazados) { Text("Borrar la lista") }
            }

            Text(
                "Los datos se guardan en este móvil para verlos y apuntar sin conexión. Se mandan a tu servidor al " +
                    "volver a llegar a él (en casa o con Tailscale).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { salir = true }) { Text("Cerrar sesión", color = MaterialTheme.colorScheme.error) }
            TextButton(onClick = { borrarCuenta = true }) { Text("Borrar cuenta", color = MaterialTheme.colorScheme.error) }
        }
    }

    if (borrarCuenta) {
        DialogoBorrarCuenta(acciones.contenedor, vista.pendientes) {
            borrarCuenta = false
            acciones.nav.alInicio()
        }
    }

    if (salir) {
        AlertDialog(
            onDismissRequest = { salir = false },
            title = { Text("¿Cerrar sesión?") },
            text = {
                Text(
                    if (vista.pendientes > 0) {
                        "Hay ${vista.pendientes} cambio(s) sin mandar a tu servidor y se perderán. Se borra la copia de este móvil."
                    } else {
                        "Se borra la copia de este móvil. Lo guardado en tu servidor no se toca."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    salir = false
                    acciones.contenedor.salir()
                    acciones.nav.alInicio()
                }) { Text("Cerrar sesión", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { salir = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Dato(titulo: String, valor: String) {
    Column {
        Text(titulo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, style = MaterialTheme.typography.bodyLarge)
    }
}
