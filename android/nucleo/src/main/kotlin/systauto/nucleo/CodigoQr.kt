package systauto.nucleo

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Lo que lleva el QR de «Conectar un móvil» de la web: `systauto://conectar?servidor=…&codigo=…`. El código es una
 * llave de la cuenta, de un solo uso y pocos minutos: ni se guarda ni se escribe en el log.
 */
class CodigoQr private constructor(val servidor: String, val codigo: String) {
    companion object {
        private const val PREFIJO = "systauto://conectar?"
        private val CODIGO = Regex("[0-9a-f]{64}")

        /** `null` si no es un QR de Systauto. La dirección la comprueba después `ApiCliente`, como la escrita a mano. */
        fun deTexto(texto: String): CodigoQr? {
            if (!texto.startsWith(PREFIJO)) return null
            // OkHttp solo entiende http(s): se le presta un host para que separe y descodifique los parámetros.
            val url = "https://conectar/?${texto.removePrefix(PREFIJO)}".toHttpUrlOrNull() ?: return null
            val servidor = url.queryParameterValues("servidor").singleOrNull()?.takeIf { it.isNotBlank() } ?: return null
            val codigo = url.queryParameterValues("codigo").singleOrNull()?.takeIf(CODIGO::matches) ?: return null
            return CodigoQr(servidor, codigo)
        }

        /** Texto del QR que haya en una imagen (píxeles ARGB, fila a fila), o `null` si no se encuentra ninguno. */
        fun leerImagen(pixeles: IntArray, ancho: Int, alto: Int): String? {
            val imagen = RGBLuminanceSource(ancho, alto, pixeles)
            val pistas = mapOf(
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
            )
            // El primero aguanta sombras y reflejos; el segundo va mejor con el dibujo grueso que dejan algunas pantallas.
            for (binario in listOf(HybridBinarizer(imagen), GlobalHistogramBinarizer(imagen))) {
                try {
                    return QRCodeReader().decode(BinaryBitmap(binario), pistas).text
                } catch (_: ReaderException) {
                    // No se ha encontrado con este: se prueba el siguiente.
                }
            }
            return null
        }
    }
}
