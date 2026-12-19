// Esfera animada: una alternativa minimalista a los avatares con cara.
// Una esfera de luz en el color de la personalidad que cambia según el momento:
//   (nada)       = quieta: respira despacio
//   "escuchando" = late el color, con ondas que salen
//   "hablando"   = tiembla y se deforma como una gota
//   "pensando"   = destellos de luz y chispas que giran
// El color sale de la variable CSS --c del contenedor. Las animaciones están en esfera.css.
//
// Uso: elemento.innerHTML = dibujarEsfera();
//      elemento.style.setProperty("--c", "#8a4fff");
//      elemento.className = "esfera hablando";

function dibujarEsfera() {
  return `
    <div class="esfera-cuerpo">
      <span class="ola"></span><span class="ola segunda"></span>
      <span class="halo"></span>
      <span class="bola">
        <span class="barrido"></span>
        <span class="nucleo"></span>
        <span class="reflejo"></span>
      </span>
      <span class="chispas"><i></i><i></i><i></i></span>
    </div>`;
}
