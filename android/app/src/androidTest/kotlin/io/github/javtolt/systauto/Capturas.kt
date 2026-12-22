package io.github.javtolt.systauto

import android.graphics.Bitmap
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Recorre la app contra un servidor de prueba con datos inventados (`capturas/datos-de-prueba.sh`) y guarda las
 * capturas para las tiendas. No es una prueba normal: solo la lanza el workflow `capturas.yml`, que le pasa
 * `servidor` (y `tema`, «claro» u «oscuro») como argumentos de la instrumentación.
 */
@OptIn(ExperimentalTestApi::class)
class Capturas {
    @get:Rule
    val regla = createAndroidComposeRule<PrincipalActivity>()

    private val argumentos = InstrumentationRegistry.getArguments()
    private val oscuro = argumentos.getString("tema") == "oscuro"
    private val instrumentacion = InstrumentationRegistry.getInstrumentation()
    private val carpeta = File(instrumentacion.targetContext.getExternalFilesDir(null), "capturas").apply { mkdirs() }

    @Test
    fun recorrer() {
        try {
            recorrerSinDiagnostico()
        } catch (e: Throwable) {
            // Lo que había en pantalla, para saber por qué falló sin tener que ver la captura.
            capturar("error")
            val pantalla = runCatching { regla.onRoot(useUnmergedTree = true).printToString(maxDepth = 30) }.getOrDefault("?")
            throw AssertionError("${e.message}\nEn pantalla:\n$pantalla", e)
        }
    }

    private fun recorrerSinDiagnostico() {
        entrarSiHaceFalta()
        regla.waitUntilAtLeastOneExists(hasText("Coche de casa"), 30_000)
        regla.waitUntilAtLeastOneExists(hasText("Furgoneta"), 30_000)
        // Sale en grande el que tiene algo vencido (la moto); se elige el coche en su fila y luego se entra en él.
        // En la segunda pasada (oscuro) ya está elegido: tocarlo entraría en él.
        val fila = regla.onAllNodes(hasText("Coche de casa") and hasClickLabel("Ver en grande"))
        if (fila.fetchSemanticsNodes().isNotEmpty()) {
            capturar("5-lo-mas-urgente")
            fila[0].performClick()
        }
        capturar("1-vehiculos")

        regla.onNodeWithText("Abrir").performClick()
        regla.waitUntilAtLeastOneExists(hasContentDescription("Atrás"), 10_000)
        capturar("2-ficha")
        if (oscuro) return

        // El botón de abajo, no una fila de los últimos apuntes.
        regla.onNode(hasText("Repostaje") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).performClick()
        escribir("Cantidad", "41,62")
        escribir("Importe", "68,90")
        escribir("Gasolinera", "Gasolinera del pueblo")
        capturar("3-repostaje-ticket")
        regla.onNodeWithText("Siguiente").performClick()
        escribir("Kilómetros del cuadro", "65712")
        regla.onNodeWithText("Siguiente").performClick()
        regla.onNodeWithText("Sí, lleno").performClick()
        capturar("4-repostaje-lleno")
    }

    private fun entrarSiHaceFalta() {
        // El idioma de la app (puesto justo antes) puede recrear la pantalla al arrancar: se deja que pase.
        Thread.sleep(3_000)
        regla.waitForIdle()
        if (regla.onAllNodes(hasText("Contraseña")).fetchSemanticsNodes().isEmpty()) return
        val servidor = requireNotNull(argumentos.getString("servidor")) { "Falta el argumento «servidor»" }
        escribir("Servidor", servidor)
        escribir("Correo", "demo@example.com")
        escribir("Contraseña", "contrasena-de-demo-123")
        // Si una recreación cancela la entrada a medias, se vuelve a pulsar.
        repeat(3) {
            if (regla.onAllNodes(hasText("Entrar")).fetchSemanticsNodes().isEmpty()) return
            regla.onNodeWithText("Entrar").performClick()
            runCatching { regla.waitUntil(15_000) { regla.onAllNodes(hasText("Entrar")).fetchSemanticsNodes().isEmpty() } }
        }
    }

    private fun escribir(etiqueta: String, texto: String) {
        regla.onNode(hasText(etiqueta) and hasSetTextAction()).performTextInput(texto)
    }

    /** Pantalla completa (con la barra de estado) tal y como se ve, en PNG. */
    private fun capturar(nombre: String) {
        // Sin teclado en pantalla, y con tiempo para que terminen las animaciones.
        regla.runOnUiThread {
            val ventana = regla.activity.window.decorView
            regla.activity.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(ventana.windowToken, 0)
        }
        regla.waitForIdle()
        Thread.sleep(1_500)
        val imagen: Bitmap = requireNotNull(instrumentacion.uiAutomation.takeScreenshot()) { "No se pudo capturar" }
        val sufijo = if (oscuro) "-oscuro" else ""
        File(carpeta, "$nombre$sufijo.png").outputStream().use { imagen.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

private fun hasClickLabel(texto: String) = SemanticsMatcher("se pulsa para «$texto»") {
    it.config.getOrNull(SemanticsActions.OnClick)?.label == texto
}
