// Datos cortos de cada personalidad.
// Las instrucciones largas (lo que se le manda a Gemini) están en personalidades/<archivo>.md
// En la etapa 2 se agregan las otras seis.

const PERSONALIDADES = {
  lisa: {
    nombre: "Lisa",
    inicial: "L",
    color: "#8a4fff",
    archivo: "personalidades/lisa.md",
    // Herramientas que puede usar (están en herramientas.js)
    herramientas: ["buscar_web", "ver_ubicacion", "ver_clima"],
    soloRecientes: false,  // true = solo fuentes de los últimos 7 días (Holly y Paris)
    razonamiento: "bajo"   // "bajo" = responde rápido; "alto" = piensa más (para diagnósticos)
  }
};
