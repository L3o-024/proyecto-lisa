package io.github.l3o024.lisa

import org.json.JSONObject
import java.io.File

/** Lo que se ve de cada charla en la lista: título y cuándo se usó por última vez. */
data class ResumenCharla(val id: String, val titulo: String, val actualizada: Long)

/**
 * Las charlas guardadas: un archivo .json por charla en la carpeta privada de la app.
 * Cada archivo tiene las burbujas, el historial para Gemini, la personalidad, el título y la fecha.
 */
class Charlas(private val carpeta: File) {
    companion object {
        /** Se guardan las últimas 50; las más viejas se borran solas. */
        const val MAXIMO = 50

        /** El título sale del primer mensaje del usuario (cortado), o "Foto" si solo mandó una foto. */
        fun titulo(primerMensaje: String?, conFoto: Boolean): String {
            val t = primerMensaje?.trim()?.replace(Regex("\\s+"), " ").orEmpty()
            return when {
                t.isEmpty() -> if (conFoto) "📷 Foto" else "Charla"
                t.length <= 40 -> t
                else -> t.take(39).trimEnd() + "…"
            }
        }
    }

    init { carpeta.mkdirs() }

    private fun archivo(id: String) = File(carpeta, "$id.json")

    fun nuevoId(): String = "c" + System.currentTimeMillis()

    fun guardar(id: String, datos: JSONObject) {
        // Primero a un archivo temporal y después se renombra: si se corta, no queda a medias
        val temporal = File(carpeta, "$id.tmp")
        temporal.writeText(datos.toString())
        temporal.renameTo(archivo(id))
        borrarViejas()
    }

    fun leer(id: String): JSONObject? = try {
        JSONObject(archivo(id).readText())
    } catch (e: Exception) { null }

    fun borrar(id: String) { archivo(id).delete() }

    /** Todas las charlas, la más reciente primero. */
    fun lista(): List<ResumenCharla> =
        (carpeta.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray()).mapNotNull { f ->
            val id = f.name.removeSuffix(".json")
            val datos = leer(id) ?: return@mapNotNull null
            ResumenCharla(id, datos.optString("titulo", "Charla"), datos.optLong("actualizada", f.lastModified()))
        }.sortedByDescending { it.actualizada }

    /** Las rutas de todas las fotos que usan las charlas guardadas (para no borrarlas). */
    fun fotosEnUso(): Set<String> {
        val rutas = mutableSetOf<String>()
        for (r in lista()) {
            val datos = leer(r.id) ?: continue
            val b = datos.optJSONArray("burbujas")
            if (b != null) for (i in 0 until b.length()) b.getJSONObject(i).optString("foto").ifBlank { null }?.let { rutas += it }
            val h = datos.optJSONArray("historial")
            if (h != null) for (i in 0 until h.length()) rutas += fotosDe(h.getJSONObject(i))
        }
        return rutas
    }

    private fun borrarViejas() {
        lista().drop(MAXIMO).forEach { borrar(it.id) }
    }
}
