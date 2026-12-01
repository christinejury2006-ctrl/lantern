# Quire — prototype

A private digital library for Android. Design deliverables, before implementation.

## Where to look

| File | What it is |
| --- | --- |
| **`spec.html`** | **The design specification** — identity, colour, typography, iconography, all eight screens, navigation, component library, motion principles, Android specifics. Start here. |
| `index.html` | The interactive prototype. Phone-sized; a full clickable flow across every screen. |
| `components.html` | Component & motion kit — tokens, materials, controls, the volume, cover templates, the two easing curves. |
| `showcase/img/` | 22 captures of the prototype at 393 × 852 @2×, used inside the specification. |
| `DESIGN.md` | The specification as Markdown (same content as `spec.html`). |

## Deep links (prototype)

```
index.html                              Home
index.html?view=books                   My books
index.html?view=collections             Collections
index.html?view=listen                  Listening
index.html?view=discover                Discover
index.html?view=desk                    Reading desk
index.html?book=pride                   Book presentation
index.html?screen=reader&book=pride     Reading room (add &scroll= for a page)
index.html?screen=player&book=odyssey   Audiobook player
index.html?screen=search                Search
index.html?light=day                    Daylight theme
&scroll=520                             Scroll the active screen after boot
```

## Notes

* No build step, no dependencies; open the files directly or serve the folder.
* All covers are generated SVG (16 templates × 24 palettes) — no image network calls.
* Fonts are self-hosted WOFF2 (Fraunces, Instrument Sans, Newsreader).
* Designed at 393 × 852; on a phone the device frame goes full-bleed and respects safe areas.
