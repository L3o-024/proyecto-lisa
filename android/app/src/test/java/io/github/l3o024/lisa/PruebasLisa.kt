package io.github.l3o024.lisa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

class AlmacenEnMemoria : Almacen {
    val datos = mutableMapOf<String, String>()
    override fun leer(clave: String) = datos[clave]
    override fun guardar(clave: String, valor: String?) { if (valor == null) datos.remove(clave) else datos[clave] = valor }
}

class PruebasModelos {
    private val respuestaGoogle = """{"models":[
        {"name":"models/gemini-3.5-pro","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3.5-flash","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3.0-flash","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3.5-flash-lite","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3.6-flash-preview","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3.5-flash-tts","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3.5-flash-001","supportedGenerationMethods":["generateContent"]},
        {"name":"models/text-embedding-004","supportedGenerationMethods":["embedContent"]}
    ]}"""

    @Test fun ordenaComoLaWeb() {
        val lista = Modelos.filtrarYOrdenar(respuestaGoogle, emptyList())
        assertEquals(listOf("gemini-3.5-flash-lite", "gemini-3.5-flash", "gemini-3.0-flash",
            "gemini-3.6-flash-preview", "gemini-3.5-pro"), lista)
    }

    @Test fun sacaLosInexistentes() {
        val lista = Modelos.filtrarYOrdenar(respuestaGoogle, listOf("gemini-3.5-flash-lite"))
        assertEquals("gemini-3.5-flash", lista.first())
    }

    @Test fun siSeAgotaPasaAlSiguienteYDespuesVuelve() {
        var ahora = 1_000_000L
        val m = Modelos(AlmacenEnMemoria()) { ahora }
        val lista = listOf("a", "b", "c")
        m.elegido = "a"
        assertEquals("a", m.enUso(lista))
        m.marcarAgotado("a", esDiario = false, minutos = 1)
        assertEquals("b", m.enUso(lista))
        ahora += 61_000
        assertEquals("a", m.enUso(lista))
    }

    @Test fun todosAgotadosDaNull() {
        val m = Modelos(AlmacenEnMemoria()) { 0L }
        listOf("a", "b").forEach { m.marcarAgotado(it, esDiario = true) }
        assertNull(m.enUso(listOf("a", "b")))
    }

    @Test fun elLimiteDiarioVuelveALaMedianocheDeCalifornia() {
        val zona = ZoneId.of("America/Los_Angeles")
        val ahora = ZonedDateTime.of(2026, 12, 19, 15, 30, 0, 0, zona).toInstant().toEpochMilli()
        val vuelve = Modelos(AlmacenEnMemoria()) { ahora }.proximaMedianocheCalifornia()
        assertEquals(ZonedDateTime.of(2026, 12, 20, 0, 0, 0, 0, zona).toInstant().toEpochMilli(), vuelve)
    }
}

class PruebasDerivacion {
    @Test fun encuentraLaMarca() {
        val m = MARCA_DERIVAR.find("Esto es para Rocky, te paso con él. [DERIVAR: Rocky ]")
        assertEquals("Rocky", m!!.groupValues[1])
        assertEquals(Equipo.buscar("rocky"), Equipo.buscar(m.groupValues[1]))
    }

    @Test fun laMarcaNoSeMuestra() {
        assertEquals("Te paso con Fleming.", "Te paso con Fleming. [derivar:Fleming]".replace(MARCA_DERIVAR, "").trim())
    }

    @Test fun nombreDesconocidoDaNull() = assertNull(Equipo.buscar("Bart"))

    @Test fun deTurnoCambiaCadaMediaHora() {
        val media = 30 * 60 * 1000L
        assertEquals(Equipo.todas[0], Equipo.deTurno(0))
        assertEquals(Equipo.todas[1], Equipo.deTurno(media))
        assertEquals(Equipo.todas[0], Equipo.deTurno(media * Equipo.todas.size))
    }
}

class PruebasInstrucciones {
    private val carpeta = File("../../personalidades")

    @Test fun cadaPersonalidadTieneSuArchivo() {
        for (p in Equipo.todas) assertTrue("Falta ${p.archivo}", File(carpeta, "${p.clave}.md").exists())
        assertTrue(File(carpeta, "_comun.md").exists())
    }

    @Test fun reemplazaEquipoFechaYSobreMi() {
        val p = Equipo.buscar("rocky")!!
        val texto = Gemini.armarInstrucciones("Hoy es {{FECHA}}.\n{{EQUIPO}}", "Sos Rocky.", p, "Tengo una YBR 125", "sábado 19")
        assertTrue(texto.contains("Hoy es sábado 19."))
        assertTrue(texto.contains("- **Rocky**: mecánica") && texto.contains("← sos vos"))
        assertTrue(texto.contains("Tengo una YBR 125"))
        assertFalse(texto.contains("{{"))
    }
}

class PruebasTexto {
    @Test fun fechas() {
        assertEquals("11/03/2025", Herramientas.formatearFecha("Tue, 11 Mar 2025 17:00:00 GMT"))
        assertEquals("11/03/2025", Herramientas.formatearFecha("2025-03-11T10:00:00Z"))
        assertEquals("sin fecha", Herramientas.formatearFecha(""))
        assertEquals("sin fecha", Herramientas.formatearFecha("cualquier cosa"))
    }

    @Test fun markdownConTablaListaYCodigo() {
        val b = partirMarkdown("# Título\nHola **vos**\n- uno\n2. dos\n| a | b |\n|---|---|\n| 1 | 2 |\n```\nls -la\n```")
        assertEquals(Bloque.Parrafo("Título", titulo = true), b[0])
        assertEquals(Bloque.Item("•", "uno"), b[2])
        assertEquals(Bloque.Item("2.", "dos"), b[3])
        assertEquals(Bloque.Tabla(listOf(listOf("a", "b"), listOf("1", "2"))), b[4])
        assertEquals(Bloque.Codigo("ls -la"), b[5])
    }

    @Test fun enVozAltaNoSeLeenLinksNiTablas() {
        val dicho = paraLeer("**Ojo**: mirá [esto](https://x.com/a)\n| a | b |\nlisto")
        assertEquals("Ojo: mirá esto\nlisto", dicho)
    }
}

class PruebasFotos {
    @Test fun elMensajeLlevaTextoYFoto() {
        val m = mensajeUsuario("¿Qué cocino?", listOf("/fotos/heladera.jpg"))
        assertEquals("¿Qué cocino?", textoDe(m))
        assertEquals(listOf("/fotos/heladera.jpg"), fotosDe(m))
    }

    @Test fun alMandarLaFotoVaEnBase64() {
        val m = mensajeUsuario("¿Qué cocino?", listOf("/fotos/heladera.jpg"))
        val enviado = paraGemini(m, { ruta -> if (ruta == "/fotos/heladera.jpg") "QUJD" else null })
        val foto = enviado.getJSONArray("parts").getJSONObject(1).getJSONObject("inlineData")
        assertEquals("image/jpeg", foto.getString("mimeType"))
        assertEquals("QUJD", foto.getString("data"))
        // El original no cambia: en la charla guardada sigue la ruta, no la imagen
        assertEquals(listOf("/fotos/heladera.jpg"), fotosDe(m))
    }

    @Test fun siLaFotoSeBorroQuedaUnAviso() {
        val enviado = paraGemini(mensajeUsuario("hola", listOf("/no/existe.jpg")), { null })
        assertTrue(enviado.getJSONArray("parts").getJSONObject(1).getString("text").contains("se borró"))
    }
}

class PruebasCharlaLiviana {
    private fun charla(n: Int) = (1..n).map { if (it % 2 == 1) mensajeUsuario("pregunta $it") else mensajeModelo("respuesta $it") }

    @Test fun mandaSoloLosUltimos() {
        val enviado = recortar(charla(30))
        assertEquals(12, enviado.size)
        assertEquals("pregunta 19", textoDe(enviado.first()))
        assertEquals("respuesta 30", textoDe(enviado.last()))
    }

    @Test fun siempreEmpiezaPorElUsuario() {
        val enviado = recortar(charla(31), maximo = 12)
        assertEquals("user", enviado.first().optString("role"))
        assertEquals("pregunta 31", textoDe(enviado.last()))
    }

    @Test fun lasFotosViejasNoViajan() {
        val h = listOf(
            mensajeUsuario("a", listOf("/f/1.jpg")), mensajeModelo("ok"),
            mensajeUsuario("b", listOf("/f/2.jpg")), mensajeModelo("ok"),
            mensajeUsuario("c", listOf("/f/3.jpg")))
        val enviado = recortar(h)
        assertEquals(emptyList<String>(), fotosDe(enviado[0]))
        assertEquals(listOf("/f/2.jpg"), fotosDe(enviado[2]))
        assertEquals(listOf("/f/3.jpg"), fotosDe(enviado[4]))
        // El historial guardado no se toca
        assertEquals(listOf("/f/1.jpg"), fotosDe(h[0]))
    }

    @Test fun charlaCortaQuedaIgual() = assertEquals(3, recortar(charla(3)).size)
}

class PruebasMemoria {
    @Test fun encuentraElDatoYLoSacaDelTexto() {
        val r = "Dale, anotado.\n[RECORDAR: Se mudó a Funes.]"
        assertEquals("Se mudó a Funes", datoParaRecordar(r, ""))
        assertEquals("Dale, anotado.", sinMarcas(r))
    }

    @Test fun siYaEstaEnSobreMiNoPregunta() =
        assertNull(datoParaRecordar("ok [RECORDAR: Tiene una YBR 125]", "- tiene una ybr 125 2012"))

    @Test fun sinMarcaNoHayNada() = assertNull(datoParaRecordar("Hola", ""))

    @Test fun lasInstruccionesPidenLaMarca() {
        val texto = Gemini.armarInstrucciones("", "Sos Lisa.", Equipo.lisa, "", "hoy")
        assertTrue(texto.contains("[RECORDAR:"))
    }
}

class PruebasCharlas {
    private fun carpeta() = kotlin.io.path.createTempDirectory("charlas").toFile()

    @Test fun tituloDelPrimerMensaje() {
        assertEquals("Mi moto no arranca", Charlas.titulo("Mi moto   no arranca", false))
        assertEquals("📷 Foto", Charlas.titulo("", true))
        assertEquals(40, Charlas.titulo("a".repeat(80), false).length)
    }

    @Test fun guardaYListaLaMasNuevaPrimero() {
        val c = Charlas(carpeta())
        c.guardar("c1", org.json.JSONObject().put("titulo", "vieja").put("actualizada", 1L))
        c.guardar("c2", org.json.JSONObject().put("titulo", "nueva").put("actualizada", 2L))
        assertEquals(listOf("nueva", "vieja"), c.lista().map { it.titulo })
        c.borrar("c2")
        assertEquals(listOf("vieja"), c.lista().map { it.titulo })
    }

    @Test fun guardaSoloLasUltimas50() {
        val c = Charlas(carpeta())
        for (i in 1..55) c.guardar("c$i", org.json.JSONObject().put("titulo", "$i").put("actualizada", i.toLong()))
        val lista = c.lista()
        assertEquals(50, lista.size)
        assertEquals("55", lista.first().titulo)
        assertEquals("6", lista.last().titulo)
    }

    @Test fun sabeQueFotosSeUsan() {
        val c = Charlas(carpeta())
        val h = org.json.JSONArray().put(mensajeUsuario("x", listOf("/f/a.jpg")))
        val b = org.json.JSONArray().put(org.json.JSONObject().put("tipo", "USUARIO").put("foto", "/f/b.jpg"))
        c.guardar("c1", org.json.JSONObject().put("historial", h).put("burbujas", b))
        assertEquals(setOf("/f/a.jpg", "/f/b.jpg"), c.fotosEnUso())
    }
}
