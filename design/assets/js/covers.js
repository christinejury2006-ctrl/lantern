/* ==========================================================================
   QUIRE — cover rendering
   Covers are composed as SVG so the shelf stays crisp at every density and
   forty volumes cost less than forty photographs. The art direction is a
   mixed private library: clothbound classics, mid-century typographic
   jackets, quiet contemporary paper, the odd institutional report.
   Every template takes (book, palette) and returns SVG inner markup.
   ========================================================================== */

const CV = (() => {
  const W = 300;
  const H = 440;

  const esc = (s) =>
    String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));

  function wrap(text, max) {
    const words = String(text).split(/\s+/);
    const lines = [];
    let line = "";
    for (const w of words) {
      const next = line ? line + " " + w : w;
      if (next.length > max && line) {
        lines.push(line);
        line = w;
      } else {
        line = next;
      }
    }
    if (line) lines.push(line);
    return lines;
  }

  function block(lines, x, y, opts = {}) {
    const fs = opts.fs || 26;
    const lh = opts.lh || fs * 1.06;
    const attrs = [
      `x="${x}"`,
      `y="${y}"`,
      `font-family="${opts.font || "Fraunces"}"`,
      `font-size="${fs}"`,
      `font-weight="${opts.weight || 380}"`,
      `letter-spacing="${opts.ls || 0}"`,
      opts.italic ? 'font-style="italic"' : "",
      opts.anchor ? `text-anchor="${opts.anchor}"` : "",
      `fill="${opts.fill || "currentColor"}"`,
    ].join(" ");
    return `<text ${attrs}>${lines
      .map((l, i) => `<tspan x="${x}" dy="${i === 0 ? 0 : lh}">${esc(l)}</tspan>`)
      .join("")}</text>`;
  }

  const upper = (s) => esc(String(s).toUpperCase());

  /* ---------------------------------------------------------------- templates */

  function cloth(b, p) {
    const t = wrap(b.title, 13);
    const titleY = 210;
    // woven diamonds
    let weave = "";
    for (let r = 0; r < 11; r++) {
      for (let c = 0; c < 8; c++) {
        const x = 30 + c * 34 + (r % 2 ? 17 : 0);
        const y = 76 + r * 32;
        if (y > 320) continue;
        weave += `<path d="M${x} ${y} l9 9 -9 9 -9 -9z" fill="none" stroke="${p.accent}" stroke-width="0.9" opacity="0.32"/>`;
      }
    }
    return `
      <rect width="${W}" height="${H}" fill="${p.bg}"/>
      ${weave}
      <rect x="18" y="18" width="${W - 36}" height="${H - 36}" fill="none" stroke="${p.accent}" stroke-width="1.1" opacity="0.8"/>
      <rect x="24" y="24" width="${W - 48}" height="${H - 48}" fill="none" stroke="${p.accent}" stroke-width="0.5" opacity="0.5"/>
      <rect x="46" y="88" width="${W - 92}" height="248" fill="${p.bg}" opacity="0.92"/>
      <rect x="66" y="130" width="${W - 132}" height="1" fill="${p.accent}" opacity="0.75"/>
      <rect x="66" y="298" width="${W - 132}" height="1" fill="${p.accent}" opacity="0.75"/>
      <text x="150" y="124" text-anchor="middle" font-family="Instrument Sans" font-size="10.5" letter-spacing="3.4" fill="${p.accent}">${upper(b.author)}</text>
      ${block(t, 150, titleY, { fs: t.length > 2 ? 30 : 33, lh: 34, anchor: "middle", fill: p.accent, weight: 420, font: "Fraunces" })}
      <text x="150" y="286" text-anchor="middle" font-family="Fraunces" font-style="italic" font-size="12" fill="${p.accent}" opacity="0.85">${esc(b.imprint || "quire")}</text>
    `;
  }

  function bands(b, p) {
    const t = wrap(b.title, 15);
    return `
      <rect width="${W}" height="${H}" fill="${p.bg}"/>
      <rect x="0" y="0" width="${W}" height="112" fill="${p.accent}"/>
      <rect x="0" y="328" width="${W}" height="112" fill="${p.accent}"/>
      <rect x="0" y="112" width="${W}" height="4" fill="${p.ink}" opacity="0.18"/>
      <rect x="0" y="324" width="${W}" height="4" fill="${p.ink}" opacity="0.18"/>
      <text x="26" y="58" font-family="Instrument Sans" font-size="10" letter-spacing="3.2" fill="${p.ink}">${upper("quires")}</text>
      <text x="26" y="84" font-family="Fraunces" font-size="17" fill="${p.ink}">${esc(b.author)}</text>
      <text x="274" y="58" text-anchor="end" font-family="Instrument Sans" font-size="10" letter-spacing="2.4" fill="${p.ink}">${esc(String(b.year))}</text>
      ${block(t, 26, 172, { fs: 34, lh: 38, fill: p.ink, weight: 340 })}
      <rect x="26" y="300" width="42" height="2" fill="${p.ink}" opacity="0.55"/>
      <text x="26" y="386" font-family="Instrument Sans" font-size="9.5" letter-spacing="2.6" fill="${p.accent}" opacity="0.85">${upper(b.genre || "fiction")}</text>
    `;
  }

  function modern(b, p) {
    const t = wrap(b.title.toLowerCase(), 11);
    return `
      <rect width="${W}" height="${H}" fill="${p.bg}"/>
      <rect x="22" y="22" width="${W - 44}" height="${H - 44}" fill="none" stroke="${p.ink}" stroke-opacity="0.28" stroke-width="1"/>
      <text x="30" y="60" font-family="Instrument Sans" font-size="10" letter-spacing="3.6" fill="${p.ink}" opacity="0.72">${upper(b.author)}</text>
      ${block(t, 30, 196, { fs: 44, lh: 44, fill: p.ink, weight: 300, font: "Instrument Sans", ls: -1.6 })}
      <rect x="30" y="330" width="56" height="5" fill="${p.accent}"/>
      <text x="30" y="366" font-family="Instrument Sans" font-size="9.5" letter-spacing="2.8" fill="${p.ink}" opacity="0.6">${upper(b.year + " · " + (b.genre || "novel"))}</text>
    `;
  }

  function arch(b, p) {
    const t = wrap(b.title, 16);
    return `
      <rect width="${W}" height="${H}" fill="${p.bg}"/>
      <path d="M52 352 V196 a98 98 0 0 1 196 0 V352 Z" fill="${p.accent}"/>
      <path d="M70 352 V200 a80 80 0 0 1 160 0 V352 Z" fill="none" stroke="${p.bg}" stroke-opacity="0.42" stroke-width="1.4"/>
      <circle cx="150" cy="196" r="30" fill="${p.bg}" opacity="0.28"/>
      <text x="24" y="52" font-family="Instrument Sans" font-size="10" letter-spacing="3.4" fill="${p.ink}">${upper(b.author)}</text>
      ${block(t, 24, 96, { fs: 31, lh: 33, fill: p.ink, weight: 360 })}
      <text x="276" y="416" text-anchor="end" font-family="Instrument Sans" font-size="9.5" letter-spacing="2.6" fill="${p.ink}" opacity="0.7">${upper("quire editions")}</text>
    `;
  }

  function moon(b, p) {
    const t = wrap(b.title, 14);
    return `
      <rect width="${W}" height="${H}" fill="${p.bg}"/>
      <circle cx="196" cy="140" r="72" fill="${p.accent}" opacity="0.94"/>
      <circle cx="196" cy="140" r="98" fill="none" stroke="${p.accent}" stroke-opacity="0.22" stroke-width="1"/>
      <path d="M0 300 Q75 268 150 296 T300 292 V440 H0Z" fill="${p.accent}" opacity="0.1"/>
      <text x="26" y="66" font-family="Instrument Sans" font-size="10" letter-spacing="3.2" fill="${p.ink}" opacity="0.75">${upper(b.author)}</text>
      ${block(t, 26, 300, { fs: 30, lh: 33, fill: p.ink, weight: 380 })}
      <text x="26" y="404" font-family="Fraunces" font-style="italic" font-size="13" fill="${p.ink}" opacity="0.7">${esc(b.year)}</text>
    `;
  }

  function botanical(b, p) {
    const t = wrap(b.title, 14);
    let leaf = "";
    const stem = [[150, 360], [150, 300], [146, 250], [140, 200], [134, 160]];
    leaf += `<path d="M150 372 C150 330 146 250 134 158" fill="none" stroke="${p.ink}" stroke-width="1.4" opacity="0.7"/>`;
    for (let i = 0; i < 7; i++) {
      const y = 330 - i * 24;
      const x = 148 - i * 2.2;
      const s = 30 - i * 2.4;
      leaf += `<path d="M${x} ${y} q ${-s} ${-s * 0.5} ${-s * 0.9} ${-s * 0.95} q ${s * 0.7} ${-s * 0.1} ${s * 0.9} ${s * 0.95}z" fill="${p.accent}" opacity="0.55"/>`;
      leaf += `<path d="M${x + 4} ${y - 6} q ${s} ${-s * 0.4} ${s * 0.95} ${-s * 0.9} q ${-s * 0.75} ${0} ${-s * 0.95} ${s * 0.9}z" fill="${p.ink}" opacity="0.22"/>`;
    }
    return `
      <rect width="${W}" height="${H}" fill="${p.bg}"/>
      <rect x="16" y="16" width="${W - 32}" height="${H - 32}" fill="none" stroke="${p.ink}" stroke-opacity="0.3" stroke-width="0.8"/>
      ${leaf}
      <rect x="26" y="44" width="${W - 52}" height="86" fill="${p.bg}" opacity="0.9"/>
      <text x="150" y="60" text-anchor="middle" font-family="Instrument Sans" font-size="9.5" letter-spacing="3.6" fill="${p.ink}" opacity="0.7">${upper(b.author)}</text>
      ${block(t, 150, 86, { fs: 23, lh: 25, anchor: "middle", fill: p.ink, weight: 400 })}
      <text x="150" y="416" text-anchor="middle" font-family="Instrument Sans" font-size="9" letter-spacing="2.8" fill="${p.ink}" opacity="0.55">${upper(b.genre || "nature")}</text>
    `;
  }

  function gridt(b, p) {
    const t = wrap(b.title, 13);
    let g = "";
    for (let i = 1; i < 6; i++) {
      g += `<line x1="${30 + i * 40}" y1="40" x2="${30 + i * 40}" y2="400" stroke="${p.ink}" stroke-opacity="0.16" stroke-width="0.8"/>`;
    }
    for (let i = 1; i < 8; i++) {
      g += `<line x1="30" y1="${40 + i * 45}" x2="270" y2="${40 + i * 45}" stroke="${p.ink}" stroke-opacity="0.16" stroke-width="0.8"/>`;
    }
    return `
      <rect width="${W}" height="${H}" fill="${p.bg}"/>
      <g>${g}</g>
      <rect x="150" y="130" width="80" height="80" fill="${p.accent}"/>
      <rect x="70" y="220" width="80" height="80" fill="none" stroke="${p.ink}" stroke-opacity="0.7"/>
      <rect x="30" y="298" width="${W - 60}" height="112" fill="${p.bg}" opacity="0.94"/>
      <text x="30" y="316" font-family="Instrument Sans" font-size="9.5" letter-spacing="3" fill="${p.ink}" opacity="0.7">${upper(b.author)}</text>
      ${block(t, 30, 344, { fs: 27, lh: 28, fill: p.ink, weight: 360 })}
    `;
  }

  function photo(b, p) {
    const t = wrap(b.title, 16);
    return `
      <defs>
        <linearGradient id="sky-${b.id}" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stop-color="${p.bg}"/><stop offset="0.62" stop-color="${p.mid || p.bg}"/>
          <stop offset="1" stop-color="${p.accent}"/>
        </linearGradient>
        <radialGradient id="sun-${b.id}" cx="0.7" cy="0.42" r="0.5">
          <stop offset="0" stop-color="${p.glow || "#f2dfb6"}" stop-opacity="0.95"/>
          <stop offset="1" stop-color="${p.glow || "#f2dfb6"}" stop-opacity="0"/>
        </radialGradient>
      </defs>
      <rect width="${W}" height="${H}" fill="url(#sky-${b.id})"/>
      <rect width="${W}" height="${H}" fill="url(#sun-${b.id})"/>
      <path d="M0 330 C60 312 110 344 168 330 C220 318 260 336 300 322 V440 H0Z" fill="${p.deep || "#0d1512"}" opacity="0.72"/>
      <path d="M0 362 C70 350 120 376 190 362 C240 352 272 366 300 356 V440 H0Z" fill="${p.deep || "#0d1512"}" opacity="0.9"/>
      <rect x="0" y="0" width="${W}" height="${H}" fill="none" stroke="#000" stroke-opacity="0.12"/>
      <text x="26" y="54" font-family="Instrument Sans" font-size="10" letter-spacing="3.4" fill="#f7f0e2" opacity="0.92">${upper(b.author)}</text>
      ${block(t, 26, 354, { fs: 29, lh: 31, fill: "#f7f0e2", weight: 360 })}
    `;
  }

  function monogram(b, p) {
    const letter = (b.title.match(/[A-Za-z]/) || ["Q"])[0].toUpperCase();
    return `
      <rect width="${W}" height="${H}" fill="${p.bg}"/>
      <text x="150" y="300" text-anchor="middle" font-family="Fraunces" font-size="300" font-weight="300" fill="${p.accent}" opacity="0.9">${letter}</text>
      <rect x="0" y="0" width="${W}" height="${H}" fill="none" stroke="${p.ink}" stroke-opacity="0.2" stroke-width="1"/>
      <text x="150" y="62" text-anchor="middle" font-family="Instrument Sans" font-size="9.5" letter-spacing="3.8" fill="${p.ink}" opacity="0.75">${upper(b.author)}</text>
      <text x="150" y="392" text-anchor="middle" font-family="Fraunces" font-size="21" fill="${p.ink}">${esc(b.title)}</text>
      <text x="150" y="414" text-anchor="middle" font-family="Instrument Sans" font-size="8.5" letter-spacing="2.6" fill="${p.ink}" opacity="0.55">${upper(b.year)}</text>
    `;
  }

  function stripes(b, p) {
    const t = wrap(b.title, 18);
    let s = "";
    for (let i = 0; i < 12; i++) {
      s += `<rect x="${i * 25}" y="0" width="12.5" height="${H}" fill="${p.accent}" opacity="0.72"/>`;
    }
    return `
      <rect width="${W}" height="${H}" fill="${p.bg}"/>
      ${s}
      <rect x="0" y="140" width="${W}" height="188" fill="${p.bg}"/>
      <rect x="0" y="140" width="${W}" height="1" fill="${p.ink}" opacity="0.35"/>
      <rect x="0" y="328" width="${W}" height="1" fill="${p.ink}" opacity="0.35"/>
      <text x="26" y="172" font-family="Instrument Sans" font-size="9.5" letter-spacing="3.4" fill="${p.ink}">${upper(b.author)}</text>
      ${block(t, 26, 224, { fs: 37, lh: 36, fill: p.ink, weight: 350 })}
      <text x="274" y="306" text-anchor="end" font-family="Fraunces" font-style="italic" font-size="13" fill="${p.ink}" opacity="0.7">${esc(b.year)}</text>
    `;
  }

  function paper(b, p) {
    const t = wrap(b.title, 16);
    return `
      <rect width="${W}" height="${H}" fill="${p.bg}"/>
      <rect width="${W}" height="${H}" fill="${p.wash || "transparent"}" opacity="0.5"/>
      <rect x="34" y="34" width="${W - 68}" height="${H - 68}" fill="none" stroke="${p.ink}" stroke-opacity="0.45" stroke-width="0.7"/>
      <text x="150" y="86" text-anchor="middle" font-family="Instrument Sans" font-size="9" letter-spacing="4" fill="${p.ink}" opacity="0.65">${upper(b.author)}</text>
      <line x1="120" y1="104" x2="180" y2="104" stroke="${p.ink}" stroke-opacity="0.45"/>
      ${block(t, 150, 168, { fs: 27, lh: 29, anchor: "middle", fill: p.ink, weight: 400 })}
      <circle cx="150" cy="300" r="18" fill="none" stroke="${p.accent}" stroke-width="1.2"/>
      <circle cx="150" cy="300" r="4" fill="${p.accent}"/>
      <text x="150" y="394" text-anchor="middle" font-family="Instrument Sans" font-size="8.5" letter-spacing="3" fill="${p.ink}" opacity="0.5">${upper(b.imprint || "the quire press")}</text>
    `;
  }

  function eclipse(b, p) {
    const t = wrap(b.title, 13);
    return `
      <rect width="${W}" height="${H}" fill="${p.bg}"/>
      <circle cx="150" cy="180" r="92" fill="${p.accent}"/>
      <circle cx="186" cy="156" r="92" fill="${p.bg}"/>
      <circle cx="150" cy="180" r="112" fill="none" stroke="${p.accent}" stroke-opacity="0.3"/>
      <text x="26" y="58" font-family="Instrument Sans" font-size="10" letter-spacing="3.2" fill="${p.ink}" opacity="0.78">${upper(b.author)}</text>
      ${block(t, 26, 336, { fs: 30, lh: 32, fill: p.ink, weight: 380 })}
      <text x="26" y="408" font-family="Instrument Sans" font-size="9" letter-spacing="2.6" fill="${p.ink}" opacity="0.55">${upper(b.genre || "fiction")}</text>
    `;
  }

  function woodcut(b, p) {
    const t = wrap(b.title, 15);
    let rays = "";
    for (let i = 0; i < 9; i++) {
      const a = (Math.PI * (i + 0.5)) / 9;
      rays += `<line x1="150" y1="210" x2="${150 + Math.cos(a) * 150}" y2="${210 + Math.sin(a) * 150}" stroke="${p.accent}" stroke-width="7" opacity="0.9"/>`;
    }
    return `
      <rect width="${W}" height="${H}" fill="${p.bg}"/>
      <g>${rays}</g>
      <circle cx="150" cy="210" r="70" fill="${p.bg}"/>
      <circle cx="150" cy="210" r="70" fill="none" stroke="${p.ink}" stroke-opacity="0.5"/>
      <text x="150" y="202" text-anchor="middle" font-family="Instrument Sans" font-size="9" letter-spacing="3" fill="${p.ink}" opacity="0.7">${upper(b.year)}</text>
      <text x="150" y="224" text-anchor="middle" font-family="Fraunces" font-style="italic" font-size="13" fill="${p.ink}">${esc(b.genre || "a novel")}</text>
      <rect x="0" y="330" width="${W}" height="110" fill="${p.bg}" opacity="0.94"/>
      <text x="26" y="360" font-family="Instrument Sans" font-size="9.5" letter-spacing="3" fill="${p.ink}" opacity="0.7">${upper(b.author)}</text>
      ${block(t, 26, 392, { fs: 26, lh: 27, fill: p.ink, weight: 400 })}
    `;
  }

  function blueprint(b, p) {
    const t = wrap(b.title, 14);
    let g = "";
    for (let i = 0; i < 9; i++) {
      g += `<line x1="0" y1="${i * 52}" x2="${W}" y2="${i * 52}" stroke="${p.ink}" stroke-opacity="0.14"/>`;
      g += `<line x1="${i * 36}" y1="0" x2="${i * 36}" y2="${H}" stroke="${p.ink}" stroke-opacity="0.14"/>`;
    }
    return `
      <rect width="${W}" height="${H}" fill="${p.bg}"/>
      <g>${g}</g>
      <rect x="52" y="120" width="196" height="196" fill="none" stroke="${p.accent}" stroke-width="1.4"/>
      <rect x="86" y="154" width="128" height="128" fill="none" stroke="${p.accent}" stroke-width="1"/>
      <line x1="52" y1="120" x2="248" y2="316" stroke="${p.accent}" stroke-width="0.8" opacity="0.6"/>
      <line x1="248" y1="120" x2="52" y2="316" stroke="${p.accent}" stroke-width="0.8" opacity="0.6"/>
      <circle cx="150" cy="218" r="26" fill="${p.bg}" stroke="${p.accent}" stroke-width="1.2"/>
      <text x="26" y="54" font-family="Instrument Sans" font-size="9.5" letter-spacing="3" fill="${p.ink}" opacity="0.8">${upper(b.author)}</text>
      ${block(t, 26, 358, { fs: 28, lh: 30, fill: p.ink, weight: 400 })}
      <text x="274" y="414" text-anchor="end" font-family="Instrument Sans" font-size="8.5" letter-spacing="2.4" fill="${p.ink}" opacity="0.55">${upper("plate " + (b.plate || "i"))}</text>
    `;
  }

  function deckle(b, p) {
    const t = wrap(b.title, 15);
    return `
      <rect width="${W}" height="${H}" fill="${p.bg}"/>
      <rect x="0" y="0" width="26" height="${H}" fill="${p.accent}" opacity="0.85"/>
      <rect x="26" y="0" width="3" height="${H}" fill="${p.ink}" opacity="0.25"/>
      <text x="292" y="150" text-anchor="middle" transform="rotate(90 292 150)" font-family="Instrument Sans" font-size="9" letter-spacing="4" fill="${p.ink}" opacity="0.6">${upper(b.genre || "essays")}</text>
      <text x="62" y="84" font-family="Fraunces" font-size="13" font-style="italic" fill="${p.ink}" opacity="0.7">${esc(b.author)}</text>
      ${block(t, 62, 132, { fs: 38, lh: 38, fill: p.ink, weight: 330 })}
      <rect x="62" y="330" width="${W - 62 - 70}" height="1" fill="${p.ink}" opacity="0.4"/>
      <text x="62" y="362" font-family="Instrument Sans" font-size="9" letter-spacing="2.8" fill="${p.ink}" opacity="0.6">${upper(b.year + " · " + (b.imprint || "quire"))}</text>
      <circle cx="232" cy="392" r="22" fill="none" stroke="${p.accent}" stroke-width="1.2" opacity="0.8"/>
      <path d="M220 392 l9 9 15 -18" fill="none" stroke="${p.accent}" stroke-width="1.4"/>
    `;
  }

  // photograph-ish abstract still life — layered translucent forms
  function still(b, p) {
    const t = wrap(b.title, 15);
    return `
      <defs>
        <linearGradient id="s1-${b.id}" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stop-color="${p.mid || p.accent}" stop-opacity="0.95"/>
          <stop offset="1" stop-color="${p.accent}" stop-opacity="0.35"/>
        </linearGradient>
      </defs>
      <rect width="${W}" height="${H}" fill="${p.bg}"/>
      <ellipse cx="196" cy="186" rx="120" ry="150" fill="url(#s1-${b.id})"/>
      <ellipse cx="118" cy="248" rx="74" ry="96" fill="${p.ink}" opacity="0.14"/>
      <path d="M0 370 H300 V440 H0Z" fill="${p.ink}" opacity="0.18"/>
      <text x="26" y="58" font-family="Instrument Sans" font-size="9.5" letter-spacing="3.4" fill="${p.ink}" opacity="0.8">${upper(b.author)}</text>
      ${block(t, 26, 344, { fs: 30, lh: 32, fill: p.ink, weight: 370 })}
    `;
  }

  const TEMPLATES = { cloth, bands, modern, arch, moon, botanical, grid: gridt, photo, monogram, stripes, paper, eclipse, woodcut, blueprint, deckle, still };

  const cache = new Map();

  function art(b) {
    const p = b.palette;
    const fn = TEMPLATES[b.cover] || paper;
    const inner = fn({ ...b, title: b.title, author: b.author }, p);
    return `
      <svg class="cv-svg" viewBox="0 0 ${W} ${H}" preserveAspectRatio="xMidYMid slice" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="${esc(b.title)} by ${esc(b.author)}">
        <rect width="${W}" height="${H}" fill="${p.bg}"/>
        ${inner}
        <rect width="${W}" height="${H}" fill="url(#cv-grain)" opacity="0.5"/>
        <rect width="${W}" height="${H}" fill="url(#cv-fold)"/>
      </svg>`;
  }

  // shared defs injected once into the document
  function defs() {
    return `<svg width="0" height="0" style="position:absolute" aria-hidden="true"><defs>
      <filter id="cv-noise"><feTurbulence type="fractalNoise" baseFrequency="0.9" numOctaves="2" stitchTiles="stitch"/><feColorMatrix type="saturate" values="0"/></filter>
      <pattern id="cv-grain" width="120" height="120" patternUnits="userSpaceOnUse"><rect width="120" height="120" filter="url(#cv-noise)" opacity="0.16"/></pattern>
      <linearGradient id="cv-fold" x1="0" y1="0" x2="1" y2="0">
        <stop offset="0" stop-color="#000" stop-opacity="0.34"/>
        <stop offset="0.035" stop-color="#fff" stop-opacity="0.07"/>
        <stop offset="0.06" stop-color="#000" stop-opacity="0.12"/>
        <stop offset="0.1" stop-color="#000" stop-opacity="0"/>
        <stop offset="0.86" stop-color="#000" stop-opacity="0"/>
        <stop offset="1" stop-color="#000" stop-opacity="0.16"/>
      </linearGradient>
    </defs></svg>`;
  }

  function cover(b) {
    if (!cache.has(b.id)) cache.set(b.id, art(b));
    return cache.get(b.id);
  }

  // a slim spine for shelf dressing
  function spine(b) {
    const p = b.palette;
    return `<span class="book-spine" style="--sp-bg:${p.bg};--sp-ink:${p.ink};--sp-accent:${p.accent}" aria-hidden="true">
      <span class="spine-rule"></span>
      <span class="spine-title">${esc(b.title)}</span>
      <span class="spine-rule"></span>
    </span>`;
  }

  return { cover, spine, defs, esc };
})();
