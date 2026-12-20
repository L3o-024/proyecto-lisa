package io.github.l3o024.lisa

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.coroutines.resume

/** Una fuente que se muestra abajo de la respuesta. */
data class Fuente(val titulo: String, val link: String, val fecha: String)

/**
 * Herramientas que la IA puede pedir (igual que herramientas.js).
 * pedirPermisoUbicacion: lo pone la pantalla; pregunta al usuario y dice si aceptó.
 */
class Herramientas(
    private val contexto: Context,
    private val claveTavily: () -> String,
    private val pedirPermisoUbicacion: suspend () -> Boolean,
) {
    companion object {
        /** Cómo se le describe cada herramienta a Gemini. */
        val DECLARACIONES: Map<String, JSONObject> = mapOf(
            "buscar_web" to JSONObject("""{"name":"buscar_web","description":"Busca en internet. Devuelve resultados con título, link, fecha de publicación (si se conoce) y un resumen del contenido.","parameters":{"type":"object","properties":{"consulta":{"type":"string","description":"Lo que hay que buscar, en pocas palabras."}},"required":["consulta"]}}"""),
            "ver_ubicacion" to JSONObject("""{"name":"ver_ubicacion","description":"Averigua en qué ciudad está el usuario usando el GPS del dispositivo. Usala solo si hace falta la ubicación y no está en 'Sobre mí'.","parameters":{"type":"object","properties":{}}}"""),
            "ver_clima" to JSONObject("""{"name":"ver_clima","description":"Pronóstico del tiempo real (Open-Meteo): clima actual y de los próximos días, con temperatura, probabilidad de lluvia y viento. Si no se pasa lugar, usa la ubicación del GPS.","parameters":{"type":"object","properties":{"lugar":{"type":"string","description":"Ciudad, por ejemplo 'Rosario, Argentina'. Vacío = ubicación actual."},"dias":{"type":"integer","description":"Cuántos días de pronóstico (1 a 7). Por defecto 3."}}}}"""),
        )

        val QUE_ESTA_HACIENDO = mapOf(
            "buscar_web" to "Buscando en internet...",
            "ver_ubicacion" to "Viendo dónde estás...",
            "ver_clima" to "Viendo el clima...",
        )

        val DESCRIPCION_CLIMA = mapOf(
            0 to "despejado", 1 to "mayormente despejado", 2 to "parcialmente nublado", 3 to "nublado",
            45 to "niebla", 48 to "niebla con escarcha",
            51 to "llovizna débil", 53 to "llovizna", 55 to "llovizna intensa",
            56 to "llovizna helada", 57 to "llovizna helada intensa",
            61 to "lluvia débil", 63 to "lluvia", 65 to "lluvia fuerte",
            66 to "lluvia helada", 67 to "lluvia helada fuerte",
            71 to "nevada débil", 73 to "nevada", 75 to "nevada fuerte", 77 to "granizo fino",
            80 to "chaparrones débiles", 81 to "chaparrones", 82 to "chaparrones fuertes",
            85 to "nevadas cortas", 86 to "nevadas fuertes",
            95 to "tormenta", 96 to "tormenta con granizo", 99 to "tormenta fuerte con granizo",
        )

        private val FORMATO_AR = DateTimeFormatter.ofPattern("dd/MM/yyyy")

        /** "Tue, 11 Mar 2025 17:00:00 GMT" o "2025-03-11..." -> "11/03/2025". Sin fecha -> "sin fecha" */
        fun formatearFecha(texto: String?): String {
            if (texto.isNullOrBlank()) return "sin fecha"
            val intentos = listOf<(String) -> LocalDate>(
                { ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME).toLocalDate() },
                { OffsetDateTime.parse(it).toLocalDate() },
                { java.time.LocalDateTime.parse(it).toLocalDate() },
                { LocalDate.parse(it.take(10)) },
            )
            for (f in intentos) {
                try { return f(texto.trim()).format(FORMATO_AR) } catch (_: Exception) {}
            }
            return "sin fecha"
        }

        private fun codificar(s: String) = URLEncoder.encode(s, "UTF-8")
    }

    private var ubicacionGuardada: JSONObject? = null

    /** Ejecuta la herramienta que pidió Gemini. "fuentes" es la lista de abajo de la respuesta. */
    suspend fun ejecutar(nombre: String, args: JSONObject, p: Personalidad, fuentes: MutableList<Fuente>): JSONObject {
        return try {
            when (nombre) {
                "buscar_web" -> {
                    // El filtro de 7 días no lo decide la IA: viene fijo de la personalidad
                    val resultados = buscarEnTavily(args.optString("consulta"), p.soloRecientes)
                    for (i in 0 until resultados.length()) {
                        val r = resultados.getJSONObject(i)
                        if (fuentes.none { it.link == r.getString("link") }) {
                            fuentes.add(Fuente(r.optString("titulo"), r.getString("link"), r.optString("fecha")))
                        }
                    }
                    JSONObject().put("resultados", resultados)
                }
                "ver_ubicacion" -> JSONObject().put("ubicacion", verUbicacion())
                "ver_clima" -> {
                    val clima = verClima(args.optString("lugar"), args.optInt("dias", 3))
                    fuentes.add(Fuente("Open-Meteo: pronóstico para " + clima.getString("lugar"),
                        "https://open-meteo.com/", LocalDate.now().format(FORMATO_AR)))
                    JSONObject().put("clima", clima)
                }
                else -> JSONObject().put("error", "No existe la herramienta $nombre")
            }
        } catch (e: Exception) {
            // Los errores de Tavily (clave, créditos) se muestran en pantalla
            if (nombre == "buscar_web") throw e
            // Los demás se le avisan a Gemini, para que le pregunte al usuario
            JSONObject().put("error", e.message ?: "error")
        }
    }

    // ============================================================
    //  Ubicación: GPS aproximado del celular + OpenStreetMap
    // ============================================================
    @SuppressLint("MissingPermission") // se pide justo antes
    private suspend fun pedirGPS(): Location {
        if (!pedirPermisoUbicacion()) {
            throw Exception("El usuario no dio permiso de ubicación. Preguntale la ciudad.")
        }
        val gestor = contexto.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val proveedor = when {
            gestor.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            gestor.isProviderEnabled(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
            else -> throw Exception("La ubicación del celular está apagada. Preguntale la ciudad.")
        }
        // Si hay una de hace menos de 10 minutos, sirve
        gestor.getLastKnownLocation(proveedor)?.let {
            if (System.currentTimeMillis() - it.time < 10 * 60_000) return it
        }
        val lugar = withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine<Location?> { c ->
                gestor.getCurrentLocation(proveedor, null, contexto.mainExecutor) { c.resume(it) }
            }
        }
        return lugar ?: throw Exception("No hay señal de ubicación. Preguntale la ciudad.")
    }

    private suspend fun verUbicacion(): JSONObject {
        ubicacionGuardada?.let { return it }
        val gps = pedirGPS()
        val lat = String.format(Locale.US, "%.4f", gps.latitude)
        val lon = String.format(Locale.US, "%.4f", gps.longitude)
        var ciudad = ""; var provincia = ""; var pais = ""
        try {
            val r = Red.conectar("OpenStreetMap",
                "https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=10&accept-language=es&lat=$lat&lon=$lon")
            val d = JSONObject(r.cuerpo).optJSONObject("address") ?: JSONObject()
            ciudad = listOf("city", "town", "village", "municipality", "county")
                .map { d.optString(it) }.firstOrNull { it.isNotBlank() } ?: ""
            provincia = d.optString("state")
            pais = d.optString("country")
        } catch (_: Exception) {
            // sin nombre de ciudad igual sirven las coordenadas
        }
        return JSONObject().put("ciudad", ciudad).put("provincia", provincia).put("pais", pais)
            .put("latitud", lat.toDouble()).put("longitud", lon.toDouble())
            .also { ubicacionGuardada = it }
    }

    // ============================================================
    //  Clima: Open-Meteo (gratis, sin clave)
    // ============================================================
    private suspend fun buscarLugar(nombre: String): Triple<String, Double, Double> {
        val ciudad = nombre.split(",")[0].trim()
        val r = Red.conectar("Open-Meteo",
            "https://geocoding-api.open-meteo.com/v1/search?count=5&language=es&name=" + codificar(ciudad))
        val resultados = JSONObject(r.cuerpo).optJSONArray("results") ?: JSONArray()
        if (resultados.length() == 0) throw Exception("No encontré el lugar \"$nombre\".")
        val resto = nombre.lowercase()
        val lista = (0 until resultados.length()).map { resultados.getJSONObject(it) }
        val elegido = lista.firstOrNull { x ->
            val pais = x.optString("country").lowercase()
            val prov = x.optString("admin1").lowercase()
            (pais.isNotBlank() && pais in resto) || (prov.isNotBlank() && prov in resto)
        } ?: lista[0]
        val nombreLargo = listOf("name", "admin1", "country").map { elegido.optString(it) }
            .filter { it.isNotBlank() }.joinToString(", ")
        return Triple(nombreLargo, elegido.getDouble("latitude"), elegido.getDouble("longitude"))
    }

    private suspend fun verClima(lugar: String?, dias: Int): JSONObject {
        val (nombre, lat, lon) = if (!lugar.isNullOrBlank()) buscarLugar(lugar) else {
            val u = verUbicacion()
            val n = listOf(u.optString("ciudad"), u.optString("provincia")).filter { it.isNotBlank() }
                .joinToString(", ").ifBlank { "tu ubicación" }
            Triple(n, u.getDouble("latitud"), u.getDouble("longitud"))
        }
        val cantidad = dias.coerceIn(1, 7)
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&timezone=auto&forecast_days=$cantidad" +
            "&current=temperature_2m,apparent_temperature,precipitation,weather_code,wind_speed_10m" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min," +
            "precipitation_probability_max,precipitation_sum,wind_speed_10m_max"
        val r = Red.conectar("Open-Meteo", url)
        val datos = JSONObject(r.cuerpo)
        if (!r.ok) throw Exception("Open-Meteo no respondió: " + datos.optString("reason", r.codigo.toString()))
        val c = datos.getJSONObject("current")
        val d = datos.getJSONObject("daily")
        fun estado(codigo: Int) = DESCRIPCION_CLIMA[codigo] ?: "código $codigo"
        val fechas = d.getJSONArray("time")
        val pronostico = JSONArray()
        for (i in 0 until fechas.length()) {
            pronostico.put(JSONObject()
                .put("fecha", fechas.getString(i))
                .put("estado", estado(d.getJSONArray("weather_code").optInt(i)))
                .put("minima_c", d.getJSONArray("temperature_2m_min").opt(i))
                .put("maxima_c", d.getJSONArray("temperature_2m_max").opt(i))
                .put("probabilidad_lluvia_pct", d.getJSONArray("precipitation_probability_max").opt(i))
                .put("lluvia_mm", d.getJSONArray("precipitation_sum").opt(i))
                .put("viento_max_kmh", d.getJSONArray("wind_speed_10m_max").opt(i)))
        }
        return JSONObject().put("lugar", nombre)
            .put("ahora", JSONObject()
                .put("hora", c.optString("time"))
                .put("estado", estado(c.optInt("weather_code")))
                .put("temperatura_c", c.opt("temperature_2m"))
                .put("sensacion_termica_c", c.opt("apparent_temperature"))
                .put("lluvia_mm", c.opt("precipitation"))
                .put("viento_kmh", c.opt("wind_speed_10m")))
            .put("pronostico", pronostico)
    }

    // ============================================================
    //  Buscador: Tavily
    // ============================================================
    private suspend fun buscarEnTavily(consulta: String, soloUltimaSemana: Boolean): JSONArray {
        val pedido = JSONObject()
            .put("query", consulta)
            .put("search_depth", "basic") // 1 crédito (el plan gratis trae 1000 por mes)
            .put("max_results", 5)
            .put("include_published_date", true)
        if (soloUltimaSemana) {
            pedido.put("time_range", "week").put("filter_by_published_date", true)
        }
        val r = Red.conectar("Tavily", "https://api.tavily.com/search", pedido.toString(),
            mapOf("Authorization" to "Bearer " + claveTavily()))
        if (!r.ok) {
            throw Exception(when (r.codigo) {
                401 -> "La clave de Tavily no es válida. Revisala en ⚙️."
                429, 432 -> "Se terminaron los créditos de Tavily de este mes."
                else -> "Error de Tavily ${r.codigo}: ${r.cuerpo.take(300)}"
            })
        }
        val resultados = JSONObject(r.cuerpo).optJSONArray("results") ?: JSONArray()
        val salida = JSONArray()
        for (i in 0 until resultados.length()) {
            val x = resultados.getJSONObject(i)
            salida.put(JSONObject()
                .put("titulo", x.optString("title"))
                .put("link", x.optString("url"))
                .put("fecha", formatearFecha(x.optString("published_date")))
                .put("contenido", x.optString("content")))
        }
        return salida
    }
}
