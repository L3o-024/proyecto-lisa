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
import android.graphics.Shader
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap

/**
 * Widget de la pantalla de inicio: la esfera y el nombre de la personalidad de turno.
 * Android lo actualiza cada 30 minutos (widget_lisa.xml) y ahí cambia de personalidad.
 * Tocarlo abre Lisa. No se anima: Android no deja animar libremente un widget.
 */
class WidgetLisa : AppWidgetProvider() {

    override fun onUpdate(contexto: Context, gestor: AppWidgetManager, ids: IntArray) {
        val p = Equipo.deTurno(System.currentTimeMillis())
        val vista = RemoteViews(contexto.packageName, R.layout.widget_lisa)
        vista.setImageViewBitmap(R.id.widget_esfera, dibujarEsfera(p.color.toInt(), 256))
        vista.setTextViewText(R.id.widget_nombre, p.nombre)
        vista.setTextViewText(R.id.widget_especialidad, p.especialidad.substringBefore(":"))
        val abrir = PendingIntent.getActivity(contexto, 0,
            Intent(contexto, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        vista.setOnClickPendingIntent(R.id.widget_raiz, abrir)
        ids.forEach { gestor.updateAppWidget(it, vista) }
    }

    companion object {
        fun actualizarTodos(contexto: Context) {
            val gestor = AppWidgetManager.getInstance(contexto)
            val ids = gestor.getAppWidgetIds(ComponentName(contexto, WidgetLisa::class.java))
            if (ids.isNotEmpty()) WidgetLisa().onUpdate(contexto, gestor, ids)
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
