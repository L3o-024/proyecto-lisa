package io.github.l3o024.lisa

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextUtils
import android.text.TextPaint
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import io.github.l3o024.lisa.widgetkit.ItemStyle
import io.github.l3o024.lisa.widgetkit.WidgetLook
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Widget de la pantalla de inicio: la esfera y el nombre de la personalidad de turno
 * (y la especialidad si lo agrandás). Android lo actualiza cada 30 minutos (widget_lisa.xml)
 * y ahí cambia de personalidad. Tocarlo abre Lisa. Se dibuja como imagen para poder tener
 * pastillas, contornos, esquinas y sombras como en los demás widgets de Leo.
 * El estilo de cada widget se elige en ConfigWidget.
 */
class WidgetLisa : AppWidgetProvider() {

    override fun onUpdate(contexto: Context, gestor: AppWidgetManager, ids: IntArray) {
        val p = Equipo.deTurno(System.currentTimeMillis())
        ids.forEach { dibujarUno(contexto, gestor, it, p) }
    }

    override fun onAppWidgetOptionsChanged(contexto: Context, gestor: AppWidgetManager, id: Int, opciones: Bundle) {
        dibujarUno(contexto, gestor, id, Equipo.deTurno(System.currentTimeMillis()))
    }

    override fun onDeleted(contexto: Context, ids: IntArray) {
        ids.forEach { EstiloWidget.olvidar(contexto, it) }
    }

    companion object {
        fun actualizarTodos(contexto: Context) {
            val gestor = AppWidgetManager.getInstance(contexto)
            val ids = gestor.getAppWidgetIds(ComponentName(contexto, WidgetLisa::class.java))
            if (ids.isNotEmpty()) WidgetLisa().onUpdate(contexto, gestor, ids)
        }

        /** Tamaño del widget en dp (en vertical: ancho mínimo y alto máximo). */
        fun tamano(contexto: Context, id: Int): Pair<Int, Int> {
            val o = AppWidgetManager.getInstance(contexto).getAppWidgetOptions(id)
            val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 70
            val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 80
            return w to h
        }

        private fun dibujarUno(contexto: Context, gestor: AppWidgetManager, id: Int, p: Personalidad) {
            val (w, h) = tamano(contexto, id)
            val v = RemoteViews(contexto.packageName, R.layout.widget_lisa_chico)
            v.setImageViewBitmap(R.id.widget_imagen, dibujar(contexto, p, EstiloWidget.leer(contexto, id), w, h))
            v.setContentDescription(R.id.widget_imagen, "${p.nombre} de turno. Tocá para abrir Lisa.")
            val abrir = PendingIntent.getActivity(contexto, 0,
                Intent(contexto, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.widget_raiz, abrir)
            gestor.updateAppWidget(id, v)
        }

        /**
         * Dibuja el widget de [anchoDp] × [altoDp]. Chico: esfera y nombre.
         * Con 90 × 115 dp o más, también la especialidad (en el color de resaltado).
         */
        fun dibujar(contexto: Context, p: Personalidad, look: WidgetLook, anchoDp: Int, altoDp: Int): Bitmap {
            val dp = contexto.resources.displayMetrics.density
            val k = min(1f, 1000f / (max(anchoDp, altoDp) * dp))
            val d = dp * k
            val w = max(1, (anchoDp * d).roundToInt()); val h = max(1, (altoDp * d).roundToInt())
            val bmp = createBitmap(w, h)
            val c = Canvas(bmp)
            look.drawBackground(c, contexto, w.toFloat(), h.toFloat(), 16f * d)

            val grande = anchoDp >= 90 && altoDp >= 115
            val borde = look.lineWidth.dp * d
            val relleno = (if (grande) 8f else 5f) * d + borde
            val escala = look.textSize.scale
            val texto = look.textArgb()
            val sombra = look.shadowColor
            val nombre = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.DEFAULT_BOLD; color = texto; textAlign = Paint.Align.CENTER
                textSize = (if (grande) 15f else 13f) * escala * d
                if (sombra != 0) setShadowLayer(3f * d, 0f, d, sombra)
            }
            val espec = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = look.accentArgb(); textAlign = Paint.Align.CENTER; textSize = 11f * escala * d
                if (sombra != 0) setShadowLayer(3f * d, 0f, d, sombra)
            }
            val conFondo = look.items != ItemStyle.TEXT
            val padX = 8f * d; val padY = (if (conFondo) 2f else 1f) * d
            fun alto(t: TextPaint) = t.fontMetrics.let { it.descent - it.ascent } + 2 * padY

            var abajo = h - relleno
            val lineas = mutableListOf<Pair<String, TextPaint>>()
            lineas += p.nombre to nombre
            if (grande) lineas += p.especialidad.substringBefore(":") to espec
            val altoTextos = lineas.sumOf { alto(it.second).toDouble() }.toFloat() + (lineas.size - 1) * 3f * d
            // Esfera arriba, en el lugar que queda.
            val lado = min(w - 2 * relleno, abajo - altoTextos - relleno).coerceAtLeast(8f * d)
            val esfera = dibujarEsfera(p.color.toInt(), max(8, lado.roundToInt()))
            c.drawBitmap(esfera, (w - esfera.width) / 2f, relleno, null)
            // Palabras de abajo hacia arriba.
            var y = abajo
            for ((t, paint) in lineas.reversed()) {
                val ah = alto(paint)
                val maxW = w - 2 * relleno - 2 * padX
                val s = TextUtils.ellipsize(t, paint, maxW, TextUtils.TruncateAt.END).toString()
                val tw = paint.measureText(s)
                val rect = RectF(w / 2f - tw / 2 - padX, y - ah, w / 2f + tw / 2 + padX, y)
                look.drawItem(c, rect, ah / 2, d)
                val fm = paint.fontMetrics
                c.drawText(s, w / 2f, rect.centerY() - (fm.ascent + fm.descent) / 2, paint)
                y -= ah + 3f * d
            }
            look.drawBorder(c, contexto, w.toFloat(), h.toFloat(), 16f * d)
            return bmp
        }

        /** La misma esfera de la app, quieta: luz en el centro, el color y el borde oscuro. */
        fun dibujarEsfera(color: Int, lado: Int): Bitmap {
            val bmp = createBitmap(lado, lado)
            val lienzo = Canvas(bmp)
            val c = lado / 2f
            val r = lado * 0.36f
            val pincel = Paint(Paint.ANTI_ALIAS_FLAG)
            // halo
            pincel.shader = RadialGradient(c, c, lado / 2f,
                ColorUtils.setAlphaComponent(color, 110), 0, Shader.TileMode.CLAMP)
            lienzo.drawCircle(c, c, lado / 2f, pincel)
            // bola
            pincel.shader = RadialGradient(c, c + r * 0.1f, r,
                intArrayOf(ColorUtils.blendARGB(color, -1, 0.35f), color, ColorUtils.blendARGB(color, 0xFF000000.toInt(), 0.45f)),
                floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP)
            lienzo.drawCircle(c, c, r, pincel)
            // núcleo
            pincel.shader = RadialGradient(c, c, r * 0.5f, 0xCCFFFFFF.toInt(), 0, Shader.TileMode.CLAMP)
            lienzo.drawCircle(c, c, r * 0.5f, pincel)
            // reflejo
            pincel.shader = RadialGradient(c - r * 0.3f, c - r * 0.55f, r * 0.3f, 0x8CFFFFFF.toInt(), 0, Shader.TileMode.CLAMP)
            lienzo.drawOval(c - r * 0.6f, c - r * 0.73f, c, c - r * 0.37f, pincel)
            return bmp
        }
    }
}
