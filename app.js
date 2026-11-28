// ============================================================
//  Lisa - lógica principal de la app
// ============================================================

// ---------- Referencias a los elementos de la página ----------
const chat = document.getElementById("chat");
const formulario = document.getElementById("formulario");
const campoMensaje = document.getElementById("campo-mensaje");
const botonEnviar = document.getElementById("boton-enviar");
const pantallaConfig = document.getElementById("pantalla-config");
const campoClave = document.getElementById("campo-clave");
const campoModelo = document.getElementById("campo-modelo");
const campoClaveTavily = document.getElementById("campo-clave-tavily");
const mensajeConfig = document.getElementById("mensaje-config");

// El modelo se elige solo (ver elegirModeloAutomatico). Google da de baja
// modelos viejos seguido, así que no conviene dejar uno fijo en el código.

// Personalidad que está hablando ahora
let personalidadActual = PERSONALIDADES.lisa;

// Historial de la charla, en el formato que pide Gemini:
// [{ role: "user" | "model", parts: [{ text: "..." }] }, ...]
let historial = [];

// ============================================================
//  Guardar y leer la configuración (solo en este navegador)
// ============================================================
function leerClave() {
  return localStorage.getItem("claveGemini") || "";
}
function leerClaveTavily() {
  return localStorage.getItem("claveTavily") || "";
}
function leerModelo() {
  return localStorage.getItem("modeloGemini") || "";
}

function mostrarConfig() {
  campoClave.value = leerClave();
  campoClaveTavily.value = leerClaveTavily();
  campoModelo.value = leerModelo();
  mensajeConfig.textContent = "";
  pantallaConfig.classList.remove("oculto");
}

document.getElementById("boton-config").addEventListener("click", () => {
  pantallaConfig.classList.toggle("oculto");
  if (!pantallaConfig.classList.contains("oculto")) mostrarConfig();
});

document.getElementById("boton-guardar").addEventListener("click", () => {
  const clave = campoClave.value.trim();
  const claveTavily = campoClaveTavily.value.trim();
  if (!clave || !claveTavily) {
    mensajeConfig.textContent = "Faltan claves: hacen falta las dos.";
    return;
  }
  localStorage.setItem("claveGemini", clave);
  localStorage.setItem("claveTavily", claveTavily);
  const modelo = normalizarModelo(campoModelo.value);
  if (modelo) localStorage.setItem("modeloGemini", modelo);
  else localStorage.removeItem("modeloGemini"); // vacío = automático
  pantallaConfig.classList.add("oculto");
  campoMensaje.focus();
});

document.getElementById("boton-borrar-clave").addEventListener("click", () => {
  localStorage.removeItem("claveGemini");
  localStorage.removeItem("claveTavily");
  campoClave.value = "";
  campoClaveTavily.value = "";
  mensajeConfig.textContent = "Claves borradas de este navegador.";
});

// ============================================================
//  Instrucciones de la personalidad (se leen de su .md)
// ============================================================
async function cargarInstrucciones(personalidad) {
  const respuesta = await fetch(personalidad.archivo);
  if (!respuesta.ok) {
    throw new Error("No pude leer " + personalidad.archivo);
  }
  let texto = await respuesta.text();

  // Reemplaza {{FECHA}} por la fecha de hoy, así sabe qué es "reciente"
  const hoy = new Date().toLocaleDateString("es-AR", {
    weekday: "long", day: "numeric", month: "long", year: "numeric"
  });
  return texto.replaceAll("{{FECHA}}", hoy);
}

// ============================================================
//  Buscador: Tavily
// ============================================================

// Así se le describe a Gemini la herramienta de búsqueda.
// Gemini decide cuándo usarla y qué buscar; la búsqueda la hace la app.
const HERRAMIENTA_BUSCAR = {
  functionDeclarations: [{
    name: "buscar_web",
    description: "Busca en internet. Devuelve resultados con título, link, " +
                 "fecha de publicación (si se conoce) y un resumen del contenido.",
    parameters: {
      type: "object",
      properties: {
        consulta: {
          type: "string",
          description: "Lo que hay que buscar, en pocas palabras."
        }
      },
      required: ["consulta"]
    }
  }]
};

async function buscarEnTavily(consulta, soloUltimaSemana) {
  const pedido = {
    query: consulta,
    search_depth: "basic",        // gasta 1 crédito (el plan gratis trae 1000 por mes)
    max_results: 5,
    include_published_date: true  // que cada resultado traiga su fecha
  };
  if (soloUltimaSemana) {
    pedido.time_range = "week";             // solo la última semana
    pedido.filter_by_published_date = true; // y descarta lo que no tiene fecha
  }

  let respuesta;
  try {
    respuesta = await fetch("https://api.tavily.com/search", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Authorization": "Bearer " + leerClaveTavily()
      },
      body: JSON.stringify(pedido)
    });
  } catch (e) {
    // Si el navegador bloquea la llamada (CORS) cae acá
    throw new Error("No pude conectar con Tavily. Si pasa siempre, el navegador está " +
                    "bloqueando la llamada y hay que agregar el intermediario.");
  }
  const datos = await respuesta.json();
  if (!respuesta.ok) {
    if (respuesta.status === 401) throw new Error("La clave de Tavily no es válida. Revisala en ⚙️.");
    if (respuesta.status === 429 || respuesta.status === 432)
      throw new Error("Se terminaron los créditos de Tavily de este mes.");
    throw new Error("Error de Tavily " + respuesta.status + ": " + JSON.stringify(datos));
  }

  // Nos quedamos solo con lo que le sirve a Gemini
  return (datos.results || []).map(r => ({
    titulo: r.title,
    link: r.url,
    fecha: formatearFecha(r.published_date),
    contenido: r.content
  }));
}

// "Tue, 11 Mar 2025 17:00:00 GMT" -> "11/03/2025". Sin fecha -> "sin fecha"
function formatearFecha(textoFecha) {
  if (!textoFecha) return "sin fecha";
  const fecha = new Date(textoFecha);
  if (isNaN(fecha)) return "sin fecha";
  return fecha.toLocaleDateString("es-AR");
}

// ============================================================
//  Llamada a Gemini
// ============================================================
// Limpia lo que se escribe en el campo Modelo:
// "Models/Gemini 3 Flash " -> "gemini-3-flash"
function normalizarModelo(texto) {
  return texto.trim().toLowerCase().replace(/^models\//, "").replace(/\s+/g, "-");
}

// Le pide a Google la lista de modelos de tu clave y elige el "flash"
// más nuevo que sea estable (rápido y con buen límite gratuito).
async function elegirModeloAutomatico() {
  const respuesta = await fetch(
    "https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000",
    { headers: { "x-goog-api-key": leerClave() } }
  );
  const datos = await respuesta.json();
  if (!respuesta.ok) throw new Error(explicarError(respuesta.status, datos));

  const candidatos = (datos.models || [])
    .filter(m => (m.supportedGenerationMethods || []).includes("generateContent"))
    .map(m => m.name.replace(/^models\//, ""))
    // solo modelos "gemini-<versión>-flash", sin variantes especiales
    .filter(n => /^gemini-[\d.]+-flash/.test(n))
    .filter(n => !/(lite|image|tts|live|audio|embedding|thinking|computer)/.test(n));

  if (candidatos.length === 0) {
    throw new Error("No encontré un modelo Gemini Flash disponible para tu clave.");
  }

  // Orden: primero los estables (sin "preview"/"exp"), después la versión más alta
  const version = n => parseFloat(n.match(/^gemini-([\d.]+)/)[1]);
  const esPrueba = n => /(preview|exp)/.test(n) ? 1 : 0;
  candidatos.sort((a, b) => esPrueba(a) - esPrueba(b) || version(b) - version(a) || a.length - b.length);

  localStorage.setItem("modeloGemini", candidatos[0]);
  return candidatos[0];
}

async function llamarGemini(instrucciones, contenidos, conHerramientas, reintento = false) {
  if (!leerModelo()) await elegirModeloAutomatico();

  const cuerpo = {
    systemInstruction: { parts: [{ text: instrucciones }] },
    contents: contenidos
  };
  if (conHerramientas) cuerpo.tools = [HERRAMIENTA_BUSCAR];

  const url = "https://generativelanguage.googleapis.com/v1beta/models/" +
              encodeURIComponent(leerModelo()) + ":generateContent";

  const respuesta = await fetch(url, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "x-goog-api-key": leerClave()   // la clave va acá, nunca en el código
    },
    body: JSON.stringify(cuerpo)
  });

  const datos = await respuesta.json();
  if (!respuesta.ok) {
    // Si el modelo no existe (o el nombre está mal), elige otro solo y reintenta una vez
    const detalle = (datos.error && datos.error.message) || "";
    const modeloMalo = respuesta.status === 404 || /model/i.test(detalle) && respuesta.status === 400;
    if (modeloMalo && !reintento) {
      localStorage.removeItem("modeloGemini");
      await elegirModeloAutomatico();
      return llamarGemini(instrucciones, contenidos, conHerramientas, true);
    }
    throw new Error(explicarError(respuesta.status, datos));
  }
  const candidato = datos.candidates && datos.candidates[0];
  if (!candidato || !candidato.content || !candidato.content.parts) {
    throw new Error("Gemini no devolvió respuesta (puede ser un bloqueo por seguridad).");
  }
  return candidato.content;
}

// Conversa con Gemini. Si pide buscar, la app busca en Tavily,
// le devuelve los resultados y Gemini arma la respuesta final.
async function preguntarAGemini(personalidad) {
  const instrucciones = await cargarInstrucciones(personalidad);

  // Copia de la charla para este turno (incluye las búsquedas)
  const contenidos = [...historial];
  const fuentes = [];

  // Máximo 3 búsquedas por pregunta, para no gastar créditos de más
  for (let vuelta = 0; vuelta <= 3; vuelta++) {
    const puedeBuscar = personalidad.usaBusqueda && vuelta < 3;
    const contenido = await llamarGemini(instrucciones, contenidos, puedeBuscar);

    const pedidos = contenido.parts.filter(p => p.functionCall);
    if (pedidos.length === 0) {
      // No pidió buscar: es la respuesta final
      const texto = contenido.parts.map(p => p.text || "").join("");
      return { texto, fuentes };
    }

    // Pidió buscar: se hace cada búsqueda y se le pasan los resultados
    contenidos.push(contenido);
    const respuestas = [];
    for (const p of pedidos) {
      const args = p.functionCall.args || {};
      // El filtro de 7 días no lo decide la IA: viene fijo de la personalidad
      const resultados = await buscarEnTavily(args.consulta || "", !!personalidad.soloRecientes);
      for (const r of resultados) {
        if (!fuentes.some(f => f.link === r.link)) fuentes.push(r);
      }
      respuestas.push({
        functionResponse: { name: "buscar_web", response: { resultados } }
      });
    }
    contenidos.push({ role: "user", parts: respuestas });
  }
  throw new Error("Gemini no terminó de responder.");
}

// Traduce los errores más comunes a algo entendible
function explicarError(codigo, datos) {
  const detalle = (datos && datos.error && datos.error.message) || "";
  if (codigo === 400 && detalle.includes("API key")) return "La clave de Gemini no es válida. Revisala en ⚙️.";
  if (codigo === 403) return "La clave no tiene permiso para usar este modelo.";
  if (codigo === 404) return "No existe el modelo \"" + leerModelo() + "\". Revisalo en ⚙️.";
  if (codigo === 429) return "Se pasó el límite gratuito de Gemini. Esperá un rato y probá de nuevo.";
  return "Error " + codigo + ": " + detalle;
}

// ============================================================
//  Mostrar mensajes en pantalla
// ============================================================

// Convierte un poco de Markdown (negrita, listas, links) a HTML.
// Primero se "escapa" el texto para que nadie pueda meter código.
function markdownSimple(texto) {
  const escapado = texto
    .replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;");

  const lineas = escapado.split("\n");
  let html = "";
  let enLista = false;

  for (let linea of lineas) {
    // Formato dentro de la línea
    linea = linea
      .replace(/\*\*(.+?)\*\*/g, "<strong>$1</strong>")
      .replace(/\[([^\]]+)\]\((https?:\/\/[^\s)]+)\)/g,
               '<a href="$2" target="_blank" rel="noopener">$1</a>')
      .replace(/^#{1,6}\s+(.*)$/, "<strong>$1</strong>");

    const item = linea.match(/^\s*([-*]|\d+\.)\s+(.*)$/);
    if (item) {
      if (!enLista) { html += "<ul>"; enLista = true; }
      html += "<li>" + item[2] + "</li>";
    } else {
      if (enLista) { html += "</ul>"; enLista = false; }
      if (linea.trim()) html += "<p>" + linea + "</p>";
    }
  }
  if (enLista) html += "</ul>";
  return html;
}

function agregarMensaje(tipo, contenidoHtml) {
  const burbuja = document.createElement("div");
  burbuja.className = "mensaje " + tipo;
  burbuja.innerHTML = contenidoHtml;
  chat.appendChild(burbuja);
  chat.scrollTop = chat.scrollHeight;
  return burbuja;
}

function htmlFuentes(fuentes) {
  if (fuentes.length === 0) return "";
  let html = '<div class="fuentes"><strong>Páginas consultadas (fecha según el buscador):</strong><ol>';
  for (const f of fuentes) {
    const titulo = markdownSimple(f.titulo || "fuente").replace(/<\/?p>/g, "");
    html += '<li><a href="' + encodeURI(f.link) + '" target="_blank" rel="noopener">' + titulo +
            "</a> · " + f.fecha + "</li>";
  }
  return html + "</ol></div>";
}

// ============================================================
//  Enviar un mensaje
// ============================================================
formulario.addEventListener("submit", async (evento) => {
  evento.preventDefault();
  const texto = campoMensaje.value.trim();
  if (!texto) return;

  if (!leerClave() || !leerClaveTavily()) {
    mostrarConfig();
    mensajeConfig.textContent = "Primero cargá tus claves.";
    return;
  }

  agregarMensaje("usuario", markdownSimple(texto));
  campoMensaje.value = "";
  historial.push({ role: "user", parts: [{ text: texto }] });

  botonEnviar.disabled = true;
  const pensando = agregarMensaje("ia pensando", personalidadActual.nombre + " está pensando...");

  try {
    const { texto: respuesta, fuentes } = await preguntarAGemini(personalidadActual);
    pensando.remove();
    agregarMensaje("ia", markdownSimple(respuesta) + htmlFuentes(fuentes));
    historial.push({ role: "model", parts: [{ text: respuesta }] });
  } catch (error) {
    pensando.remove();
    agregarMensaje("error", markdownSimple(error.message));
    historial.pop(); // se saca la pregunta que falló, para poder reintentar
  } finally {
    botonEnviar.disabled = false;
    campoMensaje.focus();
  }
});

// Enter envía, Shift+Enter hace salto de línea
campoMensaje.addEventListener("keydown", (evento) => {
  if (evento.key === "Enter" && !evento.shiftKey) {
    evento.preventDefault();
    formulario.requestSubmit();
  }
});

// ============================================================
//  Al abrir la app
// ============================================================
document.documentElement.style.setProperty("--color-personalidad", personalidadActual.color);
agregarMensaje("ia", markdownSimple("Hola, soy **Lisa**. ¿En qué te ayudo?"));
if (!leerClave() || !leerClaveTavily()) mostrarConfig();
