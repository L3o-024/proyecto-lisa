package io.github.l3o024.lisa

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class Tipo { USUARIO, IA, AVISO, ERROR, RECORDAR }
enum class EstadoEsfera { QUIETA, ESCUCHANDO, PENSANDO, HABLANDO }

data class Burbuja(
    val tipo: Tipo,
    val texto: String,
    val quien: String? = null,          // clave de la personalidad que respondió
    val fuentes: List<Fuente> = emptyList(),
    val segundos: String? = null,
    val reintentar: Boolean = false,    // muestra el botón "Reintentar"
    val foto: String? = null,           // ruta de la foto que mandó el usuario
)

/** La marca que pone una personalidad para derivar: [DERIVAR:Rocky] */
val MARCA_DERIVAR = Regex("\\[DERIVAR:\\s*([^\\]\\s]+)\\s*]", RegexOption.IGNORE_CASE)

/** La marca para proponer guardar un dato en "Sobre mí": [RECORDAR: Vendió la moto] */
val MARCA_RECORDAR = Regex("\\[RECORDAR:\\s*([^\\]]+?)\\s*]", RegexOption.IGNORE_CASE)

/** Saca las marcas de la respuesta, para mostrarla y leerla en voz alta. */
fun sinMarcas(texto: String) = texto.replace(MARCA_DERIVAR, "").replace(MARCA_RECORDAR, "").trim()

/** El dato que la personalidad propone recordar, si no está ya en "Sobre mí". */
fun datoParaRecordar(texto: String, sobreMi: String): String? {
    val dato = MARCA_RECORDAR.find(texto)?.groupValues?.get(1)?.trim()?.trimEnd('.') ?: return null
    if (dato.isEmpty() || sobreMi.contains(dato, ignoreCase = true)) return null
    return dato
}

/** Todo el chat: mensajes, personalidad activa, derivación y guardado (como app.js). */
class Charla(private val app: Application) : AndroidViewModel(app) {
    val ajustes = Ajustes(app)
    val modelos = Modelos(ajustes)

    /** Lo pone la pantalla: pide un permiso al usuario y dice si lo dio. */
    var pedirPermiso: suspend (String) -> Boolean = { false }

    val voz = Voz(app) { hablando -> if (!hablando && esfera == EstadoEsfera.HABLANDO) esfera = EstadoEsfera.QUIETA }

    private val herramientas = Herramientas(app, { ajustes.claveTavily },
        { pedirPermiso(android.Manifest.permission.ACCESS_COARSE_LOCATION) })

    val gemini = Gemini(
        modelos, { ajustes.claveGemini }, { ajustes.sobreMi }, herramientas,
        leerArchivo = { ruta -> app.assets.open(ruta).bufferedReader().use { it.readText() } },
        avisarEnChat = { texto -> burbujas.add(Burbuja(Tipo.AVISO, texto)) },
        alCambiarModelo = { lista, enUso -> listaModelos = lista; modeloEnUso = enUso },
    )

    // ---------- Estado que ve la pantalla ----------
    val burbujas = mutableStateListOf<Burbuja>()
    var personalidad by mutableStateOf(Equipo.lisa); private set
    var esfera by mutableStateOf(EstadoEsfera.QUIETA)
    var pensando by mutableStateOf<String?>(null); private set   // texto del cartelito de espera
    var inicioPensando by mutableStateOf(0L); private set
    var listaModelos by mutableStateOf<List<String>>(emptyList()); private set
    var modeloEnUso by mutableStateOf<String?>(null); private set
    var mostrarConfig by mutableStateOf(!ajustes.tieneClaves)
    /** Foto elegida que todavía no se mandó (se ve chiquita arriba de la barra) */
    var fotoPendiente by mutableStateOf<String?>(null); private set
    var preparandoFoto by mutableStateOf(false); private set

    /** Las charlas guardadas (se declaran antes del init, que abre la última) */
    val charlas = Charlas(java.io.File(app.filesDir, "charlas"))
    /** La charla que está abierta ahora (su archivo en charlas/) */
    private var idActual = ajustes.leer("charlaActual") ?: charlas.nuevoId()
    var mostrarCharlas by mutableStateOf(false)
    var listaCharlas by mutableStateOf<List<ResumenCharla>>(emptyList()); private set
    /** Historial en el formato de Gemini */
    private var historial = mutableListOf<Contenido>()
    private var relojHablando: Job? = null
    private var avisoVozMostrado = false

    /** Botón "Probar voz" de ⚙️: lee una frase y muestra el estado de la voz. */
    fun probarVoz(): String {
        val ok = voz.decir("Hola, soy ${personalidad.nombre}. Así sueno.", personalidad)
        if (ok) esfera = EstadoEsfera.HABLANDO
        return voz.estado + if (ok) " Si no escuchás nada, subí el volumen multimedia." else ""
    }

    init {
        voz.alFallar = { motivo -> burbujas.add(Burbuja(Tipo.AVISO, motivo)) }
        // Versión nueva de la app: se olvidan los modelos apartados
        if (ajustes.leer("versionVista") != BuildConfig.VERSION_NAME) {
            modelos.olvidarAgotados()
            ajustes.guardar("versionVista", BuildConfig.VERSION_NAME)
        }
        // Una sola vez: ahora Flash-Lite va primero, así que se olvida el modelo elegido antes
        if (ajustes.leer("ordenLite") == null) {
            modelos.elegido = null
            ajustes.guardar("ordenLite", "1")
        }
        if (!recuperar()) nuevaCharla()
        prepararSelector()
    }

    fun prepararSelector() {
        if (ajustes.claveGemini.isBlank()) return
        viewModelScope.launch {
            try {
                val lista = modelos.lista(ajustes.claveGemini)
                listaModelos = lista
                modeloEnUso = modelos.enUso(lista)
            } catch (_: Exception) { /* se reintenta al mandar el primer mensaje */ }
        }
    }

    fun elegirModelo(modelo: String) {
        modelos.elegido = modelo
        modeloEnUso = modelos.enUso(listaModelos)
    }

    // ---------- Personalidad ----------
    private fun cambiarPersonalidad(p: Personalidad) {
        personalidad = p
        esfera = EstadoEsfera.QUIETA
    }

    fun volverConLisa() {
        voz.callar()
        cambiarPersonalidad(Equipo.lisa)
        historial.clear()
        aviso("Volviste con Lisa")
    }

    private fun aviso(texto: String) { burbujas.add(Burbuja(Tipo.AVISO, texto)); guardar() }

    // ---------- Memoria automática ----------
    /** Respuesta a "¿Lo guardo en Sobre mí?": si dice que sí, se agrega como una línea más. */
    fun responderRecordar(indice: Int, guardarlo: Boolean) {
        val b = burbujas.getOrNull(indice) ?: return
        if (b.tipo != Tipo.RECORDAR) return
        if (guardarlo) {
            val actual = ajustes.sobreMi.trimEnd()
            ajustes.sobreMi = (if (actual.isEmpty()) "" else actual + "\n") + "- " + b.texto
        }
        burbujas[indice] = Burbuja(Tipo.AVISO, if (guardarlo) "Guardado en Sobre mí: ${b.texto}" else "No lo guardé.")
        guardar()
    }

    // ---------- Fotos ----------
    /** El usuario eligió o sacó una foto: se achica en segundo plano y queda esperando a que mande. */
    fun ponerFoto(uri: android.net.Uri) {
        preparandoFoto = true
        viewModelScope.launch {
            val ruta = withContext(Dispatchers.IO) { Fotos.preparar(app, uri) }
            preparandoFoto = false
            if (ruta == null) aviso("No pude abrir esa foto. Probá con otra.")
            else fotoPendiente = ruta
        }
    }

    fun sacarFoto() { fotoPendiente?.let { java.io.File(it).delete() }; fotoPendiente = null }

    // ---------- Mandar un mensaje ----------
    fun enviar(texto: String) {
        val foto = fotoPendiente
        // Con foto se puede mandar sin escribir nada
        val pedido = texto.trim().ifEmpty { if (foto != null) "Mirá esta foto." else "" }
        if (pedido.isEmpty() || pensando != null || preparandoFoto) return
        if (!ajustes.tieneClaves) { mostrarConfig = true; return }
        voz.callar()
        fotoPendiente = null
        burbujas.add(Burbuja(Tipo.USUARIO, texto.trim(), foto = foto))
        historial.add(mensajeUsuario(pedido, listOfNotNull(foto)))
        guardar()
        viewModelScope.launch { responderYDerivar(pedido) }
    }

    fun reintentar(indice: Int) {
        val ultimo = historial.lastOrNull() ?: return
        if (indice in burbujas.indices) burbujas.removeAt(indice)
        viewModelScope.launch { responderYDerivar(textoDe(ultimo)) }
    }

    /** Pide la respuesta y, si deriva con [DERIVAR:Nombre], cambia y le pasa el pedido. Máximo 2 pases. */
    private suspend fun responderYDerivar(pedido: String) {
        var respuesta = responder()
        var pases = 0
        while (respuesta != null && pases < 2) {
            val marca = MARCA_DERIVAR.find(respuesta) ?: break
            val destino = Equipo.buscar(marca.groupValues[1])
            if (destino == null || destino == personalidad) break
            val anterior = personalidad
            // La foto del pedido también pasa a la nueva personalidad (si no, Homer no ve la heladera)
            val fotos = historial.lastOrNull { it.optString("role") == "user" && fotosDe(it).isNotEmpty() }
                ?.let { fotosDe(it) } ?: emptyList()
            val resumen = historial.takeLast(6).joinToString("\n") {
                (if (it.optString("role") == "user") "Usuario" else anterior.nombre) + ": " + textoDe(it)
            }
            cambiarPersonalidad(destino)
            aviso("${anterior.nombre} te pasó con ${destino.nombre}")
            historial = mutableListOf(mensajeUsuario(
                "(Contexto: el usuario venía hablando con ${anterior.nombre}, que te pasó el pedido. " +
                "Lo último que hablaron:\n$resumen)\n\nPedido del usuario: $pedido", fotos))
            respuesta = responder()
            pases++
        }
    }

    /** Pide una respuesta a la personalidad actual y la muestra. Devuelve el texto o null si falló. */
    private suspend fun responder(): String? {
        val p = personalidad
        relojHablando?.cancel()
        esfera = EstadoEsfera.PENSANDO
        inicioPensando = System.currentTimeMillis()
        pensando = "${p.nombre} está pensando..."
        try {
            val (texto, fuentes) = gemini.preguntar(p, historial) { pensando = it }
            val visible = sinMarcas(texto)
            burbujas.add(Burbuja(Tipo.IA, visible, p.clave, fuentes, segundos()))
            datoParaRecordar(texto, ajustes.sobreMi)?.let { burbujas.add(Burbuja(Tipo.RECORDAR, it, p.clave)) }
            historial.add(mensajeModelo(visible))
            guardar()
            hablar(visible, p)
            return texto
        } catch (e: Exception) {
            esfera = EstadoEsfera.QUIETA
            burbujas.add(Burbuja(Tipo.ERROR, e.message ?: "Error desconocido", segundos = segundos()))
            // se saca la pregunta que falló, para poder volver a mandarla
            if (historial.isNotEmpty()) historial.removeAt(historial.lastIndex)
            guardar()
            return null
        } finally {
            pensando = null
        }
    }

    private fun segundos() = String.format(java.util.Locale.forLanguageTag("es-AR"), "%.1f s",
        (System.currentTimeMillis() - inicioPensando) / 1000.0)

    /** Lee la respuesta en voz alta; si la voz está apagada, la esfera "habla" un rato. */
    private fun hablar(texto: String, p: Personalidad) {
        // Una derivación ("te paso con Rocky") no se lee: enseguida habla la otra
        if (MARCA_DERIVAR.containsMatchIn(texto)) { esfera = EstadoEsfera.QUIETA; return }
        esfera = EstadoEsfera.HABLANDO
        if (ajustes.leerEnVozAlta) {
            if (voz.decir(texto, p)) return
            // Avisa una sola vez por qué no habla
            if (!avisoVozMostrado) { avisoVozMostrado = true; aviso("No puedo leer en voz alta. ${voz.estado}") }
        }
        relojHablando = viewModelScope.launch {
            delay(minOf(6000L, 1500L + texto.length * 15L))
            if (esfera == EstadoEsfera.HABLANDO) esfera = EstadoEsfera.QUIETA
        }
    }

    // ---------- Micrófono ----------
    fun escuchar() {
        if (pensando != null) return
        viewModelScope.launch {
            if (!pedirPermiso(android.Manifest.permission.RECORD_AUDIO)) {
                aviso("Sin permiso de micrófono no puedo escucharte. Lo podés dar en Ajustes de Android → Apps → Lisa.")
                return@launch
            }
            voz.callar()
            esfera = EstadoEsfera.ESCUCHANDO
            val resultado = voz.escuchar()
            esfera = EstadoEsfera.QUIETA
            resultado.onSuccess { enviar(it) }.onFailure { aviso(it.message ?: "No te escuché.") }
        }
    }

    fun dejarDeEscuchar() = voz.dejarDeEscuchar()

    // ---------- Probar modelos ----------
    var resultadoPrueba by mutableStateOf<String?>(null); private set
    fun probarModelos() {
        if (ajustes.claveGemini.isBlank()) { resultadoPrueba = "Primero cargá la clave de Gemini."; return }
        resultadoPrueba = "Probando... (puede tardar hasta 20 segundos)"
        viewModelScope.launch {
            try {
                val lista = modelos.lista(ajustes.claveGemini, forzar = true)
                val resultados = lista.map { m -> async { m to gemini.probarModelo(m) } }.awaitAll()
                val texto = StringBuilder("| Modelo | Resultado | Tiempo |\n|---|---|---|\n")
                for ((m, r) in resultados) texto.append("| $m | ${r.second} | ${r.third / 100 / 10.0} s |\n")
                val andan = resultados.filter { it.second.first }.sortedBy { it.second.third }
                // Se prefiere un Flash-Lite (más cupo gratis); si ninguno anda, el más rápido
                val elegido = andan.firstOrNull { "lite" in it.first && "pro" !in it.first } ?: andan.firstOrNull()
                if (elegido != null) {
                    modelos.elegido = elegido.first
                    texto.append("\nElegí **${elegido.first}**. Lo podés cambiar arriba.")
                } else texto.append("\nNo respondió ninguno. Probá de nuevo en unos minutos.")
                resultadoPrueba = texto.toString()
                listaModelos = modelos.lista(ajustes.claveGemini, forzar = true)
                modeloEnUso = modelos.enUso(listaModelos)
            } catch (e: Exception) {
                resultadoPrueba = e.message
            }
        }
    }

    // ---------- Varias charlas guardadas ----------

    fun abrirListaCharlas() {
        listaCharlas = charlas.lista()
        mostrarCharlas = true
    }

    /** Empieza una charla en blanco. La anterior queda guardada en la lista. */
    fun nuevaCharla() {
        voz.callar()
        limpiar()
        idActual = charlas.nuevoId()
        ajustes.guardar("charlaActual", idActual)
        burbujas.add(Burbuja(Tipo.IA, "Hola, soy **Lisa**. ¿En qué te ayudo?", "lisa"))
        mostrarCharlas = false
    }

    fun abrirCharla(id: String) {
        if (pensando != null) return
        val datos = charlas.leer(id) ?: return
        voz.callar()
        limpiar()
        idActual = id
        ajustes.guardar("charlaActual", id)
        cargar(datos)
        mostrarCharlas = false
    }

    fun borrarCharla(id: String) {
        if (pensando != null) return
        charlas.borrar(id)
        if (id == idActual) nuevaCharla()
        borrarFotosSinUso()
        listaCharlas = charlas.lista()
    }

    private fun limpiar() {
        burbujas.clear()
        historial.clear()
        fotoPendiente = null
        cambiarPersonalidad(Equipo.lisa)
    }

    private fun guardar() {
        // Una charla sin ningún mensaje del usuario no se guarda (sería solo el "Hola")
        val primero = burbujas.firstOrNull { it.tipo == Tipo.USUARIO } ?: return
        val b = JSONArray()
        for (x in burbujas) {
            if (x.reintentar) continue
            val f = JSONArray()
            x.fuentes.forEach { f.put(JSONObject().put("t", it.titulo).put("l", it.link).put("f", it.fecha)) }
            b.put(JSONObject().put("tipo", x.tipo.name).put("texto", x.texto).put("quien", x.quien)
                .put("fuentes", f).put("seg", x.segundos).put("foto", x.foto))
        }
        val h = JSONArray(); historial.forEach { h.put(it) }
        charlas.guardar(idActual, JSONObject().put("burbujas", b).put("historial", h)
            .put("personalidad", personalidad.clave)
            .put("titulo", Charlas.titulo(primero.texto, primero.foto != null))
            .put("actualizada", System.currentTimeMillis()))
        ajustes.guardar("charlaActual", idActual)
    }

    /** Al abrir la app: vuelve a la última charla. Devuelve false si no había ninguna. */
    private fun recuperar(): Boolean {
        // Versiones anteriores guardaban una sola charla en los ajustes: se pasa a la lista
        ajustes.leer("charla")?.let { vieja ->
            try {
                val datos = JSONObject(vieja)
                val b = datos.optJSONArray("burbujas")
                val primero = (0 until (b?.length() ?: 0)).map { b!!.getJSONObject(it) }
                    .firstOrNull { it.optString("tipo") == Tipo.USUARIO.name }
                if (primero != null) {
                    datos.put("titulo", Charlas.titulo(primero.optString("texto"), false))
                        .put("actualizada", System.currentTimeMillis())
                    charlas.guardar(idActual, datos)
                }
            } catch (_: Exception) { }
            ajustes.guardar("charla", null)
        }
        val datos = charlas.leer(idActual) ?: return false
        return cargar(datos)
    }

    private fun cargar(json: JSONObject): Boolean {
        val b = json.optJSONArray("burbujas") ?: return false
        if (b.length() == 0) return false
        for (i in 0 until b.length()) {
            val x = b.getJSONObject(i)
            val f = x.optJSONArray("fuentes") ?: JSONArray()
            burbujas.add(Burbuja(Tipo.valueOf(x.getString("tipo")), x.getString("texto"),
                x.optString("quien").ifBlank { null },
                (0 until f.length()).map { f.getJSONObject(it).let { y -> Fuente(y.optString("t"), y.optString("l"), y.optString("f")) } },
                x.optString("seg").ifBlank { null }, foto = x.optString("foto").ifBlank { null }))
        }
        val h = json.optJSONArray("historial") ?: JSONArray()
        historial = (0 until h.length()).map { h.getJSONObject(it) }.toMutableList()
        personalidad = Equipo.buscar(json.optString("personalidad")) ?: Equipo.lisa
        // Si lo último es una pregunta sin respuesta, se cortó mientras pensaba
        if (historial.lastOrNull()?.optString("role") == "user") {
            burbujas.add(Burbuja(Tipo.AVISO, "La respuesta anterior se cortó (se cerró la app mientras pensaba).", reintentar = true))
        }
        return true
    }

    /** Borra del celular las fotos que ya no aparecen en ninguna charla. */
    private fun borrarFotosSinUso() {
        val enUso = charlas.fotosEnUso() + burbujas.mapNotNull { it.foto } + historial.flatMap { fotosDe(it) } +
            listOfNotNull(fotoPendiente)
        Fotos.borrarSalvo(app, enUso)
    }

    override fun onCleared() {
        voz.cerrar()
        super.onCleared()
    }
}
