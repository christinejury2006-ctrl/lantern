# Foliate-js on Android — feasibility & PoC status

## Exact version & licence (verified from source)
- **BookOrbit does not depend on foliate-js as a package** — it vendors heavily modified copies in `client/public/assets/foliate/` (e.g. `paginator.js` differs from upstream by ~534 diff lines; it adds `streaming-loader.js`, `iframe-loader.js`). BookOrbit itself is **AGPL-3.0-only + additional terms** (`ADDITIONAL_TERMS.md`, eff. 2026-09-10: "Powered by BookOrbit" UI attribution, source-offer duties). **Copying BookOrbit's foliate files into Crimson would import AGPL obligations — rejected.**
- **Upstream foliate-js** (`johnfactotum/foliate-js`, HEAD `78914ae` 2026-05-01) is **MIT** (Copyright 2022 John Factotum). Decision: vendor upstream, pinned by commit, with its own fixes tracked — never BookOrbit's fork. BookOrbit's improvements (streaming loader) are forfeited or reimplemented.

## Capability check (upstream, from source)
| Area | Status |
|---|---|
| CFI | `epubcfi.js` full parse/compare/fromRange/toRange — **verified executable in Node**: parse + compare returned correct ordering in sandbox |
| Pagination | `paginator.js` CSS-column based; works in Chromium WebView |
| MOBI/AZW3 | `mobi.js` handles MOBI/KF8 (AZW3) — quality varies with KF8 features; must be corpus-tested, not assumed |
| Annotations | `overlayer.js` + CFI-range highlights; API exists, persistence is app's job |
| Search | `search.js` iterator over sections |
| Fixed-layout | `fixed-layout.js` present |
| Accessibility | DOM text is real text (screen-reader possible in principle); foliate has no built-in TTS UI on Android WebView — `tts.js` relies on web speech APIs whose Android WebView support is inconsistent |
| Security | EPUBs are active content: scripts inside books + WebView = XSS surface. Required: JavaScript only inside foliate's sandboxed iframes, `allowFileAccess=false`, content served via WebViewAssetLoader https origin, no `@JavascriptInterface` exposed to book content (bridge only on the app origin), CSP on the harness |

## PoC — what exists and what is blocked
Exists in `research/foliate-poc/`: generated DRM-free `sample.epub` (structure verified: container/OPF/spine/nav), `web/index.html` harness (open, relocate→progress bridge, prev/next, goTo(CFI), font-size via renderer styles, search), `android/ReaderPocActivity.kt` (WebViewAssetLoader host). Verified in sandbox: EPUB validity, CFI module executes, foliate JS syntax-checks.
**Blocked:** no JDK (`java: not found`) and no Android SDK in this environment, and Gradle/Maven hosts are unreachable — so the PoC has **not** been compiled, installed, or run on Android. Opening/chapter/page-turn/progress-restore/font-size/search on-device are **UNTESTED**, and no claim is made that they work. Unblock: run on any JDK17+SDK34 machine: copy upstream foliate `*.js` to `web/foliate/`, add the activity to a scratch app, work the test checklist (open sample.epub → next chapter → turn pages → kill app → CFI restore → 150% font → search "lanterns" = hits in both chapters). Existing Crimson reader remains untouched until this comparison gate passes.
