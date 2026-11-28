// Datos cortos de cada personalidad.
// Las instrucciones largas (lo que se le manda a Gemini) están en personalidades/<archivo>.md
// Las reglas que comparten todas están en personalidades/_comun.md
//
// Campos:
//   nombre        - cómo se llama (es el que se usa en la marca [DERIVAR:Nombre])
//   especialidad  - una línea: se le pasa a todas para que sepan a quién derivar
//   avatar        - emoji del círculo de arriba (en la etapa 3 se cambia por un dibujo propio)
//   color         - color del encabezado y de sus mensajes
//   archivo       - sus instrucciones
//   herramientas  - lo que puede usar (están en herramientas.js)
//   soloRecientes - true = busca solo fuentes de los últimos 7 días (ofertas y precios)
//   razonamiento  - "bajo" = responde rápido; "alto" = piensa más (diagnósticos)

const PERSONALIDADES = {
  lisa: {
    nombre: "Lisa",
    especialidad: "asistente principal: buscar información general, noticias, trámites, el clima; reparte los pedidos",
    avatar: "🔎",
    color: "#8a4fff",
    archivo: "personalidades/lisa.md",
    herramientas: ["buscar_web", "ver_ubicacion", "ver_clima"],
    soloRecientes: false,
    razonamiento: "bajo"
  },
  holly: {
    nombre: "Holly",
    especialidad: "viajes y vacaciones: hospedaje, pasajes de avión y micro, viajes en auto (combustible, peajes, tiempos)",
    avatar: "🧳",
    color: "#0e9f8e",
    archivo: "personalidades/holly.md",
    herramientas: ["buscar_web", "ver_ubicacion", "ver_clima"],
    soloRecientes: true,
    razonamiento: "bajo"
  },
  rocky: {
    nombre: "Rocky",
    especialidad: "mecánica y electricidad de motos, sobre todo Yamaha carburadas",
    avatar: "🏍️",
    color: "#d35400",
    archivo: "personalidades/rocky.md",
    herramientas: ["buscar_web"],
    soloRecientes: false,
    razonamiento: "alto"
  },
  lili: {
    nombre: "Lili",
    especialidad: "Linux, Windows, programación, computadoras y configuraciones",
    avatar: "🐧",
    color: "#2e7d32",
    archivo: "personalidades/lili.md",
    herramientas: ["buscar_web"],
    soloRecientes: false,
    razonamiento: "alto"
  },
  homer: {
    nombre: "Homer",
    especialidad: "comidas: menú, lista de compras con cantidades y recetas paso a paso",
    avatar: "🍳",
    color: "#c0392b",
    archivo: "personalidades/homer.md",
    herramientas: [],
    soloRecientes: false,
    razonamiento: "bajo"
  },
  fleming: {
    nombre: "Fleming",
    especialidad: "electricidad y electrónica: instalación de la casa, reparación de TV, microondas, lavarropas, Arduino",
    avatar: "🔌",
    color: "#1f6fb2",
    archivo: "personalidades/fleming.md",
    herramientas: ["buscar_web"],
    soloRecientes: false,
    razonamiento: "alto"
  },
  paris: {
    nombre: "Paris",
    especialidad: "compras: mejor oferta de un producto y comparación de modelos por prestaciones y precio",
    avatar: "🛍️",
    color: "#c2185b",
    archivo: "personalidades/paris.md",
    herramientas: ["buscar_web", "ver_ubicacion"],
    soloRecientes: true,
    razonamiento: "bajo"
  }
};

// Busca una personalidad por su nombre ("Rocky" -> PERSONALIDADES.rocky)
function buscarPersonalidad(nombre) {
  const clave = (nombre || "").trim().toLowerCase();
  return PERSONALIDADES[clave] || null;
}
