/* ==========================================================================
   QUIRE — the reading room
   A single column on paper. Turn a page and the leaf lifts, rolls and falls
   with a cast shadow. Type scales in four steps; the light has five papers.
   ========================================================================== */

const Reader = (() => {
  const STEPS = [17, 19, 21.5, 24];
  const LEAD = [1.62, 1.7, 1.78, 1.86];
  const PAPERS = [
    { id: "ivory", name: "Ivory" },
    { id: "bone", name: "Bone" },
    { id: "sepia", name: "Sepia" },
    { id: "graphite", name: "Graphite" },
    { id: "night", name: "Night" },
  ];
  const FONTS = [
    { id: "newsreader", name: "Newsreader", stack: '"Newsreader", Georgia, serif' },
    { id: "fraunces", name: "Fraunces", stack: '"Fraunces", Georgia, serif' },
    { id: "georgia", name: "Georgia", stack: 'Georgia, "Times New Roman", serif' },
  ];

  let state = {
    book: "pride",
    step: 1,
    paper: "ivory",
    font: "newsreader",
    page: 1,
    pages: 3,
    chrome: false,
    mode: "paginated",
  };

  // a chapter, split into pages at layout time
  const CHAPTERS = [
    {
      title: "The Shelf",
      number: "One",
      paras: [
        "The library had no catalogue, only weather. A thin rain had been falling since morning, and the room smelled of it — wet stone, wool, and the particular dust of paper that has been handled often but never in a hurry. Amara set down her bag and stood a moment in the doorway, the way one does in a room that has been waiting.",
        "There were forty-five volumes on the shelves that evening, and she knew every spine by its wear. The Austen at eye level, its cloth faded to the colour of an old brick. The Odyssey in the tall teal jacket that leaned, always, no matter how squarely it was set down. A slim cream book with nothing on it but a name and a mark, which she had bought on a cold afternoon and not yet opened.",
        "“You are late,” said the room, in the way rooms do.",
        "She had been working. Or she had been sitting in front of work, which is not quite the same, watching the change from afternoon to evening happen on the far wall. There is a particular hour in the day when the light leaves the desk and goes to the shelves instead, and she liked to be present for it.",
        "The shelf itself was old and had been built by someone who thought a book should be held, not filed. It curved — not much, only enough — so that every volume showed a sliver of its neighbours and no cover was ever fully face-on. It had a single brass lamp above it, and the lamp had a shade shaped like a shallow bowl. When she read at night she turned it low, so that the room went dark at the edges and the pages stayed bright.",
        "She chose the cream book. It was short; the note had said under two hundred pages, which is its own kind of kindness. She took it down, and the shelf let out the small sound shelves make, and the rain went on with what it was doing.",
      ],
    },
    {
      title: "A Small Room in Winter",
      number: "Two",
      paras: [
        "At eleven o'clock the house was reduced to three sounds: the clock in the hall, the radiator, and the page. She had been in the chair for an hour and had read perhaps forty pages. It was not a fast book. It was the kind of book that sat with you a moment after each paragraph, as though to make sure you had understood the arrangement of the furniture.",
        "The chapter was about a man who kept a coal business in a town where everyone knew what everyone else had chosen not to notice. Keegan wrote it plainly. There were no tricks anywhere in the prose, and yet by the end of the second page you felt that something was being carried up a hill and that it would be very heavy by the top.",
        "She turned the page. The paper was good paper — the kind that shows the shadow of the next leaf without showing the words. In the low lamp it looked the colour of milk left out overnight.",
        "Outside, a car went past and then did not become anything else. She had that rare sensation of being entirely inside a sentence, which is not the same as being absorbed. Absorbed means you have disappeared. Being inside a sentence means you are more present in it than in the room.",
        "There is a reason people say they are lost in a book. The geography is real. You can look up and be surprised by your own hands.",
      ],
    },
  ];

  const byId = (id) => BOOKS.find((b) => b.id === id);

  function host() {
    return document.querySelector("[data-reader-host]");
  }

  function skeleton() {
    return `<div class="scene scene-reader" data-scene="reader">
      <div class="reader-paper" data-r-paper>
        <div class="reader-chrome" data-r-chrome>
          <div class="rc-top">
            <button class="circle-btn" data-r-close aria-label="Back to library">${ICON.svg("arrowLeft", 19)}</button>
            <div class="rc-title">
              <span class="eyebrow" style="font-size:8.5px" data-r-booktitle>Pride and Prejudice</span>
              <span class="rc-chapter" data-r-chapter>Chapter Seventeen</span>
            </div>
            <button class="circle-btn" data-r-more aria-label="Reading settings">${ICON.svg("sliders", 19)}</button>
          </div>
        </div>

        <div class="reader-viewport" data-r-viewport>
          <div class="reader-page" data-r-page></div>
          <div class="leaf" data-r-leaf><div class="leaf-front" data-r-leaf-front></div><div class="leaf-back"></div></div>
        </div>

        <div class="reader-foot" data-r-foot>
          <span class="rf-pageno" data-r-pageno>1</span>
          <div class="rf-track" data-r-track>
            <i data-r-track-fill></i>
            <b data-r-track-bead></b>
          </div>
          <span class="rf-pageno rf-total" data-r-total>3</span>
        </div>

        <div class="reader-tap left" data-r-prev aria-label="Previous page"></div>
        <div class="reader-tap right" data-r-next aria-label="Next page"></div>
        <div class="reader-toast" data-r-hint>Tap the edges to turn · tap the centre for tools</div>
        <div class="reader-centre" data-r-centre></div>
      </div>

      <div class="reader-sheet glass-strong" data-r-sheet>
        <div class="grab"></div>
        <div class="rs-section">
          <span class="eyebrow" style="font-size:8.5px">Type size & leading</span>
          <div class="rs-scale" data-r-scale>
            <button data-size="0" aria-label="Small type">A</button>
            <button data-size="1" aria-label="Regular type">A</button>
            <button data-size="2" aria-label="Large type">A</button>
            <button data-size="3" aria-label="Extra large type">A</button>
          </div>
        </div>
        <div class="rs-section">
          <span class="eyebrow" style="font-size:8.5px">The paper</span>
          <div class="rs-papers" data-r-papers>
            ${PAPERS.map((p) => `<button data-paper="${p.id}" aria-label="${p.name}"><span class="swatch" data-swatch="${p.id}"></span><span>${p.name}</span></button>`).join("")}
          </div>
        </div>
        <div class="rs-section">
          <span class="eyebrow" style="font-size:8.5px">The face</span>
          <div class="rs-fonts" data-r-fonts>
            ${FONTS.map((f) => `<button data-font="${f.id}" style="font-family:${f.stack}">${f.name}</button>`).join("")}
          </div>
        </div>
        <div class="rs-actions">
          <button class="btn btn-ghost" data-r-bookmark>${ICON.svg("bookmark", 16)} Bookmark</button>
          <button class="btn btn-ghost" data-r-note>${ICON.svg("pen", 16)} Add a note</button>
          <button class="btn btn-ghost" data-r-hide>${ICON.svg("eye", 16)} Hide tools</button>
        </div>
      </div>
    </div>`;
  }

  function paginate() {
    const page = host().querySelector("[data-r-page]");
    const box = host().querySelector("[data-r-viewport]");
    const h = box.clientHeight - 54;
    const measure = document.createElement("div");
    measure.className = "rp-body";
    page.innerHTML = "";
    page.appendChild(measure);
    measure.style.fontSize = STEPS[state.step] + "px";
    measure.style.lineHeight = LEAD[state.step];

    const pages = [];
    let current = null;

    const newPage = (chapter, first) => ({ chapter, first, parts: [] });
    const renderMeasure = (cur, extra) => {
      measure.innerHTML = "";
      if (cur.first) {
        const head = document.createElement("div");
        head.className = "rp-opening";
        head.innerHTML = `<span class="rp-ch">Chapter ${cur.chapter.number}</span><h1>${cur.chapter.title}</h1>`;
        measure.appendChild(head);
      }
      cur.parts.forEach((t) => { const p = document.createElement("p"); p.textContent = t; measure.appendChild(p); });
      if (extra) { const p = document.createElement("p"); p.textContent = extra; measure.appendChild(p); }
      return measure.scrollHeight;
    };

    for (const chapter of CHAPTERS) {
      current = newPage(chapter, true);
      let carry = null;
      for (const para of chapter.paras) {
        let remaining = para;
        while (remaining) {
          const fits = renderMeasure(current, remaining) <= h;
          if (fits) {
            if (carry) current.parts.push(carry);
            carry = null;
            current.parts.push(remaining);
            remaining = "";
            continue;
          }
          // binary-search the longest prefix that fits
          const words = remaining.split(" ");
          const base = carry ? current.parts.concat([carry]) : current.parts.slice();
          let lo = 1, hi = words.length, best = 0;
          while (lo <= hi) {
            const mid = (lo + hi) >> 1;
            const probe = { chapter, first: current.first, parts: base };
            if (renderMeasure(probe, words.slice(0, mid).join(" ")) <= h) { best = mid; lo = mid + 1; } else hi = mid - 1;
          }
          if (best === 0) {
            pages.push(current);
            current = newPage(chapter, false);
            continue;
          }
          const take = words.slice(0, best).join(" ");
          current.parts = base.concat([take]);
          pages.push(current);
          current = newPage(chapter, false);
          remaining = words.slice(best).join(" ");
          carry = null;
        }
      }
      if (current.parts.length) pages.push(current);
    }
    measure.remove();
    return pages.length ? pages : [newPage(CHAPTERS[0], true)];
  }

  function renderPage() {
    const h = host();
    const page = h.querySelector("[data-r-page]");
    const paged = state.pagesData[state.page - 1];
    const opening = paged.first;
    page.innerHTML = `
      ${opening ? `<div class="rp-opening"><span class="rp-ch">Chapter ${paged.chapter.number}</span><h1>${paged.chapter.title}</h1></div>` : ""}
      ${paged.parts.map((t) => `<p>${CV.esc(t)}</p>`).join("")}
      <div class="rp-folio">${state.page}</div>
      ${state.page === 2 ? `<span class="rp-mark" style="top:40%"></span><span class="rp-mark-note" style="top:41%">note</span>` : ""}
      ${state.page === 3 ? `<span class="rp-mark" style="top:64%"></span>` : ""}
    `;
    page.classList.toggle("has-opening", opening);
    page.style.fontSize = STEPS[state.step] + "px";
    page.style.lineHeight = LEAD[state.step];
    h.querySelector("[data-r-pageno]").textContent = state.page;
    h.querySelector("[data-r-total]").textContent = state.pagesData.length;
    const pct = (state.page / state.pagesData.length) * 100;
    h.querySelector("[data-r-track-fill]").style.width = pct + "%";
    h.querySelector("[data-r-track-bead]").style.left = pct + "%";
    h.querySelector("[data-r-chapter]").textContent = `Chapter ${paged.chapter.number} · ${paged.chapter.title}`;
    h.querySelector("[data-r-booktitle]").textContent = state.bookTitle || h.querySelector("[data-r-booktitle]").textContent;
  }

  function relayout() {
    state.pagesData = paginate();
    state.pages = state.pagesData.length;
    if (state.page > state.pages) state.page = state.pages;
    renderPage();
  }

  const TURN = 760;

  function turn(dir, dirSign) {
    const h = host();
    if (state.turning) return;
    const target = state.page + dir;
    if (target < 1 || target > state.pagesData.length) {
      h.querySelector("[data-r-page]").animate(
        [{ transform: "translateX(0)" }, { transform: `translateX(${dir * -8}px)` }, { transform: "translateX(0)" }],
        { duration: 260, easing: "ease-out" }
      );
      return;
    }
    state.turning = true;
    const page = h.querySelector("[data-r-page]");
    const leaf = h.querySelector("[data-r-leaf]");
    const front = h.querySelector("[data-r-leaf-front]");

    // capture the current page as the leaf's face
    front.innerHTML = page.innerHTML;
    front.classList.toggle("has-opening", state.pagesData[state.page - 1].first);
    front.style.fontSize = STEPS[state.step] + "px";
    front.style.lineHeight = LEAD[state.step];

    leaf.classList.remove("turn-fwd", "turn-back");
    void leaf.offsetWidth;
    leaf.classList.add(dir > 0 ? "turn-fwd" : "turn-back");
    // the new page sits under the leaf
    state.page = target;
    page.style.visibility = "hidden";
    renderPage();
    page.style.visibility = "visible";
    page.animate([{ opacity: 0.001 }, { opacity: 1 }], { duration: TURN, easing: "cubic-bezier(.4,0,.4,1)" });

    setTimeout(() => {
      leaf.classList.remove("turn-fwd", "turn-back");
      front.innerHTML = "";
      state.turning = false;
    }, TURN);
  }

  function open(id) {
    state.book = id;
    const h = host();
    if (!h.querySelector('[data-scene="reader"]')) {
      h.insertAdjacentHTML("beforeend", skeleton());
      h.querySelector("[data-r-paper]").dataset.paper = state.paper;
    }
    state.page = 1;
    state.chapter = 0;
    const b = byId(id);
    const root = h.querySelector('[data-scene="reader"]');
    state.bookTitle = b.title;
    root.querySelector("[data-r-booktitle]").textContent = `${b.title}`;
    root.querySelector("[data-r-paper]").dataset.paper = state.paper;
    root.querySelector("[data-r-chrome]").classList.remove("is-on");
    root.classList.add("is-active");
    App.view("reader");
    App.setOrbitsVisible(false);
    requestAnimationFrame(() => {
      relayout();
      wire(root);
      root.querySelector("[data-r-hint]")?.classList.add("is-on");
      setTimeout(() => root.querySelector("[data-r-hint]")?.classList.remove("is-on"), 2600);
    });
  }

  function close() {
    const root = document.querySelector('[data-scene="reader"]');
    root?.classList.remove("is-active");
    root?.querySelector("[data-r-sheet]")?.classList.remove("is-open");
    App.setOrbitsVisible(true);
    App.view(App.state.scene);
  }

  function wire(root) {
    if (root.dataset.wired) return;
    root.dataset.wired = "1";

    root.querySelector("[data-r-close]").onclick = close;
    root.querySelector("[data-r-centre]").onclick = () => {
      const chrome = root.querySelector("[data-r-chrome]");
      const foot = root.querySelector("[data-r-foot]");
      const sheet = root.querySelector("[data-r-sheet]");
      chrome.classList.toggle("is-on");
      foot.classList.toggle("is-dim");
      sheet.classList.remove("is-open");
    };
    root.querySelector("[data-r-more]").onclick = (e) => {
      e.stopPropagation();
      root.querySelector("[data-r-sheet]").classList.toggle("is-open");
    };
    root.querySelector("[data-r-next]").onclick = () => turn(1, 1);
    root.querySelector("[data-r-prev]").onclick = () => turn(-1, -1);

    root.querySelectorAll("[data-size]").forEach((b) => {
      b.onclick = () => {
        state.step = parseInt(b.dataset.size, 10);
        root.querySelectorAll("[data-size]").forEach((x) => x.classList.toggle("on", x === b));
        relayout();
      };
    });
    root.querySelectorAll("[data-paper]").forEach((b) => {
      b.onclick = () => {
        state.paper = b.dataset.paper;
        root.querySelector("[data-r-paper]").dataset.paper = state.paper;
        root.querySelectorAll("[data-paper]").forEach((x) => x.classList.toggle("on", x === b));
      };
    });
    root.querySelectorAll("[data-font]").forEach((b) => {
      b.onclick = () => {
        state.font = b.dataset.font;
        const f = FONTS.find((x) => x.id === state.font);
        root.querySelector("[data-r-page]").style.fontFamily = f.stack;
        root.querySelectorAll("[data-font]").forEach((x) => x.classList.toggle("on", x === b));
        relayout();
      };
    });
    root.querySelector("[data-r-bookmark]").onclick = () => App.toast(`Bookmarked page ${state.page}`);
    root.querySelector("[data-r-note]").onclick = () => App.toast("Note added to this page");
    root.querySelector("[data-r-hide]").onclick = () => root.querySelector("[data-r-sheet]").classList.remove("is-open");

    // settle defaults
    root.querySelector('[data-size="1"]').classList.add("on");
    root.querySelector('[data-paper="ivory"]').classList.add("on");
    root.querySelector('[data-font="newsreader"]').classList.add("on");

    // swipe
    let sx = null;
    const vp = root.querySelector("[data-r-viewport]");
    vp.addEventListener("pointerdown", (e) => (sx = e.clientX));
    vp.addEventListener("pointerup", (e) => {
      if (sx == null) return;
      const dx = e.clientX - sx;
      sx = null;
      if (Math.abs(dx) > 46) turn(dx < 0 ? 1 : -1, dx < 0 ? 1 : -1);
    });
  }

  return { open, close, skeleton, wire: () => {} };
})();
