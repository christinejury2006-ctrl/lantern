/* ==========================================================================
   QUIRE — My books
   A card catalogue for the whole collection: a spine-rail on the left once
   you scroll, three covers across, and a sort that reads like a bookseller.
   ========================================================================== */

const Library = (() => {
  let layout = "shelf";           // shelf | list
  let filter = "All";
  let sort = "recent";
  let query = "";
  const SORTS = [
    { id: "recent", label: "Recently read" },
    { id: "added", label: "Recently added" },
    { id: "title", label: "Title A–Z" },
    { id: "author", label: "Author A–Z" },
    { id: "progress", label: "Progress" },
  ];

  function apply() {
    let list = [...BOOKS];
    if (filter === "Reading") list = list.filter((b) => b.progress > 0 && b.progress < 1);
    if (filter === "Unread") list = list.filter((b) => b.progress === 0);
    if (filter === "Finished") list = list.filter((b) => b.progress === 1);
    if (filter === "Audiobooks") list = list.filter((b) => b.format === "AUDIO");
    if (query.trim()) {
      const q = query.toLowerCase();
      list = list.filter((b) => (b.title + " " + b.author + " " + b.genre).toLowerCase().includes(q));
    }
    const cmp = {
      recent: (a, b) => (a.lastRead ?? 1e9) - (b.lastRead ?? 1e9),
      added: (a, b) => a.daysAgo - b.daysAgo,
      title: (a, b) => a.title.localeCompare(b.title),
      author: (a, b) => a.author.localeCompare(b.author),
      progress: (a, b) => b.progress - a.progress,
    }[sort];
    return list.sort(cmp);
  }

  function statusLine(b) {
    if (b.format === "AUDIO") return `${Math.round(b.audio.listened * 100)}% listened`;
    if (b.progress === 0) return "Unread";
    if (b.progress === 1) return "Finished";
    return `${Math.round(b.progress * 100)}%`;
  }

  function grid(books) {
    if (!books.length) {
      return `<div class="empty-state">
        <div class="empty-mark">${ICON.svg("books", 26)}</div>
        <h3>Nothing on this shelf yet</h3>
        <p>Adjust the filter, or add a volume from Search.</p>
        <button class="btn btn-ghost" data-action="search">${ICON.svg("search", 16)} Search the library</button>
      </div>`;
    }
    return `<div class="lib-grid">${books
      .map(
        (b) => `<button class="lib-book" data-book="${b.id}">
          <span class="lb-cover">
            ${CV.cover(b)}
            ${b.format === "AUDIO" ? `<span class="lb-audio">${ICON.svg("headphones", 12)}</span>` : ""}
            ${b.progress > 0 && b.progress < 1 ? `<span class="lb-ribbon" style="--p:${b.progress}"></span>` : ""}
            ${b.progress === 1 ? `<span class="lb-done">${ICON.svg("check", 11)}</span>` : ""}
          </span>
          <span class="lb-title">${CV.esc(b.title)}</span>
          <span class="lb-author">${CV.esc(b.author)}</span>
          <span class="lb-status">${statusLine(b)}</span>
        </button>`
      )
      .join("")}</div>`;
  }

  function listView(books) {
    return `<div class="lib-list">${books
      .map(
        (b) => `<button class="lib-row" data-book="${b.id}">
          <span class="lr-thumb">${CV.cover(b)}</span>
          <span class="lr-main">
            <span class="lr-title">${CV.esc(b.title)}</span>
            <span class="lr-author">${CV.esc(b.author)}</span>
            <span class="lr-meta">
              <span class="fmt">${b.format}</span>
              <span class="dot"></span>
              <span>${statusLine(b)}</span>
              ${b.notes ? `<span class="dot"></span><span>${b.notes} notes</span>` : ""}
            </span>
          </span>
          <span class="lr-pct">${Math.round((b.format === "AUDIO" ? b.audio.listened : b.progress) * 100)}<small>%</small></span>
        </button>`
      )
      .join("")}</div>`;
  }

  function bodyHtml(books) {
    return layout === "shelf" ? grid(books) : listView(books);
  }

  function refreshBody(root) {
    const books = apply();
    const body = root.querySelector("[data-lib-body]");
    if (body) body.innerHTML = bodyHtml(books);
    const n = root.querySelector("[data-lib-n]");
    if (n) n.textContent = books.length;
    root.querySelectorAll("[data-filter]").forEach((b) => b.classList.toggle("on", b.dataset.filter === filter));
    const sortBtn = root.querySelector("[data-lib-sort] span");
    if (sortBtn) sortBtn.textContent = SORTS.find((s) => s.id === sort).label;
    root.querySelector("[data-lib-view]").innerHTML = ICON.svg(layout === "shelf" ? "list" : "grid", 19);
    root.querySelectorAll("[data-book]").forEach((b) => {
      if (b.dataset.bound) return;
      b.dataset.bound = "1";
      b.addEventListener("click", () => App.openPreview(b.dataset.book));
    });
  }

  function render(root) {
    const books = apply();
    root.innerHTML = `<div class="screen-scroll scroll">
      <div class="page-head">
        <div>
          <span class="eyebrow">The collection</span>
          <h1 class="display l">My books</h1>
        </div>
        <div class="page-head-actions">
          <button class="circle-btn" data-lib-view aria-label="Switch view">${ICON.svg(layout === "shelf" ? "list" : "grid", 19)}</button>
          <button class="circle-btn" data-action="search" aria-label="Search">${ICON.svg("search", 19)}</button>
        </div>
      </div>

      <div class="lib-toolbar">
        <div class="seg" data-lib-filters>
          ${GENRE_TABS.map((t) => `<button data-filter="${t}" class="${filter === t ? "on" : ""}">${t}</button>`).join("")}
        </div>
        <button class="sort-btn" data-lib-sort>${ICON.svg("sort", 14)} <span>${SORTS.find((s) => s.id === sort).label}</span></button>
      </div>

      <div class="lib-count">
        <span><b data-lib-n>${books.length}</b> volumes</span>
        <span class="lib-pinned">${ICON.svg("cloud", 12)} synced</span>
      </div>

      <div data-lib-body>${bodyHtml(books)}</div>

      <div class="lib-foot">
        <span class="eyebrow" style="font-size:8.5px;opacity:.5">45 volumes · 6.2 GB · 8 formats</span>
      </div>
      </div>
      ${navMarkup()}
    `;
    App.markNav("books");
    wireStatic(root);
    rebindBooks(root);
  }

  function navMarkup() {
    return `<nav class="orbit" data-orbit>
      <button class="orbit-btn" data-nav="home">${ICON.svg("home", 20)}<span>Home</span></button>
      <button class="orbit-btn is-active" data-nav="books">${ICON.svg("books", 20)}<span>Books</span></button>
      <button class="orbit-center" data-action="search">${ICON.svg("search", 20)}</button>
      <button class="orbit-btn" data-nav="collections">${ICON.svg("shelves", 20)}<span>Shelves</span></button>
      <button class="orbit-btn" data-nav="listen">${ICON.svg("headphones", 20)}<span>Listen</span></button>
    </nav>`;
  }

  function rebindBooks(root) {
    root.querySelectorAll("[data-book]").forEach((b) => {
      if (b.dataset.bound) return;
      b.dataset.bound = "1";
      b.addEventListener("click", () => App.openPreview(b.dataset.book));
    });
  }

  function wireStatic(root) {
    if (root.dataset.libWired) return;
    root.dataset.libWired = "1";

    const viewBtn = root.querySelector("[data-lib-view]");
    viewBtn.addEventListener("click", () => {
      layout = layout === "shelf" ? "list" : "shelf";
      refreshBody(root);
    });
    root.querySelectorAll("[data-filter]").forEach((b) =>
      b.addEventListener("click", () => {
        filter = b.dataset.filter;
        refreshBody(root);
      })
    );
    root.querySelector("[data-lib-sort]").addEventListener("click", () => {
      const i = SORTS.findIndex((s) => s.id === sort);
      sort = SORTS[(i + 1) % SORTS.length].id;
      refreshBody(root);
    });
    root.querySelectorAll("[data-nav]").forEach((b) => b.addEventListener("click", () => App.nav(b.dataset.nav)));
    root.querySelectorAll("[data-action]").forEach((b) =>
      b.addEventListener("click", (e) => {
        e.stopPropagation();
        App.action(b.dataset.action);
      })
    );
  }

  return { render };
})();
