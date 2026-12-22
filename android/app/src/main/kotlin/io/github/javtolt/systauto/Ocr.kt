package io.github.javtolt.systauto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import systauto.nucleo.CodigoQr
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

    /** Texto del QR que haya en la foto, o `null` si no se ve ninguno. */
    suspend fun leerQr(context: Context, foto: Uri): String? = withContext(Dispatchers.Default) {
        val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(foto).use { BitmapFactory.decodeStream(it, null, medidas) }
        val lado = maxOf(medidas.outWidth, medidas.outHeight)
        if (lado <= 0) return@withContext null
        // Primero en pequeño, que es rápido y quita el ruido de fotografiar una pantalla; si no sale, con más detalle.
        for (maximo in listOf(1200, 2400)) {
            val opciones = BitmapFactory.Options().apply {
                inSampleSize = 1
                while (lado / inSampleSize > maximo) inSampleSize *= 2
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val imagen = context.contentResolver.openInputStream(foto)
                .use { BitmapFactory.decodeStream(it, null, opciones) } ?: return@withContext null
            val pixeles = IntArray(imagen.width * imagen.height)
            imagen.getPixels(pixeles, 0, imagen.width, 0, 0, imagen.width, imagen.height)
            CodigoQr.leerImagen(pixeles, imagen.width, imagen.height)?.let { return@withContext it }
        }
        null
    }

    /** Archivo temporal para la foto de la cámara (en la caché; se borra tras leerlo). */
    fun nuevaFoto(context: Context): Uri {
        val carpeta = File(context.cacheDir, "fotos").apply { mkdirs() }
        val archivo = File.createTempFile("foto", ".jpg", carpeta)
        return FileProvider.getUriForFile(context, "${context.packageName}.fotos", archivo)
    }

    /** Borra las fotos temporales: no se guardan hasta que existan los documentos (punto 17 del traspaso). */
    fun borrarFotos(context: Context) = borrarFotos(context, hasta = Long.MAX_VALUE)

    /**
     * Borra las que quedaran de otra vez, al abrir la app. Las recientes no: si Android cerró la app con la cámara
     * abierta, la foto recién hecha es la que la pantalla está a punto de leer.
     */
    fun borrarFotosViejas(context: Context) =
        borrarFotos(context, hasta = System.currentTimeMillis() - 60 * 60 * 1000)

    private fun borrarFotos(context: Context, hasta: Long) {
        File(context.cacheDir, "fotos").listFiles()?.forEach { if (it.lastModified() <= hasta) it.delete() }
    }
}
