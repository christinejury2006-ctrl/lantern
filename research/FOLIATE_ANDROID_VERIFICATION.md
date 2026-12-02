# Foliate Android verification
## Licence — ✅ verified by source inspection
Upstream `johnfactotum/foliate-js` @ `78914aef4466eb960965702401634c2cb348e9b1`: MIT, © 2022 John Factotum; `package.json` license MIT. Requirement: retain copyright+licence notice. BookOrbit's vendored copies (AGPL-3.0 + ADDITIONAL_TERMS) must never enter Crimson — verified BookOrbit repo `LICENSE`/`ADDITIONAL_TERMS.md` directly.
## Verified by execution (Node, sandbox)
- `epubcfi.js` parse/compare/collapse execute correctly; foliate modules syntax-check; PoC `sample.epub` structure valid.
## Blocked — Android execution ❌ NOT DONE
This environment: `java: not found`, no Android SDK, no `sdkmanager`/`adb`/`emulator`, Gradle/Maven hosts unreachable. Therefore EPUB loading, chapter navigation, pagination, CFI restore, font changes, search, annotations in an Android WebView are **unverified — no claim made**. WebView compatibility is *inferred* only (Chromium WebView supports ES modules/CSS columns; foliate targets modern browsers).
## Security (source-inspected)
EPUB/HTML is active content. Mandatory before any Android run: sandboxed iframes only, `allowFileAccess=false`, `allowContentAccess=false`, assets via WebViewAssetLoader https origin, JS bridge bound only to app origin (never reachable from book content), HTML sanitisation, zip-bomb limits (PR #7 importer caps entries — reuse).
## Exact unblock steps
1. JDK 17 + Android SDK 34 machine; `git clone johnfactotum/foliate-js`, copy `*.js` to `research/foliate-poc/web/foliate/` (record commit). 2. Scratch app with `ReaderPocActivity.kt`, assets = PoC web + sample.epub. 3. Checklist: open → TOC chapter 2 → turn 10 pages → kill/restart → position restored from saved CFI → font 150% reflows, position retained (fraction anchor) → search "lanterns" hits both chapters → bookmark create/reopen → airplane mode throughout. 4. Record device, WebView version, timings in this file.
