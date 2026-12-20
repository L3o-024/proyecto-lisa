package io.github.l3o024.lisa

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Abre la app simulada: tiene que arrancar sin errores. Guarda capturas en build/capturas. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class PruebasPantalla {
    @get:Rule val regla = createAndroidComposeRule<MainActivity>()

    private fun charla() = ViewModelProvider(regla.activity)[Charla::class.java]

    // La esfera se anima siempre: el reloj se avanza a mano para que la prueba no espere para siempre
    private fun avanzar(ms: Long = 700) { regla.mainClock.autoAdvance = false; regla.mainClock.advanceTimeBy(ms) }

    @Test fun sinClavesAbreLaConfiguracion() {
        avanzar()
        regla.onNodeWithText("Configuración").assertExists()
        regla.onRoot().captureRoboImage("build/capturas/1-configuracion.png")
    }

    @Test fun chatConDerivacion() {
        regla.mainClock.autoAdvance = false
        val c = charla()
        regla.runOnUiThread {
            c.mostrarConfig = false
            c.burbujas.add(Burbuja(Tipo.USUARIO, "Mi YBR 125 no arranca en frío"))
            c.burbujas.add(Burbuja(Tipo.IA, "Esto es para Rocky, te paso con él.", "lisa", segundos = "2,1 s"))
            c.burbujas.add(Burbuja(Tipo.AVISO, "Lisa te pasó con Rocky"))
            c.burbujas.add(Burbuja(Tipo.IA,
                "Probables, de más a menos:\n1. **Cebador** trabado (70%)\n2. Bujía gastada (20%)\n\n| Pieza | Medir |\n|---|---|\n| Bujía | chispa |\n| Batería | 12,6 V |",
                "rocky", listOf(Fuente("Manual YBR 125", "https://example.com", "10/12/2026")), "8,4 s"))
            c.esfera = EstadoEsfera.HABLANDO
        }
        avanzar()
        regla.onNodeWithText("Esto es para Rocky, te paso con él.").assertExists()
        regla.onRoot().captureRoboImage("build/capturas/2-chat.png")
    }

    @Test fun chatConFoto() {
        regla.mainClock.autoAdvance = false
        val c = charla()
        // Una foto de prueba (un cuadrado naranja) guardada como si la hubiera elegido el usuario
        val archivo = java.io.File(Fotos.carpeta(regla.activity), "prueba.jpg")
        val imagen = android.graphics.Bitmap.createBitmap(400, 300, android.graphics.Bitmap.Config.ARGB_8888)
        imagen.eraseColor(0xFFE8833A.toInt())
        archivo.outputStream().use { imagen.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }
        regla.runOnUiThread {
            c.mostrarConfig = false
            c.burbujas.add(Burbuja(Tipo.USUARIO, "¿Qué cocino con esto?", foto = archivo.absolutePath))
            c.burbujas.add(Burbuja(Tipo.IA, "Con eso sale una **tortilla de papas**.", "homer", segundos = "3,2 s"))
            c.burbujas.add(Burbuja(Tipo.RECORDAR, "Le gusta la tortilla con cebolla", "homer"))
        }
        avanzar()
        regla.onNodeWithText("¿Qué cocino con esto?").assertExists()
        regla.onNodeWithText("📷").assertExists()
        regla.onNodeWithText("💾 ¿Lo guardo en Sobre mí?").assertExists()
        regla.onRoot().captureRoboImage("build/capturas/3-foto.png")
    }

    @Test fun listaDeCharlas() {
        regla.mainClock.autoAdvance = false
        val c = charla()
        regla.runOnUiThread {
            c.mostrarConfig = false
            c.charlas.guardar("c1", org.json.JSONObject().put("titulo", "Mi YBR no arranca en frío").put("actualizada", 1766200000000L)
                .put("burbujas", org.json.JSONArray().put(org.json.JSONObject().put("tipo", "USUARIO").put("texto", "Mi YBR no arranca en frío"))))
            c.charlas.guardar("c2", org.json.JSONObject().put("titulo", "📷 Foto").put("actualizada", 1766300000000L))
            c.abrirListaCharlas()
        }
        avanzar()
        regla.onNodeWithText("Mi YBR no arranca en frío").assertExists()
        regla.onRoot().captureRoboImage("build/capturas/4-charlas.png")
        regla.runOnUiThread { c.abrirCharla("c1") }
        avanzar()
        regla.onNodeWithText("Mi YBR no arranca en frío").assertExists()
        assertEquals(false, c.mostrarCharlas)
    }
}
