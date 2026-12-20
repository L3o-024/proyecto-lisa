package io.github.l3o024.lisa

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Lo que la app guarda en el celular.
 * Las claves de Gemini y Tavily se guardan cifradas con una llave del llavero de Android
 * (Android Keystore): la llave no sale nunca del celular y otra app no la puede leer.
 */
class Ajustes(contexto: Context) : Almacen {
    private val prefs: SharedPreferences =
        contexto.getSharedPreferences("lisa", Context.MODE_PRIVATE)

    var claveGemini: String
        get() = leerCifrado("claveGemini")
        set(valor) = guardarCifrado("claveGemini", valor)

    var claveTavily: String
        get() = leerCifrado("claveTavily")
        set(valor) = guardarCifrado("claveTavily", valor)

    var sobreMi: String
        get() = prefs.getString("sobreMi", "") ?: ""
        set(valor) = prefs.edit().putString("sobreMi", valor).apply()

    var leerEnVozAlta: Boolean
        get() = prefs.getBoolean("leerEnVozAlta", true)
        set(valor) = prefs.edit().putBoolean("leerEnVozAlta", valor).apply()

    val tieneClaves get() = claveGemini.isNotBlank() && claveTavily.isNotBlank()

    fun borrarClaves() {
        prefs.edit().remove("claveGemini").remove("claveTavily").apply()
    }

    // ---------- Para el resto de la app (modelos, charla guardada) ----------
    override fun leer(clave: String): String? = prefs.getString(clave, null)
    override fun guardar(clave: String, valor: String?) {
        if (valor == null) prefs.edit().remove(clave).apply()
        else prefs.edit().putString(clave, valor).apply()
    }

    // ---------- Cifrado ----------
    private fun llave(): SecretKey {
        val llavero = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (llavero.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generador = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generador.init(
            KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generador.generateKey()
    }

    private fun guardarCifrado(clave: String, valor: String) {
        if (valor.isBlank()) { prefs.edit().remove(clave).apply(); return }
        val cifrador = Cipher.getInstance("AES/GCM/NoPadding")
        cifrador.init(Cipher.ENCRYPT_MODE, llave())
        val cifrado = cifrador.doFinal(valor.toByteArray(Charsets.UTF_8))
        val texto = Base64.encodeToString(cifrador.iv, Base64.NO_WRAP) + ":" +
                    Base64.encodeToString(cifrado, Base64.NO_WRAP)
        prefs.edit().putString(clave, texto).apply()
    }

    private fun leerCifrado(clave: String): String {
        val texto = prefs.getString(clave, null) ?: return ""
        return try {
            val (iv, datos) = texto.split(":").map { Base64.decode(it, Base64.NO_WRAP) }
            val cifrador = Cipher.getInstance("AES/GCM/NoPadding")
            cifrador.init(Cipher.DECRYPT_MODE, llave(), GCMParameterSpec(128, iv))
            String(cifrador.doFinal(datos), Charsets.UTF_8)
        } catch (e: Exception) {
            "" // si no se puede descifrar, se vuelve a pedir la clave
        }
    }

    private companion object { const val ALIAS = "lisa-claves" }
}

/** Guardado simple de texto. En las pruebas se usa uno en memoria. */
interface Almacen {
    fun leer(clave: String): String?
    fun guardar(clave: String, valor: String?)
}
