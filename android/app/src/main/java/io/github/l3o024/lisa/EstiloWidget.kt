package io.github.l3o024.lisa

import android.content.Context
import io.github.l3o024.lisa.widgetkit.CornerStyle
import io.github.l3o024.lisa.widgetkit.ItemStyle
import io.github.l3o024.lisa.widgetkit.LineWidth
import io.github.l3o024.lisa.widgetkit.TextSize
import io.github.l3o024.lisa.widgetkit.WidgetLook
import io.github.l3o024.lisa.widgetkit.WidgetLooks

/**
 * Cómo se ve cada widget de Lisa (estética estándar de los widgets de Leo, igual en todas sus apps).
 * Se guarda por widget. Lo que guardaban las versiones anteriores (un estilo para todos) se convierte solo.
 */
object EstiloWidget {
    private const val ARCHIVO_VIEJO = "widget"

    fun leer(contexto: Context, id: Int): WidgetLook =
        WidgetLooks.get(contexto, id) ?: viejo(contexto)?.also { WidgetLooks.save(contexto, id, it) } ?: WidgetLook.STANDARD

    fun guardar(contexto: Context, id: Int, look: WidgetLook) = WidgetLooks.save(contexto, id, look)

    fun olvidar(contexto: Context, id: Int) = WidgetLooks.delete(contexto, id)

    /** El estilo único de las versiones anteriores, o null si nunca se eligió uno. */
    private fun viejo(contexto: Context): WidgetLook? {
        val p = contexto.getSharedPreferences(ARCHIVO_VIEJO, Context.MODE_PRIVATE)
        if (!p.contains("opacidad")) return null
        val borde = p.getInt("borde", 1)
        val auto = 0
        val colorPastilla = p.getInt("colorPastilla", auto)
        return WidgetLook(
            background = p.getInt("colorFondo", 0xFF141420.toInt()) and 0xFFFFFF,
            backgroundOpacity = p.getInt("opacidad", 70).coerceIn(0, 100),
            text = p.getInt("colorTexto", -1) and 0xFFFFFF,
            textSize = TextSize.NORMAL,
            lineWidth = when { borde <= 0 -> LineWidth.NONE; borde == 1 -> LineWidth.THIN; borde == 2 -> LineWidth.MEDIUM; else -> LineWidth.THICK },
            lineColor = p.getInt("colorBorde", 0xFF5A5A6E.toInt()).let { if (it == auto) 0x8A4FFF else it and 0xFFFFFF },
            lineOpacity = 100,
            corners = CornerStyle.SYSTEM,
            items = if (p.getBoolean("pastillas", false)) ItemStyle.PILLS else ItemStyle.TEXT,
            chipColor = if (colorPastilla == auto) 0x8A4FFF else colorPastilla and 0xFFFFFF,
            accent = WidgetLook.STANDARD.accent,
        )
    }
}
