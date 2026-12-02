# Foliate-js (upstream) vs Readium Kotlin — research comparison
**Labels: licence/maintenance = source-inspected; all Android behaviour = UNTESTED (no JDK/SDK/emulator in this environment; `java: not found` re-confirmed). No production reader is selected.**

| Dimension | Foliate-js upstream (MIT, @78914ae) | Readium Kotlin (BSD-3, v3.x) |
|---|---|---|
| Android compatibility | Chromium WebView; ES modules/CSS columns — inferred OK, unverified | Native Kotlin; PR#7 audit: 3.x needs newer Kotlin/Gradle than Crimson's pinned toolchain (upgrade cost) |
| Rendering/pagination | CSS-column paginator + scroll modes; fixed-layout module present | Native reflow + fixed-layout, publisher-grade |
| Position | EPUB CFI (parse/compare **executed in Node**) | Readium Locator (JSON, CFI-convertible) |
| Navigation | TOC via EPUB nav/spine | TOC + page lists |
| Bookmarks/annotations | Overlayer + CFI ranges; persistence is app's job | Built-in annotation models (higher-level) |
| Search | Section iterator (foliate search.js) | Built-in publication search |
| Accessibility | Real DOM text; WebView TalkBack behaviour unverified; TTS via web speech unreliable on Android | Native accessibility + Readium TTS pathways (documented) |
| Performance | WebView overhead per book iframe; unknown on low-end | Native, generally predictable |
| Licensing | MIT (retain notice) — clean. **BookOrbit's AGPL fork excluded** | BSD-3 — clean; LCP is separate/licensed, not assumed |
| Maintenance | Single-maintainer JS project, active 2026 commits | Foundation-backed (EDRLab), versioned releases |
| Security | EPUB = active web content in WebView; needs sandbox/CSP/AssetLoader discipline | Native parser attack surface (XML/zip), no JS in books by default |

**Research recommendation (not a selection):** Readium is the lower-risk production candidate on accessibility/maintenance/security; Foliate is the faster prototype path and the only one whose position logic is already execution-verified here. Decision must wait for the on-device, same-corpus spike (blocker B1/B2 from the gate). PoC remains isolated in `research/foliate-poc/`.
