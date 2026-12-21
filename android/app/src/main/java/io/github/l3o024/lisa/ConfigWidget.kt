package io.github.l3o024.lisa

import android.graphics.Bitmap
import io.github.l3o024.lisa.widgetkit.WidgetLook
import io.github.l3o024.lisa.widgetkit.WidgetLookActivity

/**
 * Pantalla para elegir cómo se ve un widget (modelo estándar de Leo, igual en todas sus apps).
 * Aparece al poner el widget, al mantenerlo apretado y tocar el lápiz, y desde ⚙️ de la app.
 */
class ConfigWidget : WidgetLookActivity() {
    private val personalidad by lazy { Equipo.deTurno(System.currentTimeMillis()) }

    override val itemsLabel = "Nombre y especialidad"
    override val accentLabel = "Color de la especialidad"

    override fun loadLook(widgetId: Int): WidgetLook = EstiloWidget.leer(this, widgetId)
    override fun saveLook(widgetId: Int, look: WidgetLook) = EstiloWidget.guardar(this, widgetId, look)
    override fun updateWidgets() = WidgetLisa.actualizarTodos(this)
    override fun previewSizeDp(): Pair<Int, Int> = WidgetLisa.tamano(this, widgetId).let { (w, h) -> max(w, 90) to max(h, 120) }
    override fun renderPreview(look: WidgetLook, wPx: Int, hPx: Int): Bitmap {
        val d = resources.displayMetrics.density
        return WidgetLisa.dibujar(this, personalidad, look, (wPx / d).toInt(), (hPx / d).toInt())
    }
    override fun subtitle() = "Lisa de turno · versión ${BuildConfig.VERSION_NAME}"

    private fun max(a: Int, b: Int) = if (a > b) a else b
}
