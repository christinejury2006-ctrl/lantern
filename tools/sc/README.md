# Screenshot harness

Headless capture for the Quire prototype in `design/`. Not needed to view or
ship the design — these are dev tools only.

```bash
cd tools/sc && npm install     # node_modules is gitignored
export LD_LIBRARY_PATH=/tmp/al/lib
```

`@sparticuz/chromium` downloads its own Chromium binary; `node_modules/` is not
committed.

| Script | Purpose |
| --- | --- |
| `screens/shot.mjs` | One screenshot of a URL at a given viewport |
| `screens/cap.mjs` | Screenshot a deep link, optional scroll/actions |
| `screens/gallery.mjs` | Regenerates `design/showcase/img/` (22 shots) |
| `screens/allshots.mjs` | Sweep of every screen |
| `screens/full.mjs` | JSON step runner for multi-step flows |
| `screens/specshot.mjs`, `screens/kitshot.mjs` | Spec and component-kit captures |
| `dbg*.mjs` | One-off debugging probes kept for reference |

Screenshots land in `/tmp`; the committed gallery lives in `design/showcase/img/`.
