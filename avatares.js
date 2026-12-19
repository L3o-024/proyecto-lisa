// Avatares animados de las personalidades (diseños propios, en SVG).
// Cada una es un objeto de su especialidad, con cara:
//   Lisa = lupa · Holly = valija · Rocky = casco de moto · Lili = monitor
//   Homer = olla · Fleming = lamparita · Paris = bolsa de compras
// La animación la hace avatares.css según la clase del contenedor:
//   (nada) = quieta: respira, parpadea y mueve su detalle propio
//   "pensando"   = mira para arriba y aparecen tres puntitos
//   "hablando"   = mueve la boca
//   "escuchando" = ojos grandes y una onda alrededor
//
// Uso: elemento.innerHTML = dibujarAvatar("rocky");
//      elemento.className = "avatar-animado hablando";

// La cara: ojos, sonrisa y boca abierta, centrada en (x, y). tinta = color de la sonrisa.
function cara(x, y, s = 1, tinta = "#1d1d22") {
  return `
    <g transform="translate(${x} ${y}) scale(${s})">
      <g class="ojos">
        <ellipse cx="-12" cy="-3" rx="6.5" ry="7.5" fill="#fff"/>
        <ellipse cx="12" cy="-3" rx="6.5" ry="7.5" fill="#fff"/>
        <g class="pupilas">
          <circle cx="-11" cy="-2" r="3.5" fill="#1d1d22"/>
          <circle cx="13" cy="-2" r="3.5" fill="#1d1d22"/>
          <circle cx="-9.8" cy="-3.4" r="1.2" fill="#fff"/>
          <circle cx="14.2" cy="-3.4" r="1.2" fill="#fff"/>
        </g>
      </g>
      <circle cx="-20" cy="8" r="4.5" fill="#ff8fb1" opacity="0.5"/>
      <circle cx="20" cy="8" r="4.5" fill="#ff8fb1" opacity="0.5"/>
      <path class="sonrisa" d="M-8 9 Q0 16 8 9" fill="none" stroke="${tinta}" stroke-width="2.6" stroke-linecap="round"/>
      <g class="boca">
        <ellipse cx="0" cy="12" rx="6.5" ry="5" fill="#3a1020"/>
        <ellipse cx="0" cy="14.5" rx="4" ry="2" fill="#ff6f8e"/>
      </g>
    </g>`;
}

// Onda de "escuchando" alrededor del dibujo
const onda = (x, y, r, color) => `<circle class="onda" cx="${x}" cy="${y}" r="${r}" fill="none" stroke="${color}" stroke-width="3.5"/>`;

// Tres puntitos de "estoy pensando", arriba a la derecha
const PUNTOS = `
  <g class="puntos">
    <circle cx="88" cy="4" r="3.8" fill="#1d1d22"/>
    <circle cx="98" cy="-2" r="3.8" fill="#1d1d22"/>
    <circle cx="108" cy="-8" r="3.8" fill="#1d1d22"/>
  </g>`;

// Cada personaje. La clase "extra" es su detalle con movimiento propio (ver avatares.css).
const PERSONAJES = {
  // Lisa: una lupa (la que busca). La cara va adentro del vidrio.
  lisa: c => `
    ${onda(42, 42, 40, c)}
    <rect x="58" y="64" width="38" height="13" rx="6.5" transform="rotate(45 62 70)" fill="#3d2380"/>
    <circle cx="42" cy="42" r="33" fill="#c9b0ff" stroke="${c}" stroke-width="8"/>
    <path class="extra" d="M22 32 Q26 20 38 17" fill="none" stroke="#fff" stroke-width="4" stroke-linecap="round"/>
    ${cara(42, 45)}`,

  // Holly: una valija con calcomanías y rueditas
  holly: c => `
    ${onda(50, 56, 44, c)}
    <rect class="extra" x="37" y="14" width="26" height="18" rx="7" fill="none" stroke="#08584f" stroke-width="5"/>
    <rect x="16" y="28" width="68" height="56" rx="11" fill="${c}"/>
    <rect x="28" y="28" width="6" height="56" fill="#0a7d70"/>
    <rect x="66" y="28" width="6" height="56" fill="#0a7d70"/>
    <circle cx="23" cy="38" r="5" fill="#ffd23f"/>
    <path d="M74 70 l8 -3 l-3 8 z" fill="#fff"/>
    <circle cx="28" cy="89" r="4" fill="#2d2d33"/><circle cx="72" cy="89" r="4" fill="#2d2d33"/>
    ${cara(50, 58)}`,

  // Rocky: un casco de moto, la cara se ve por la abertura y la visera está levantada
  rocky: c => `
    ${onda(50, 50, 44, c)}
    <path d="M12 60 Q12 12 51 12 Q88 12 88 56 L88 76 Q88 86 78 86 L22 86 Q12 86 12 76 Z" fill="${c}"/>
    <rect x="46" y="12" width="10" height="24" fill="#fff" opacity="0.9"/>
    <rect x="22" y="42" width="58" height="34" rx="15" fill="#ffd8b5"/>
    <path class="extra" d="M18 40 Q50 24 84 40 L84 46 Q50 32 18 46 Z" fill="#2d2d33"/>
    ${cara(51, 59, 0.95)}`,

  // Lili: un monitor con la consola abierta; la cara está en la pantalla
  lili: c => `
    ${onda(50, 46, 44, c)}
    <rect x="12" y="12" width="76" height="58" rx="9" fill="#11210f" stroke="${c}" stroke-width="6"/>
    <text x="20" y="28" font-family="monospace" font-size="11" font-weight="bold" fill="#7dff8a">&gt;</text>
    <rect class="extra" x="28" y="20" width="7" height="9" fill="#7dff8a"/>
    <rect x="44" y="70" width="12" height="10" fill="${c}"/>
    <rect x="28" y="80" width="44" height="7" rx="3.5" fill="#1b4d1e"/>
    ${cara(50, 48, 0.95, "#7dff8a")}`,

  // Homer: una olla con la tapa que salta por el vapor
  homer: c => `
    ${onda(50, 58, 44, c)}
    <g class="vapor" fill="none" stroke="#9aa3ad" stroke-width="3" stroke-linecap="round">
      <path d="M36 16 Q32 10 36 4 Q40 -2 36 -8"/><path d="M64 16 Q60 10 64 4 Q68 -2 64 -8"/>
    </g>
    <rect x="4" y="46" width="12" height="8" rx="4" fill="#7d1f16"/>
    <rect x="84" y="46" width="12" height="8" rx="4" fill="#7d1f16"/>
    <path d="M14 40 L86 40 L84 74 Q84 88 70 88 L30 88 Q16 88 16 74 Z" fill="${c}"/>
    <rect x="12" y="38" width="76" height="8" rx="4" fill="#9e2b20"/>
    <g class="extra">
      <ellipse cx="50" cy="32" rx="36" ry="6" fill="#9e2b20"/>
      <rect x="44" y="20" width="12" height="9" rx="4" fill="#2d2d33"/>
    </g>
    ${cara(50, 64)}`,

  // Fleming: una lamparita encendida con rosca azul
  fleming: c => `
    ${onda(50, 40, 40, c)}
    <circle class="extra" cx="50" cy="40" r="38" fill="#ffe066" opacity="0.35"/>
    <path d="M50 8 A31 31 0 0 1 66 66 L66 72 L34 72 L34 66 A31 31 0 0 1 50 8 Z" fill="#ffe066" stroke="#e0a800" stroke-width="2.5"/>
    <rect x="34" y="72" width="32" height="6" rx="2" fill="${c}"/>
    <rect x="35" y="78" width="30" height="6" rx="2" fill="#174f80"/>
    <rect x="36" y="84" width="28" height="5" rx="2" fill="${c}"/>
    <path d="M44 89 L56 89 L52 94 L48 94 Z" fill="#2d2d33"/>
    ${cara(50, 40)}`,

  // Paris: una bolsa de compras con su etiqueta de oferta
  paris: c => `
    ${onda(50, 56, 44, c)}
    <path d="M34 34 Q34 12 50 12 Q66 12 66 34" fill="none" stroke="#6d0d33" stroke-width="5" stroke-linecap="round"/>
    <path d="M20 32 L80 32 L86 88 L14 88 Z" fill="${c}"/>
    <rect x="20" y="32" width="60" height="9" fill="#9c1249"/>
    <g class="extra">
      <path d="M66 30 L76 46" stroke="#6d0d33" stroke-width="2"/>
      <rect x="70" y="44" width="18" height="14" rx="3" fill="#ffd23f" transform="rotate(20 79 51)"/>
      <text x="74" y="55" font-family="sans-serif" font-size="10" font-weight="bold" fill="#6d0d33" transform="rotate(20 79 51)">%</text>
    </g>
    ${cara(48, 62)}`,
};

// Arma el SVG completo de una personalidad. Si no la encuentra, usa a Lisa.
function dibujarAvatar(clave) {
  const p = PERSONALIDADES[clave] || PERSONALIDADES.lisa;
  const dibujo = PERSONAJES[clave] || PERSONAJES.lisa;
  return `<svg class="avatar-svg avatar-${clave}" viewBox="-6 -12 116 112" role="img" aria-label="${p.nombre}">
    <g class="cuerpo">${dibujo(p.color)}</g>${PUNTOS}
  </svg>`;
}
