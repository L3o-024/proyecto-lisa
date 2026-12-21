package io.github.l3o024.lisa

import android.graphics.Bitmap
import android.graphics.Canvas
import org.robolectric.RuntimeEnvironment
import io.github.l3o024.lisa.widgetkit.WidgetLook
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** El widget con cada tema del modelo estándar, chico y grande. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class PruebasWidget {
    private val c get() = RuntimeEnvironment.getApplication()

    @Test fun guardaYLeeElEstiloDeCadaWidget() {
        val look = WidgetLook.themes[2].second
        EstiloWidget.guardar(c, 7, look)
        assertEquals(look, EstiloWidget.leer(c, 7))
        EstiloWidget.olvidar(c, 7)
        assertEquals(WidgetLook.STANDARD, EstiloWidget.leer(c, 7))
    }

    @Test fun convierteElEstiloViejo() {
        c.getSharedPreferences("widget", android.content.Context.MODE_PRIVATE).edit()
            .putInt("opacidad", 40).putBoolean("pastillas", true).putInt("borde", 0).apply()
        val e = EstiloWidget.leer(c, 9)
        assertEquals(40, e.backgroundOpacity)
        assertEquals(io.github.l3o024.lisa.widgetkit.ItemStyle.PILLS, e.items)
        assertEquals(io.github.l3o024.lisa.widgetkit.LineWidth.NONE, e.lineWidth)
    }

    @Test fun widgetConCadaTema() {
        val p = Equipo.lisa
        for ((nombre, look) in WidgetLook.themes) {
            for ((tam, ancho, alto) in listOf(Triple("chico", 70, 80), Triple("grande", 110, 180))) {
                val w = WidgetLisa.dibujar(c, p, look, ancho, alto)
                val bmp = Bitmap.createBitmap(w.width, w.height, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(0xFF3A5A7A.toInt()) // como un fondo de pantalla
                Canvas(bmp).drawBitmap(w, 0f, 0f, null)
                val archivo = File("build/capturas/widget-${nombre.lowercase().replace(" ", "-")}-$tam.png")
                archivo.parentFile?.mkdirs()
                archivo.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }
}
