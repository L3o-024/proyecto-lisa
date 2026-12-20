package io.github.l3o024.lisa

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap

/**
 * Widget de la pantalla de inicio: la esfera y el nombre de la personalidad de turno.
 * Android lo actualiza cada 30 minutos (widget_lisa.xml) y ahí cambia de personalidad.
 * Tocarlo abre Lisa. No se anima: Android no deja animar libremente un widget.
 * El estilo (fondo, opacidad, borde, pastillas, colores) se elige en ConfigWidget.
 */
class WidgetLisa : AppWidgetProvider() {

    override fun onUpdate(contexto: Context, gestor: AppWidgetManager, ids: IntArray) {
        val vista = armar(contexto, Equipo.deTurno(System.currentTimeMillis()), EstiloWidget.leer(contexto))
        ids.forEach { gestor.updateAppWidget(it, vista) }
    }

    companion object {
        fun actualizarTodos(contexto: Context) {
            val gestor = AppWidgetManager.getInstance(contexto)
            val ids = gestor.getAppWidgetIds(ComponentName(contexto, WidgetLisa::class.java))
            if (ids.isNotEmpty()) WidgetLisa().onUpdate(contexto, gestor, ids)
        }

        /**
         * Chico (1x1): esfera y nombre. Más alto: también la especialidad.
         * Android elige solo el que entra según el tamaño que le diste.
         */
        fun armar(contexto: Context, p: Personalidad, e: EstiloWidget): RemoteViews =
            RemoteViews(mapOf(
                SizeF(40f, 40f) to vista(contexto, R.layout.widget_lisa_chico, p, e),
                SizeF(90f, 115f) to vista(contexto, R.layout.widget_lisa, p, e),
            ))

        fun vista(contexto: Context, layout: Int, p: Personalidad, e: EstiloWidget): RemoteViews {
            val v = RemoteViews(contexto.packageName, layout)
            // Fondo: color y opacidad (la opacidad va aparte para que el color no se aclare)
            v.setInt(R.id.widget_fondo, "setColorFilter", e.colorFondo or OPACO)
            v.setInt(R.id.widget_fondo, "setImageAlpha", e.opacidad.coerceIn(0, 100) * 255 / 100)
            // Línea del borde: grosor (o nada) y color
            if (e.borde <= 0) v.setViewVisibility(R.id.widget_borde, View.GONE)
            else {
                v.setViewVisibility(R.id.widget_borde, View.VISIBLE)
                v.setImageViewResource(R.id.widget_borde, BORDES[e.borde.coerceAtMost(BORDES.size) - 1])
                v.setInt(R.id.widget_borde, "setColorFilter", e.real(e.colorBorde, p) or OPACO)
            }
            // El borde va hacia adentro del contorno: el contenido se corre para no taparlo
            val dp = contexto.resources.displayMetrics.density
            val relleno = (((if (layout == R.layout.widget_lisa) 8 else 5) + e.borde.coerceAtLeast(0)) * dp).toInt()
            v.setViewPadding(R.id.widget_raiz, relleno, relleno, relleno, relleno)
            v.setImageViewBitmap(R.id.widget_esfera, dibujarEsfera(p.color.toInt(), 256))
            // Palabras, sueltas o en pastillas
            val texto = e.colorTexto or OPACO
            val pastilla = e.real(e.colorPastilla, p) or OPACO
            fun palabra(id: Int, valor: String, tenue: Boolean) {
                v.setTextViewText(id, valor)
                v.setTextColor(id, if (tenue && !e.pastillas) ColorUtils.setAlphaComponent(texto, 0xB0) else texto)
                // Sin pastillas: la pastilla queda transparente
                v.setColorStateList(id, "setBackgroundTintList",
                    ColorStateList.valueOf(if (e.pastillas) pastilla else 0))
            }
            palabra(R.id.widget_nombre, p.nombre, false)
            if (layout == R.layout.widget_lisa)
                palabra(R.id.widget_especialidad, p.especialidad.substringBefore(":"), true)
            val abrir = PendingIntent.getActivity(contexto, 0,
                Intent(contexto, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.widget_raiz, abrir)
            return v
        }

        private const val OPACO = 0xFF000000.toInt()
        private val BORDES = intArrayOf(R.drawable.widget_borde_1, R.drawable.widget_borde_2,
            R.drawable.widget_borde_3, R.drawable.widget_borde_4)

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
