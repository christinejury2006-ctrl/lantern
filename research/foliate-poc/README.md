# Foliate PoC (isolated — not part of the Crimson app)
- `sample.epub` — generated DRM-free EPUB 3 (2 chapters, nav) used for all tests.
- `web/index.html` — harness for **upstream** foliate-js (MIT, johnfactotum/foliate-js @ 78914ae). Copy upstream `*.js` into `web/foliate/` — do NOT copy BookOrbit's copies (AGPL + additional terms; see FOLIATE_ANDROID_POC.md).
- `android/ReaderPocActivity.kt` — WebView host sketch using WebViewAssetLoader. Deliberately not registered in any manifest and not a replacement for Crimson's existing reader.
- Verified in sandbox: sample EPUB structure, foliate CFI parse/compare in Node, JS syntax. NOT verified: anything on Android (no JDK/SDK in this environment — blocker documented in ../FOLIATE_ANDROID_POC.md).
