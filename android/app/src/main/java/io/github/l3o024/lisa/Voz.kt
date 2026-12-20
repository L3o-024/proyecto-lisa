package io.github.l3o024.lisa

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Voz de Android: escuchar (voz -> texto) y hablar (texto -> voz).
 * No depende de Chrome: usa el reconocimiento y la voz del celular.
 * alCambiarHablando(true/false): avisa cuando empieza y termina de leer.
 */
class Voz(private val contexto: Context, private val alCambiarHablando: (Boolean) -> Unit) {
    private companion object { const val MOTOR_GOOGLE = "com.google.android.tts" }

    private val espanol = Locale.forLanguageTag("es-AR")
    private var tts: TextToSpeech? = null
    private var ttsListo = false
    private var reconocedor: SpeechRecognizer? = null

    /** Cómo está la voz, para mostrarlo en ⚙️ ("Probar voz") y en los avisos. */
    var estado: String = "Preparando la voz..."
        private set

    /** Se llama si la voz falla al leer, con el motivo. */
    var alFallar: (String) -> Unit = {}

    init { arrancar(null) }

    /** motor = null usa el motor por defecto del celular (en Samsung suele ser el de Samsung). */
    private fun arrancar(motor: String?) {
        ttsListo = false
        tts = TextToSpeech(contexto, { resultado ->
            val t = tts ?: return@TextToSpeech
            if (resultado != TextToSpeech.SUCCESS) {
                if (motor == null && hayMotorGoogle()) { t.shutdown(); arrancar(MOTOR_GOOGLE); return@TextToSpeech }
                estado = "No pude iniciar la voz del celular."
                return@TextToSpeech
            }
            var idioma = t.setLanguage(espanol)
            if (idioma < TextToSpeech.LANG_AVAILABLE) idioma = t.setLanguage(Locale.forLanguageTag("es"))
            if (idioma < TextToSpeech.LANG_AVAILABLE) {
                // Este motor no tiene español: se prueba con el de Google
                if (motor == null && hayMotorGoogle()) { t.shutdown(); arrancar(MOTOR_GOOGLE); return@TextToSpeech }
                estado = "La voz del celular (${t.defaultEngine}) no tiene español instalado. " +
                    "Instalalo en Ajustes → Administración general → Salida de texto a voz."
                return@TextToSpeech
            }
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = alCambiarHablando(true)
                override fun onDone(id: String?) = alCambiarHablando(false)
                @Deprecated("API vieja") override fun onError(id: String?) {
                    alCambiarHablando(false); alFallar("La voz falló al leer.")
                }
                override fun onError(id: String?, codigo: Int) {
                    alCambiarHablando(false); alFallar("La voz falló al leer (código $codigo).")
                }
                override fun onStop(id: String?, interrupted: Boolean) = alCambiarHablando(false)
            })
            ttsListo = true
            estado = "Voz lista: ${motor ?: t.defaultEngine}, ${t.voice?.locale ?: espanol}."
        }, motor)
    }

    private fun hayMotorGoogle() = try {
        contexto.packageManager.getPackageInfo(MOTOR_GOOGLE, 0); true
    } catch (e: Exception) { false }

    // ---------- Hablar ----------
    /** Lee el texto con el tono y la velocidad de la personalidad. false = no se pudo (ver estado). */
    fun decir(texto: String, p: Personalidad): Boolean {
        val t = tts ?: return false
        if (!ttsListo) return false
        t.setPitch(p.tono)
        t.setSpeechRate(p.velocidad)
        val parametros = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f) }
        val r = t.speak(paraLeer(texto), TextToSpeech.QUEUE_FLUSH, parametros, "lisa-" + System.currentTimeMillis())
        if (r != TextToSpeech.SUCCESS) { estado = "La voz no aceptó el texto (error $r)."; return false }
        return true
    }

    fun callar() { tts?.stop() }

    // ---------- Escuchar ----------
    /** Escucha una frase. Devuelve lo que entendió o un error para mostrar. */
    suspend fun escuchar(): Result<String> = withContext(Dispatchers.Main) {
        if (!SpeechRecognizer.isRecognitionAvailable(contexto)) {
            return@withContext Result.failure(Exception("Este celular no tiene reconocimiento de voz activado."))
        }
        suspendCancellableCoroutine { c ->
            val r = SpeechRecognizer.createSpeechRecognizer(contexto)
            reconocedor = r
            fun terminar(resultado: Result<String>) {
                r.destroy()
                if (reconocedor === r) reconocedor = null
                if (c.isActive) c.resume(resultado)
            }
            r.setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle?) {
                    val texto = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    terminar(if (texto.isNullOrBlank()) Result.failure(Exception("No te escuché. Probá de nuevo."))
                             else Result.success(texto))
                }
                override fun onError(codigo: Int) {
                    terminar(Result.failure(Exception(when (codigo) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No te escuché. Probá de nuevo."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Sin internet para reconocer la voz."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Falta el permiso de micrófono."
                        SpeechRecognizer.ERROR_CLIENT -> "Dejé de escuchar."
                        else -> "Error del reconocimiento de voz ($codigo)."
                    })))
                }
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rms: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(b: Bundle?) {}
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-AR")
            r.startListening(intent)
            c.invokeOnCancellation { r.destroy() }
        }
    }

    fun dejarDeEscuchar() { reconocedor?.stopListening() }

    fun cerrar() {
        reconocedor?.destroy()
        tts?.shutdown()
        tts = null
    }
}

/** Saca lo que no se lee bien en voz alta: asteriscos, links, tablas, bloques de código. */
fun paraLeer(texto: String): String = texto
    .replace(Regex("```[\\s\\S]*?```"), " (te dejo el código en pantalla) ")
    .lines().filterNot { it.trim().startsWith("|") }.joinToString("\n")
    .replace(Regex("\\[([^\\]]+)]\\((https?://[^)]+)\\)"), "$1")
    .replace(Regex("https?://\\S+"), "")
    .replace(Regex("[*#`_>]"), "")
    .replace("⚠️", "Atención.")
    .trim()
