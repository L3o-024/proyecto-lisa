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
    private val espanol = Locale.forLanguageTag("es-AR")
    private var tts: TextToSpeech? = null
    private var ttsListo = false
    private var reconocedor: SpeechRecognizer? = null

    init {
        tts = TextToSpeech(contexto) { estado ->
            if (estado == TextToSpeech.SUCCESS) {
                val t = tts ?: return@TextToSpeech
                val r = t.setLanguage(espanol)
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    t.setLanguage(Locale.forLanguageTag("es"))
                }
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = alCambiarHablando(true)
                    override fun onDone(id: String?) = alCambiarHablando(false)
                    @Deprecated("API vieja") override fun onError(id: String?) = alCambiarHablando(false)
                    override fun onStop(id: String?, interrupted: Boolean) = alCambiarHablando(false)
                })
                ttsListo = true
            }
        }
    }

    // ---------- Hablar ----------
    /** Lee el texto con el tono y la velocidad de la personalidad. false = la voz no está lista. */
    fun decir(texto: String, p: Personalidad): Boolean {
        val t = tts ?: return false
        if (!ttsListo) return false
        t.setPitch(p.tono)
        t.setSpeechRate(p.velocidad)
        t.speak(paraLeer(texto), TextToSpeech.QUEUE_FLUSH, null, "lisa-" + System.currentTimeMillis())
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
