# QUIRE
### Design specification — a private digital library for Android

> *A beautifully designed personal library that happens to be digital.*

**Version 1.0 · concept artefact**
Companion to the interactive prototype: `design/index.html`
Screen set: `design/showcase/img/` · component kit: `design/components.html`

---

## 1. The idea

Quire is not a reading app with a library attached, and it is not a file manager
that happens to open books. It is a **private reading room**, and the software is
one of its fittings — as considered as the shelves, the lamp, and the brass plate
on the spine of a drawer.

The name comes from the bookbinder's unit: a *quire* is a gathering of folded
sheets. Quire is a gathering, not a catalogue.

Three commitments define the product:

| Commitment | What it means in practice |
| --- | --- |
| **The shelf is the interface.** | Home is not a dashboard of widgets. It is a place: an alcove, a lamp, a board, books you can actually turn through. Everything else lives *below* the shelf, in quieter registers. |
| **Chrome stays neutral; books supply the colour.** | The room is built from green joinery, dark stone, aged brass and bone paper. It never competes with a jacket. A loud cover is *the* colour event on screen. |
| **Reading is a different climate.** | The reader is not another themed screen — it is paper, with its own light, its own measure, and no app furniture until asked for. |

**Who it is for.** One reader, many formats, a collection of a few dozen to a few
thousand volumes. Someone who wants to *find and resume* faster than a
file-manager, but would rather the app felt like a room than a spreadsheet.

**What it is not.** Not a store. Not a social network. No badges, streaks-as-guilt,
algorithmic feed, or “continue where you left off” carousel masquerading as
content. Discover is a *curator's note*, not a recommendation engine.

---

## 2. Visual identity

### 2.1 The room
Quire is imagined as a small institutional reading room after hours: **deep green
painted joinery**, **limestone** that has gone a little warm, **aged brass** for
anything the hand touches, and **bone paper**. It is quiet, slightly old, and lit
by one lamp. This is the atmosphere the interface borrows.

Two lights exist in the product:

* **Dusk** (default) — the room after sundown. This is where the shelf is at its
  best: warm pool of lamp on the board, books falling off into shadow.
* **Daylight** — the same room at noon, for readers on bright screens. Not an
  “inverted theme”: the materials change (limestone walls, honey-coloured board,
  ink on paper) while the geometry and composition stay identical.

Reading papers (ivory, bone, sepia, graphite, night) are **independent** of the
room light — you can read on sepia at dusk, or on ivory in daylight.

### 2.2 Materials
| Material | Where | Recipe |
| --- | --- | --- |
| **Glass** (smoked) | Navigation, sheets, plaques, floating controls | Tinted fill at 55–72 % + 22–28 px backdrop blur + 1 px top sheen + 1 px hairline edge |
| **Cloth** | Book covers | Flat colour, woven diamond texture, blind-tooled rules in brass |
| **Paper** | Covers, reader, notes | Warm off-whites with a 0.5 px grain overlay and an inner-fold shadow |
| **Brass** | Primary action, progress bead, plaques, lamp | Radial warm gradient; never used for large fills |
| **Stone** | Alcove back, collection niches | Vertical gradient from lit top to shadowed base + arch trim |
| **Hairline** | All structure | 1 px at 10 % ink — replaces borders and card outlines |

No drop-shadowed white cards, no generic “surface on surface on surface”.
Elevation is expressed by **light and depth**, not by stacked rounded rectangles.

### 2.3 Geometry
* **The arch** is the recurring motif — the alcove, collection niches, the
  arch-shaped cover template, the reader's chapter openings. It comes from
  window heads and bookcase alcoves.
* **The board** is a single, shallow *arc in section* (SVG path), so the shelf
  reads as curved from the first frame even before a single book moves.
* Rounded, flowing controls: pills, 22–34 px sheet corners, circles for touch.
  Nothing rigid or rectangular in the chrome; corners belong to books.
* A **grid of thirds** for covers; a 4-pt space scale; 22 px page gutter.

---

## 3. Colour

### 3.1 Dusk (default)
| Token | Value | Use |
| --- | --- | --- |
| `--ground` | `#0C1512` | App floor |
| `--env-1/2/3` | `#11201B` → `#1C332C` | Room gradient |
| `--surface-1/2/3` | bone @ 4.5 / 7.5 / 11 % | Glass and raised fills |
| `--text-1` | `#EFEAE0` | Primary ink |
| `--text-2` | `#B9B6AB` | Secondary |
| `--text-3` | `#85867E` | Tertiary, metadata |
| `--brass` | `#C8AB7C` | Accent: primary action, progress, plaques |
| `--verdigris` | `#8FB3A3` | Listening / audio accent |
| `--signal` | `#D4674A` | Notification dot, destructive |
| `--shelf-sill` | `#4C3B27` | The wooden board |
| `--hairline` | bone @ 10 % | All rules |

### 3.2 Daylight
| Token | Value |
| --- | --- |
| `--ground` | `#E9E4D8` (limestone) |
| `--surface-solid` | `#F5F1E7` |
| `--text-1` | `#17221D` (ink) |
| `--brass` | `#8A6F43` (darker, so it holds on light) |
| `--verdigris` | `#3F6859` |
| `--shelf-sill` | `#D3BD97` |

### 3.3 Rationale
A **desaturated green–stone–brass** field is the quietest possible backdrop for
book covers: it is dark enough for saturated reds, yellows and blues to read as
*objects on a shelf*, and warm enough never to feel like a developer tool.
Reduced to one line: **green absorbs, brass directs, paper reads.**

Contrast: primary text ≥ 12:1 on ground; tertiary metadata ≥ 4.6:1; brass on
ground ≥ 5.8:1. Brass is never used for body text.

### 3.4 Cover palettes
24 muted, pre-balanced palettes ship with the system (`data.js → PALETTES`),
each with `bg`, `ink`, `accent`. They are chosen to sit together on one shelf:
oxblood, forest, indigo, mustard, teal, clay, lilac, sage, bone, ember…

---

## 4. Typography

| Role | Face | Why |
| --- | --- | --- |
| **Display** | **Fraunces** (variable: `SOFT`, `WONK`, weight 300–500) | An old-style serif with a modern optical axis. At `SOFT 40 / WONK 1` it is warm and slightly odd; at italic it becomes editorial. Used for greetings, titles, section heads, numerals. |
| **Interface** | **Instrument Sans** | Neutral, slightly condensed grotesque. Quiet at 10–14 px; excellent tabular numerals. |
| **Reading** | **Newsreader** (variable, 17–24 px, line height 1.62–1.86) | Drawn for screen reading; low contrast, generous apertures, comfortable at long measure. |

**Scale**
| Step | Size / line | Use |
| --- | --- | --- |
| Display XL | 34 / 1.02 | Greeting, screen title |
| Display L | 28 / 1.04 | Book title in presentation |
| Display M | 23 / 1.1 | Sheets, chapter opening |
| Display S | 19 / 1.2 | Section heads |
| UI L | 16 | Buttons |
| UI M | 14 | Body UI |
| UI S | 12.5 | Metadata |
| Eyebrow | 10 / 0.16 em tracking, caps | Labels, hours, chapter marks |

**Rules.** Never letterspace lowercase. Numerals are tabular wherever they
change (progress, time, counts). Italics are reserved for authorship, chapter
names and the curator's voice. No underlined links; hairlines and arrows instead.

---

## 5. Iconography

One family, drawn on a **24 pt grid**, 1.5 px stroke, round caps and joins, no
fills except where the form needs weight (play/pause, dots, bookmark-selected).
Twenty-eight icons cover the whole product.

* **Books** are shown as *three touching spines* (`books`), never as a stack or a
  generic document.
* **Shelves** is a set of horizontal rules with shelf uprights — the same glyph
  as the alcove.
* **Audio** is headphones; **PDF/EPUB** are never illustrated — formats are shown
  as a *typographic mark* (`EPUB`, `PDF`, …) in a hairline pill, because a format
  is metadata, not an illustration.
* Icons inherit colour; there is exactly one icon per action, never icon + text
  in the same control unless it is a primary button.

---

## 6. The shelf (home)

```
┌─────────────────────────────────────────┐
│  M O N D A Y · E V E N I N G   ◯ ◯     │  hour-mark, greeting, two controls
│  Good evening, Amara                    │
│  The day is done. The shelf is here.    │
│  45 volumes · 8 formats · 4h 12m         │
│                                         │
│        ╭─────────────────╮              │  the alcove: a 150 px arch
│      ╱    (lamp pool)      ╲            │  back panel, board in section
│    ┌──┐ ┌────┐ ┌──┐ ┌──┐ ┌──┐          │  seven volumes on a shallow arc
│    │  │ │LEAD│ │  │ │  │ │  │          │  (lead lifted, lit, 640 ms glide)
│    ╰──┴─┴────┴─┴──┴─┴──┴─╯            │
│  ┌───────────────────────────────────┐  │  board faces forward, catches lamp
│  │ KEENAN │ Small Things Like These  │  │  etched plaque
│  └───────────────────────────────────┘  │
│    · · · · ▬ · · · · · ·       ←  →     │  position + turn controls
├─────────────────────────────────────────┤
│  Continue reading            All books →│
│  [rail of covers with progress rules]   │
│  The reading desk                       │
│  [now-reading strip · page · play]      │
│  Recently added                         │
│  [4 small covers, one wearing “New”]    │
│  Collections                            │
│  [arched niches] [arched niches]        │
│  Audiobooks                             │
│  [listening panel with times]           │
│  Discover                               │
│  [curator's note teaser]                │
└─────────────────────────────────────────┘
```

**Why this composition.** The eye lands on the *hour* → *name* → *shelf*. The
shelf occupies a full 344 pt band, roughly 40 % of the viewport, and is the only
place on the screen with saturated colour. Sections below are deliberately
flatter: hairline rails, no cards, one row of type under each cover.

**Interaction**
* Swipe the alcove, use ← / →, or tap a side volume to bring it forward.
* Tap the lead volume → the presentation (section 7).
* Long-press → quick menu: read, bookmark, move to shelf, remove.
* The shelf is virtualised: only five slots are laid out at once, so a library
  of 5,000 volumes costs the same as 45. Position is retained per session.

---

## 7. Book presentation (selection)

Selecting a book is the app's **cinematic moment**; it must feel like lifting a
volume off a shelf and turning it to the light.

**Sequence (760 ms total)**
1. **0–120 ms** — the room desaturates and blurs (26 px) behind the selected
   cover; the shelf's other volumes dim to 44 % and drop 40 px in Z.
2. **0–420 ms** — the cover lifts toward the viewer (`translateZ +30`,
   `1.06×`), perspective-tilts to `rotateY(-13°)` so the spine edge and the text
   block catch light, and settles centred, larger (206 × 302).
3. **120–480 ms** — the presentation copy rises 16 px with a 60 ms stagger:
   format pill → title → author → blurb.
4. **Persistent** — a soft elliptical contact shadow sits under the cover; the
   ambient environment stays blurred until dismissal.

**Layout.** Format mark + metadata line; title in Fraunces 28; author italic
brass; edition line; blurb in the reading face (the *only* long prose on the
screen besides the book itself); a progress block with tabular percentage and a
hairline rule with brass bead; a specimen table for metadata (definition-list
rhythm, not a card grid); then sticky actions: `Continue reading` (brass pill),
bookmark, more.

**Dismissal** is the reverse, 320 ms, and returns the blurred room to focus.

---

## 8. The reading room

The reader is **paper**, not chrome. A single column with a 30 pt measure, a
justified setting, a drop cap only at chapter openings, and a folio at the foot.

**Page turn (760 ms).** The current leaf is cloned, lifted on its binding edge and
rotated −166° about the left origin with a 0.4° skew and a travelling shade
gradient; the incoming page cross-fades beneath it. A slow swipe previews the
leaf at −16° before committing; an insufficient drag springs back with an 8 px
nudge. Reduced motion substitutes a 180 ms cross-fade.

**Controls stay out of the way.** Tap the edges to turn; tap the centre for the
chrome (top bar + progress). The reading sheet slides up from the bottom: four
type steps, five papers, three faces, and Bookmark / Add a note / Hide tools.
Everything persists.

**Comfort**
* Measure capped at ~62 characters.
* Leading scales *with* type size (1.62 → 1.86), never fixed.
* Five papers: ivory, bone, sepia, graphite, night — each with matched ink and
  hairline colours.
* Margin marks: small brass dots with a vertical “NOTE” label, so annotations are
  visible without interrupting the column.
* Progress is a hairline with a bead at the foot — never a percentage badge
  floating in the text.

---

## 9. My books

A **card catalogue**, not a grid of cards. Two layouts:

* **Shelf** — three covers across, title / author / status beneath. Progress is a
  brass ribbon at the foot of the cover; audio wears a headphone roundel;
  finished books a verdigris check.
* **List** — a real catalogue row: 38 × 56 cover, title, author, then a
  hairline-set metadata line (`EPUB · 61% · 6 NOTES`) and a large tabular
  percentage at the right. This is the fastest surface for a large library.

Filtering is a segmented control of *reading states* (All / Reading / Unread /
Finished / Audiobooks). Sorting cycles through Recently read → Recently added →
Title → Author → Progress, and the control always shows the current rule. The
count line (“45 volumes · synced”) is the only place a total appears.

Empty states are written, not illustrated: a brass-outlined rule, a heading, a
sentence, and a single action.

---

## 10. Collections

Each collection is drawn as **architecture**: an arched niche in the room, tinted
with its own material (night green, brass, ember, teal, frost, slate, paper,
mustard), with the spines of its first five volumes standing on the niche's
board. A wide niche leads the page; the rest fall into a two-column rhythm.

The label plate sits into the bottom of the niche (`Evenings · 9 vol.`), so the
shelf is legible as an object, not a thumbnail. Tapping opens a full-bleed sheet
with the collection's title, its note, and a horizontal rail of volumes.

Below, **smart shelves** — *In progress*, *Finished this year*, *Waiting to be
listened to* — are rows with an icon, a name, a count, and nothing else.

---

## 11. Listening

The listening room is the one place verdigris (rather than brass) leads.

* **Hero** — the current audiobook as a large square art tile with a vinyl
  ghost behind it, narrator credit, elapsed/remaining, and a single play control.
* **Rows** — art tile, title, narrator, duration, and a verdigris progress rule;
  percentage and chapter index at the right.
* **For the walk home** — unlistened titles, plus an “add an audiobook” card
  (MP3, M4B, or a folder of chapters).
* **Player** — art, title, narrator, scrubber with timestamps, −30 s / chapter
  skip / play / speed pill (0.8× → 2×), and an expandable chapter list that
  highlights the current chapter in brass.

---

## 12. Reading desk

An optional, private workspace: today's numbers (in progress, minutes this week,
streak), a seven-day activity strip in brass, the open stack with progress rules,
bookmarks as quoted lines, and recent margin notes as small paper cards. It is
composed entirely of rules and type — the only “dashboard” in the app, and
deliberately quiet.

---

## 13. Navigation architecture

Three layers, never competing:

1. **The orbital bar** — a floating smoked-glass pill, centred, six items:
   `Home · Books · ◉ Search · Shelves · Listen`. The centre is a brass disc for
   search, the single most-used verb in a library. The active item swells into a
   glass capsule with a hairline; labels are 9 px caps. It hides during preview,
   reading and playback, and returns with the room.
2. **In-page registers** — Reading desk and Discover live *below* the shelf on
   Home and are reachable from section heads, so the bar stays at five items.
3. **Contextual controls** — back circles in the reader, the presentation and the
   player; sheets for settings, notifications and reading tools.

Nothing else floats over content. There is no hamburger, no tab bar *and* a
drawer, no duplicated search affordance beyond the top-right circle.

```
Home ─┬─ shelf ──► Presentation ──► Reader
      ├─ Continue reading ──► Presentation
      ├─ Reading desk
      ├─ Collections (niches) ──► Collection sheet ──► Presentation
      ├─ Audiobooks ──► Player
      └─ Discover ──► Presentation
Books ─► Presentation ─► Reader
Search (global) ─► Presentation
Notifications · Settings · Import (sheets)
```

---

## 14. Component library

Shipped as `design/components.html` (visual) and `assets/css/{tokens,layout,screens}.css`.

| Component | Notes |
| --- | --- |
| **Orbit bar** | Glass pill, brass centre, swelling active capsule |
| **Circle button** | 38–52 pt, hairline, glass fill; the only icon-only control |
| **Brass pill** | Primary action; 48–52 pt tall; inset sheen + ambient shadow |
| **Ghost pill** | Secondary action on any surface |
| **Chip / segmented** | 36 pt; selected = ink fill on bone, or brass where it is a verb |
| **Hairline rule** | 1 px; the universal separator |
| **Progress rule** | Hairline + brass fill + 7 px bead; the signature meter |
| **Format mark** | 9.5 px letterspaced caps in a hairline pill or plain |
| **Volume** | Layered cover: boards, text block, face, contact shadow, light pool |
| **Plaque** | Etched label on the shelf lip; author · title · % |
| **Niche** | Arched collection tile with spines and plate |
| **Sheet** | 34 pt top corners, grab handle, rising from the bottom over scrim |
| **Toast** | Glass pill, bottom-centred, above the bar |
| **Empty state** | Dashed hairline, heading, one sentence, one action |

**Spacing.** 4-pt base; screens use a 22 px gutter; sections are separated by
30 pt of air and a hairline, never by cards.

---

## 15. Motion principles

| Principle | Implementation |
| --- | --- |
| **Everything is a physical object.** | Motion follows mass: covers lift with perspective and settle; pages rotate from the binding; sheets have weight. |
| **Two curves only.** | `quiet` = `cubic-bezier(0.22,0.61,0.21,1)` for colour, opacity, small moves (160–420 ms). `lift` = `cubic-bezier(0.16,1,0.3,1)` for anything that grows, rises or arrives (320–760 ms). |
| **Cinema is rare.** | Only two sequences exceed 600 ms: the shelf turn (680 ms) and the page into the presentation (760 ms). |
| **Stagger by 60 ms**, never more than four items. |
| **Feedback before completion** — a control responds on touch (`scale 0.96`) before the resulting transition begins. |
| **Reduced motion** replaces every transform with a 180 ms cross-fade and removes parallax; the product stays fully legible. |

**Performance budget (mid-range Android, 60 fps)**
* Only five book volumes laid out at a time; the rest are virtualised.
* Covers are **SVG**, cached per volume; 45 covers ≈ 90 KB of markup, zero
  network, crisp at every density.
* Transforms animate on `transform` and `opacity` only; no layout animation.
* Blur (backdrop-filter) is confined to the orbit bar, sheets and the
  presentation scrim — never over a scrolling list.
* Blur is removed entirely when the system reports reduced motion or a low-end
  GPU tier.

---

## 16. Formats, insets, scale

**Formats.** EPUB, PDF, MOBI, AZW3, HTML, DOCX, TXT and audio are first-class.
Format never changes a screen's structure; it changes *metadata* (pages vs.
chapters vs. duration), the accent (verdigris for audio), and the reader surface
(reflowable column for EPUB/MOBI/AZW3/HTML/TXT/DOCX; fixed-page pan-zoom with an
outline for PDF). Format marks are typographic, so eight formats read as one
library.

**Android specifics.**
* Edge-to-edge: mastheads use `safeDrawing.top + 58`, composers and the orbit bar
  use `safeDrawing.bottom`; the reader keeps its folio above the gesture inset.
* Comfortable targets: ≥ 48 pt for anything on the shelf or the bar; 38 pt
  circles only for secondary chrome.
* Larger displays: the shelf gains wider slots (up to 9 visible) and the shelf
  grid goes to four or five across; the reading measure stays capped; the orbit
  bar becomes a rail on the left at ≥ 840 pt.
* Type respects system scale to 200 % (layout is sp-based, covers reflow).
* Loading states are **skeleton volumes** — board-coloured rectangles under a
  slow brass shimmer — never spinners. Empty and error states are written.

---

## 17. Preserved from Lore, and how it is deepened

| Lore idea | Quire's execution |
| --- | --- |
| Curved bookshelf | A true shallow **arc**: slots on a curve, volumes rotated to the arc tangent, board drawn as an arc *in section*. |
| Books as objects | Four layers per volume (boards, text block, face, contact shadow) + a light pool on the lead. |
| Glass interface | One glass family with measured tints, sheen, hairline edges — used only for controls that float. |
| Cover lifts above the closed book | The presentation: a perspective lift, spine and block visible, floor shadow, environmental blur. |
| Blurred shelf behind selection | 26 px desaturating blur with the selected cover held sharp and lit. |
| Page-turn reading | A physical leaf rotation about the binding with a travelling shade and spring-back. |
| Flowing rounded elements | Arches, pills and circles; rectangles reserved for books. |

**What is new:** the identity (Quire, at dusk), the green–brass–bone palette, the
Fraunces/Instrument/Newsreader system, the orbital navigation with a brass centre,
the etched plaque, arched collection niches, the curator's-note Discover, the
reading desk, and a component/animation language that holds across eight formats.

---

## 18. File map

```
design/
  index.html                 interactive prototype (all screens)
  components.html            component & token kit
  spec.html                  this document, styled for the browser
  assets/css/tokens.css      palette, type, spacing, motion, papers
  assets/css/layout.css      screen shell, glass, controls, orbit bar
  assets/css/shelf.css       alcove, volumes, plaques, home sections
  assets/css/screens.css     books, collections, listening, desk, overlays
  assets/css/preview.css     book presentation
  assets/css/reader.css      reading room and page turn
  assets/js/data.js          45-volume library, collections, curator, notes
  assets/js/covers.js        16 cover templates × 24 palettes (SVG)
  assets/js/*.js             one module per screen + shell
  showcase/                  screen gallery used in this document
```
