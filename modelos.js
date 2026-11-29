// ============================================================
//  Modelos de Gemini: lista, elección y cambio automático
//  - La app arma la lista de modelos gratis de tu clave (del mejor al más básico).
//  - Usa el que elegiste en el selector de arriba.
//  - Si ese llega al límite gratis, pasa solo al siguiente de la lista.
//  - Cuando el límite se renueva, vuelve al que elegiste.
// ============================================================

const URL_MODELOS = "https://generativelanguage.googleapis.com/v1beta/models";

// ---------- Lista de modelos ----------

// Ordena: 0 = Flash estable, 1 = Flash-Lite estable, 2 = Flash de prueba,
// 3 = Flash-Lite de prueba, 4 = Pro estable, 5 = Pro de prueba.
// Dentro de cada grupo, primero la versión más nueva.
function grupoDelModelo(nombre) {
  const esPrueba = /(preview|exp)/.test(nombre);
  if (/-pro/.test(nombre)) return esPrueba ? 5 : 4;
  if (/-lite/.test(nombre)) return esPrueba ? 3 : 1;
  return esPrueba ? 2 : 0;
}
function versionDelModelo(nombre) {
  return parseFloat(nombre.match(/^gemini-([\d.]+)/)[1]);
}

// Pide a Google los modelos de tu clave. Se guarda la lista y se renueva una vez por día.
async function cargarListaModelos(forzar = false) {
  const hoy = new Date().toDateString();
  const guardada = localStorage.getItem("listaModelos");
  if (!forzar && guardada && localStorage.getItem("listaModelosFecha") === hoy) {
    return JSON.parse(guardada);
  }

  const respuesta = await conectar("Gemini", URL_MODELOS + "?pageSize=1000",
    { headers: { "x-goog-api-key": leerClave() } });
  const datos = await respuesta.json();
  if (!respuesta.ok) throw new Error(explicarError(respuesta.status, datos));

  const lista = (datos.models || [])
    .filter(m => (m.supportedGenerationMethods || []).includes("generateContent"))
    .map(m => m.name.replace(/^models\//, ""))
    // solo "gemini-<versión>-flash..." o "-pro...", sin variantes especiales
    .filter(n => /^gemini-[\d.]+-(flash|pro)/.test(n))
    .filter(n => !/(image|tts|live|audio|embedding|thinking|computer|robotics|native)/.test(n))
    .filter(n => !/-\d{3}$/.test(n)) // saca copias con número fijo (ej: -001)
    .filter(n => !leerInexistentes().includes(n)) // Google los lista pero ya no andan (404)
    .sort((a, b) => grupoDelModelo(a) - grupoDelModelo(b) ||
                    versionDelModelo(b) - versionDelModelo(a) ||
                    a.length - b.length);

  if (lista.length === 0) throw new Error("No encontré modelos Gemini disponibles para tu clave.");

  localStorage.setItem("listaModelos", JSON.stringify(lista));
  localStorage.setItem("listaModelosFecha", hoy);
  return lista;
}

// ---------- Modelos que Google lista pero dan 404 (dados de baja) ----------
function leerInexistentes() {
  try { return JSON.parse(localStorage.getItem("modelosInexistentes") || "[]"); } catch (e) { return []; }
}
function marcarInexistente(modelo) {
  const lista = leerInexistentes();
  if (!lista.includes(modelo)) lista.push(modelo);
  localStorage.setItem("modelosInexistentes", JSON.stringify(lista));
}

// ---------- Modelos agotados ----------
// Se guarda { "nombre-del-modelo": hora en que vuelve a estar disponible }

function leerAgotados() {
  const agotados = JSON.parse(localStorage.getItem("modelosAgotados") || "{}");
  const ahora = Date.now();
  for (const modelo in agotados) {
    if (agotados[modelo] <= ahora) delete agotados[modelo]; // ya se renovó
  }
  return agotados;
}

// El límite diario de Gemini se renueva a la medianoche de California
function proximaMedianocheCalifornia() {
  const ahora = new Date();
  const enCalifornia = new Date(ahora.toLocaleString("en-US", { timeZone: "America/Los_Angeles" }));
  const medianoche = new Date(enCalifornia);
  medianoche.setHours(24, 0, 0, 0);
  return ahora.getTime() + (medianoche - enCalifornia);
}

// esDiario = true si se acabó el límite del día.
// Si no, se aparta por "minutos" (1 por defecto: el límite por minuto).
function marcarAgotado(modelo, esDiario, minutos = 1) {
  const agotados = leerAgotados();
  agotados[modelo] = esDiario ? proximaMedianocheCalifornia() : Date.now() + minutos * 60 * 1000;
  localStorage.setItem("modelosAgotados", JSON.stringify(agotados));
}

// ---------- Cuál usar ----------

// Empieza por el que elegiste y sigue hacia abajo en la lista hasta encontrar
// uno que no esté agotado. Si se agotaron todos, devuelve null.
function modeloEnUso(lista) {
  const agotados = leerAgotados();
  let desde = lista.indexOf(localStorage.getItem("modeloElegido"));
  if (desde < 0) desde = 0;
  const orden = [...lista.slice(desde), ...lista.slice(0, desde)];
  return orden.find(m => !agotados[m]) || null;
}

// ---------- Selector del encabezado ----------
const selectorModelo = document.getElementById("selector-modelo");

// Dibuja la lista en el selector y marca el que está en uso
function actualizarSelector(lista, enUso) {
  const agotados = leerAgotados();
  selectorModelo.innerHTML = "";
  for (const modelo of lista) {
    const opcion = document.createElement("option");
    opcion.value = modelo;
    opcion.textContent = modelo + (agotados[modelo] ? " (no disponible por ahora)" : "");
    opcion.disabled = !!agotados[modelo];
    opcion.selected = modelo === enUso;
    selectorModelo.appendChild(opcion);
  }
  selectorModelo.classList.remove("oculto");
}

// Si elegís otro modelo a mano, queda como preferido
selectorModelo.addEventListener("change", () => {
  localStorage.setItem("modeloElegido", selectorModelo.value);
});

// Al abrir la app, si ya hay clave, se carga la lista en el selector
async function prepararSelector() {
  if (!leerClave()) return;
  try {
    const lista = await cargarListaModelos();
    actualizarSelector(lista, modeloEnUso(lista));
  } catch (e) {
    // Si falla acá no pasa nada: se vuelve a intentar al mandar el primer mensaje
  }
}

// ============================================================
//  Probar modelos: le manda un "hola" a cada uno al mismo tiempo
//  y muestra una tabla con el resultado y el tiempo.
// ============================================================
async function probarUnModelo(modelo) {
  const inicio = Date.now();
  const segundos = () => ((Date.now() - inicio) / 1000).toFixed(1).replace(".", ",") + " s";
  try {
    const r = await conectar("Gemini", URL_MODELOS + "/" + encodeURIComponent(modelo) + ":generateContent", {
      method: "POST",
      headers: { "Content-Type": "application/json", "x-goog-api-key": leerClave() },
      body: JSON.stringify({ contents: [{ role: "user", parts: [{ text: "Respondé solo: ok" }] }] })
    }, 20);
    if (r.ok) return { modelo, anda: true, resultado: "✅ Responde", tiempo: segundos(),
                       ms: Date.now() - inicio };

    const datos = await r.json().catch(() => ({}));
    if (r.status === 429) {
      marcarAgotado(modelo, JSON.stringify(datos).includes("PerDay"));
      return { modelo, anda: false, resultado: "⛔ Sin cupo gratis", tiempo: segundos() };
    }
    if (r.status >= 500) {
      marcarAgotado(modelo, false, 15);
      return { modelo, anda: false, resultado: "⚠️ Saturado", tiempo: segundos() };
    }
    if (r.status === 404) {
      marcarInexistente(modelo); // no se vuelve a mostrar
      return { modelo, anda: false, resultado: "❌ Ya no existe (se quita)", tiempo: segundos() };
    }
    marcarAgotado(modelo, true);
    return { modelo, anda: false, resultado: "❌ Error " + r.status, tiempo: segundos() };
  } catch (e) {
    if (e.tiempoAgotado) {
      marcarAgotado(modelo, false, 60);
      return { modelo, anda: false, resultado: "⏳ No respondió en 20 s", tiempo: segundos() };
    }
    return { modelo, anda: false, resultado: "❌ Sin conexión", tiempo: segundos() };
  }
}

document.getElementById("boton-probar-modelos").addEventListener("click", async () => {
  const caja = document.getElementById("resultado-modelos");
  const boton = document.getElementById("boton-probar-modelos");
  if (!leerClave()) { caja.textContent = "Primero cargá la clave de Gemini."; return; }

  boton.disabled = true;
  caja.textContent = "Probando... (puede tardar hasta 20 segundos)";
  try {
    const lista = await cargarListaModelos(true); // lista fresca de Google
    const resultados = await Promise.all(lista.map(probarUnModelo));

    let html = '<div class="tabla"><table><tr><th>Modelo</th><th>Resultado</th><th>Tiempo</th></tr>';
    for (const r of resultados) {
      html += "<tr><td>" + r.modelo + "</td><td>" + r.resultado + "</td><td>" + r.tiempo + "</td></tr>";
    }
    // Elige como preferido el más rápido de los que respondieron
    // (primero entre los Flash "normales"; si no anda ninguno, cualquiera)
    const andan = resultados.filter(r => r.anda).sort((a, b) => a.ms - b.ms);
    const elegido = andan.find(r => !/(lite|pro)/.test(r.modelo)) || andan[0];
    if (elegido) {
      localStorage.setItem("modeloElegido", elegido.modelo);
      html += "</table></div><p>Elegí <strong>" + elegido.modelo + "</strong>: fue el más rápido (" +
              elegido.tiempo + "). Lo podés cambiar arriba.</p>";
    } else {
      html += "</table></div><p>No respondió ninguno. Probá de nuevo en unos minutos.</p>";
    }
    caja.innerHTML = html;
    const listaNueva = await cargarListaModelos(true); // sin los que ya no existen
    actualizarSelector(listaNueva, modeloEnUso(listaNueva));
  } catch (e) {
    caja.textContent = e.message;
  } finally {
    boton.disabled = false;
  }
});
