/* ==========================================================================
   QUIRE — home / the landing
   ========================================================================== */

const Home = (() => {
  let shelfIndex = 6;
  const SHELF_IDS = ["pride", "kindred", "walden", "parable", "dorian", "odyssey", "smallthings", "sea", "hundred", "room", "yellowpaper", "gatsby"];

  /* The alcove is a shelf on a shallow arc, seen from just off centre.
     Each slot is a point on that arc; the browser interpolates between them. */
  const SLOTS = [
    { o: -3, x: -246, y: 6,  ry: 46,  rz: -2.6, sc: 0.82, cls: "is-edge-left" },
    { o: -2, x: -178, y: 2,  ry: 32,  rz: -1.7, sc: 0.88, cls: "is-far-left" },
    { o: -1, x:  -98, y: -1, ry: 16,  rz: -0.7, sc: 0.95, cls: "is-left" },
    { o:  0, x:    0, y: 0,  ry: 0,   rz: 0,    sc: 1,    cls: "is-lead" },
    { o:  1, x:   98, y: -1, ry: -16, rz: 0.7,  sc: 0.95, cls: "is-right" },
    { o:  2, x:  178, y: 2,  ry: -32, rz: 1.7,  sc: 0.88, cls: "is-far-right" },
    { o:  3, x:  246, y: 6,  ry: -46, rz: 2.6,  sc: 0.82, cls: "is-edge-right" },
  ];
  const Z_LEAD = 30;
  const Z_STEP = -46;

  const byId = (id) => BOOKS.find((b) => b.id === id);
  const READING_NOW = BOOKS.filter((b) => b.progress > 0 && b.progress < 1).length;

  function greeting() {
    const h = new Date().getHours();
    if (h < 5) return { text: "Still awake", sub: "The lamp is on. The house is quiet." };
    if (h < 12) return { text: "Good morning", sub: "The light comes in low this time of year." };
    if (h < 17) return { text: "Good afternoon", sub: "An hour between other things, if you want it." };
    if (h < 22) return { text: "Good evening", sub: "The day is done. The shelf is here." };
    return { text: "Late again", sub: "One chapter is a reasonable place to stop." };
  }

  function hourLabel() {
    const h = new Date().getHours();
    const part = h < 12 ? "morning" : h < 17 ? "afternoon" : "evening";
    const day = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"][new Date().getDay()];
    return `${day} · ${part}`;
  }

  function volumeMarkup(id, slot) {
    const b = byId(id);
    if (!b) return "";
    const z = Z_LEAD + Math.abs(slot.o) * Z_STEP;
    const style = `--x:${slot.x}px;--y:${slot.y}px;--z:${z}px;--ry:${slot.ry}deg;--rz:${slot.rz}deg;--sc:${slot.sc};--sp-bg:${b.palette.bg}`;
    return `<button class="volume ${slot.cls}" data-book="${b.id}" aria-label="${CV.esc(b.title)} by ${CV.esc(b.author)}" style="${style}">
      <span class="board-edge"></span>
      <span class="face">${CV.cover(b)}</span>
      <span class="pages"></span>
      <span class="lead-light"></span>
    </button>`;
  }

  function shelfMarkup() {
    const n = SHELF_IDS.length;
    return SLOTS.map((slot) => volumeMarkup(SHELF_IDS[(shelfIndex + slot.o + n * 3) % n], slot)).join("");
  }

  function boardSvg() {
    // the board in section: a shallow arc rolls back into the alcove, the front
    // edge swings forward and drops into a lit lip
    return `<svg viewBox="0 0 420 70" preserveAspectRatio="none" aria-hidden="true">
      <defs>
        <linearGradient id="sillTop" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stop-color="color-mix(in srgb, var(--shelf-sill) 74%, black)"/>
          <stop offset="0.55" stop-color="var(--shelf-sill)"/>
          <stop offset="1" stop-color="var(--shelf-sill-hi)"/>
        </linearGradient>
        <linearGradient id="sillFace" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stop-color="color-mix(in srgb, var(--shelf-sill-hi) 76%, black)"/>
          <stop offset="0.18" stop-color="color-mix(in srgb, var(--shelf-sill) 88%, black)"/>
          <stop offset="1" stop-color="var(--shelf-sill-deep)"/>
        </linearGradient>
        <linearGradient id="sillLight" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stop-color="rgba(240,214,166,0.20)"/>
          <stop offset="0.6" stop-color="rgba(240,214,166,0.03)"/>
          <stop offset="1" stop-color="rgba(240,214,166,0)"/>
        </linearGradient>
      </defs>
      <path d="M0 6 Q210 -4 420 6 L420 30 Q210 14 0 30 Z" fill="url(#sillTop)" opacity="0.85"/>
      <path d="M0 6 Q210 -4 420 6 L420 30 Q210 14 0 30 Z" fill="url(#sillLight)"/>
      <path d="M0 30 Q210 14 420 30 L420 62 Q210 44 0 62 Z" fill="url(#sillFace)"/>
      <path d="M0 30 Q210 14 420 30" fill="none" stroke="rgba(255,232,190,0.3)" stroke-width="1"/>
      <path d="M0 62 Q210 44 420 62" fill="none" stroke="rgba(0,0,0,0.5)" stroke-width="1.2"/>
      <g opacity="0.16" stroke="#1b1208" stroke-width="0.7" fill="none">
        <path d="M0 38 Q210 22 420 38"/><path d="M0 46 Q210 30 420 46"/><path d="M0 54 Q210 37 420 54"/>
      </g>
      <path d="M0 62 Q210 44 420 62 L420 70 Q210 54 0 70 Z" fill="rgba(0,0,0,0.55)"/>
    </svg>`;
  }

  const leadBook = () => byId(SHELF_IDS[shelfIndex]);

  function plate(b) {
    return `<span class="plaque">
      <span class="pl-author">${CV.esc(b.author.split(" ").slice(-1)[0])}</span>
      <span class="pl-sep"></span>
      <span class="pl-title">${CV.esc(b.title)}</span>
      ${b.progress > 0 && b.progress < 1 ? `<span class="pl-sep"></span><span class="pl-prog">${Math.round(b.progress * 100)}%</span>` : ""}
    </span>`;
  }

  const recent = () =>
    [...BOOKS].filter((b) => b.daysAgo <= 12).sort((a, b) => a.daysAgo - b.daysAgo).slice(0, 4);

  const continueReading = () =>
    [...BOOKS]
      .filter((b) => b.progress > 0 && b.progress < 1 && b.lastRead != null && b.format !== "AUDIO")
      .sort((a, b) => a.lastRead - b.lastRead)
      .slice(0, 7);

  const nowReading = () => byId("parable");

  function archTile(c) {
    const tints = {
      night: "linear-gradient(180deg,#25392f,#0f1a16)",
      brass: "linear-gradient(180deg,#6d5832,#33290f)",
      ember: "linear-gradient(180deg,#713623,#2a150e)",
      teal: "linear-gradient(180deg,#1f4a4b,#0c2122)",
      frost: "linear-gradient(180deg,#475c66,#1a292e)",
      slate: "linear-gradient(180deg,#474e54,#191e21)",
      paper: "linear-gradient(180deg,#8f8165,#3c3628)",
      mustard: "linear-gradient(180deg,#806627,#352a0c)",
    };
    const fans = { night: "#c9bda6", brass: "#d6c39a", ember: "#d9a87f", teal: "#b9d0c8", frost: "#c3d0d4", slate: "#c2c6c9", paper: "#e3d8c0", mustard: "#e0c884" };
    return `<button class="arch" data-collection="${c.id}" style="--arch-tint:${tints[c.art] || tints.night};--fan-c:${fans[c.art] || fans.night}">
      <span class="fan"><i></i><i></i><i></i><i></i></span>
      <span class="arch-name">${CV.esc(c.name)}</span>
      <span class="arch-count">${c.books.length} volumes</span>
    </button>`;
  }

  function render(root) {
    const g = greeting();
    const lead = leadBook();
    const nr = nowReading();
    const audio = BOOKS.filter((b) => b.format === "AUDIO");

    root.innerHTML = `
      <div class="home-scroll scroll">
        <header class="home-head">
          <div class="greeting-block">
            <div class="hour-mark"><span class="hour-dot"></span><span class="eyebrow">${hourLabel()}</span></div>
            <h1 class="greeting">${g.text}, <em>Amara</em></h1>
            <p class="greeting-sub">${g.sub}</p>
          </div>
          <div class="head-actions">
            <button class="circle-btn head-search" data-action="search" aria-label="Search the library">${ICON.svg("search", 18)}</button>
            <button class="circle-btn" data-action="notifications" aria-label="Notifications">${ICON.svg("bell", 18)}<span class="dot-badge"></span></button>
          </div>
        </header>
        <div class="head-stats">
          <span><b>${BOOKS.length}</b> volumes</span>
          <span class="hs-dot"></span>
          <span><b>8</b> formats</span>
          <span class="hs-dot"></span>
          <span>${ICON.svg("clock", 11)} 4h 12m this week</span>
        </div>

        <section class="shelf-zone" aria-label="The main shelf">
          <div class="alcove">
            <div class="alcove-boards"></div>
            <div class="alcove-glow"></div>
            <div class="lamp"></div>
            <div class="shelf-stage">
              <div class="volumes">${shelfMarkup()}</div>
              <div class="shelf-board">${boardSvg()}</div>
            </div>
            <div class="board-plaque" data-plate>${plate(lead)}</div>
            <div class="alcove-trim"></div>
          </div>
          <div class="shelf-floor"></div>
        </section>

        <div class="shelf-meta">
          <div class="shelf-dots" data-shelf-dots>${SHELF_IDS.map((_, i) => `<i class="${i === shelfIndex ? "on" : ""}"></i>`).join("")}</div>
          <div class="shelf-turn">
            <button data-turn="-1" aria-label="Previous volume">${ICON.svg("prev", 14)}</button>
            <button data-turn="1" aria-label="Next volume">${ICON.svg("next", 14)}</button>
          </div>
        </div>

        <div class="home-sections">
          <div class="section-head">
            <h2>Continue reading</h2>
            <div style="display:flex;align-items:center;gap:10px">
              <button class="theme-toggle small" data-action="theme" aria-label="Switch the light">${ICON.svg("sun", 15)}</button>
              <button class="more" data-action="open-books">All books ${ICON.svg("chevRight", 11)}</button>
            </div>
          </div>
          <div class="rail">
            ${continueReading()
              .map(
                (b) => `<button class="rail-book" data-book="${b.id}">
                  <span class="thumb">${CV.cover(b)}</span>
                  <h3>${CV.esc(b.title)}</h3>
                  <span class="rmeta">${Math.round(b.progress * 100)}% · ${b.format.toLowerCase()}</span>
                  <div class="progress-rule"><i style="width:${b.progress * 100}%"></i><b style="left:${b.progress * 100}%"></b></div>
                </button>`
              )
              .join("")}
          </div>

          <div class="section-head">
            <h2>The reading desk</h2>
            <button class="more" data-action="desk">Open desk ${ICON.svg("chevRight", 11)}</button>
          </div>
          <button class="now-reading" data-book="${nr.id}">
            <span class="nr-cover">${CV.cover(nr)}</span>
            <span class="nr-body">
              <span class="eyebrow" style="font-size:9px">Now reading · ${Math.round(nr.progress * 100)}%</span>
              <h3>${CV.esc(nr.title)}</h3>
              <span class="nr-meta">${CV.esc(nr.author)} · page ${nr.page} of ${nr.pages}</span>
              <span class="progress-rule" style="margin-top:8px;display:block;height:1.5px"><i style="width:${nr.progress * 100}%"></i><b style="left:${nr.progress * 100}%"></b></span>
            </span>
            <span class="play-mini">${ICON.solid("play", 14)}</span>
          </button>

          <div class="section-head">
            <h2>Recently added</h2>
            <span class="faint" style="font-size:10px">last fortnight</span>
          </div>
          <div class="recent-strip">
            ${recent()
              .map(
                (b) => `<button class="recent" data-book="${b.id}">
                  <span class="mini">${b.daysAgo <= 2 ? '<span class="new-tag">New</span>' : ""}${CV.cover(b)}</span>
                  <h4>${CV.esc(b.title)}</h4>
                </button>`
              )
              .join("")}
          </div>

          <div class="section-head">
            <h2>Collections</h2>
            <button class="more" data-action="collections">All shelves ${ICON.svg("chevRight", 11)}</button>
          </div>
          <div class="arch-grid">${COLLECTIONS.slice(0, 4).map(archTile).join("")}</div>

          <div class="section-head">
            <h2>Audiobooks</h2>
            <button class="more" data-action="audiobooks">Listening room ${ICON.svg("chevRight", 11)}</button>
          </div>
          <div class="listen-panel">
            <div style="display:flex;gap:12px;align-items:center">
              <span style="width:50px;height:50px;border-radius:12px;overflow:hidden;flex:0 0 auto;box-shadow:var(--shadow-soft)">${CV.cover(byId("odyssey"))}</span>
              <div style="flex:1;min-width:0">
                <div class="eyebrow" style="color:var(--verdigris);font-size:9px">Stopped at 6h 12m</div>
                <div style="font-family:var(--f-display);font-size:15.5px;margin-top:3px">The Odyssey</div>
                <div class="faint" style="font-size:10px">Rosalind Achebe · 1.15× speed</div>
              </div>
              <button class="play-mini" style="background:var(--brass);color:#191307;width:40px;height:40px;border-radius:50%;display:grid;place-items:center" data-action="listen">${ICON.solid("play", 14)}</button>
            </div>
            <div class="listen-rows">
              ${audio
                .filter((a) => a.id !== "odyssey")
                .slice(0, 2)
                .map(
                  (a) => `<button class="listen-row" data-book="${a.id}">
                    <span class="lr-art">${CV.cover(a)}</span>
                    <span class="lr-body"><h4>${CV.esc(a.title)}</h4><p>${a.audio.narrator} · ${a.audio.hours}h ${a.audio.minutes}m</p></span>
                    <span class="mini-rule progress-rule"><i style="width:${Math.round(a.audio.listened * 100)}%"></i></span>
                  </button>`
                )
                .join("")}
            </div>
          </div>

          <div class="section-head">
            <h2>Discover</h2>
            <button class="more" data-action="discover">The curator ${ICON.svg("chevRight", 11)}</button>
          </div>
          <button class="curator-teaser" data-action="discover">
            <span class="ct-shelf"></span>
            <span class="ct-body">
              <span class="eyebrow brass" style="font-size:9px">This week's note</span>
              <span class="ct-title">Short books for long weeks</span>
              <span class="ct-note">Five volumes under two hundred pages, chosen for the hour when nothing else will hold.</span>
            </span>
            <span class="ct-arrow">${ICON.svg("arrowRight", 15)}</span>
          </button>
        </div>

        <footer class="home-foot">
          <span class="eyebrow" style="opacity:.45;font-size:8.5px">Quire · a private library · ${BOOKS.length} volumes</span>
        </footer>
      </div>
      <nav class="orbit" data-orbit>
        <button class="orbit-btn" data-nav="home" aria-label="Home">${ICON.svg("home", 20)}<span>Home</span></button>
        <button class="orbit-btn" data-nav="books" aria-label="My books">${ICON.svg("books", 20)}<span>Books</span></button>
        <button class="orbit-center" data-action="search" aria-label="Search">${ICON.svg("search", 20)}</button>
        <button class="orbit-btn" data-nav="collections" aria-label="Collections">${ICON.svg("shelves", 20)}<span>Shelves</span></button>
        <button class="orbit-btn" data-nav="listen" aria-label="Audiobooks">${ICON.svg("headphones", 20)}<span>Listen</span></button>
      </nav>
      <div class="toast" data-toast></div>
    `;

    App.markNav("home");
    bind(root);
  }

  function repaint(root) {
    const vols = root.querySelector(".volumes");
    if (vols) vols.innerHTML = shelfMarkup();
    const plateEl = root.querySelector("[data-plate]");
    if (plateEl) plateEl.innerHTML = plate(leadBook());
    const dots = root.querySelectorAll("[data-shelf-dots] i");
    dots.forEach((d, i) => d.classList.toggle("on", i === shelfIndex));
    bind(root);
  }

  function turn(dir, root) {
    shelfIndex = (shelfIndex + dir + SHELF_IDS.length) % SHELF_IDS.length;
    repaint(root);
  }

  function bind(root) {
    root.querySelectorAll("[data-book]").forEach((el) => {
      if (el.dataset.bound) return;
      el.dataset.bound = "1";
      el.addEventListener("click", (e) => {
        e.stopPropagation();
        App.openPreview(el.dataset.book);
      });
    });
    root.querySelectorAll("[data-turn]").forEach((b) => {
      if (b.dataset.bound) return;
      b.dataset.bound = "1";
      b.addEventListener("click", (e) => {
        e.stopPropagation();
        turn(parseInt(b.dataset.turn, 10), root);
      });
    });
    const stage = root.querySelector(".shelf-zone");
    if (stage && !stage.dataset.bound) {
      stage.dataset.bound = "1";
      let startX = null;
      let startY = null;
      let moved = false;
      stage.addEventListener("pointerdown", (e) => {
        startX = e.clientX;
        startY = e.clientY;
        moved = false;
      });
      stage.addEventListener("pointermove", (e) => {
        if (startX == null) return;
        if (Math.abs(e.clientX - startX) > 10) moved = true;
      });
      stage.addEventListener("pointerup", (e) => {
        if (startX == null) return;
        const dx = e.clientX - startX;
        const dy = Math.abs(e.clientY - startY);
        startX = null;
        if (Math.abs(dx) > 42 && dy < 40) turn(dx < 0 ? 1 : -1, root);
      });
      stage.addEventListener("pointercancel", () => (startX = null));
    }
    root.querySelectorAll("[data-action]").forEach((b) => {
      if (b.dataset.bound) return;
      b.dataset.bound = "1";
      b.addEventListener("click", (e) => {
        e.stopPropagation();
        App.action(b.dataset.action, b);
      });
    });
    root.querySelectorAll("[data-nav]").forEach((b) => {
      if (b.dataset.bound) return;
      b.dataset.bound = "1";
      b.addEventListener("click", () => App.nav(b.dataset.nav));
    });
    root.querySelectorAll("[data-collection]").forEach((b) => {
      if (b.dataset.bound) return;
      b.dataset.bound = "1";
      b.addEventListener("click", (e) => {
        e.stopPropagation();
        App.openCollection(b.dataset.collection);
      });
    });
  }

  return { render, leadBook };
})();
