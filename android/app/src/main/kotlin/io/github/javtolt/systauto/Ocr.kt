package io.github.javtolt.systauto

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * OCR en el propio móvil con ML Kit (modelo incluido en la app: no descarga nada ni manda la foto fuera). Devuelve
 * el texto; qué números son qué lo decide `LecturaFoto` del núcleo, y el usuario siempre lo confirma.
 */
object Ocr {
    suspend fun leer(context: Context, foto: Uri): String {
        // Abrir y decodificar la foto pesa: fuera del hilo de la pantalla.
        val imagen = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, foto) }
        val reconocedor = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            suspendCancellableCoroutine { cont ->
                reconocedor.process(imagen)
                    .addOnSuccessListener { cont.resume(it.text) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
        } finally {
            reconocedor.close()
        }
    }

    /** Archivo temporal para la foto de la cámara (en la caché; se borra tras leerlo). */
    fun nuevaFoto(context: Context): Uri {
        val carpeta = File(context.cacheDir, "fotos").apply { mkdirs() }
        val archivo = File.createTempFile("foto", ".jpg", carpeta)
        return FileProvider.getUriForFile(context, "${context.packageName}.fotos", archivo)
    }

    /** Borra las fotos temporales: no se guardan hasta que existan los documentos (punto 17 del traspaso). */
    fun borrarFotos(context: Context) {
        File(context.cacheDir, "fotos").listFiles()?.forEach { it.delete() }
    }
}
