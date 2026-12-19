package io.github.l3o024.lisa

// Datos cortos de cada personalidad (los mismos de personalidades.js de la web).
// Las instrucciones largas están en personalidades/<clave>.md, que viene dentro de la app.
//
//   tono / velocidad: cómo suena su voz al leer las respuestas (1.0 = normal)

data class Personalidad(
    val clave: String,
    val nombre: String,
    val especialidad: String,
    val color: Long,
    val herramientas: List<String>,
    val soloRecientes: Boolean,
    val tono: Float,
    val velocidad: Float,
) {
    val archivo get() = "personalidades/$clave.md"
}

object Equipo {
    val lisa = Personalidad("lisa", "Lisa",
        "asistente principal: buscar información general, noticias, trámites, el clima; reparte los pedidos",
        0xFF8A4FFF, listOf("buscar_web", "ver_ubicacion", "ver_clima"), false, 1.05f, 1.0f)

    val todas = listOf(
        lisa,
        Personalidad("holly", "Holly",
            "viajes y vacaciones: hospedaje, pasajes de avión y micro, viajes en auto (combustible, peajes, tiempos)",
            0xFF0E9F8E, listOf("buscar_web", "ver_ubicacion", "ver_clima"), true, 1.15f, 1.05f),
        Personalidad("rocky", "Rocky",
            "mecánica y electricidad de motos, sobre todo Yamaha carburadas",
            0xFFD35400, listOf("buscar_web"), false, 0.8f, 0.95f),
        Personalidad("lili", "Lili",
            "Linux, Windows, programación, computadoras y configuraciones",
            0xFF2E7D32, listOf("buscar_web"), false, 1.2f, 1.1f),
        Personalidad("homer", "Homer",
            "comidas: menú, lista de compras con cantidades y recetas paso a paso",
            0xFFC0392B, emptyList(), false, 0.75f, 0.9f),
        Personalidad("fleming", "Fleming",
            "electricidad y electrónica: instalación de la casa, reparación de TV, microondas, lavarropas, Arduino",
            0xFF1F6FB2, listOf("buscar_web"), false, 0.9f, 1.0f),
        Personalidad("paris", "Paris",
            "compras: mejor oferta de un producto y comparación de modelos por prestaciones y precio",
            0xFFC2185B, listOf("buscar_web", "ver_ubicacion"), true, 1.25f, 1.1f),
    )

    /** "Rocky" -> rocky. Si no existe, null. */
    fun buscar(nombre: String?): Personalidad? {
        val clave = nombre?.trim()?.lowercase() ?: return null
        return todas.firstOrNull { it.clave == clave }
    }

    /** La de turno para el widget: cambia cada 30 minutos, siempre en el mismo orden. */
    fun deTurno(milisegundos: Long): Personalidad =
        todas[((milisegundos / (30 * 60 * 1000)) % todas.size).toInt()]
}
