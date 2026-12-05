/* ==========================================================================
   QUIRE — the listening room
   ========================================================================== */

const Audiobooks = (() => {
  const byId = (id) => BOOKS.find((b) => b.id === id);

  function render(root) {
    const audio = BOOKS.filter((b) => b.format === "AUDIO");
    const now = byId("odyssey");
    root.innerHTML = `<div class="screen-scroll scroll">
      <div class="page-head">
        <div>
          <span class="eyebrow">Read by other voices</span>
          <h1 class="display l">Listening</h1>
        </div>
        <button class="circle-btn" data-action="search" aria-label="Search audiobooks">${ICON.svg("search", 19)}</button>
      </div>

      <button class="listening-hero" data-player="odyssey">
        <span class="lh-art">${CV.cover(now)}</span>
        <span class="lh-vinyl" aria-hidden="true"></span>
        <span class="lh-body">
          <span class="eyebrow" style="color:var(--verdigris);font-size:8.5px">Continue · 6h 12m left</span>
          <span class="lh-title">The Odyssey</span>
          <span class="lh-meta">Homer · read by Rosalind Achebe</span>
          <span class="lh-bar"><i style="width:34%"></i><b style="left:34%"></b></span>
          <span class="lh-times"><span>3h 44m</span><span>1.15× speed</span></span>
        </span>
        <span class="lh-play">${ICON.solid("play", 20)}</span>
      </button>

      <div class="section-head" style="margin-top:28px"><h2>In your library</h2><span class="faint" style="font-size:10px">${audio.length} titles</span></div>
      <div class="audio-rows">
        ${audio
          .map(
            (a) => `<button class="audio-row" data-player="${a.id}">
              <span class="ar-art">${CV.cover(a)}</span>
              <span class="ar-main">
                <span class="ar-title">${CV.esc(a.title)}</span>
                <span class="ar-meta">${CV.esc(a.audio.narrator)} · ${a.audio.hours}h ${a.audio.minutes}m</span>
                <span class="ar-bar"><i style="width:${Math.round(a.audio.listened * 100)}%"></i></span>
              </span>
              <span class="ar-metaR">${Math.round(a.audio.listened * 100)}%<br><span class="faint">${a.audio.chapter} of ${a.audio.chapters.length}</span></span>
            </button>`
          )
          .join("")}
      </div>

      <div class="section-head"><h2>For the walk home</h2><span class="faint" style="font-size:10px">21 hours unlistened</span></div>
      <div class="audio-suggest">
        ${["princess", "clock"]
          .map((id) => byId(id))
          .map(
            (b) => `<button class="suggest-card" data-player="${b.id}">
              <span class="sc-art">${CV.cover(b)}</span>
              <span class="sc-title">${CV.esc(b.title)}</span>
              <span class="sc-meta">${b.audio.hours}h ${b.audio.minutes}m · ${CV.esc(b.audio.narrator)}</span>
            </button>`
          )
          .join("")}
        <button class="suggest-card add">
          <span class="sc-add">${ICON.svg("plus", 22)}</span>
          <span class="sc-title">Add an audiobook</span>
          <span class="sc-meta">MP3, M4B, or a folder of chapters</span>
        </button>
      </div>
      </div>
      ${navMarkup()}
    `;
    App.markNav("listen");
    root.querySelectorAll("[data-nav]").forEach((b) => b.addEventListener("click", () => App.nav(b.dataset.nav)));
    root.querySelectorAll("[data-action]").forEach((b) => b.addEventListener("click", () => App.action(b.dataset.action)));
    root.querySelectorAll("[data-player]").forEach((b) => b.addEventListener("click", () => Player.open(b.dataset.player)));
  }

  function navMarkup() {
    return `<nav class="orbit" data-orbit>
      <button class="orbit-btn" data-nav="home">${ICON.svg("home", 20)}<span>Home</span></button>
      <button class="orbit-btn" data-nav="books">${ICON.svg("books", 20)}<span>Books</span></button>
      <button class="orbit-center" data-action="search">${ICON.svg("search", 20)}</button>
      <button class="orbit-btn" data-nav="collections">${ICON.svg("shelves", 20)}<span>Shelves</span></button>
      <button class="orbit-btn is-active" data-nav="listen">${ICON.svg("headphones", 20)}<span>Listen</span></button>
    </nav>`;
  }

  return { render };
})();

/* ==========================================================================
   The player — a full listening surface
   ========================================================================== */

const Player = (() => {
  let book = null;
  let playing = false;
  let speed = 1.15;
  let chapter = 8;
  let elapsed = 0.34;

  const byId = (id) => BOOKS.find((b) => b.id === id);

  function open(id) {
    book = byId(id);
    if (!book || !book.audio) return;
    chapter = book.audio.chapter || 1;
    elapsed = book.audio.listened || 0.2;
    speed = book.audio.speed || 1;
    const host = document.querySelector("[data-reader-host]");
    if (!host.querySelector('[data-scene="player"]')) host.insertAdjacentHTML("beforeend", skeleton());
    const root = host.querySelector('[data-scene="player"]');
    render(root);
    root.classList.add("is-active");
    App.view("player");
    App.setOrbitsVisible(false);
    playing = true;
    wire(root);
    tick();
  }

  function skeleton() {
    return `<div class="scene scene-player" data-scene="player">
      <div class="player-bg"></div>
      <div class="player-wrap">
        <div class="player-top">
          <button class="circle-btn" data-p-close aria-label="Close">${ICON.svg("chevDown", 20)}</button>
          <span class="eyebrow">Now listening</span>
          <button class="circle-btn" aria-label="More">${ICON.svg("more", 19)}</button>
        </div>
        <div class="player-art-zone">
          <div class="player-art" data-p-art></div>
        </div>
        <div class="player-id">
          <h1 class="player-title" data-p-title></h1>
          <p class="player-author" data-p-author></p>
        </div>
        <div class="player-scrub">
          <div class="ps-track" data-p-track><i data-p-fill></i><b data-p-bead></b></div>
          <div class="ps-times"><span data-p-cur>0:00</span><span data-p-left>−0:00</span></div>
        </div>
        <div class="player-controls">
          <button class="pc-btn" data-p-back aria-label="Back 30 seconds">${ICON.svg("rewind", 22)}<span>30</span></button>
          <button class="pc-btn" data-p-prev aria-label="Previous chapter">${ICON.svg("skipBack", 22)}</button>
          <button class="pc-play" data-p-play aria-label="Pause">${ICON.solid("pause", 26)}</button>
          <button class="pc-btn" data-p-next aria-label="Next chapter">${ICON.svg("skipFwd", 22)}</button>
          <button class="pc-speed" data-p-speed aria-label="Playback speed">${speed.toFixed(2).replace(/0$/, "")}×</button>
        </div>
        <div class="player-chapters">
          <button class="chapter-head" data-p-chapters>
            <span class="eyebrow" style="font-size:8.5px">Chapters</span>
            <span data-p-chapter-label></span>
            ${ICON.svg("chevDown", 14)}
          </button>
          <div class="chapter-list" data-p-list></div>
        </div>
      </div>
    </div>`;
  }

  function fmtTime(sec) {
    const h = Math.floor(sec / 3600);
    const m = Math.floor((sec % 3600) / 60);
    const s = Math.floor(sec % 60);
    return h ? `${h}:${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}` : `${m}:${String(s).padStart(2, "0")}`;
  }

  function totalSec() {
    return book.audio.hours * 3600 + book.audio.minutes * 60;
  }

  function render(root) {
    root.querySelector("[data-p-art]").innerHTML = CV.cover(book);
    root.querySelector(".player-art").style.background = book.palette.bg;
    root.querySelector("[data-p-title]").textContent = book.title;
    root.querySelector("[data-p-author]").textContent = `${book.author} · read by ${book.audio.narrator}`;
    root.querySelector("[data-p-chapter-label]").textContent = `Chapter ${chapter} · ${book.audio.chapters[chapter - 1]?.title || ""}`;
    root.querySelector("[data-p-list]").innerHTML = book.audio.chapters
      .map(
        (c) => `<button class="chapter-row ${c.n === chapter ? "on" : ""}" data-chapter="${c.n}">
          <span class="cr-n">${String(c.n).padStart(2, "0")}</span>
          <span class="cr-title">${CV.esc(c.title)}</span>
          <span class="cr-min">${c.min} min</span>
        </button>`
      )
      .join("");
    paintProgress(root);
  }

  function paintProgress(root) {
    const pct = elapsed * 100;
    root.querySelector("[data-p-fill]").style.width = pct + "%";
    root.querySelector("[data-p-bead]").style.left = pct + "%";
    const total = totalSec();
    root.querySelector("[data-p-cur]").textContent = fmtTime(total * elapsed);
    root.querySelector("[data-p-left]").textContent = "−" + fmtTime(total * (1 - elapsed));
  }

  let timer = null;
  function tick() {
    clearInterval(timer);
    timer = setInterval(() => {
      if (!playing) return;
      const root = document.querySelector('[data-scene="player"]');
      if (!root || !root.classList.contains("is-active")) return;
      elapsed = Math.min(0.999, elapsed + 0.0006);
      paintProgress(root);
    }, 900);
  }

  function wire(root) {
    if (root.dataset.wired) return;
    root.dataset.wired = "1";
    root.querySelector("[data-p-close]").onclick = () => {
      root.classList.remove("is-active");
      clearInterval(timer);
      App.setOrbitsVisible(true);
      App.view(App.state.scene);
    };
    root.querySelector("[data-p-play]").onclick = (e) => {
      playing = !playing;
      e.currentTarget.innerHTML = playing ? ICON.solid("pause", 26) : ICON.solid("play", 26);
    };
    root.querySelector("[data-p-back]").onclick = () => {
      elapsed = Math.max(0, elapsed - 0.004);
      paintProgress(root);
    };
    root.querySelector("[data-p-speed]").onclick = (e) => {
      const steps = [0.8, 1, 1.15, 1.25, 1.5, 1.75, 2];
      const i = steps.indexOf(speed);
      speed = steps[(i + 1) % steps.length];
      e.currentTarget.textContent = speed + "×";
    };
    root.querySelector("[data-p-prev]").onclick = () => {
      chapter = Math.max(1, chapter - 1);
      render(root);
      wire(root);
    };
    root.querySelector("[data-p-next]").onclick = () => {
      chapter = Math.min(book.audio.chapters.length, chapter + 1);
      render(root);
      wire(root);
    };
    root.querySelector("[data-p-chapters]").onclick = () => root.querySelector(".chapter-list").classList.toggle("open");
    root.querySelectorAll("[data-chapter]").forEach((b) =>
      b.addEventListener("click", () => {
        chapter = parseInt(b.dataset.chapter, 10);
        render(root);
        wire(root);
      })
    );
    root.querySelector("[data-p-track]").onclick = (e) => {
      const r = e.currentTarget.getBoundingClientRect();
      elapsed = Math.min(1, Math.max(0, (e.clientX - r.left) / r.width));
      paintProgress(root);
    };
  }

  return { open };
})();
