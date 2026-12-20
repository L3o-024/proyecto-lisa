package io.github.l3o024.lisa

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

/** Error de conexión. tiempoAgotado = el servicio no contestó a tiempo. */
class ErrorDeConexion(mensaje: String, val tiempoAgotado: Boolean = false) : Exception(mensaje)

class Respuesta(val codigo: Int, val cuerpo: String) {
    val ok get() = codigo in 200..299
}

/**
 * Igual que conectar() de herramientas.js:
 *  - si el servicio no contesta en "segundosMax", corta la espera;
 *  - si falla la conexión, reintenta una vez y después dice con qué servicio fue.
 */
object Red {
    private val cliente = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .build()
    private val JSON = "application/json".toMediaType()

    suspend fun conectar(
        servicio: String,
        url: String,
        cuerpoJson: String? = null,
        encabezados: Map<String, String> = emptyMap(),
        segundosMax: Long = 30,
    ): Respuesta = withContext(Dispatchers.IO) {
        val pedido = Request.Builder().url(url).apply {
            encabezados.forEach { (k, v) -> header(k, v) }
            header("User-Agent", "Lisa-Android/1.0")
            if (cuerpoJson != null) post(cuerpoJson.toRequestBody(JSON))
        }.build()
        val clienteConTiempo = cliente.newBuilder().callTimeout(segundosMax, TimeUnit.SECONDS).build()

        var intento = 1
        while (true) {
            try {
                clienteConTiempo.newCall(pedido).execute().use { r ->
                    return@withContext Respuesta(r.code, r.body.string())
                }
            } catch (e: InterruptedIOException) {
                throw ErrorDeConexion("$servicio no respondió en $segundosMax segundos.", tiempoAgotado = true)
            } catch (e: java.io.IOException) {
                if (intento == 2) {
                    throw ErrorDeConexion("No pude conectar con $servicio. Revisá la conexión a internet y probá de nuevo.")
                }
                intento++
                delay(1500)
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("inalcanzable")
    }
}
