package io.github.l3o024.lisa

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** El widget con distintos estilos (el de verdad, armado con RemoteViews) y su pantalla de estilo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class PruebasWidget {
    @get:Rule val regla = createAndroidComposeRule<ComponentActivity>()

    private val estilos = mapOf(
        "a-por-defecto" to EstiloWidget(),
        "b-pastillas-borde3" to EstiloWidget(opacidad = 40, pastillas = true, borde = 3,
            colorTexto = 0xFF000000.toInt(), colorBorde = EstiloWidget.AUTO, colorPastilla = 0xFFF1C40F.toInt()),
        "c-transparente-sin-linea" to EstiloWidget(opacidad = 0, borde = 0),
    )

    @Test fun guardaYLeeElEstilo() {
        val c = regla.activity
        val e = EstiloWidget(opacidad = 25, pastillas = true, borde = 0, colorFondo = 0xFFC0392B.toInt())
        e.guardar(c)
        assertEquals(e, EstiloWidget.leer(c))
        assertEquals(0x3FC0392B, EstiloWidget(opacidad = 25, colorFondo = 0xFFC0392B.toInt()).fondoConOpacidad)
        EstiloWidget().guardar(c)
    }

    @Test fun widgetConCadaEstilo() {
        val c = regla.activity
        val p = Equipo.lisa
        val dp = c.resources.displayMetrics.density
        for ((nombre, e) in estilos) {
            for ((layout, ancho, alto) in listOf(Triple(R.layout.widget_lisa_chico, 80, 90),
                                                 Triple(R.layout.widget_lisa, 110, 180))) {
                val padre = FrameLayout(c)
                val v = WidgetLisa.vista(c, layout, p, e).apply(c, padre)
                val w = (ancho * dp).toInt(); val h = (alto * dp).toInt()
                v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                v.layout(0, 0, w, h)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(0xFF3A5A7A.toInt()) // como un fondo de pantalla
                v.draw(Canvas(bmp))
                val archivo = File("build/capturas/widget-$nombre-${if (layout == R.layout.widget_lisa) "grande" else "chico"}.png")
                archivo.parentFile?.mkdirs()
                archivo.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }

    @Test fun pantallaDeEstilo() {
        regla.setContent { PantallaEstiloWidget(EstiloWidget(pastillas = true), {}, {}) }
        regla.onNodeWithText("Opacidad del fondo: 70 %").assertExists()
        regla.onRoot().captureRoboImage("build/capturas/widget-estilo.png")
    }
}
