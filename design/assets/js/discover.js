/* ==========================================================================
   QUIRE — Discover
   A curator, not a store: one long essay per week, shelves assembled by hand,
   and a serendipity card that turns over a single volume at a time.
   ========================================================================== */

const Discover = (() => {
  const byId = (id) => BOOKS.find((b) => b.id === id);

  function render(root) {
    const f = byId(CURATOR.featured);
    root.innerHTML = `<div class="screen-scroll scroll">
      <div class="page-head">
        <div>
          <span class="eyebrow">The curator</span>
          <h1 class="display l">Discover</h1>
        </div>
        <button class="circle-btn" data-action="search" aria-label="Search">${ICON.svg("search", 19)}</button>
      </div>

      <article class="essay">
        <div class="essay-rule"><span class="eyebrow brass">Note No. 47 · this week</span></div>
        <h2 class="essay-title">The short book, and why it holds</h2>
        <p class="essay-lede">There is a particular kind of reading that only a hundred pages can give you. Not a summary — a whole thing, tightly made, that you can carry in one evening and turn over for a week.</p>
        <div class="essay-feature">
          <button class="ef-cover" data-book="${f.id}">${CV.cover(f)}</button>
          <div class="ef-body">
            <span class="eyebrow" style="font-size:8.5px">This week's shelf</span>
            <h3>${CV.esc(f.title)}</h3>
            <p class="ef-author">${CV.esc(f.author)}</p>
            <p class="ef-note">${CV.esc(CURATOR.note)}</p>
            <button class="btn btn-primary" style="height:42px;font-size:12px;padding:0 16px" data-book="${f.id}">${ICON.svg("book", 15)} Begin reading</button>
          </div>
        </div>
      </article>

      ${CURATOR.shelves
        .map(
          (s, i) => `<section class="curator-shelf">
            <div class="section-head" style="margin-top:32px">
              <div>
                <h2>${CV.esc(s.title)}</h2>
                <p class="cs-note">${CV.esc(s.note)}</p>
              </div>
              <span class="eyebrow" style="font-size:8px">0${i + 1}</span>
            </div>
            <div class="cs-rail">
              ${s.books
                .map((id) => byId(id))
                .filter(Boolean)
                .map(
                  (b) => `<button class="cs-book" data-book="${b.id}">
                    <span class="cs-cover">${CV.cover(b)}</span>
                    <span class="cs-name">${CV.esc(b.title)}</span>
                    <span class="cs-author">${CV.esc(b.author)}</span>
                  </button>`
                )
                .join("")}
            </div>
          </section>`
        )
        .join("")}

      <section class="serendipity">
        <div class="sr-head">
          <span class="eyebrow brass" style="font-size:8.5px">Serendipity</span>
          <span class="faint" style="font-size:10px">open a volume at random</span>
        </div>
        <button class="serendipity-card" data-serendipity>
          <span class="sc-stack"><i></i><i></i><i></i></span>
          <span class="sc-body">
            <span class="sc-eyebrow" data-ser-eyebrow>The back of the shelf</span>
            <span class="sc-title" data-ser-title>Pick a volume you haven't opened in a while</span>
            <span class="sc-note" data-ser-note>Quire knows which covers you keep passing over. Turn one over.</span>
          </span>
          <span class="sc-go">${ICON.svg("arrowRight", 17)}</span>
        </button>
      </section>

      <div class="discover-foot">
        <span class="eyebrow" style="font-size:8.5px;opacity:.45">Curated from your shelves · no store, no algorithm</span>
      </div>
      </div>
      ${navMarkup()}
    `;
    App.markNav("");
    root.querySelectorAll("[data-nav]").forEach((b) => b.addEventListener("click", () => App.nav(b.dataset.nav)));
    root.querySelectorAll("[data-book]").forEach((b) => b.addEventListener("click", () => App.openPreview(b.dataset.book)));
    root.querySelectorAll("[data-action]").forEach((b) => b.addEventListener("click", () => App.action(b.dataset.action)));
    root.querySelector("[data-serendipity]").addEventListener("click", (e) => {
      const pool = BOOKS.filter((b) => b.daysAgo > 20);
      const pick = pool[Math.floor(Math.random() * pool.length)];
      const btn = e.currentTarget;
      btn.animate([{ opacity: 1 }, { opacity: 0.2, offset: 0.5 }, { opacity: 1 }], { duration: 420 });
      root.querySelector("[data-ser-eyebrow]").textContent = `${pick.genre} · added ${pick.daysAgo} days ago`;
      root.querySelector("[data-ser-title]").textContent = pick.title;
      root.querySelector("[data-ser-note]").textContent = `${pick.author} — ${pick.blurb.slice(0, 96)}…`;
      btn.dataset.goto = pick.id;
      btn.onclick = () => App.openPreview(pick.id);
    });
  }

  function navMarkup() {
    return `<nav class="orbit" data-orbit>
      <button class="orbit-btn" data-nav="home">${ICON.svg("home", 20)}<span>Home</span></button>
      <button class="orbit-btn" data-nav="books">${ICON.svg("books", 20)}<span>Books</span></button>
      <button class="orbit-center" data-action="search">${ICON.svg("search", 20)}</button>
      <button class="orbit-btn" data-nav="collections">${ICON.svg("shelves", 20)}<span>Shelves</span></button>
      <button class="orbit-btn" data-nav="listen">${ICON.svg("headphones", 20)}<span>Listen</span></button>
    </nav>`;
  }

  return { render };
})();

/* ==========================================================================
   The reading desk
   ========================================================================== */

const Desk = (() => {
  const byId = (id) => BOOKS.find((b) => b.id === id);

  function render(root) {
    const active = BOOKS.filter((b) => b.progress > 0 && b.progress < 1).sort((a, b) => (a.lastRead ?? 1e9) - (b.lastRead ?? 1e9));
    const max = Math.max(...ACTIVITY.map((a) => a.min));
    root.innerHTML = `<div class="screen-scroll scroll">
      <div class="page-head">
        <div>
          <span class="eyebrow">Your desk</span>
          <h1 class="display l">Reading desk</h1>
        </div>
        <button class="circle-btn" data-action="settings" aria-label="Desk settings">${ICON.svg("sliders", 19)}</button>
      </div>
      <p class="page-lede">Everything in progress, in margin, or waiting on a bookmark — one surface, no searching.</p>

      <div class="desk-stats">
        <div class="ds-item">
          <span class="ds-num">${active.length}</span>
          <span class="ds-label">In progress</span>
        </div>
        <div class="ds-div"></div>
        <div class="ds-item">
          <span class="ds-num">4h 12m</span>
          <span class="ds-label">Read this week</span>
        </div>
        <div class="ds-div"></div>
        <div class="ds-item">
          <span class="ds-num">32</span>
          <span class="ds-label">Days streak</span>
        </div>
      </div>

      <div class="section-head" style="margin-top:26px"><h2>This week</h2><span class="faint" style="font-size:10px">minutes per day</span></div>
      <div class="activity">
        ${ACTIVITY.map(
          (a) => `<div class="act-col">
            <div class="act-bar-wrap"><i style="height:${(a.min / max) * 100}%"></i></div>
            <span class="act-day">${a.day[0]}</span>
            <span class="act-min">${a.min}</span>
          </div>`
        ).join("")}
      </div>

      <div class="section-head"><h2>On the desk</h2><span class="faint" style="font-size:10px">${active.length} open</span></div>
      <div class="desk-stack">
        ${active
          .slice(0, 4)
          .map(
            (b) => `<button class="desk-row" data-book="${b.id}">
              <span class="dr-cover">${CV.cover(b)}</span>
              <span class="dr-main">
                <span class="dr-title">${CV.esc(b.title)}</span>
                <span class="dr-meta">${CV.esc(b.author)} · page ${b.page} of ${b.pages}</span>
                <span class="dr-bar"><i style="width:${b.progress * 100}%"></i><b style="left:${b.progress * 100}%"></b></span>
              </span>
              <span class="dr-pct">${Math.round(b.progress * 100)}<small>%</small></span>
            </button>`
          )
          .join("")}
      </div>

      <div class="section-head"><h2>Bookmarked</h2><span class="faint" style="font-size:10px">${BOOKMARKS.length} places</span></div>
      <div class="bookmark-list">
        ${BOOKMARKS.map((bm) => {
          const b = byId(bm.book);
          return `<button class="bm-row" data-book="${b.id}">
            <span class="bm-ic">${ICON.svg("bookmark", 15)}</span>
            <span class="bm-main">
              <span class="bm-label">${CV.esc(bm.label)}</span>
              <span class="bm-sub">${CV.esc(b.title)} · page ${bm.page} · ${bm.when}</span>
            </span>
            ${ICON.svg("chevRight", 13)}
          </button>`;
        }).join("")}
      </div>

      <div class="section-head"><h2>Margin notes</h2><span class="faint" style="font-size:10px">${NOTES.length} recent</span></div>
      <div class="note-list">
        ${NOTES.map((n) => {
          const b = byId(n.book);
          return `<button class="note-card" data-book="${b.id}">
            <span class="nc-quote">${ICON.svg("quote", 14)}</span>
            <span class="nc-text">${CV.esc(n.text)}</span>
            <span class="nc-meta">${CV.esc(b.title)} · page ${n.page} · ${n.when}</span>
          </button>`;
        }).join("")}
      </div>
      <div class="desk-foot"><span class="eyebrow" style="font-size:8.5px;opacity:.45">Everything stays on this device until you say otherwise</span></div>
      </div>
      ${navMarkup()}
    `;
    App.markNav("");
    root.querySelectorAll("[data-nav]").forEach((b) => b.addEventListener("click", () => App.nav(b.dataset.nav)));
    root.querySelectorAll("[data-book]").forEach((b) => b.addEventListener("click", () => App.openPreview(b.dataset.book)));
    root.querySelectorAll("[data-action]").forEach((b) => b.addEventListener("click", () => App.action(b.dataset.action)));
  }

  function navMarkup() {
    return `<nav class="orbit" data-orbit>
      <button class="orbit-btn" data-nav="home">${ICON.svg("home", 20)}<span>Home</span></button>
      <button class="orbit-btn" data-nav="books">${ICON.svg("books", 20)}<span>Books</span></button>
      <button class="orbit-center" data-action="search">${ICON.svg("search", 20)}</button>
      <button class="orbit-btn" data-nav="collections">${ICON.svg("shelves", 20)}<span>Shelves</span></button>
      <button class="orbit-btn" data-nav="listen">${ICON.svg("headphones", 20)}<span>Listen</span></button>
    </nav>`;
  }

  return { render };
})();
