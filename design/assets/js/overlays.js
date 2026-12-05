/* ==========================================================================
   QUIRE — overlays: search, notifications, settings, import
   ========================================================================== */

const Search = (() => {
  const RECENT = ["Keegan", "short books", "Gothic", "unread audiobooks"];
  const SUGGEST = ["Evenings", "Poetry", "Under 200 pages", "Finished 2024"];

  function open() {
    const overlay = document.querySelector('[data-overlay="search"]');
    if (!overlay) return;
    overlay.classList.add("is-open");
    overlay.innerHTML = `
      <div class="search-sheet">
        <div class="ss-bar">
          <button class="circle-btn" data-s-close aria-label="Close search">${ICON.svg("arrowLeft", 18)}</button>
          <div class="ss-field">
            ${ICON.svg("search", 16)}
            <input type="text" placeholder="Title, author, or a line you remember" data-s-input autocomplete="off">
            <button class="ss-clear" data-s-clear aria-label="Clear">${ICON.svg("close", 14)}</button>
          </div>
        </div>
        <div class="ss-body scroll">
          <div class="ss-empty" data-s-empty>
            <div class="ss-sec">
              <span class="eyebrow" style="font-size:8.5px">Recent searches</span>
              <div class="ss-chips">${RECENT.map((r) => `<button class="chip" data-s-chip="${r}">${r}</button>`).join("")}</div>
            </div>
            <div class="ss-sec">
              <span class="eyebrow" style="font-size:8.5px">Jump to a shelf</span>
              <div class="ss-chips">${SUGGEST.map((r) => `<button class="chip" data-s-chip="${r}">${r}</button>`).join("")}</div>
            </div>
            <div class="ss-sec">
              <span class="eyebrow" style="font-size:8.5px">A line from your margins</span>
              <div class="ss-quote">
                <span class="ssq-mark">“</span>
                <span class="ssq-text">The sun is but a morning star.</span>
                <span class="ssq-src">Walden · page 257 · your bookmark</span>
              </div>
            </div>
          </div>
          <div data-s-results></div>
        </div>
        <div class="ss-filterbar">
          <button class="chip is-on" data-s-filter="all">All</button>
          <button class="chip" data-s-filter="epub">EPUB</button>
          <button class="chip" data-s-filter="pdf">PDF</button>
          <button class="chip" data-s-filter="audio">Audio</button>
          <span class="ss-hint">${ICON.svg("sparkle", 12)} searches inside the text</span>
        </div>
      </div>`;
    const input = overlay.querySelector("[data-s-input]");
    input.focus();
    overlay.querySelector("[data-s-close]").onclick = () => overlay.classList.remove("is-open");
    overlay.querySelector("[data-s-clear]").onclick = () => {
      input.value = "";
      results(overlay, "");
    };
    input.addEventListener("input", () => results(overlay, input.value));
    overlay.querySelectorAll("[data-s-chip]").forEach((c) =>
      c.addEventListener("click", () => {
        input.value = c.dataset.sChip;
        results(overlay, input.value);
      })
    );
    overlay.addEventListener("click", (e) => {
      if (e.target === overlay) overlay.classList.remove("is-open");
    });
  }

  function results(overlay, q) {
    const empty = overlay.querySelector("[data-s-empty]");
    const box = overlay.querySelector("[data-s-results]");
    if (!q.trim()) {
      empty.style.display = "";
      box.innerHTML = "";
      return;
    }
    empty.style.display = "none";
    const lower = q.toLowerCase();
    const hits = BOOKS.filter((b) => (b.title + " " + b.author + " " + b.genre + " " + b.blurb).toLowerCase().includes(lower));
    box.innerHTML = `
      <div class="ss-result-head"><span class="eyebrow" style="font-size:8.5px">${hits.length} volumes</span><span class="faint" style="font-size:10px">within your library</span></div>
      ${hits
        .map(
          (b) => `<button class="ss-row" data-book="${b.id}">
            <span class="ssr-thumb">${CV.cover(b)}</span>
            <span class="ssr-main">
              <span class="ssr-title">${CV.esc(b.title)}</span>
              <span class="ssr-author">${CV.esc(b.author)} · ${b.format}</span>
              <span class="ssr-snip">${CV.esc(b.blurb.slice(0, 90))}…</span>
            </span>
            <span class="ssr-pct">${Math.round(b.progress * 100)}%</span>
          </button>`
        )
        .join("") || `<div class="empty-state"><p>No volumes match “${CV.esc(q)}”.</p></div>`}`;
    box.querySelectorAll("[data-book]").forEach((b) =>
      b.addEventListener("click", () => {
        overlay.classList.remove("is-open");
        App.openPreview(b.dataset.book);
      })
    );
  }

  return { open };
})();

const Notifications = (() => {
  const ITEMS = [
    { ic: "book", tone: "brass", title: "Your place in Parable of the Sower", body: "You stopped at page 248. Eleven minutes would finish the chapter.", when: "2 h" },
    { ic: "download", tone: "verdigris", title: "Kindred is available offline", body: "1.4 MB downloaded and verified. It will open without a connection.", when: "5 h" },
    { ic: "headphones", tone: "verdigris", title: "The Odyssey · chapter 9", body: "You are 6h 12m into 11h 4m. Rosalind Achebe reads The Cyclops.", when: "Yesterday" },
    { ic: "sparkle", tone: "brass", title: "A new curator's note", body: "Short books for long weeks — five volumes under two hundred pages.", when: "2 d" },
    { ic: "cloud", tone: "", title: "Library synced", body: "45 volumes, 61 bookmarks and your reading positions are up to date.", when: "3 d" },
  ];

  function open() {
    const overlay = document.querySelector('[data-overlay="notifications"]');
    overlay.classList.add("is-open");
    overlay.innerHTML = `
      <div class="sheet paper-sheet">
        <div class="sh-grab"></div>
        <div class="sh-head">
          <h1 class="display m">Notifications</h1>
          <button class="circle-btn" data-n-close>${ICON.svg("close", 17)}</button>
        </div>
        <p class="sh-lede">Reading nudges, downloads, and the occasional note from the curator. Nothing else.</p>
        <div class="notif-list">
          ${ITEMS.map(
            (n, i) => `<button class="notif" style="--i:${i}">
              <span class="nf-ic ${n.tone}">${ICON.svg(n.ic, 15)}</span>
              <span class="nf-main">
                <span class="nf-title">${CV.esc(n.title)}</span>
                <span class="nf-body">${CV.esc(n.body)}</span>
              </span>
              <span class="nf-when">${n.when}</span>
            </button>`
          ).join("")}
        </div>
        <div class="sh-foot">
          <span class="eyebrow" style="font-size:8.5px;opacity:.5">Quiet hours · 22:00 – 07:00</span>
          <button class="sh-link">Manage</button>
        </div>
      </div>`;
    overlay.querySelector("[data-n-close]").onclick = () => overlay.classList.remove("is-open");
    overlay.addEventListener("click", (e) => {
      if (e.target === overlay) overlay.classList.remove("is-open");
    });
  }
  return { open };
})();

const Settings = (() => {
  function open() {
    const overlay = document.querySelector('[data-overlay="settings"]');
    overlay.classList.add("is-open");
    overlay.innerHTML = `
      <div class="sheet paper-sheet">
        <div class="sh-grab"></div>
        <div class="sh-head">
          <h1 class="display m">The room</h1>
          <button class="circle-btn" data-set-close>${ICON.svg("close", 17)}</button>
        </div>
        <p class="sh-lede">Light, storage, and who can see this library. The answer to the last one is nobody.</p>

        <div class="set-group">
          <span class="eyebrow" style="font-size:8.5px">Light</span>
          <div class="set-themes">
            <button class="set-theme on" data-theme-set="dusk"><span class="st-swatch" style="background:linear-gradient(160deg,#1b2b25,#0c1512)"></span><span>Dusk</span></button>
            <button class="set-theme" data-theme-set="daylight"><span class="st-swatch" style="background:linear-gradient(160deg,#f5f0e3,#d9d0bc)"></span><span>Daylight</span></button>
            <button class="set-theme"><span class="st-swatch" style="background:linear-gradient(160deg,#3a3733,#1b1a18)"></span><span>Follow system</span></button>
          </div>
        </div>

        <div class="set-group">
          <span class="eyebrow" style="font-size:8.5px">Shelving</span>
          <div class="set-row"><span>Sort new volumes by</span><span class="set-val">Recently added</span></div>
          <div class="set-row"><span>Show reading progress on spines</span><span class="set-switch on"></span></div>
          <div class="set-row"><span>Turn pages with the volume buttons</span><span class="set-switch on"></span></div>
          <div class="set-row"><span>Reduce motion</span><span class="set-switch"></span></div>
        </div>

        <div class="set-group">
          <span class="eyebrow" style="font-size:8.5px">Storage</span>
          <div class="storage-bar"><i style="width:41%"></i><b style="width:9%"></b></div>
          <div class="storage-legend">
            <span><i style="background:var(--brass)"></i> Books 6.2 GB</span>
            <span><i style="background:var(--verdigris)"></i> Audio 1.4 GB</span>
            <span class="faint">of 18 GB free</span>
          </div>
        </div>

        <div class="set-group">
          <span class="eyebrow" style="font-size:8.5px">Privacy</span>
          <div class="set-row"><span>Library visibility</span><span class="set-val">Private to this device</span></div>
          <div class="set-row"><span>Analytics</span><span class="set-val">Off</span></div>
        </div>
        <div class="set-sign">
          <span class="eyebrow" style="font-size:8px;opacity:.45">Quire 1.0 · 45 volumes · 8 formats</span>
        </div>
      </div>`;
    overlay.querySelector("[data-set-close]").onclick = () => overlay.classList.remove("is-open");
    overlay.querySelectorAll("[data-theme-set]").forEach((b) =>
      b.addEventListener("click", () => {
        overlay.querySelectorAll("[data-theme-set]").forEach((x) => x.classList.toggle("on", x === b));
        document.documentElement.dataset.theme = b.dataset.themeSet;
      })
    );
    overlay.querySelectorAll(".set-switch").forEach((s) => s.addEventListener("click", () => s.classList.toggle("on")));
    overlay.addEventListener("click", (e) => {
      if (e.target === overlay) overlay.classList.remove("is-open");
    });
  }
  return { open };
})();
