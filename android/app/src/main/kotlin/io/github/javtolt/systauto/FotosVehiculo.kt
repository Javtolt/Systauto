package io.github.javtolt.systauto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Foto del vehículo en el móvil: prepararla para subirla (JPEG de 1600 px como mucho, girada según la cámara y sin
 * los datos EXIF, que pueden llevar la ubicación) y la caché de las ya bajadas. La caché va por vehículo y por
 * `fotoCambiadaEn`, no por la dirección firmada, que cambia cada vez que se sincroniza.
 */
object FotosVehiculo {
    private const val LADO_MAXIMO = 1600

    /** JPEG listo para subir a partir de la foto elegida o hecha. */
    suspend fun jpeg(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // Solo mide: aquí decodeStream devuelve null aunque la foto sea buena; lo que vale es `limites`.
        val entrada = resolver.openInputStream(uri) ?: throw IOException("no se puede abrir la foto")
        entrada.use { BitmapFactory.decodeStream(it, null, limites) }
        if (limites.outWidth <= 0 || limites.outHeight <= 0) throw IOException("no es una imagen")
        var muestra = 1
        while (max(limites.outWidth, limites.outHeight) / (muestra * 2) >= LADO_MAXIMO) muestra *= 2
        val leida = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = muestra })
        } ?: throw IOException("no es una imagen")
        val giro = resolver.openInputStream(uri)?.use { entrada ->
            // Unos datos EXIF raros no impiden usar la foto: se deja como viene.
            runCatching {
                when (ExifInterface(entrada).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }.getOrDefault(0f)
        } ?: 0f
        val escala = minOf(1f, LADO_MAXIMO.toFloat() / max(leida.width, leida.height))
        val matriz = Matrix().apply {
            postScale(escala, escala)
            postRotate(giro)
        }
        val lista = if (escala < 1f || giro != 0f) {
            Bitmap.createBitmap(leida, 0, 0, leida.width, leida.height, matriz, true)
        } else {
            leida
        }
        ByteArrayOutputStream().use { salida ->
            lista.compress(Bitmap.CompressFormat.JPEG, 80, salida)
            salida.toByteArray()
        }
    }

    private fun carpeta(context: Context) = File(context.cacheDir, "fotos-vehiculos")

    private fun archivo(context: Context, vehiculoId: String, cambiadaEn: String): File {
        val version = cambiadaEn.filter { it.isLetterOrDigit() }
        return File(carpeta(context), "${vehiculoId.filter { it.isLetterOrDigit() || it == '-' }}-$version.jpg")
    }

    suspend fun leer(context: Context, vehiculoId: String, cambiadaEn: String): ByteArray? = withContext(Dispatchers.IO) {
        archivo(context, vehiculoId, cambiadaEn).takeIf { it.exists() }?.readBytes()
    }

    /** Guarda la foto bajada y borra las versiones anteriores de ese vehículo. */
    suspend fun guardar(context: Context, vehiculoId: String, cambiadaEn: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        olvidar(context, vehiculoId)
        val destino = archivo(context, vehiculoId, cambiadaEn)
        destino.parentFile?.mkdirs()
        // Primero en uno temporal: si se corta a medias, no queda una foto rota que se dé por buena.
        val temporal = File(destino.parentFile, destino.name + ".tmp")
        temporal.writeBytes(bytes)
        temporal.renameTo(destino)
    }

    suspend fun olvidar(context: Context, vehiculoId: String) = withContext(Dispatchers.IO) {
        carpeta(context).listFiles()?.filter { it.name.startsWith("$vehiculoId-") }?.forEach { it.delete() }
    }

    /** Borra las fotos de los vehículos que ya no están o que ya no tienen foto (`conFoto`: los que sí). */
    suspend fun podar(context: Context, conFoto: Set<String>) = withContext(Dispatchers.IO) {
        carpeta(context).listFiles()?.filter { f -> conFoto.none { f.name.startsWith("$it-") } }?.forEach { it.delete() }
    }

    /** Al cerrar la sesión o borrar la cuenta: no se queda ninguna foto en el móvil. */
    fun olvidarTodas(context: Context) {
        carpeta(context).deleteRecursively()
    }

    /** Decodifica una foto ya bajada para enseñarla en la tarjeta (reducida a lo que ocupa en pantalla). */
    suspend fun imagen(bytes: ByteArray, anchoMaximo: Int = 1200): Bitmap? = withContext(Dispatchers.Default) {
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, limites)
        if (limites.outWidth <= 0) return@withContext null
        val muestra = max(1, (limites.outWidth.toFloat() / anchoMaximo).roundToInt().takeHighestOneBit())
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = muestra })
    }
}
