package io.github.l3o024.lisa

import android.content.Context

/**
 * Cómo se ve el widget (la estética estándar de los widgets de Leo):
 * opacidad del fondo en %, pastillas sí o no, grosor del borde (0 = sin línea)
 * y colores separados para las palabras, la línea, las pastillas y el fondo.
 * Se guarda en el celular y vale para todos los widgets de Lisa que tengas puestos.
 */
data class EstiloWidget(
    val opacidad: Int = 70,          // 0 a 100 %
    val pastillas: Boolean = false,
    val borde: Int = 1,              // dp, 0 = sin línea
    val colorTexto: Int = BLANCO,
    val colorBorde: Int = GRIS,
    val colorPastilla: Int = AUTO,
    val colorFondo: Int = NOCHE,
) {
    /** AUTO = el color de la personalidad de turno. */
    fun real(color: Int, p: Personalidad) = if (color == AUTO) p.color.toInt() else color

    /** El color de fondo con la opacidad elegida. */
    val fondoConOpacidad get() = (colorFondo and 0xFFFFFF) or ((opacidad.coerceIn(0, 100) * 255 / 100) shl 24)

    fun guardar(contexto: Context) {
        contexto.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE).edit()
            .putInt("opacidad", opacidad).putBoolean("pastillas", pastillas).putInt("borde", borde)
            .putInt("colorTexto", colorTexto).putInt("colorBorde", colorBorde)
            .putInt("colorPastilla", colorPastilla).putInt("colorFondo", colorFondo)
            .apply()
    }

    companion object {
        const val ARCHIVO = "widget"
        const val AUTO = 0
        const val BORDE_MAXIMO = 4
        val BLANCO = 0xFFFFFFFF.toInt()
        val GRIS = 0xFF5A5A6E.toInt()
        val NOCHE = 0xFF141420.toInt()

        /** Los colores para elegir. AUTO va primero en la línea y en las pastillas. */
        val paleta: List<Pair<String, Int>> = listOf(
            "Blanco" to BLANCO,
            "Gris claro" to 0xFFBDBDC8.toInt(),
            "Gris" to GRIS,
            "Azul noche" to NOCHE,
            "Negro" to 0xFF000000.toInt(),
            "Violeta" to 0xFF8A4FFF.toInt(),
            "Turquesa" to 0xFF0E9F8E.toInt(),
            "Celeste" to 0xFF3498DB.toInt(),
            "Verde" to 0xFF2E7D32.toInt(),
            "Amarillo" to 0xFFF1C40F.toInt(),
            "Naranja" to 0xFFD35400.toInt(),
            "Rojo" to 0xFFC0392B.toInt(),
            "Rosa" to 0xFFE91E63.toInt(),
        )

        fun leer(contexto: Context): EstiloWidget {
            val p = contexto.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)
            val d = EstiloWidget()
            return EstiloWidget(
                opacidad = p.getInt("opacidad", d.opacidad),
                pastillas = p.getBoolean("pastillas", d.pastillas),
                borde = p.getInt("borde", d.borde).coerceIn(0, BORDE_MAXIMO),
                colorTexto = p.getInt("colorTexto", d.colorTexto),
                colorBorde = p.getInt("colorBorde", d.colorBorde),
                colorPastilla = p.getInt("colorPastilla", d.colorPastilla),
                colorFondo = p.getInt("colorFondo", d.colorFondo),
            )
        }
    }
}
