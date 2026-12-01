/* ==========================================================================
   QUIRE — shell: scenes, navigation, theme, global actions
   ========================================================================== */

const App = (() => {
  const state = {
    scene: "home",
    theme: "dusk",
    stack: [],
  };

  const root = () => document.getElementById("device");

  function setOrbitsVisible(on) {
    document.querySelectorAll(".scene > .orbit").forEach((nav) => nav.classList.toggle("hidden", !on));
  }

  function markNav(name) {
    document.querySelectorAll("[data-nav]").forEach((b) => {
      b.classList.toggle("is-active", b.dataset.nav === name);
    });
  }

  function show(name) {
    const scenes = document.querySelectorAll(".scene");
    scenes.forEach((s) => {
      const on = s.dataset.scene === name;
      s.classList.toggle("is-active", on);
      if (on) {
        const sc = s.querySelector(".scroll");
        if (sc && name !== "reader") sc.scrollTop = 0;
      }
    });
    state.scene = name;
    setOrbitsVisible(true);
  }

  function view(name) {
    // name of the "front" surface: home, books, ..., preview, reader, player
    root().dataset.view = name;
  }

  function nav(name) {
    if (name === state.scene) { view(name); return; }
    const renderers = {
      home: (el) => Home.render(el),
      books: (el) => Library.render(el),
      collections: (el) => Collections.render(el),
      listen: (el) => Audiobooks.render(el),
      discover: (el) => Discover.render(el),
      desk: (el) => Desk.render(el),
    };
    const el = document.querySelector(`.scene[data-scene="${name}"]`);
    // scenes keep their state between visits; only build one the first time
    if (el && renderers[name] && !el.dataset.rendered) {
      el.dataset.rendered = "1";
      renderers[name](el);
    }
    show(name);
    view(name);
    markNav(name);
    // close any front overlay that would otherwise sit on top
    document.querySelectorAll(".overlay.is-open").forEach((o) => o.classList.remove("is-open"));
  }

  function action(name, el) {
    switch (name) {
      case "theme": {
        state.theme = state.theme === "dusk" ? "daylight" : "dusk";
        document.documentElement.dataset.theme = state.theme;
        const icon = document.querySelector("[data-theme-icon]");
        if (icon) icon.innerHTML = state.theme === "dusk" ? ICON.svg("sun", 19) : ICON.svg("moon", 19);
        break;
      }
      case "search":
        Search.open();
        break;
      case "open-books":
        nav("books");
        break;
      case "collections":
        nav("collections");
        break;
      case "audiobooks":
      case "listen":
        nav("listen");
        break;
      case "discover":
        nav("discover");
        break;
      case "desk":
        nav("desk");
        break;
      case "notifications":
        Notifications.open();
        break;
      case "settings":
        Settings.open();
        break;
    }
  }

  function openPreview(id) {
    Preview.open(id);
  }

  function openCollection(id) {
    Collections.openDetail(id);
  }

  function toast(msg) {
    const t = document.querySelector("[data-toast]");
    if (!t) return;
    t.textContent = msg;
    t.classList.add("is-on");
    clearTimeout(toast._t);
    toast._t = setTimeout(() => t.classList.remove("is-on"), 2200);
  }

  function init() {
    const dev = root();
    dev.innerHTML = `
      <div class="app" data-theme-holder>
        <div class="statusbar" aria-hidden="true">
          <span class="count">9:41</span>
          <span class="sb-right">
            <span class="sb-icons">
              <svg width="17" height="11" viewBox="0 0 17 11" fill="currentColor"><rect x="0" y="7" width="3" height="4" rx="1"/><rect x="4.5" y="5" width="3" height="6" rx="1"/><rect x="9" y="2.5" width="3" height="8.5" rx="1"/><rect x="13.5" y="0" width="3" height="11" rx="1"/></svg>
              <svg width="15" height="11" viewBox="0 0 15 11" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"><path d="M1.2 3.6a9 9 0 0 1 12.6 0"/><path d="M3.6 6.4a5.5 5.5 0 0 1 7.8 0"/><circle cx="7.5" cy="9.3" r="1.1" fill="currentColor" stroke="none"/></svg>
              <svg width="24" height="11" viewBox="0 0 24 11" fill="none"><rect x="0.6" y="0.6" width="20" height="9.8" rx="2.6" stroke="currentColor" opacity="0.5"/><rect x="2.2" y="2.2" width="15" height="6.6" rx="1.4" fill="currentColor"/><path d="M22.4 3.6v3.8a2 2 0 0 0 0-3.8Z" fill="currentColor" opacity="0.5"/></svg>
            </span>
          </span>
        </div>
        <section class="scene" data-scene="home"></section>
        <section class="scene" data-scene="books"></section>
        <section class="scene" data-scene="collections"></section>
        <section class="scene" data-scene="listen"></section>
        <section class="scene" data-scene="discover"></section>
        <section class="scene" data-scene="desk"></section>
        <div class="scene-host" data-reader-host></div>
        <div class="overlay" data-overlay="preview"></div>
        <div class="overlay" data-overlay="search"></div>
        <div class="overlay" data-overlay="notifications"></div>
        <div class="overlay" data-overlay="settings"></div>
      </div>
    `;
    document.documentElement.dataset.theme = state.theme;
    show("home");
    const prime = (name, fn) => {
      const el = document.querySelector(`.scene[data-scene="${name}"]`);
      if (!el) return;
      fn(el);
      el.dataset.rendered = "1";
    };
    prime("home", Home.render);
    // prime the other scenes quietly
    prime("books", Library.render);
    prime("collections", Collections.render);
    prime("listen", Audiobooks.render);
    prime("discover", Discover.render);
    prime("desk", Desk.render);
    show("home");
    Preview.wire();
    document.body.insertAdjacentHTML("afterbegin", CV.defs());
    wireKeyboard();
    watchScroll();
    applyDeepLink();
  }

  // the fixed hour/status strip fades as the room scrolls under it
  function watchScroll() {
    const dev = document.querySelector(".device");
    if (!dev) return;
    const onScroll = (sc) => {
      const active = sc.closest(".scene.is-active");
      dev.dataset.scrolled = active && sc.scrollTop > 12 ? "1" : "0";
    };
    dev.addEventListener("scroll", (e) => { if (e.target.classList?.contains("scroll")) onScroll(e.target); }, true);
  }

  function applyDeepLink() {
    // ?view=books|collections|listen|discover|desk&book=pride&screen=reader|player|search|settings|notifications&light=day
    const q = new URLSearchParams(location.search);
    if (q.get("light") === "day") {
      state.theme = "daylight";
      document.documentElement.dataset.theme = "daylight";
    }
    const v = q.get("view");
    if (v && v !== "home") nav(v);
    const book = q.get("book");
    const screen = q.get("screen");
    if (book && screen === "reader") Reader.open(book);
    else if (book && screen === "player") Player.open(book);
    else if (book) Preview.open(book);
    if (screen === "search") Search.open();
    if (screen === "settings") Settings.open();
    if (screen === "notifications") Notifications.open();
    if (q.get("scroll")) {
      const sc = document.querySelector('.scene.is-active .scroll');
      if (sc) sc.scrollTop = parseInt(q.get("scroll"), 10) || 0;
    }
    if (q.get("readerchrome") === "1") {
      document.querySelector("[data-r-chrome]")?.classList.add("is-on");
    }
  }

  function wireKeyboard() {
    document.addEventListener("keydown", (e) => {
      if (e.key === "Escape") {
        document.querySelectorAll(".overlay.is-open").forEach((o) => o.classList.remove("is-open"));
      }
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "k") {
        e.preventDefault();
        Search.open();
      }
    });
  }

  return { init, nav, action, openPreview, openCollection, toast, markNav, show, state, setOrbitsVisible, view };
})();

window.addEventListener("DOMContentLoaded", App.init);
