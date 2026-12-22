package io.github.javtolt.systauto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Dirección del servidor y token de la sesión. El token se guarda cifrado con una clave del almacén de claves de
 * Android (no sale del móvil ni se puede copiar a otro). Si no se puede descifrar, se pide entrar otra vez.
 */
class GuardaSesion(context: Context) {
    private val prefs = context.getSharedPreferences("sesion", Context.MODE_PRIVATE)

    private companion object {
        const val ALIAS = "systauto-sesion"
        const val SERVIDOR = "servidor"
        const val TOKEN = "token"
        const val CUENTA = "cuenta"
    }

    val servidor: String? get() = prefs.getString(SERVIDOR, null)

    /** Id de la cuenta de la sesión: la copia local solo se usa con esta misma cuenta. */
    val cuentaId: String? get() = prefs.getString(CUENTA, null)

    val token: String?
        get() = prefs.getString(TOKEN, null)?.let { runCatching { descifrar(it) }.getOrNull() }

    fun guardar(servidor: String, token: String, cuentaId: String) {
        prefs.edit().putString(SERVIDOR, servidor).putString(TOKEN, cifrar(token)).putString(CUENTA, cuentaId).apply()
    }

    /** Olvida el token y la cuenta; la dirección se queda para no tener que escribirla otra vez. */
    fun olvidarToken() {
        prefs.edit().remove(TOKEN).remove(CUENTA).apply()
    }

    /** Olvida todo (dirección, token, cuenta y la clave que cifraba el token): tras borrar la cuenta. */
    fun olvidarTodo() {
        prefs.edit().clear().apply()
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
    }

    private fun clave(): SecretKey {
        val almacen = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (almacen.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generador = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generador.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generador.generateKey()
    }

    /**
     * Cifra con la clave del almacén. Si la clave ya no sirve (el sistema la invalida, por ejemplo al restaurar el
     * móvil), se borra y se crea otra: si no, no se podría volver a entrar nunca.
     */
    private fun cifrar(texto: String): String = try {
        cifrarCon(texto)
    } catch (e: java.security.GeneralSecurityException) {
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
        cifrarCon(texto)
    }

    private fun cifrarCon(texto: String): String {
        val cifrador = Cipher.getInstance("AES/GCM/NoPadding")
        cifrador.init(Cipher.ENCRYPT_MODE, clave())
        val datos = cifrador.doFinal(texto.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cifrador.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(datos, Base64.NO_WRAP)
    }

    private fun descifrar(guardado: String): String {
        val (iv, datos) = guardado.split(":", limit = 2)
        val cifrador = Cipher.getInstance("AES/GCM/NoPadding")
        cifrador.init(Cipher.DECRYPT_MODE, clave(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        return String(cifrador.doFinal(Base64.decode(datos, Base64.NO_WRAP)), Charsets.UTF_8)
    }
}
