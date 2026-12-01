/* ==========================================================================
   QUIRE — book presentation
   ========================================================================== */

const Preview = (() => {
  let current = null;

  const byId = (id) => BOOKS.find((b) => b.id === id);

  function whenText(mins) {
    if (mins == null) return "Not started";
    if (mins < 60) return `${mins} min ago`;
    if (mins < 1440) return `${Math.round(mins / 60)} hours ago`;
    const d = Math.round(mins / 1440);
    return d === 1 ? "Yesterday" : `${d} days ago`;
  }

  function fmtLabel(b) {
    if (b.format === "AUDIO") return "Audiobook";
    return b.format;
  }

  function chapters(b) {
    if (!b.audio || !b.audio.chapters) return "";
    return `<div class="specimen" style="margin-top:18px">
      <div style="border-bottom:0;padding-bottom:4px"><dt class="eyebrow" style="font-size:9px">Chapters</dt><dd></dd></div>
      ${b.audio.chapters
        .slice(0, 4)
        .map(
          (c, i) => `<div style="${i === b.audio.chapter - 1 ? "color:var(--brass)" : ""}">
            <dt style="display:flex;gap:9px;align-items:center;${i === b.audio.chapter - 1 ? "color:var(--brass)" : ""}">
              <span style="width:16px;font-variant-numeric:tabular-nums;opacity:.65">${String(c.n).padStart(2, "0")}</span>
              <span style="${i === b.audio.chapter - 1 ? "color:var(--text-1)" : ""}">${CV.esc(c.title)}</span>
            </dt>
            <dd>${c.min} min</dd>
          </div>`
        )
        .join("")}
    </div>`;
  }

  function skeleton() {
    return `<div class="scene scene-preview" data-scene="preview">
      <div class="preview-blur"></div>
      <div class="preview-wrap">
        <div class="preview-top">
          <div class="pv-crumb"><span data-pv-index>—</span></div>
          <button class="circle-btn" data-pv-close aria-label="Close">${ICON.svg("close", 18)}</button>
        </div>
        <div class="lift-zone">
          <div class="lift-glow"></div>
          <div class="lifted" data-lifted></div>
        </div>
        <div class="present-text scroll" data-pv-body></div>
        <div class="present-actions">
          <button class="btn btn-primary" data-pv-read>${ICON.svg("book", 18)}<span>Read</span></button>
          <button class="circle-btn" data-pv-bookmark aria-label="Bookmark">${ICON.svg("bookmark", 19)}</button>
          <button class="circle-btn" data-pv-menu aria-label="More">${ICON.svg("more", 19)}</button>
        </div>
      </div>
      <div class="menu-sheet glass-strong" data-pv-sheet>
        <div class="grab"></div>
        <button class="menu-row">${ICON.svg("folder", 18)} Add to a collection <span class="sub">Shelves</span></button>
        <button class="menu-row">${ICON.svg("share", 18)} Send a copy <span class="sub">EPUB</span></button>
        <button class="menu-row">${ICON.svg("download", 18)} Keep offline <span class="sub">1.8 MB</span></button>
        <button class="menu-row danger">${ICON.svg("trash", 18)} Remove from library</button>
      </div>
    </div>`;
  }

  function open(id) {
    current = id;
    const b = byId(id);
    if (!b) return;
    const root = document.querySelector('[data-scene="preview"]');
    if (!root) return;
    render(root, b);
    root.classList.add("is-active");
    App.view("preview");
    App.setOrbitsVisible(false);
    // place the lifted cover near where the shelf's lead volume sat, then settle
    const lifted = root.querySelector("[data-lifted]");
    lifted.style.transform = "perspective(1200px) rotateY(0deg) translateY(26px) scale(0.92)";
    requestAnimationFrame(() => {
      requestAnimationFrame(() => {
        lifted.style.transform = "";
        root.querySelector(".preview-blur").style.opacity = "1";
      });
    });
  }

  function close() {
    const root = document.querySelector('[data-scene="preview"]');
    if (!root) return;
    root.classList.remove("is-active");
    root.querySelector("[data-pv-sheet]")?.classList.remove("is-open");
    App.setOrbitsVisible(true);
    App.view(App.state.scene);
  }

  function render(root, b) {
    const idx = BOOKS.findIndex((x) => x.id === b.id) + 1;
    root.querySelector("[data-pv-index]").textContent = `${String(idx).padStart(2, "0")} of ${BOOKS.length}`;
    const lifted = root.querySelector("[data-lifted]");
    lifted.innerHTML = `<span class="spine-shadow"></span><span class="cover">${CV.cover(b)}</span><span class="block"></span><span class="floor"></span><span class="lead-light"></span>`;

    const pct = Math.round(b.progress * 100);
    const isAudio = b.format === "AUDIO";
    const body = root.querySelector("[data-pv-body]");
    body.scrollTop = 0;
    body.innerHTML = `
      <div class="present-format">
        <span class="fmt-pill ${isAudio ? "audio" : ""}">${isAudio ? ICON.svg("headphones", 11) : ICON.svg("book", 11)} ${fmtLabel(b)}</span>
        ${isAudio ? `<span class="dot"></span><span class="meta-line">${b.audio.hours}h ${b.audio.minutes}m · read by ${CV.esc(b.audio.narrator)}</span>` : `<span class="dot"></span><span class="meta-line">${b.pages} pages · ${b.size}</span>`}
      </div>
      <h1 class="present-title">${CV.esc(b.title)}</h1>
      <p class="present-author">${CV.esc(b.author)}, ${b.year > 0 ? b.year : "ancient"}</p>
      <span class="present-imprint">${CV.esc(b.publisher)}</span>
      <p class="present-blurb">${CV.esc(b.blurb)}</p>

      <div class="present-progress">
        <div class="pp-row">
          <span class="pp-pct">${isAudio ? Math.round(b.audio.listened * 100) : pct}<small>${isAudio ? "listened" : "%"}</small></span>
          <span class="pp-when">${b.progress === 1 ? "Finished" : whenText(b.lastRead)}</span>
        </div>
        <div class="progress-rule"><i style="width:${(isAudio ? b.audio.listened : b.progress) * 100}%"></i><b style="left:${(isAudio ? b.audio.listened : b.progress) * 100}%"></b></div>
        <div class="pp-foot">
          <span>${isAudio ? `Chapter ${b.audio.chapter} of ${b.audio.chapters?.length || 12}` : `Page ${b.page} of ${b.pages}`}</span>
          <span>${b.notes ? `${b.notes} notes` : "No notes yet"}</span>
        </div>
      </div>

      <dl class="specimen">
        <div><dt>Format</dt><dd>${fmtLabel(b)}</dd></div>
        <div><dt>Genre</dt><dd>${CV.esc(b.genre)}</dd></div>
        <div><dt>Shelved in</dt><dd>${b.collections.slice(0, 2).map(CV.esc).join(", ")}</dd></div>
        <div><dt>Added</dt><dd>${b.daysAgo === 0 ? "Today" : b.daysAgo === 1 ? "Yesterday" : `${b.daysAgo} days ago`}</dd></div>
        <div><dt>Size</dt><dd>${b.size}</dd></div>
        ${b.rating ? `<div><dt>Your rating</dt><dd>${"★".repeat(b.rating)}${"☆".repeat(5 - b.rating)}</dd></div>` : ""}
      </dl>
      ${isAudio ? chapters(b) : ""}
    `;

    const readBtn = root.querySelector("[data-pv-read]");
    readBtn.innerHTML = isAudio
      ? `${ICON.solid("play", 17)}<span>${b.progress > 0 ? "Resume listening" : "Listen"}</span>`
      : `${ICON.svg("book", 18)}<span>${b.progress === 0 ? "Begin reading" : b.progress === 1 ? "Read again" : "Continue reading"}</span>`;
    readBtn.onclick = () => {
      if (isAudio) Player.open(b.id);
      else Reader.open(b.id);
    };

    root.querySelector("[data-pv-close]").onclick = close;
    root.querySelector("[data-pv-menu]").onclick = () => root.querySelector("[data-pv-sheet]").classList.toggle("is-open");
    root.querySelector("[data-pv-bookmark]").onclick = () => App.toast(`Bookmarked · page ${b.page}`);
    root.querySelectorAll(".menu-row").forEach((row) => row.addEventListener("click", () => {
      root.querySelector("[data-pv-sheet]").classList.remove("is-open");
      App.toast(row.textContent.trim().replace(/\s+/g, " "));
    }));
  }

  function wire() {
    const host = document.querySelector("[data-reader-host]");
    if (host && !document.querySelector('[data-scene="preview"]')) {
      host.insertAdjacentHTML("beforebegin", skeleton());
    }
    const preview = document.querySelector('[data-scene="preview"]');
    preview?.addEventListener("click", (e) => {
      if (e.target === preview || e.target.classList.contains("preview-blur")) close();
    });
  }

  return { open, close, wire };
})();
