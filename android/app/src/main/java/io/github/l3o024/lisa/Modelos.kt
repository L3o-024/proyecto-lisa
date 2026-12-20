package io.github.l3o024.lisa

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Modelos de Gemini: lista, elección y cambio automático (igual que modelos.js).
 *  - Se arma la lista de modelos de la clave (Flash-Lite estable -> Flash -> de prueba -> Pro).
 *    Flash-Lite va primero porque el plan gratis le da muchas más consultas por día que a Flash.
 *  - Se usa el elegido; si se agota, el siguiente. Cuando se renueva el límite, vuelve al elegido.
 */
class Modelos(private val almacen: Almacen, private val ahora: () -> Long = System::currentTimeMillis) {

    var elegido: String?
        get() = almacen.leer("modeloElegido")
        set(valor) = almacen.guardar("modeloElegido", valor)

    // ---------- Orden ----------
    companion object {
        const val URL = "https://generativelanguage.googleapis.com/v1beta/models"

        /** 0 Flash-Lite estable, 1 Flash estable, 2 Lite prueba, 3 Flash prueba, 4 Pro, 5 Pro prueba */
        fun grupo(nombre: String): Int {
            val prueba = Regex("(preview|exp)").containsMatchIn(nombre)
            return when {
                "-pro" in nombre -> if (prueba) 5 else 4
                "-lite" in nombre -> if (prueba) 2 else 0
                else -> if (prueba) 3 else 1
            }
        }

        fun version(nombre: String): Double =
            Regex("^gemini-([\\d.]+)").find(nombre)?.groupValues?.get(1)?.trimEnd('.')?.toDoubleOrNull() ?: 0.0

        /** De la respuesta de Google a la lista ordenada, sin variantes especiales. */
        fun filtrarYOrdenar(json: String, inexistentes: List<String>): List<String> {
            val modelos = JSONObject(json).optJSONArray("models") ?: JSONArray()
            val nombres = (0 until modelos.length()).map { modelos.getJSONObject(it) }
                .filter { m ->
                    val metodos = m.optJSONArray("supportedGenerationMethods") ?: JSONArray()
                    (0 until metodos.length()).any { metodos.getString(it) == "generateContent" }
                }
                .map { it.getString("name").removePrefix("models/") }
                .filter { Regex("^gemini-[\\d.]+-(flash|pro)").containsMatchIn(it) }
                .filterNot { Regex("(image|tts|live|audio|embedding|thinking|computer|robotics|native)").containsMatchIn(it) }
                .filterNot { Regex("-\\d{3}$").containsMatchIn(it) }
                .filterNot { it in inexistentes }
            return nombres.sortedWith(
                compareBy<String> { grupo(it) }
                    .thenByDescending { version(it) }
                    .thenBy { it.length }
            )
        }
    }

    // ---------- Lista (se renueva una vez por día) ----------
    suspend fun lista(clave: String, forzar: Boolean = false): List<String> {
        val hoy = LocalDate.now().toString()
        val guardada = almacen.leer("listaModelos")
        if (!forzar && guardada != null && almacen.leer("listaModelosFecha") == hoy) {
            return JSONArray(guardada).let { a -> (0 until a.length()).map { a.getString(it) } }
        }
        val r = Red.conectar("Gemini", "$URL?pageSize=1000", encabezados = mapOf("x-goog-api-key" to clave))
        if (!r.ok) throw Exception(Gemini.explicarError(r.codigo, r.cuerpo))
        val lista = filtrarYOrdenar(r.cuerpo, inexistentes())
        if (lista.isEmpty()) throw Exception("No encontré modelos Gemini disponibles para tu clave.")
        almacen.guardar("listaModelos", JSONArray(lista).toString())
        almacen.guardar("listaModelosFecha", hoy)
        return lista
    }

    // ---------- Los que Google lista pero dan 404 ----------
    fun inexistentes(): List<String> = try {
        JSONArray(almacen.leer("modelosInexistentes") ?: "[]").let { a -> (0 until a.length()).map { a.getString(it) } }
    } catch (e: Exception) { emptyList() }

    fun marcarInexistente(modelo: String) {
        val lista = inexistentes().toMutableList()
        if (modelo !in lista) lista.add(modelo)
        almacen.guardar("modelosInexistentes", JSONArray(lista).toString())
    }

    // ---------- Agotados: { modelo: hora en que vuelve } ----------
    fun agotados(): Map<String, Long> {
        val json = try { JSONObject(almacen.leer("modelosAgotados") ?: "{}") } catch (e: Exception) { JSONObject() }
        val t = ahora()
        return json.keys().asSequence().associateWith { json.getLong(it) }.filterValues { it > t }
    }

    fun marcarAgotado(modelo: String, esDiario: Boolean, minutos: Int = 1) {
        val mapa = agotados().toMutableMap()
        mapa[modelo] = if (esDiario) proximaMedianocheCalifornia() else ahora() + minutos * 60_000L
        almacen.guardar("modelosAgotados", JSONObject(mapa as Map<*, *>).toString())
    }

    fun olvidarAgotados() = almacen.guardar("modelosAgotados", null)

    /** El límite diario de Gemini se renueva a la medianoche de California. */
    fun proximaMedianocheCalifornia(): Long {
        val zona = ZoneId.of("America/Los_Angeles")
        val enCalifornia = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(ahora()), zona)
        return enCalifornia.toLocalDate().plusDays(1).atStartOfDay(zona).toInstant().toEpochMilli()
    }

    /** Empieza por el elegido y sigue hacia abajo (dando la vuelta). null = todos agotados. */
    fun enUso(lista: List<String>): String? {
        val agotados = agotados()
        val desde = lista.indexOf(elegido).coerceAtLeast(0)
        val orden = lista.drop(desde) + lista.take(desde)
        return orden.firstOrNull { it !in agotados }
    }
}
