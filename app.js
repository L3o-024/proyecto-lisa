// ============================================================
//  Lisa - lógica principal de la app
// ============================================================

// Versión de la app: se cambia en cada publicación, así se ve si el celu tiene la última
const VERSION_APP = "2026-11-28 · 20:50";

// ---------- Referencias a los elementos de la página ----------
const chat = document.getElementById("chat");
const formulario = document.getElementById("formulario");
const campoMensaje = document.getElementById("campo-mensaje");
const botonEnviar = document.getElementById("boton-enviar");
const pantallaConfig = document.getElementById("pantalla-config");
const campoClave = document.getElementById("campo-clave");
const campoClaveTavily = document.getElementById("campo-clave-tavily");
const campoSobreMi = document.getElementById("campo-sobre-mi");
const mensajeConfig = document.getElementById("mensaje-config");

// El modelo lo maneja modelos.js: lista, selector y cambio automático.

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
function leerSobreMi() {
  return localStorage.getItem("sobreMi") || "";
}

function mostrarConfig() {
  campoClave.value = leerClave();
  campoClaveTavily.value = leerClaveTavily();
  campoSobreMi.value = leerSobreMi();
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
  localStorage.setItem("sobreMi", campoSobreMi.value.trim());
  pantallaConfig.classList.add("oculto");
  prepararSelector();
  campoMensaje.focus();
});

document.getElementById("boton-cerrar-config").addEventListener("click", () => {
  pantallaConfig.classList.add("oculto");
});

// Vuelve a bajar todos los archivos de la app, ignorando lo que el navegador
// tenía guardado, y recarga. Las claves y el "Sobre mí" no se tocan.
document.getElementById("boton-actualizar").addEventListener("click", async () => {
  mensajeConfig.textContent = "Buscando actualización...";
  const archivos = ["./", "index.html", "estilos.css", "app.js", "herramientas.js",
                    "modelos.js", "personalidades.js",
                    ...Object.values(PERSONALIDADES).map(p => p.archivo)];
  try {
    await Promise.all(archivos.map(a => fetch(a, { cache: "reload" })));
  } catch (e) {
    // si alguno falla, igual se recarga
  }
  location.reload();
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
  // "no-cache" = siempre pregunta si hay una versión nueva del .md
  const respuesta = await fetch(personalidad.archivo, { cache: "no-cache" });
  if (!respuesta.ok) {
    throw new Error("No pude leer " + personalidad.archivo);
  }
  let texto = await respuesta.text();

  // Reemplaza {{FECHA}} por la fecha de hoy, así sabe qué es "reciente"
  const hoy = new Date().toLocaleDateString("es-AR", {
    weekday: "long", day: "numeric", month: "long", year: "numeric"
  });
  texto = texto.replaceAll("{{FECHA}}", hoy);

  // Agrega lo que el usuario escribió en "Sobre mí", igual para todas
  const sobreMi = leerSobreMi();
  if (sobreMi) {
    texto += "\n\n## Lo que sabés del usuario (lo escribió él en 'Sobre mí')\n" + sobreMi;
  }
  return texto;
}

// ============================================================
//  Llamada a Gemini
// ============================================================
// Si el modelo rechaza el ajuste de razonamiento, se deja de mandar
let razonamientoNoSoportado = false;

// herramientas = lista de nombres, por ejemplo ["buscar_web", "ver_clima"]
// razonamiento: "bajo" (más rápido) o "alto" (piensa más, tarda más)
async function llamarGemini(instrucciones, contenidos, herramientas, razonamiento, reintento = false) {
  // ¿Qué modelo usar? (ver modelos.js)
  const lista = await cargarListaModelos();
  const modelo = modeloEnUso(lista);
  if (!modelo) {
    throw new Error("Se terminó el límite gratis de todos los modelos. Si fue el límite " +
                    "por minuto, esperá un minuto. Si fue el diario, se renueva a la " +
                    "medianoche de California (4 o 5 de la mañana en Argentina).");
  }
  actualizarSelector(lista, modelo);

  const cuerpo = {
    systemInstruction: { parts: [{ text: instrucciones }] },
    contents: contenidos
  };
  if (razonamiento && !razonamientoNoSoportado) {
    cuerpo.generationConfig = {
      thinkingConfig: { thinkingLevel: razonamiento === "alto" ? "high" : "low" }
    };
  }
  if (herramientas.length > 0) {
    cuerpo.tools = [{ functionDeclarations: herramientas.map(n => DECLARACIONES[n]) }];
  }

  const url = URL_MODELOS + "/" + encodeURIComponent(modelo) + ":generateContent";
  let respuesta;
  try {
    respuesta = await conectar("Gemini", url, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-goog-api-key": leerClave()   // la clave va acá, nunca en el código
      },
      body: JSON.stringify(cuerpo)
    }, SEGUNDOS_MAX_GEMINI); // si no contesta a tiempo, se corta
  } catch (error) {
    if (!error.tiempoAgotado) throw error;
    // El modelo está trabado: se aparta 1 hora y se prueba con el siguiente
    return cambiarDeModelo(modelo, lista, modelo + " no respondió en " + SEGUNDOS_MAX_GEMINI + " s", 60,
                           () => llamarGemini(instrucciones, contenidos, herramientas, razonamiento, reintento));
  }

  const datos = await respuesta.json();
  if (!respuesta.ok) {
    const detalle = (datos.error && datos.error.message) || "";

    // 1) El modelo no acepta el ajuste de razonamiento: se reintenta sin él
    if (respuesta.status === 400 && /thinking/i.test(detalle) && cuerpo.generationConfig) {
      razonamientoNoSoportado = true;
      return llamarGemini(instrucciones, contenidos, herramientas, razonamiento, reintento);
    }

    // 2) Se agotó el límite gratis de este modelo: pasa al siguiente de la lista
    if (respuesta.status === 429) {
      const esDiario = JSON.stringify(datos).includes("PerDay");
      marcarAgotado(modelo, esDiario);
      const siguiente = modeloEnUso(lista);
      if (siguiente) {
        avisarEnChat("Se agotó el límite de " + modelo + ". Sigo con " + siguiente + ".");
      }
      return llamarGemini(instrucciones, contenidos, herramientas, razonamiento, reintento);
    }

    // 3) El modelo está saturado o con problemas (500, 503): se aparta 5 minutos
    if (respuesta.status >= 500) {
      return cambiarDeModelo(modelo, lista, modelo + " está saturado", 15,
                             () => llamarGemini(instrucciones, contenidos, herramientas, razonamiento, reintento));
    }

    // 4) El modelo ya no existe: se renueva la lista y se reintenta una vez
    const modeloMalo = respuesta.status === 404 || (/model/i.test(detalle) && respuesta.status === 400);
    if (modeloMalo && !reintento) {
      localStorage.removeItem("modeloElegido");
      await cargarListaModelos(true);
      return llamarGemini(instrucciones, contenidos, herramientas, razonamiento, true);
    }
    throw new Error(explicarError(respuesta.status, datos, modelo));
  }
  const candidato = datos.candidates && datos.candidates[0];
  if (!candidato || !candidato.content || !candidato.content.parts) {
    throw new Error("Gemini no devolvió respuesta (puede ser un bloqueo por seguridad).");
  }
  return candidato.content;
}

// Segundos máximos de espera para una respuesta de Gemini.
// Una respuesta normal tarda menos de 15 s; si pasa de esto, el modelo está trabado.
const SEGUNDOS_MAX_GEMINI = 25;

// Aparta un modelo por unos minutos, avisa y vuelve a intentar con el siguiente
function cambiarDeModelo(modelo, lista, motivo, minutos, reintentar) {
  marcarAgotado(modelo, false, minutos);
  const siguiente = modeloEnUso(lista);
  if (!siguiente) throw new Error(motivo + " y no quedan otros modelos disponibles. Probá en unos minutos.");
  avisarEnChat(motivo + ". Pruebo con " + siguiente + ".");
  return reintentar();
}

// Conversa con Gemini. Si pide usar una herramienta (buscar, ubicación, clima),
// la app la ejecuta, le devuelve el resultado y Gemini arma la respuesta final.
// avisar(texto) cambia el cartelito de espera ("Buscando en internet...")
async function preguntarAGemini(personalidad, avisar = () => {}) {
  const instrucciones = await cargarInstrucciones(personalidad);

  // Copia de la charla para este turno (incluye los resultados de las herramientas)
  const contenidos = [...historial];
  const fuentes = [];

  // Máximo 4 vueltas de herramientas por pregunta, para no gastar de más
  for (let vuelta = 0; vuelta <= 4; vuelta++) {
    const herramientas = vuelta < 4 ? (personalidad.herramientas || []) : [];
    const contenido = await llamarGemini(instrucciones, contenidos, herramientas,
                                         personalidad.razonamiento);

    const pedidos = contenido.parts.filter(p => p.functionCall);
    if (pedidos.length === 0) {
      // No pidió herramientas: es la respuesta final
      const texto = contenido.parts.map(p => p.text || "").join("");
      return { texto, fuentes };
    }

    // Pidió herramientas: se ejecuta cada una y se le pasan los resultados
    contenidos.push(contenido);
    const respuestas = [];
    for (const p of pedidos) {
      const nombre = p.functionCall.name;
      avisar(QUE_ESTA_HACIENDO[nombre] || "Trabajando...");
      const resultado = await ejecutarHerramienta(nombre, p.functionCall.args || {}, personalidad, fuentes);
      respuestas.push({ functionResponse: { name: nombre, response: resultado } });
    }
    contenidos.push({ role: "user", parts: respuestas });
    avisar("Armando la respuesta...");
  }
  throw new Error("Gemini no terminó de responder.");
}

// Textos del cartelito de espera según la herramienta
const QUE_ESTA_HACIENDO = {
  buscar_web: "Buscando en internet...",
  ver_ubicacion: "Viendo dónde estás...",
  ver_clima: "Viendo el clima..."
};

// Traduce los errores más comunes a algo entendible
function explicarError(codigo, datos, modelo = "") {
  const detalle = (datos && datos.error && datos.error.message) || "";
  if (codigo === 400 && detalle.includes("API key")) return "La clave de Gemini no es válida. Revisala en ⚙️.";
  if (codigo === 403) return "La clave no tiene permiso para usar este modelo.";
  if (codigo === 404) return "No existe el modelo \"" + modelo + "\".";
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

// Aviso chiquito en el medio del chat
function avisarEnChat(texto) {
  agregarMensaje("aviso", markdownSimple(texto));
}

function htmlFuentes(fuentes) {
  if (fuentes.length === 0) return "";
  // <details> = bloque plegable: queda oculto hasta que se toca el ícono
  let html = '<details class="fuentes"><summary title="Ver fuentes">ⓘ Fuentes (' +
             fuentes.length + ')</summary><ol>';
  for (const f of fuentes) {
    const titulo = markdownSimple(f.titulo || "fuente").replace(/<\/?p>/g, "");
    html += '<li><a href="' + encodeURI(f.link) + '" target="_blank" rel="noopener">' + titulo +
            "</a> · " + f.fecha + "</li>";
  }
  return html + "</ol></details>";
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
  const pensando = agregarMensaje("ia pensando", "");

  // Cartelito de espera con segundos, para ver que la app sigue viva
  let estado = personalidadActual.nombre + " está pensando...";
  const inicio = Date.now();
  // Segundos desde que se mandó la pregunta, con un decimal: "12,3 s"
  const segundos = () => ((Date.now() - inicio) / 1000).toFixed(1).replace(".", ",") + " s";
  const mostrarEstado = () => {
    pensando.textContent = estado + " ⏱ " + segundos();
  };
  mostrarEstado();
  const relojEspera = setInterval(mostrarEstado, 100);

  try {
    const { texto: respuesta, fuentes } = await preguntarAGemini(personalidadActual,
      texto => { estado = texto; mostrarEstado(); });
    pensando.remove();
    // El reloj se congela con el tiempo total que tardó
    agregarMensaje("ia", markdownSimple(respuesta) + htmlFuentes(fuentes) +
                         '<div class="tiempo">⏱ ' + segundos() + "</div>");
    historial.push({ role: "model", parts: [{ text: respuesta }] });
  } catch (error) {
    pensando.remove();
    agregarMensaje("error", markdownSimple(error.message) +
                            '<div class="tiempo">⏱ ' + segundos() + "</div>");
    historial.pop(); // se saca la pregunta que falló, para poder reintentar
  } finally {
    clearInterval(relojEspera);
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
document.getElementById("version-app").textContent = VERSION_APP;

// Le pide al navegador que no borre los datos guardados (claves y "Sobre mí")
// cuando necesita liberar espacio. Si no lo permite, no pasa nada.
if (navigator.storage && navigator.storage.persist) navigator.storage.persist();

if (!leerClave() || !leerClaveTavily()) mostrarConfig();
prepararSelector();
