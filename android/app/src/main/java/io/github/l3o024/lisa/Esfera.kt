package io.github.l3o024.lisa

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Esfera de luz en el color de la personalidad (como esfera.js / esfera.css de la web):
 *   QUIETA     = respira despacio
 *   ESCUCHANDO = late el color, con ondas que salen
 *   HABLANDO   = tiembla y se deforma como una gota
 *   PENSANDO   = destellos de luz y chispas que giran
 */
@Composable
fun Esfera(color: Color, estado: EstadoEsfera, modifier: Modifier = Modifier) {
    var t by remember { mutableFloatStateOf(0f) }   // segundos desde que apareció
    LaunchedEffect(Unit) {
        val inicio = withFrameNanos { it }
        while (true) withFrameNanos { t = (it - inicio) / 1e9f }
    }
    Canvas(modifier) { dibujarEsfera(color, estado, t) }
}

private fun onda(t: Float, periodo: Float) = (sin(2 * PI * t / periodo).toFloat() + 1f) / 2f   // 0..1

private fun claro(c: Color, cuanto: Float) = lerp(c, Color.White, cuanto)
private fun oscuro(c: Color, cuanto: Float) = lerp(c, Color.Black, cuanto)

/** Latido doble: dos golpes rápidos por ciclo, como el de la web. */
private fun latido(t: Float, periodo: Float): Float {
    val f = (t % periodo) / periodo
    fun golpe(centro: Float, alto: Float) = max(0f, 1f - kotlin.math.abs(f - centro) / 0.12f) * alto
    return max(golpe(0.14f, 1f), golpe(0.42f, 0.6f))
}

fun DrawScope.dibujarEsfera(c: Color, estado: EstadoEsfera, t: Float) {
    val lado = size.minDimension
    val centro = Offset(size.width / 2, size.height / 2)
    val radio = lado * 0.36f

    var escala: Float
    var brillo = 0f
    var halo: Float
    when (estado) {
        EstadoEsfera.QUIETA -> { escala = 0.97f + 0.05f * onda(t, 4f); halo = 0.28f + 0.17f * onda(t, 4f) }
        EstadoEsfera.PENSANDO -> { escala = 0.97f + 0.05f * onda(t, 2f); halo = 0.4f }
        EstadoEsfera.ESCUCHANDO -> {
            val l = latido(t, 1.1f)
            escala = 0.98f + 0.09f * l; brillo = 0.35f * l; halo = 0.3f + 0.5f * l
        }
        EstadoEsfera.HABLANDO -> { escala = 1f; halo = 0.6f }
    }

    // Temblor al hablar
    val corrimiento = if (estado == EstadoEsfera.HABLANDO) Offset(
        sin(t * 39f) * lado * 0.008f, cos(t * 31f) * lado * 0.007f) else Offset.Zero

    translate(corrimiento.x, corrimiento.y) {
        // Halo
        drawCircle(Brush.radialGradient(listOf(c.copy(alpha = halo), Color.Transparent), centro, lado / 2),
            lado / 2, centro)

        // Ondas al escuchar
        if (estado == EstadoEsfera.ESCUCHANDO) {
            for (desfase in listOf(0f, 1.1f)) {
                val f = ((t + desfase) % 2.2f) / 2.2f
                drawCircle(c.copy(alpha = 0.8f * (1 - f)), radio * (1f + 0.55f * f), centro,
                    style = Stroke(lado * 0.016f))
            }
        }

        // La bola (deformada como gota al hablar)
        val r = radio * escala
        val bola = Path()
        val puntos = 72
        for (i in 0..puntos) {
            val a = (2 * PI * i / puntos).toFloat()
            val deformacion = if (estado == EstadoEsfera.HABLANDO)
                0.035f * sin(a * 2 + t * 12f) + 0.025f * sin(a * 3 - t * 9f) else 0f
            val p = Offset(centro.x + cos(a) * r * (1 + deformacion), centro.y + sin(a) * r * (1 + deformacion))
            if (i == 0) bola.moveTo(p.x, p.y) else bola.lineTo(p.x, p.y)
        }
        bola.close()
        val base = claro(c, brillo)
        drawPath(bola, Brush.radialGradient(
            0f to claro(base, 0.35f), 0.48f to base, 1f to oscuro(base, 0.45f),
            center = Offset(centro.x, centro.y + r * 0.1f), radius = r))

        // Barrido de luz al pensar
        if (estado == EstadoEsfera.PENSANDO) {
            rotate(t * 360f / 1.3f, centro) {
                drawPath(bola, Brush.sweepGradient(
                    0f to Color.Transparent, 0.65f to Color.Transparent,
                    0.85f to Color.White.copy(alpha = 0.55f), 1f to Color.Transparent, center = centro))
            }
        }

        // Núcleo de luz
        val nucleo = when (estado) {
            EstadoEsfera.HABLANDO -> 0.5f + 0.5f * onda(t, 0.44f)
            EstadoEsfera.PENSANDO -> { val f = (t % 1.7f) / 1.7f; if (f < 0.08f || f in 0.3f..0.38f) 1f else 0.45f }
            else -> 0.55f + 0.25f * onda(t, 4f)
        }
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.85f * nucleo), Color.Transparent),
            centro, r * 0.5f * (0.8f + 0.4f * nucleo)), r * 0.6f, centro)

        // Reflejo arriba a la izquierda
        val reflejo = Offset(centro.x - r * 0.3f, centro.y - r * 0.55f)
        drawOval(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.55f), Color.Transparent), reflejo, r * 0.3f),
            topLeft = Offset(reflejo.x - r * 0.3f, reflejo.y - r * 0.18f),
            size = androidx.compose.ui.geometry.Size(r * 0.6f, r * 0.36f))

        // Chispas que orbitan al pensar
        if (estado == EstadoEsfera.PENSANDO) {
            val giro = (t / 2.4f) * 2 * PI.toFloat()
            listOf(Triple(-PI.toFloat() / 2, 0.05f, 1f), Triple(2.3f, 0.035f, 0.9f), Triple(0.3f, 0.025f, 0.8f))
                .forEach { (angulo, tam, dist) ->
                    val a = angulo + giro
                    val p = Offset(centro.x + cos(a) * lado * 0.46f * dist, centro.y + sin(a) * lado * 0.46f * dist)
                    drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), p, lado * tam * 1.6f), lado * tam * 1.6f, p)
                    drawCircle(Color.White, lado * tam / 2, p)
                }
        }
    }
}
