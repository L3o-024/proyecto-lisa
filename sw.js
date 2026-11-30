// ============================================================
//  Service worker: lo que hace que Lisa se pueda instalar como app.
//  - Siempre pide los archivos nuevos a internet (así toma las
//    actualizaciones sola) y guarda una copia.
//  - Si no hay internet, abre con la última copia guardada.
//  - No toca las llamadas a Gemini, Tavily, clima ni mapas.
// ============================================================
const CACHE = "lisa-v1";

self.addEventListener("install", () => self.skipWaiting());
self.addEventListener("activate", e => e.waitUntil(self.clients.claim()));

self.addEventListener("fetch", e => {
  const pedido = e.request;
  // Solo archivos de la propia app (nada de APIs de afuera)
  if (pedido.method !== "GET" || new URL(pedido.url).origin !== location.origin) return;

  e.respondWith((async () => {
    try {
      // "no-cache": pregunta al servidor si hay versión nueva
      const respuesta = await fetch(pedido, { cache: "no-cache" });
      if (respuesta.ok) {
        const copia = respuesta.clone();
        caches.open(CACHE).then(c => c.put(pedido, copia));
      }
      return respuesta;
    } catch (err) {
      const guardada = await caches.match(pedido, { ignoreSearch: true });
      if (guardada) return guardada;
      if (pedido.mode === "navigate") {
        const inicio = await caches.match("./");
        if (inicio) return inicio;
      }
      throw err;
    }
  })());
});
