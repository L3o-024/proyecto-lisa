package io.github.l3o024.lisa

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.io.File

/**
 * Las fotos que el usuario le manda a Lisa.
 * Se achican (lado más largo 1280 px, JPEG) y se guardan en la carpeta privada de la app.
 * En la charla guardada va solo la ruta del archivo ({"fotoLocal": ruta}); recién al
 * mandarla a Gemini se convierte en la imagen de verdad (inlineData en base64).
 */
object Fotos {
    private const val LADO_MAX = 1280
    private const val CALIDAD = 80

    fun carpeta(contexto: Context) = File(contexto.filesDir, "fotos").apply { mkdirs() }

    /** Archivo vacío donde la cámara guarda la foto que se saca. */
    fun archivoCamara(contexto: Context) = File(contexto.cacheDir, "camara").apply { mkdirs() }.resolve("ultima.jpg")

    /** Lee la foto (de la galería o la cámara), la achica y la guarda. Devuelve la ruta o null si falló. */
    fun preparar(contexto: Context, uri: Uri): String? = try {
        val fuente = ImageDecoder.createSource(contexto.contentResolver, uri)
        val imagen = ImageDecoder.decodeBitmap(fuente) { decodificador, info, _ ->
            val (ancho, alto) = info.size.width to info.size.height
            val escala = minOf(1.0, LADO_MAX.toDouble() / maxOf(ancho, alto))
            decodificador.setTargetSize((ancho * escala).toInt().coerceAtLeast(1), (alto * escala).toInt().coerceAtLeast(1))
            decodificador.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val archivo = File(carpeta(contexto), "foto-${System.currentTimeMillis()}.jpg")
        archivo.outputStream().use { imagen.compress(Bitmap.CompressFormat.JPEG, CALIDAD, it) }
        archivo.absolutePath
    } catch (e: Exception) {
        null
    }

    /** Versión chiquita para mostrar en pantalla (no se manda a ningún lado). */
    fun miniatura(ruta: String): Bitmap? {
        val opciones = BitmapFactory.Options().apply { inSampleSize = 4 }
        return BitmapFactory.decodeFile(ruta, opciones)
    }

    /** Borra las fotos que ya no usa ninguna charla. */
    fun borrarSalvo(contexto: Context, enUso: Set<String>) {
        carpeta(contexto).listFiles()?.forEach { if (it.absolutePath !in enUso) it.delete() }
    }

    /** La parte "foto" de un mensaje, como se guarda en el historial. */
    fun parte(ruta: String): JSONObject = JSONObject().put("fotoLocal", ruta)

    /** Lee el archivo y lo pasa a base64, que es como lo recibe Gemini. null si ya no existe. */
    fun enBase64(ruta: String): String? {
        val archivo = File(ruta)
        if (!archivo.exists()) return null
        return Base64.encodeToString(archivo.readBytes(), Base64.NO_WRAP)
    }
}
