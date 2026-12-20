package io.github.l3o024.lisa

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Un mensaje de la charla en el formato de Gemini: {role, parts:[...]} */
typealias Contenido = JSONObject

fun textoDe(contenido: JSONObject): String {
    val partes = contenido.optJSONArray("parts") ?: return ""
    return (0 until partes.length()).joinToString("") { partes.getJSONObject(it).optString("text") }
}

/** Mensaje del usuario: primero el texto y después las fotos (si mandó alguna). */
fun mensajeUsuario(texto: String, fotos: List<String> = emptyList()): Contenido {
    val partes = JSONArray().put(JSONObject().put("text", texto))
    fotos.forEach { partes.put(Fotos.parte(it)) }
    return JSONObject().put("role", "user").put("parts", partes)
}

/** Las rutas de las fotos que tiene un mensaje. */
fun fotosDe(contenido: JSONObject): List<String> {
    val partes = contenido.optJSONArray("parts") ?: return emptyList()
    return (0 until partes.length()).mapNotNull { partes.getJSONObject(it).optString("fotoLocal").ifBlank { null } }
}

/** Cuántos mensajes de la charla se mandan en cada pregunta (6 idas y vueltas). */
const val MENSAJES_A_MANDAR = 12
/** Las fotos solo van en los últimos mensajes del usuario: las viejas pesan mucho y gastan cupo. */
const val FOTOS_A_MANDAR = 2

/**
 * Charla más liviana: se mandan solo los últimos mensajes, empezando siempre por uno del usuario
 * (Gemini lo pide así). Las fotos de mensajes viejos se cambian por un texto corto.
 * El historial completo se sigue viendo en pantalla; esto es solo lo que viaja a Gemini.
 */
fun recortar(historial: List<Contenido>, maximo: Int = MENSAJES_A_MANDAR, fotos: Int = FOTOS_A_MANDAR): List<Contenido> {
    var desde = maxOf(0, historial.size - maximo)
    while (desde < historial.size && historial[desde].optString("role") != "user") desde++
    val ultimos = historial.subList(desde, historial.size).map { JSONObject(it.toString()) }
    var fotosVistas = 0
    for (m in ultimos.asReversed()) {
        if (fotosDe(m).isEmpty()) continue
        fotosVistas++
        if (fotosVistas <= fotos) continue
        val partes = m.getJSONArray("parts")
        for (i in 0 until partes.length()) {
            if (partes.getJSONObject(i).has("fotoLocal")) partes.put(i, JSONObject().put("text", "(foto que mandó antes)"))
        }
    }
    return ultimos
}

/**
 * Copia de un mensaje lista para mandar: cada {"fotoLocal": ruta} pasa a ser la imagen
 * en base64 (inlineData). Si el archivo ya no está, queda un texto que lo avisa.
 */
fun paraGemini(contenido: JSONObject, leerFoto: (String) -> String?): JSONObject {
    val copia = JSONObject(contenido.toString())
    val partes = copia.optJSONArray("parts") ?: return copia
    for (i in 0 until partes.length()) {
        val ruta = partes.getJSONObject(i).optString("fotoLocal").ifBlank { null } ?: continue
        val datos = leerFoto(ruta)
        partes.put(i, if (datos == null) JSONObject().put("text", "(Acá había una foto que ya se borró.)")
            else JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", datos)))
    }
    return copia
}

fun mensajeModelo(texto: String): Contenido =
    JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", texto)))

/**
 * Conversación con Gemini (igual que llamarGemini y preguntarAGemini de app.js).
 * leerArchivo: lee un .md de la app (assets).
 * avisarEnChat: pone un aviso chiquito en el chat ("Se agotó el límite de...").
 */
class Gemini(
    private val modelos: Modelos,
    private val claveGemini: () -> String,
    private val sobreMi: () -> String,
    private val herramientas: Herramientas,
    private val leerArchivo: (String) -> String,
    private val avisarEnChat: (String) -> Unit,
    /** el modelo en uso cambió: para el selector de arriba */
    private val alCambiarModelo: (List<String>, String) -> Unit,
    /** lee una foto guardada y la devuelve en base64 (en las pruebas se cambia por una falsa) */
    private val leerFoto: (String) -> String? = Fotos::enBase64,
) {
    companion object {
        const val SEGUNDOS_MAX = 25L
        private val ES_AR = Locale.forLanguageTag("es-AR")

        fun explicarError(codigo: Int, cuerpo: String, modelo: String = ""): String {
            val detalle = try {
                JSONObject(cuerpo).optJSONObject("error")?.optString("message") ?: ""
            } catch (e: Exception) { "" }
            return when {
                codigo == 400 && "API key" in detalle -> "La clave de Gemini no es válida. Revisala en ⚙️."
                codigo == 403 -> "La clave no tiene permiso para usar este modelo."
                codigo == 404 -> "No existe el modelo \"$modelo\"."
                codigo == 429 -> "Se pasó el límite gratuito de Gemini. Esperá un rato y probá de nuevo."
                else -> "Error $codigo: $detalle"
            }
        }

        /** Arma las instrucciones: reglas comunes + las de la personalidad + equipo, fecha y "Sobre mí". */
        fun armarInstrucciones(comun: String, propio: String, p: Personalidad, sobreMi: String, hoy: String): String {
            val equipo = Equipo.todas.joinToString("\n") {
                "- **${it.nombre}**: ${it.especialidad}" + if (it == p) " ← sos vos" else ""
            }
            var texto = (if (comun.isNotBlank()) comun + "\n\n" else "") + propio
            texto = texto.replace("{{EQUIPO}}", equipo).replace("{{FECHA}}", hoy)
            if (sobreMi.isNotBlank()) {
                texto += "\n\n## Lo que sabés del usuario (lo escribió él en 'Sobre mí')\n$sobreMi"
            }
            return texto + "\n\n" + REGLA_RECORDAR
        }

        /** Memoria automática (solo en la app de Android): la personalidad propone, el usuario decide. */
        const val REGLA_RECORDAR = """## Recordar datos del usuario
Si en este mensaje el usuario cuenta un dato suyo que dura en el tiempo y sirve para ayudarlo después (dónde vive, qué vehículo o equipos tiene, su trabajo, gustos, gente con la que vive) y que no está en "Sobre mí", agregá al final de tu respuesta una línea así:
[RECORDAR: el dato corto, en tercera persona]
Ejemplo: [RECORDAR: Tiene una Yamaha YBR 125 2012]
Una sola por respuesta. No la uses para cosas pasajeras (qué hace hoy, una duda puntual) ni para datos que no te contó él. La app le pregunta si lo guarda; no lo menciones en el texto."""
    }

    private fun instrucciones(p: Personalidad): String {
        val comun = try { leerArchivo("personalidades/_comun.md") } catch (e: Exception) { "" }
        val propio = leerArchivo(p.archivo)
        val hoy = ZonedDateTime.now().format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'de' yyyy", ES_AR))
        return armarInstrucciones(comun, propio, p, sobreMi(), hoy)
    }

    /** Una llamada a Gemini, con los cambios automáticos de modelo. Devuelve el "content" del candidato. */
    private suspend fun llamar(instr: String, contenidos: JSONArray, nombresHerramientas: List<String>,
                               reintento: Boolean = false): JSONObject {
        val lista = modelos.lista(claveGemini())
        val modelo = modelos.enUso(lista) ?: throw Exception(
            "Se terminó el límite gratis de todos los modelos. Si fue el límite por minuto, esperá un minuto. " +
            "Si fue el diario, se renueva a la medianoche de California (4 o 5 de la mañana en Argentina).")
        alCambiarModelo(lista, modelo)

        val cuerpo = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", instr))))
            .put("contents", contenidos)
        if (nombresHerramientas.isNotEmpty()) {
            val decl = JSONArray()
            nombresHerramientas.forEach { decl.put(Herramientas.DECLARACIONES.getValue(it)) }
            cuerpo.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", decl)))
        }

        val url = Modelos.URL + "/" + URLEncoder.encode(modelo, "UTF-8") + ":generateContent"
        val r = try {
            Red.conectar("Gemini", url, cuerpo.toString(), mapOf("x-goog-api-key" to claveGemini()), SEGUNDOS_MAX)
        } catch (e: ErrorDeConexion) {
            if (!e.tiempoAgotado) throw e
            // Trabado: se aparta 1 hora y se prueba con el siguiente
            return cambiarDeModelo(modelo, lista, "$modelo no respondió en $SEGUNDOS_MAX s", 60) {
                llamar(instr, contenidos, nombresHerramientas, reintento)
            }
        }

        if (!r.ok) {
            val detalle = try { JSONObject(r.cuerpo).optJSONObject("error")?.optString("message") ?: "" } catch (e: Exception) { "" }
            // 1) Límite gratis: pasa al siguiente
            if (r.codigo == 429) {
                modelos.marcarAgotado(modelo, "PerDay" in r.cuerpo)
                modelos.enUso(lista)?.let { avisarEnChat("Se agotó el límite de $modelo. Sigo con $it.") }
                return llamar(instr, contenidos, nombresHerramientas, reintento)
            }
            // 2) Saturado: se aparta 15 minutos
            if (r.codigo >= 500) {
                return cambiarDeModelo(modelo, lista, "$modelo está saturado", 15) {
                    llamar(instr, contenidos, nombresHerramientas, reintento)
                }
            }
            // 3) Ya no existe: se renueva la lista y se reintenta una vez
            val modeloMalo = r.codigo == 404 || (r.codigo == 400 && Regex("model", RegexOption.IGNORE_CASE).containsMatchIn(detalle))
            if (modeloMalo && !reintento) {
                if (r.codigo == 404) modelos.marcarInexistente(modelo)
                modelos.elegido = null
                modelos.lista(claveGemini(), forzar = true)
                return llamar(instr, contenidos, nombresHerramientas, true)
            }
            throw Exception(explicarError(r.codigo, r.cuerpo, modelo))
        }

        val candidato = JSONObject(r.cuerpo).optJSONArray("candidates")?.optJSONObject(0)
        val contenido = candidato?.optJSONObject("content")
        if (contenido?.optJSONArray("parts") == null) {
            throw Exception("Gemini no devolvió respuesta (puede ser un bloqueo por seguridad).")
        }
        if (!contenido.has("role")) contenido.put("role", "model")
        return contenido
    }

    private suspend fun cambiarDeModelo(modelo: String, lista: List<String>, motivo: String, minutos: Int,
                                        reintentar: suspend () -> JSONObject): JSONObject {
        modelos.marcarAgotado(modelo, false, minutos)
        val siguiente = modelos.enUso(lista)
            ?: throw Exception("$motivo y no quedan otros modelos disponibles. Probá en unos minutos.")
        avisarEnChat("$motivo. Pruebo con $siguiente.")
        return reintentar()
    }

    /**
     * Le pregunta a la personalidad. Si Gemini pide herramientas, se ejecutan y se le devuelven.
     * avisar(texto) cambia el cartelito de espera.
     */
    suspend fun preguntar(p: Personalidad, historial: List<Contenido>, avisar: (String) -> Unit): Pair<String, List<Fuente>> {
        val instr = instrucciones(p)
        val contenidos = JSONArray()
        recortar(historial).forEach { contenidos.put(paraGemini(it, leerFoto)) }

        // Algunos modelos ignoran la fecha de las instrucciones: se la pega al último mensaje del usuario
        val ahora = ZonedDateTime.now().format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'de' yyyy, HH:mm", ES_AR))
        for (i in contenidos.length() - 1 downTo 0) {
            val m = contenidos.getJSONObject(i)
            val primera = m.optJSONArray("parts")?.optJSONObject(0)
            if (m.optString("role") == "user" && primera != null && primera.has("text")) {
                // Solo se cambia el texto: las fotos que vienen atrás quedan como estaban
                primera.put("text", "[Fecha y hora actual: $ahora. Usá esta fecha, no otra.]\n" + primera.getString("text"))
                break
            }
        }

        val fuentes = mutableListOf<Fuente>()
        // Máximo 4 vueltas de herramientas por pregunta, para no gastar de más
        for (vuelta in 0..4) {
            val usables = if (vuelta < 4) p.herramientas else emptyList()
            val contenido = llamar(instr, contenidos, usables)
            val partes = contenido.getJSONArray("parts")
            val pedidos = (0 until partes.length()).map { partes.getJSONObject(it) }.filter { it.has("functionCall") }
            if (pedidos.isEmpty()) return textoDe(contenido) to fuentes

            contenidos.put(contenido)
            val respuestas = JSONArray()
            for (pedido in pedidos) {
                val llamada = pedido.getJSONObject("functionCall")
                val nombre = llamada.getString("name")
                avisar(Herramientas.QUE_ESTA_HACIENDO[nombre] ?: "Trabajando...")
                val resultado = herramientas.ejecutar(nombre, llamada.optJSONObject("args") ?: JSONObject(), p, fuentes)
                respuestas.put(JSONObject().put("functionResponse", JSONObject().put("name", nombre).put("response", resultado)))
            }
            contenidos.put(JSONObject().put("role", "user").put("parts", respuestas))
            avisar("Armando la respuesta...")
        }
        throw Exception("Gemini no terminó de responder.")
    }

    /** Prueba rápida: un "ok" a un modelo. Devuelve (anda, texto del resultado, milisegundos). */
    suspend fun probarModelo(modelo: String): Triple<Boolean, String, Long> {
        val inicio = System.currentTimeMillis()
        val cuerpo = JSONObject().put("contents", JSONArray().put(mensajeUsuario("Respondé solo: ok")))
        return try {
            val r = Red.conectar("Gemini", Modelos.URL + "/" + URLEncoder.encode(modelo, "UTF-8") + ":generateContent",
                cuerpo.toString(), mapOf("x-goog-api-key" to claveGemini()), 20)
            val ms = System.currentTimeMillis() - inicio
            when {
                r.ok -> Triple(true, "✅ Responde", ms)
                r.codigo == 429 -> { modelos.marcarAgotado(modelo, "PerDay" in r.cuerpo); Triple(false, "⛔ Sin cupo gratis", ms) }
                r.codigo >= 500 -> { modelos.marcarAgotado(modelo, false, 15); Triple(false, "⚠️ Saturado", ms) }
                r.codigo == 404 -> { modelos.marcarInexistente(modelo); Triple(false, "❌ Ya no existe (se quita)", ms) }
                else -> { modelos.marcarAgotado(modelo, true); Triple(false, "❌ Error ${r.codigo}", ms) }
            }
        } catch (e: ErrorDeConexion) {
            val ms = System.currentTimeMillis() - inicio
            if (e.tiempoAgotado) { modelos.marcarAgotado(modelo, false, 60); Triple(false, "⏳ No respondió en 20 s", ms) }
            else Triple(false, "❌ Sin conexión", ms)
        }
    }
}
