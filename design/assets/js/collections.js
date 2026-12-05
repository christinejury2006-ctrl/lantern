/* ==========================================================================
   QUIRE — Collections
   Personal shelves, drawn as room architecture rather than folders: each
   collection is an arched niche with the volumes it holds standing inside.
   ========================================================================== */

const Collections = (() => {
  const ART = {
    night:   { top: "#22362e", bot: "#0e1915", fan: ["#cdbfa6", "#8f7c60", "#b7a688", "#5d4d39"] },
    brass:   { top: "#6d5832", bot: "#2a210f", fan: ["#e0c894", "#9c7c48", "#cbb07c", "#6a5330"] },
    ember:   { top: "#6f3523", bot: "#2a150e", fan: ["#e2b48b", "#a3684a", "#c9956c", "#6b3a25"] },
    teal:    { top: "#1f4a4b", bot: "#0b2021", fan: ["#bcd4cc", "#6f9187", "#a7c3ba", "#48665e"] },
    frost:   { top: "#465b65", bot: "#18272c", fan: ["#c9d6da", "#7f939b", "#b2c2c8", "#54666d"] },
    slate:   { top: "#474e54", bot: "#181d20", fan: ["#c6cbce", "#83898d", "#b0b6b9", "#5a6064"] },
    paper:   { top: "#8f8165", bot: "#3a3427", fan: ["#efe4cb", "#bfae8e", "#dccdaf", "#8d7c5e"] },
    mustard: { top: "#7e6527", bot: "#33290c", fan: ["#e8cf8d", "#b09042", "#d4b973", "#7a6129"] },
  };

  function niche(c, i) {
    const art = ART[c.art] || ART.night;
    const shown = c.books.slice(0, 5).map((id) => BOOKS.find((b) => b.id === id)).filter(Boolean);
    const wider = i === 0;
    return `<button class="niche ${wider ? "wide" : ""}" data-collection="${c.id}" style="--n-top:${art.top};--n-bot:${art.bot}">
      <span class="niche-arch"></span>
      <span class="niche-glow"></span>
      <span class="niche-books">
        ${shown
          .map(
            (b, k) => `<i style="--bg:${b.palette.bg};--acc:${b.palette.accent};--h:${78 + ((k * 13) % 22)}%"></i>`
          )
          .join("")}
      </span>
      <span class="niche-board"></span>
      <span class="niche-label">
        <span class="nl-name">${CV.esc(c.name)}</span>
        <span class="nl-count">${c.books.length} vol.</span>
      </span>
    </button>`;
  }

  function render(root) {
    root.innerHTML = `<div class="screen-scroll scroll">
      <div class="page-head">
        <div>
          <span class="eyebrow">Personal shelves</span>
          <h1 class="display l">Collections</h1>
        </div>
        <button class="circle-btn" data-action="new-collection" aria-label="New collection">${ICON.svg("plus", 19)}</button>
      </div>
      <p class="page-lede">Eight shelves, arranged the way the room is arranged — by hour, by mood, and by what you keep returning to.</p>

      <div class="niche-grid">
        ${COLLECTIONS.map(niche).join("")}
      </div>

      <div class="collections-foot">
        <div class="cf-rule"></div>
        <div class="cf-row">
          <span class="eyebrow" style="font-size:8.5px">Smart shelves</span>
          <span class="faint" style="font-size:10px">built from your reading</span>
        </div>
        <div class="smart-rows">
          <button class="smart-row" data-action="filter-reading">
            <span class="sr-ic">${ICON.svg("book", 16)}</span>
            <span class="sr-main"><b>In progress</b><small>Eleven volumes, most recently Parable of the Sower</small></span>
            ${ICON.svg("chevRight", 14)}
          </button>
          <button class="smart-row" data-action="filter-finished">
            <span class="sr-ic">${ICON.svg("check", 16)}</span>
            <span class="sr-main"><b>Finished this year</b><small>Six volumes · 2,140 pages</small></span>
            ${ICON.svg("chevRight", 14)}
          </button>
          <button class="smart-row" data-action="filter-audio">
            <span class="sr-ic">${ICON.svg("headphones", 16)}</span>
            <span class="sr-main"><b>Waiting to be listened to</b><small>Two audiobooks · 21 hours</small></span>
            ${ICON.svg("chevRight", 14)}
          </button>
        </div>
      </div>
      </div>
      ${navMarkup()}
    `;
    App.markNav("collections");
    wire(root);
  }

  function navMarkup() {
    return `<nav class="orbit" data-orbit>
      <button class="orbit-btn" data-nav="home">${ICON.svg("home", 20)}<span>Home</span></button>
      <button class="orbit-btn" data-nav="books">${ICON.svg("books", 20)}<span>Books</span></button>
      <button class="orbit-center" data-action="search">${ICON.svg("search", 20)}</button>
      <button class="orbit-btn is-active" data-nav="collections">${ICON.svg("shelves", 20)}<span>Shelves</span></button>
      <button class="orbit-btn" data-nav="listen">${ICON.svg("headphones", 20)}<span>Listen</span></button>
    </nav>`;
  }

  function wire(root) {
    root.querySelectorAll("[data-collection]").forEach((b) =>
      b.addEventListener("click", () => openDetail(b.dataset.collection))
    );
    root.querySelectorAll("[data-nav]").forEach((b) => b.addEventListener("click", () => App.nav(b.dataset.nav)));
    root.querySelectorAll("[data-action]").forEach((b) =>
      b.addEventListener("click", (e) => {
        e.stopPropagation();
        if (b.dataset.action === "new-collection") App.toast("Name your shelf");
        else App.nav("books");
      })
    );
  }

  function openDetail(id) {
    const c = COLLECTIONS.find((x) => x.id === id);
    if (!c) return;
    const books = c.books.map((bookId) => BOOKS.find((b) => b.id === bookId)).filter(Boolean);
    const overlay = document.querySelector('[data-overlay="preview"]');
    overlay.classList.add("is-open");
    overlay.innerHTML = `
      <div class="collection-sheet glass-strong">
        <div class="cs-head">
          <button class="circle-btn" data-close-collection aria-label="Close">${ICON.svg("close", 18)}</button>
          <span class="eyebrow">Collection</span>
          <button class="circle-btn" aria-label="Edit shelf">${ICON.svg("pen", 17)}</button>
        </div>
        <div class="cs-title">
          <h1 class="display l">${CV.esc(c.name)}</h1>
          <p class="muted ui-s" style="margin:6px 0 0">${CV.esc(c.note)} · ${books.length} volumes</p>
        </div>
        <div class="cs-rail">
          ${books
            .map(
              (b) => `<button class="cs-book" data-book="${b.id}">
                <span class="cs-cover">${CV.cover(b)}</span>
                <span class="cs-name">${CV.esc(b.title)}</span>
                <span class="cs-author">${CV.esc(b.author)}</span>
              </button>`
            )
            .join("")}
        </div>
      </div>`;
    overlay.querySelector("[data-close-collection]").onclick = () => overlay.classList.remove("is-open");
    overlay.querySelectorAll("[data-book]").forEach((b) =>
      b.addEventListener("click", () => {
        overlay.classList.remove("is-open");
        App.openPreview(b.dataset.book);
      })
    );
  }

  return { render, openDetail };
})();
