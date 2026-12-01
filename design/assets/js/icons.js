/* ==========================================================================
   QUIRE — icons
   One family: 1.5px strokes, rounded terminals, no fills except where the
   form needs weight (audio, play). Drawn on a 24 grid.
   ========================================================================== */
const ICON = (() => {
  const P = {
    home: '<path d="M4 10.5 12 4l8 6.5V19a1.5 1.5 0 0 1-1.5 1.5h-4v-6h-5v6h-4A1.5 1.5 0 0 1 4 19Z"/>',
    books: '<path d="M5 4.5h3.2v15H5a1 1 0 0 1-1-1v-13a1 1 0 0 1 1-1Z"/><path d="M8.2 4.5h3.6v15H8.2z"/><path d="m12.6 5.6 3.3-.9a1 1 0 0 1 1.2.7l3.2 12.2a1 1 0 0 1-.7 1.2l-3.3.9a1 1 0 0 1-1.2-.7L12 6.8a1 1 0 0 1 .6-1.2Z"/>',
    shelves: '<path d="M3.5 6h17M3.5 12h17M3.5 18h17"/><path d="M6.5 3.6v4.8M10.5 3.6v4.8M9 9.6v4.8M14 9.6v4.8M17.5 15.6v4.8M13 15.6v4.8"/>',
    headphones: '<path d="M4.5 15v-3a7.5 7.5 0 0 1 15 0v3"/><path d="M4.5 14.5a2 2 0 0 1 2 2v1.5a2 2 0 0 1-2 2h-.5v-5.5ZM19.5 14.5a2 2 0 0 0-2 2v1.5a2 2 0 0 0 2 2h.5v-5.5Z"/>',
    compass: '<circle cx="12" cy="12" r="8.5"/><path d="m15 9-1.7 4.3L9 15l1.7-4.3Z"/>',
    desk: '<path d="M3.5 9.5h17V19h-17z"/><path d="M3.5 9.5 6 4.5h12l2.5 5"/><path d="M9 13.5h6"/>',
    search: '<circle cx="10.8" cy="10.8" r="6.3"/><path d="m15.5 15.5 4 4"/>',
    bell: '<path d="M6 10a6 6 0 0 1 12 0c0 4 1.5 5.5 1.5 5.5h-15S6 14 6 10Z"/><path d="M10 18.5a2 2 0 0 0 4 0"/>',
    sliders: '<path d="M4 7.5h9M17 7.5h3M4 16.5h4M12 16.5h8"/><circle cx="15" cy="7.5" r="2"/><circle cx="10" cy="16.5" r="2"/>',
    book: '<path d="M4 5.5A1.5 1.5 0 0 1 5.5 4H10a2.5 2.5 0 0 1 2 2.3V20a2 2 0 0 0-1.5-1.5H5.5A1.5 1.5 0 0 1 4 17Z"/><path d="M20 5.5A1.5 1.5 0 0 0 18.5 4H14a2.5 2.5 0 0 0-2 2.3V20a2 2 0 0 1 1.5-1.5h5A1.5 1.5 0 0 0 20 17Z"/>',
    play: '<path d="M8 5.8v12.4L18.5 12 8 5.8Z" fill="currentColor" stroke="none"/>',
    pause: '<rect x="7" y="5.5" width="3.6" height="13" rx="1" fill="currentColor" stroke="none"/><rect x="13.4" y="5.5" width="3.6" height="13" rx="1" fill="currentColor" stroke="none"/>',
    arrowLeft: '<path d="M15 5.5 8.5 12l6.5 6.5"/>',
    arrowRight: '<path d="M9 5.5 15.5 12 9 18.5"/>',
    chevDown: '<path d="m6.5 9.5 5.5 5 5.5-5"/>',
    chevRight: '<path d="m9.5 6.5 5 5.5-5 5.5"/>',
    close: '<path d="m6.5 6.5 11 11M17.5 6.5l-11 11"/>',
    bookmark: '<path d="M7 4.5h10V20l-5-3.5L7 20Z"/>',
    bookmarkFill: '<path d="M7 4.5h10V20l-5-3.5L7 20Z" fill="currentColor"/>',
    note: '<path d="M5 5.5h14v9l-4.5 5H5Z"/><path d="M14.5 19.5V14H19"/>',
    pen: '<path d="M4 20l1-4.5L15.5 5a2 2 0 0 1 2.8 0l.7.7a2 2 0 0 1 0 2.8L8.5 19Z"/><path d="M13.5 7.5 17 11"/>',
    textSize: '<path d="M3.5 19 9 5h1.5L16 19M5.8 14.5h7.4"/><path d="M15 19l3.5-9 3.5 9M16.4 16h4.2"/>',
    moon: '<path d="M19 14.5A7.5 7.5 0 0 1 9.5 5a7.5 7.5 0 1 0 9.5 9.5Z"/>',
    sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2.8v2M12 19.2v2M2.8 12h2M19.2 12h2M5.5 5.5l1.4 1.4M17.1 17.1l1.4 1.4M18.5 5.5l-1.4 1.4M6.9 17.1l-1.4 1.4"/>',
    more: '<circle cx="5.5" cy="12" r="1.3" fill="currentColor" stroke="none"/><circle cx="12" cy="12" r="1.3" fill="currentColor" stroke="none"/><circle cx="18.5" cy="12" r="1.3" fill="currentColor" stroke="none"/>',
    list: '<path d="M9 6.5h11M9 12h11M9 17.5h11"/><circle cx="4.8" cy="6.5" r="1" fill="currentColor" stroke="none"/><circle cx="4.8" cy="12" r="1" fill="currentColor" stroke="none"/><circle cx="4.8" cy="17.5" r="1" fill="currentColor" stroke="none"/>',
    grid: '<rect x="4" y="4" width="6.5" height="6.5" rx="1.6"/><rect x="13.5" y="4" width="6.5" height="6.5" rx="1.6"/><rect x="4" y="13.5" width="6.5" height="6.5" rx="1.6"/><rect x="13.5" y="13.5" width="6.5" height="6.5" rx="1.6"/>',
    clock: '<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 1.8"/>',
    sparkle: '<path d="M12 3.5c.5 4.2 2.3 6 6.5 6.5-4.2.5-6 2.3-6.5 6.5-.5-4.2-2.3-6-6.5-6.5 4.2-.5 6-2.3 6.5-6.5Z"/><path d="M18.5 16.5c.2 1.6.9 2.3 2.5 2.5-1.6.2-2.3.9-2.5 2.5-.2-1.6-.9-2.3-2.5-2.5 1.6-.2 2.3-.9 2.5-2.5Z"/>',
    filter: '<path d="M4 6.5h16M7 12h10M10 17.5h4"/>',
    sort: '<path d="M7 4.5v15M4 16.5l3 3 3-3"/><path d="M14 6.5h6M14 11h4.5M14 15.5h3"/>',
    check: '<path d="m5.5 12.5 4 4L18.5 7"/>',
    trash: '<path d="M5 7h14M9.5 7V4.5h5V7M6.5 7l1 12.5h9L17.5 7"/><path d="M10.5 10.5v6M13.5 10.5v6"/>',
    folder: '<path d="M4 6.5A1.5 1.5 0 0 1 5.5 5h3.8l2 2.5h7.2A1.5 1.5 0 0 1 20 9v9a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 18Z"/>',
    share: '<path d="M12 15V4M8.5 7.5 12 4l3.5 3.5"/><path d="M5 13v6.5h14V13"/>',
    download: '<path d="M12 4v11M8.5 11.5 12 15l3.5-3.5"/><path d="M5 17v2.5h14V17"/>',
    wifiOff: '<path d="M4 9a12 12 0 0 1 16 0M7 12.5a8 8 0 0 1 10 0M9.8 16a4 4 0 0 1 4.4 0"/><circle cx="12" cy="19.5" r="1.2" fill="currentColor" stroke="none"/><path d="m4 4 16 16" opacity="0.55"/>',
    skipBack: '<path d="M6 5v14" /><path d="M19 5.5 9.5 12 19 18.5Z"/>',
    skipFwd: '<path d="M18 5v14"/><path d="M5 5.5 14.5 12 5 18.5Z"/>',
    rewind: '<path d="M4 12a8 8 0 1 0 2.5-5.8"/><path d="M4 5.5V10h4.5"/>',
    next: '<path d="M4 12h15M14.5 7.5 19 12l-4.5 4.5"/>',
    prev: '<path d="M20 12H5M9.5 7.5 5 12l4.5 4.5"/>',
    chapter: '<path d="M5 5.5h14M5 9.5h14M5 13.5h9"/><path d="M5 18.5h14" opacity="0.45"/>',
    speed: '<path d="M4.5 17a8.5 8.5 0 1 1 15 0"/><path d="m12 12 4-3"/><circle cx="12" cy="13" r="1.4" fill="currentColor" stroke="none"/>',
    timer: '<circle cx="12" cy="13.5" r="7"/><path d="M12 10v3.5l2 1.2M9.5 3h5"/>',
    lib: '<path d="M4 5.5 8.5 4l8 3.4L20 19l-4.5 1.5ZM4 5.5 12 19l3.5 1.5"/><path d="M4 5.5 12 19"/>',
    lift: '<path d="M12 4v16M12 4 7 9M12 4l5 5"/>',
    quote: '<path d="M9.5 7.5C7 8.5 6 10.5 6 13v3.5h4.5V12H8.4c0-1.6.5-2.6 1.9-3.3ZM18 7.5c-2.5 1-3.5 3-3.5 5.5v3.5H19V12h-2.1c0-1.6.5-2.6 1.9-3.3Z"/>',
    user: '<circle cx="12" cy="8.5" r="3.8"/><path d="M4.5 20c1.2-3.6 4-5.4 7.5-5.4s6.3 1.8 7.5 5.4"/>',
    settings: '<circle cx="12" cy="12" r="3"/><path d="M12 3.5v2.2M12 18.3v2.2M20.5 12h-2.2M5.7 12H3.5M18 6l-1.6 1.6M7.6 16.4 6 18M18 18l-1.6-1.6M7.6 7.6 6 6"/>',
    lock: '<rect x="5.5" y="10.5" width="13" height="9.5" rx="2"/><path d="M8.5 10.5V8a3.5 3.5 0 0 1 7 0v2.5"/>',
    cloud: '<path d="M7 18.5a4 4 0 0 1-.4-8 5.5 5.5 0 0 1 10.6-1.2A3.9 3.9 0 0 1 17 18.5Z"/>',
    eye: '<path d="M2.8 12S6.2 6 12 6s9.2 6 9.2 6-3.4 6-9.2 6-9.2-6-9.2-6Z"/><circle cx="12" cy="12" r="2.8"/>',
    hibernate: '<path d="M8 20V4M16 20V4M8 4h8M8 20h8"/><path d="M10 13.2c.4-.7 1.1-1.2 2-1.2s1.6.5 2 1.2"/>',
    lamp: '<path d="M6 9.5 8.5 4h7L18 9.5Z"/><path d="M12 9.5V18M8.5 20h7"/>',
    plus: '<path d="M12 5v14M5 12h14"/>',
  };

  const svg = (name, size = 24, extra = "") =>
    `<svg viewBox="0 0 24 24" width="${size}" height="${size}" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" ${extra}>${P[name] || ""}</svg>`;

  // filled variant for a few symbols
  const solid = (name, size = 24) =>
    `<svg viewBox="0 0 24 24" width="${size}" height="${size}" fill="currentColor" stroke="none" aria-hidden="true">${P[name] || ""}</svg>`;

  return { svg, solid, paths: P };
})();
