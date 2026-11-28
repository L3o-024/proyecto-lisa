// ============================================================
//  Herramientas que la IA puede pedir usar
//  Gemini no puede salir a internet solo: pide una herramienta por su nombre,
//  la app la ejecuta acá y le devuelve el resultado.
//  Cada personalidad dice cuáles puede usar en personalidades.js
// ============================================================

// ---------- Conexión con reintento y tiempo máximo ----------
// Igual que fetch, pero:
//  - si el servicio no contesta en "segundosMax", corta la espera;
//  - si falla la conexión, reintenta una vez y después dice con qué servicio fue.
async function conectar(servicio, url, opciones = {}, segundosMax = 30) {
  for (let intento = 1; intento <= 2; intento++) {
    const control = new AbortController();
    const reloj = setTimeout(() => control.abort(), segundosMax * 1000);
    try {
      return await fetch(url, { ...opciones, signal: control.signal });
    } catch (e) {
      if (control.signal.aborted) {
        const error = new Error(servicio + " no respondió en " + segundosMax + " segundos.");
        error.tiempoAgotado = true; // así quien llamó sabe que fue por tiempo
        throw error;
      }
      if (intento === 2) {
        throw new Error("No pude conectar con " + servicio +
                        ". Revisá la conexión a internet y probá de nuevo.");
      }
      await new Promise(listo => setTimeout(listo, 1500)); // espera 1,5 s
    } finally {
      clearTimeout(reloj);
    }
  }
}

// ---------- Cómo se le describe cada herramienta a Gemini ----------
const DECLARACIONES = {
  buscar_web: {
    name: "buscar_web",
    description: "Busca en internet. Devuelve resultados con título, link, " +
                 "fecha de publicación (si se conoce) y un resumen del contenido.",
    parameters: {
      type: "object",
      properties: {
        consulta: { type: "string", description: "Lo que hay que buscar, en pocas palabras." }
      },
      required: ["consulta"]
    }
  },

  ver_ubicacion: {
    name: "ver_ubicacion",
    description: "Averigua en qué ciudad está el usuario usando el GPS del dispositivo. " +
                 "Usala solo si hace falta la ubicación y no está en 'Sobre mí'.",
    parameters: { type: "object", properties: {} }
  },

  ver_clima: {
    name: "ver_clima",
    description: "Pronóstico del tiempo real (Open-Meteo): clima actual y de los próximos días, " +
                 "con temperatura, probabilidad de lluvia y viento. Si no se pasa lugar, " +
                 "usa la ubicación del GPS.",
    parameters: {
      type: "object",
      properties: {
        lugar: { type: "string", description: "Ciudad, por ejemplo 'Rosario, Argentina'. Vacío = ubicación actual." },
        dias: { type: "integer", description: "Cuántos días de pronóstico (1 a 7). Por defecto 3." }
      }
    }
  }
};

// ---------- Ejecuta la herramienta que pidió Gemini ----------
// "fuentes" es la lista que se muestra abajo de la respuesta
async function ejecutarHerramienta(nombre, args, personalidad, fuentes) {
  try {
    if (nombre === "buscar_web") {
      // El filtro de 7 días no lo decide la IA: viene fijo de la personalidad
      const resultados = await buscarEnTavily(args.consulta || "", !!personalidad.soloRecientes);
      for (const r of resultados) {
        if (!fuentes.some(f => f.link === r.link)) fuentes.push(r);
      }
      return { resultados };
    }
    if (nombre === "ver_ubicacion") {
      const ubicacion = await verUbicacion();
      return { ubicacion };
    }
    if (nombre === "ver_clima") {
      const clima = await verClima(args.lugar, args.dias);
      fuentes.push({
        titulo: "Open-Meteo: pronóstico para " + clima.lugar,
        link: "https://open-meteo.com/",
        fecha: new Date().toLocaleDateString("es-AR")
      });
      return { clima };
    }
    return { error: "No existe la herramienta " + nombre };
  } catch (error) {
    // Los errores de Tavily por clave o créditos se muestran en pantalla
    if (nombre === "buscar_web") throw error;
    // Los demás se le avisan a Gemini, para que le pregunte al usuario
    return { error: error.message };
  }
}

// ============================================================
//  Ubicación: GPS del navegador + OpenStreetMap (gratis, sin clave)
// ============================================================
let ubicacionGuardada = null; // se pide una sola vez por sesión

function pedirGPS() {
  return new Promise((resolver, rechazar) => {
    if (!navigator.geolocation) {
      rechazar(new Error("Este navegador no tiene GPS. Preguntale la ciudad al usuario."));
      return;
    }
    navigator.geolocation.getCurrentPosition(
      pos => resolver(pos.coords),
      () => rechazar(new Error("El usuario no dio permiso de ubicación o no hay señal. " +
                               "Preguntale la ciudad.")),
      { timeout: 15000, maximumAge: 10 * 60 * 1000 }
    );
  });
}

async function verUbicacion() {
  if (ubicacionGuardada) return ubicacionGuardada;

  const coords = await pedirGPS();
  const lat = coords.latitude.toFixed(4);
  const lon = coords.longitude.toFixed(4);

  // Pasa las coordenadas a nombre de ciudad
  let ciudad = "", provincia = "", pais = "";
  try {
    const r = await conectar("OpenStreetMap", "https://nominatim.openstreetmap.org/reverse?format=jsonv2" +
                          "&zoom=10&accept-language=es&lat=" + lat + "&lon=" + lon);
    const datos = await r.json();
    const d = datos.address || {};
    ciudad = d.city || d.town || d.village || d.municipality || d.county || "";
    provincia = d.state || "";
    pais = d.country || "";
  } catch (e) {
    // Sin nombre de ciudad igual sirven las coordenadas
  }

  ubicacionGuardada = { ciudad, provincia, pais, latitud: Number(lat), longitud: Number(lon) };
  return ubicacionGuardada;
}

// ============================================================
//  Clima: Open-Meteo (gratis, sin clave)
// ============================================================

// Códigos de clima de Open-Meteo (estándar WMO) en palabras
const DESCRIPCION_CLIMA = {
  0: "despejado", 1: "mayormente despejado", 2: "parcialmente nublado", 3: "nublado",
  45: "niebla", 48: "niebla con escarcha",
  51: "llovizna débil", 53: "llovizna", 55: "llovizna intensa",
  56: "llovizna helada", 57: "llovizna helada intensa",
  61: "lluvia débil", 63: "lluvia", 65: "lluvia fuerte",
  66: "lluvia helada", 67: "lluvia helada fuerte",
  71: "nevada débil", 73: "nevada", 75: "nevada fuerte", 77: "granizo fino",
  80: "chaparrones débiles", 81: "chaparrones", 82: "chaparrones fuertes",
  85: "nevadas cortas", 86: "nevadas fuertes",
  95: "tormenta", 96: "tormenta con granizo", 99: "tormenta fuerte con granizo"
};

// Busca las coordenadas de una ciudad por su nombre
async function buscarLugar(nombre) {
  // "Rosario, Argentina" -> se busca "Rosario"
  const ciudad = nombre.split(",")[0].trim();
  const r = await conectar("Open-Meteo", "https://geocoding-api.open-meteo.com/v1/search?count=5&language=es&name=" +
                        encodeURIComponent(ciudad));
  const datos = await r.json();
  const resultados = datos.results || [];
  if (resultados.length === 0) throw new Error("No encontré el lugar \"" + nombre + "\".");

  // Si dijo el país o la provincia, se prefiere el resultado que coincida
  const resto = nombre.toLowerCase();
  const elegido = resultados.find(x =>
    (x.country && resto.includes(x.country.toLowerCase())) ||
    (x.admin1 && resto.includes(x.admin1.toLowerCase()))
  ) || resultados[0];

  return {
    nombre: [elegido.name, elegido.admin1, elegido.country].filter(Boolean).join(", "),
    latitud: elegido.latitude,
    longitud: elegido.longitude
  };
}

async function verClima(lugar, dias) {
  // 1) ¿Dónde?
  let sitio;
  if (lugar && lugar.trim()) {
    sitio = await buscarLugar(lugar);
  } else {
    const u = await verUbicacion();
    sitio = {
      nombre: [u.ciudad, u.provincia].filter(Boolean).join(", ") || "tu ubicación",
      latitud: u.latitud,
      longitud: u.longitud
    };
  }

  // 2) Pronóstico
  const cantidadDias = Math.min(Math.max(parseInt(dias) || 3, 1), 7);
  const url = "https://api.open-meteo.com/v1/forecast" +
    "?latitude=" + sitio.latitud + "&longitude=" + sitio.longitud +
    "&timezone=auto&forecast_days=" + cantidadDias +
    "&current=temperature_2m,apparent_temperature,precipitation,weather_code,wind_speed_10m" +
    "&daily=weather_code,temperature_2m_max,temperature_2m_min," +
    "precipitation_probability_max,precipitation_sum,wind_speed_10m_max";
  const r = await conectar("Open-Meteo", url);
  const datos = await r.json();
  if (!r.ok) throw new Error("Open-Meteo no respondió: " + (datos.reason || r.status));

  // 3) Se arma un resumen fácil de leer para Gemini
  const c = datos.current;
  const d = datos.daily;
  return {
    lugar: sitio.nombre,
    ahora: {
      hora: c.time,
      estado: DESCRIPCION_CLIMA[c.weather_code] || "código " + c.weather_code,
      temperatura_c: c.temperature_2m,
      sensacion_termica_c: c.apparent_temperature,
      lluvia_mm: c.precipitation,
      viento_kmh: c.wind_speed_10m
    },
    pronostico: d.time.map((fecha, i) => ({
      fecha,
      estado: DESCRIPCION_CLIMA[d.weather_code[i]] || "código " + d.weather_code[i],
      minima_c: d.temperature_2m_min[i],
      maxima_c: d.temperature_2m_max[i],
      probabilidad_lluvia_pct: d.precipitation_probability_max[i],
      lluvia_mm: d.precipitation_sum[i],
      viento_max_kmh: d.wind_speed_10m_max[i]
    }))
  };
}

// ============================================================
//  Buscador: Tavily
// ============================================================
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
    respuesta = await conectar("Tavily", "https://api.tavily.com/search", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Authorization": "Bearer " + leerClaveTavily()
      },
      body: JSON.stringify(pedido)
    });
  } catch (e) {
    if (e.tiempoAgotado) throw e; // Tavily tardó demasiado
    // Si el navegador bloquea la llamada (CORS) cae acá
    throw new Error("No pude conectar con Tavily (el buscador). Si pasa siempre, el " +
                    "navegador está bloqueando la llamada y hay que agregar el intermediario.");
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
