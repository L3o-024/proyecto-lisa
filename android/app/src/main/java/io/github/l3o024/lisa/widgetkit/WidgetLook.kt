package io.github.l3o024.lisa.widgetkit

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build

/*
 * Estética estándar de los widgets de Leo (modelo único para todas sus apps, aprobado 2026-12-20).
 * Este archivo es igual en Contador, MercList, Proyecto Lisa y ColeRos: si lo cambiás, cambialo en todas.
 */

/** Cómo se dibujan los ítems del widget: en pastillas, con contorno o como texto suelto. */
enum class ItemStyle(val code: String, val label: String) {
    PILLS("p", "Pastillas"),
    OUTLINE("c", "Contorno"),
    TEXT("t", "Texto"),
    ;

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: TEXT
    }
}

/** Grosor de la línea que marca el borde del widget. */
enum class LineWidth(val code: String, val label: String, val dp: Float) {
    NONE("0", "Sin línea", 0f),
    THIN("1", "Fina", 1f),
    MEDIUM("2", "Media", 2f),
    THICK("3", "Gruesa", 3.5f),
    ;

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: THIN
    }
}

/** Tamaño de letra del widget. [scale] multiplica el tamaño normal. */
enum class TextSize(val code: String, val label: String, val scale: Float) {
    SMALL("s", "Chica", 0.88f),
    NORMAL("n", "Normal", 1f),
    LARGE("l", "Grande", 1.14f),
    ;

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: NORMAL
    }
}

/** Esquinas: como las del sistema (las que usa el inicio del celular) o rectas. */
enum class CornerStyle(val code: String, val label: String) {
    SYSTEM("s", "Como el sistema"),
    SQUARE("r", "Rectas"),
    ;

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: SYSTEM
    }
}

/**
 * La apariencia de un widget. Colores RGB (0xRRGGBB), opacidades 0–100.
 * [accent] es el color de resaltado: "lo nuevo" o lo que la app quiera destacar.
 */
data class WidgetLook(
    val background: Int,
    val backgroundOpacity: Int,
    val text: Int,
    val textSize: TextSize,
    val lineWidth: LineWidth,
    val lineColor: Int,
    val lineOpacity: Int,
    val corners: CornerStyle,
    val items: ItemStyle,
    val chipColor: Int,
    val accent: Int,
) {
    fun encode(): String = listOf(
        "v3", hex(background), backgroundOpacity.toString(), hex(text), textSize.code, lineWidth.code,
        hex(lineColor), lineOpacity.toString(), corners.code, items.code, hex(chipColor), hex(accent),
    ).joinToString(",")

    /** Si las letras son claras. */
    val lightText: Boolean get() = isLight(text)

    /** Sombra en las letras: solo si son claras y el fondo es bastante transparente. */
    val textShadow: Boolean get() = lightText && backgroundOpacity < 60

    /** Color de sombra para letras y trazos (transparente si no corresponde sombra). */
    val shadowColor: Int get() = if (textShadow) 0x73000000 else 0

    fun backgroundArgb(): Int = argb(background, backgroundOpacity)
    fun textArgb(): Int = argb(text, 100)
    fun lineArgb(): Int = argb(lineColor, lineOpacity)
    fun chipArgb(): Int = argb(chipColor, 100)
    fun accentArgb(): Int = argb(accent, 100)

    /** Radio de las esquinas en px: el del sistema (Android 12+) o [fallbackPx] si el sistema no lo informa. */
    fun cornerRadiusPx(context: Context, fallbackPx: Float): Float =
        if (corners == CornerStyle.SQUARE) 0f else systemRadiusPx(context).takeIf { it > 0f } ?: fallbackPx

    /** Dibuja el fondo del widget (color y opacidad) con las esquinas elegidas. */
    fun drawBackground(canvas: Canvas, context: Context, w: Float, h: Float, fallbackRadiusPx: Float) {
        if (backgroundOpacity <= 0) return
        val r = cornerRadiusPx(context, fallbackRadiusPx)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = backgroundArgb() }
        canvas.drawRoundRect(RectF(0f, 0f, w, h), r, r, p)
    }

    /** Dibuja la línea del borde hacia adentro del contorno, para que el inicio no la recorte. */
    fun drawBorder(canvas: Canvas, context: Context, w: Float, h: Float, fallbackRadiusPx: Float) {
        if (lineWidth == LineWidth.NONE || lineOpacity <= 0) return
        val sw = lineWidth.dp * context.resources.displayMetrics.density
        val r = cornerRadiusPx(context, fallbackRadiusPx)
        val half = sw / 2
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = sw; color = lineArgb() }
        canvas.drawRoundRect(RectF(half, half, w - half, h - half), (r - half).coerceAtLeast(0f), (r - half).coerceAtLeast(0f), p)
    }

    /**
     * Dibuja el fondo de un ítem según [items]: pastilla rellena, contorno o nada.
     * Devuelve true si dibujó algo.
     */
    fun drawItem(canvas: Canvas, rect: RectF, radius: Float, strokePx: Float): Boolean {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when (items) {
            ItemStyle.TEXT -> return false
            ItemStyle.PILLS -> { p.style = Paint.Style.FILL; p.color = pillFillArgb() }
            ItemStyle.OUTLINE -> { p.style = Paint.Style.STROKE; p.strokeWidth = strokePx; p.color = chipArgb() }
        }
        val inset = if (items == ItemStyle.OUTLINE) strokePx / 2 else 0f
        val r = RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
        canvas.drawRoundRect(r, radius, radius, p)
        return true
    }

    /** Relleno de las pastillas: el color elegido, translúcido, para que las letras se sigan leyendo. */
    fun pillFillArgb(): Int = argb(chipColor, 28)

    companion object {
        /** Por defecto: fondo oscuro semitransparente, borde fino, sin pastillas. */
        val STANDARD = WidgetLook(0x0A1223, 55, 0xFFFFFF, TextSize.NORMAL, LineWidth.THIN, 0xFFFFFF, 60, CornerStyle.SYSTEM, ItemStyle.TEXT, 0xFFFFFF, 0x80CBC4)

        val darkThemes: List<Pair<String, WidgetLook>> = listOf(
            "Estándar" to STANDARD,
            "Velo suave" to STANDARD.copy(backgroundOpacity = 38, lineOpacity = 80, items = ItemStyle.PILLS),
            "Contornos" to STANDARD.copy(backgroundOpacity = 0, lineColor = 0xC8F5C0, items = ItemStyle.OUTLINE, accent = 0xFFCC80),
            "Noche" to STANDARD.copy(background = 0x000000, backgroundOpacity = 80, text = 0xE0E0E0, lineColor = 0xE0E0E0, lineOpacity = 30, items = ItemStyle.PILLS, chipColor = 0x9E9E9E, accent = 0xFF8A80),
        )
        val lightThemes: List<Pair<String, WidgetLook>> = listOf(
            "Clarito" to STANDARD.copy(background = 0xF4F8F1, backgroundOpacity = 90, text = 0x212121, lineWidth = LineWidth.NONE, lineColor = 0x2E7D32, items = ItemStyle.PILLS, chipColor = 0x2E7D32, accent = 0x2E7D32),
            "Papel" to STANDARD.copy(background = 0xFFFFFF, backgroundOpacity = 92, text = 0x212121, lineColor = 0x9E9E9E, lineOpacity = 50, items = ItemStyle.OUTLINE, chipColor = 0x616161, accent = 0x1565C0),
            "Cielo" to STANDARD.copy(background = 0xE3F2FD, backgroundOpacity = 90, text = 0x0D2A4A, lineColor = 0x1565C0, lineOpacity = 50, items = ItemStyle.PILLS, chipColor = 0x1565C0, accent = 0xEF6C00),
            "Rosa" to STANDARD.copy(background = 0xF8BBD0, backgroundOpacity = 85, text = 0x212121, lineWidth = LineWidth.MEDIUM, lineColor = 0xFFFFFF, lineOpacity = 90, items = ItemStyle.OUTLINE, chipColor = 0x4A148C, accent = 0x4A148C),
        )
        val themes = darkThemes + lightThemes

        val backgrounds = listOf(0x0A1223, 0x000000, 0x37474F, 0x1B5E20, 0x0D47A1, 0x4A148C, 0xFFFFFF, 0xF8BBD0)
        val textColors = listOf(0xFFFFFF, 0xE0E0E0, 0xC8F5C0, 0xFFE082, 0x80DEEA, 0xF8BBD0, 0x424242, 0x212121)
        val lineColors = listOf(0xFFFFFF, 0xC8F5C0, 0x80CBC4, 0xFFCC80, 0x90CAF9, 0x9E9E9E, 0x2E7D32, 0x212121)
        val chipColors = listOf(0xFFFFFF, 0xC8F5C0, 0x80CBC4, 0x90CAF9, 0x9E9E9E, 0x2E7D32, 0x4A148C, 0x212121)
        val accentColors = listOf(0x80CBC4, 0xFFCC80, 0xFF8A80, 0xCE93D8, 0xA5D6A7, 0xFFF59D, 0x2E7D32, 0x4A148C)

        fun decode(s: String?): WidgetLook? {
            val p = s?.split(",") ?: return null
            if (p.size != 12 || p[0] != "v3") return null
            return runCatching {
                WidgetLook(
                    background = color(p[1]), backgroundOpacity = percent(p[2]), text = color(p[3]),
                    textSize = TextSize.fromCode(p[4]), lineWidth = LineWidth.fromCode(p[5]), lineColor = color(p[6]),
                    lineOpacity = percent(p[7]), corners = CornerStyle.fromCode(p[8]), items = ItemStyle.fromCode(p[9]),
                    chipColor = color(p[10]), accent = color(p[11]),
                )
            }.getOrNull()
        }

        /** Color con opacidad (0–100) en ARGB de Android. */
        fun argb(rgb: Int, opacity: Int): Int = ((opacity.coerceIn(0, 100) * 255 / 100) shl 24) or (rgb and 0xFFFFFF)

        fun isLight(rgb: Int): Boolean {
            val r = (rgb shr 16) and 0xFF
            val g = (rgb shr 8) and 0xFF
            val b = rgb and 0xFF
            return (0.299 * r + 0.587 * g + 0.114 * b) > 150
        }

        /** Radio que usa el sistema para los widgets (Android 12+), en px; 0 si no hay. */
        fun systemRadiusPx(context: Context): Float {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 0f
            return try { context.resources.getDimension(android.R.dimen.system_app_widget_background_radius) } catch (e: Exception) { 0f }
        }

        private fun color(s: String) = s.toInt(16) and 0xFFFFFF
        private fun percent(s: String) = s.toInt().coerceIn(0, 100)
        private fun hex(rgb: Int) = (rgb and 0xFFFFFF).toString(16).padStart(6, '0')
    }
}

/** Guarda la apariencia de cada widget en el celular. */
object WidgetLooks {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("widget_looks", Context.MODE_PRIVATE)

    fun get(c: Context, widgetId: Int): WidgetLook? = WidgetLook.decode(prefs(c).getString("look_$widgetId", null))

    fun load(c: Context, widgetId: Int, default: WidgetLook = WidgetLook.STANDARD): WidgetLook = get(c, widgetId) ?: default

    fun save(c: Context, widgetId: Int, look: WidgetLook) {
        prefs(c).edit().putString("look_$widgetId", look.encode()).apply()
    }

    fun delete(c: Context, widgetId: Int) {
        prefs(c).edit().remove("look_$widgetId").apply()
    }
}
