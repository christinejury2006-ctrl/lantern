# Extracted core logic — clean modular TypeScript

Reconstructed from BookOrbit's Foliate-js architecture (column pagination, CFI-style anchoring, format priority) and Kavita's single-file state model. **All styling, theming, Vue/NestJS scaffolding and server code stripped** — pure logic, no runtime dependencies. "REA guidelines" were not defined in the repo/assignment; extraction criteria = the assignment's own words (core logic only, bloat/styling removed, modular TS).

| Module | Origin | What it does |
|---|---|---|
| `src/pagination.ts` | Foliate `paginator.js` idea | Splits block offsets into column pages: page size = column width; computes page-for-offset and offset-for-page without any DOM/CSS. |
| `src/stateStore.ts` | Kavita SQLite + Lore verified-backup pattern | Versioned key/value state (progress, bookmarks) with tombstones, last-write-wins merge, JSON-serialisable snapshot/restore for whole-library migration. |
| `src/grid.ts` | BookOrbit/Moon+ shelf | Pure windowing math for a cover grid: which indices to render for a scroll position; sort/filter helpers. |
| `src/formats.ts` | BookOrbit `format-priority.ts` (rewritten) | `DEFAULT_FORMAT_PRIORITY` (17 formats), read-along key, rank/dedupe editions of one book. |
| `src/index.ts` | — | Public surface. |
| `tests/smoke.mjs` | — | Runs the compiled JS and asserts behaviour. |

Build/run: `npm i -g typescript` is NOT required — a `tsconfig.json` is included; compile with any TS 5, or run the smoke test against `tsc` output: `npx tsc -p . && node tests/smoke.mjs`.
