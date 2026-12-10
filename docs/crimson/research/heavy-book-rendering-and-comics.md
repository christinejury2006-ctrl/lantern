# Heavy-book rendering and comic-reader investigation

**Scope:** Crimson's user-approved formats are PDF, EPUB, legacy MOBI, audiobooks and comics. DOCX, TXT, HTML/HTM, AZW3/KF8 are retired/not required. This document distinguishes static APK evidence from runtime proof. The LightReader and BookFusion APKs were statically inspected; neither has been exercised on an emulator or physical device in this investigation. No claim is made that either application's cache policy, memory ceiling or large-book performance has been measured.

## 1. LightReader 1.7.2.3

Artifact: `com.light.reader.books`, version 1.7.2.3 / versionCode 1723, 17,166,713 bytes, SHA-256 `004893658a05a3f75487b08ec6f6dc5c8768efe429ebdef8d166aabd102e6e42`. See [APK inventory](apk-inventory.md) and [static evidence](../reuse/lore-lightreader/lightreader-evidence.md).

### PDF evidence

- APK contains `libmupdf.so` for ARM ABIs.
- DEX exposes `MuPDFCore.drawPage/countPages/getPageSize`, `MuPDFPageAdapter`, `MuPDFPageView`, and `MuPDFReaderView`.
- `MuPDFPageView.setPage/releaseResources` and `MuPDFReaderView.onNotInUse/onMoveOffChild` are present.
- Outline, search and selection/markup symbols are present.

**Interpretation:** the architecture appears page-oriented, with an explicit view/page lifecycle and a resource-release hook when a page view is no longer in use. That is a strong lead for large PDFs: retain a small working set of page views/bitmaps, dispose of resources as pages leave the active window, and avoid decoding every page at full resolution. However, the actual adapter reuse policy, cache size, eviction strategy, bitmap dimensions, allocation strategy, cancellation behavior and memory performance are **unknown** until runtime profiling.

### EPUB evidence

Separate `EPubReaderActivity`, `EPubView`, `EPubPageType` and `EPubBookChapter` symbols exist, with a bundled native EPUB library. These suggest a distinct EPUB engine and chapter-oriented model. They do not prove lazy chapter loading, CFI precision, reflow correctness or restoration quality.

### Safe adaptation

Do not copy MuPDF/APK code or native binaries. Reproduce the useful behavior in Crimson's existing PDF engine: page-scoped rendering, a bounded adjacent-page bitmap cache, cancellation of stale render jobs, explicit page-session ownership and release on navigation/close/memory pressure. Add an outline adapter and page search only after separate feature acceptance. Benchmark first; do not assume the APK's method names prove a cache implementation.

## 2. BookFusion Android 2.25.1

Artifact: package `com.bookfusion.android.reader`, version 2.25.1 / code 225011, 44,387,325 bytes, SHA-256 `0f3b47d4be3c882c9c91637025441fb264e64e764eec4c9c54647b9cd2b0b275`. See [architecture](bookfusion-2251/architecture.md), [phase 2](bookfusion-2251/phase-2-architecture.md), [path recovery](bookfusion-2251/path-recovery-and-adaptation.md), [inventory](bookfusion-2251/inventory.md), and [adaptation assessment](bookfusion-2251/crimson-adaptation-assessment.md).

### PDF evidence

- The application loads the native Radaee `rdpdf` library.
- `o/insetDrawable.java` obtains a native PDF `Document` page and uses highlight geometry in bitmap work.
- The database stores page/chapter and annotation-related state.

This confirms a native PDF path and a native page/highlight-rendering path. It does **not** establish Radaee's cache size, prefetch policy, memory limits, rendering speed, full PDF annotation write-back, or whether every original PDF page is streamed or decoded lazily. Do not adopt the proprietary library.

### EPUB evidence

- EPUB content is hosted in a WebView with a registered `BookFusionAppBridge`.
- The shipped CFI script converts between CFI positions, DOM ranges, offsets and rectangles, including horizontal/scroll and RTL coordinate cases.
- A separate highlight rectangle layer is drawn without rewriting the chapter DOM; search uses temporary highlight marks.
- The bridge is explicitly removed during a reader cleanup path.
- Room position rows include chapter, percentage, offset, CFI, media-overlay reference, update time and sync status.

This is a useful division of responsibility: document content/DOM and visual overlays are separate; native controls communicate through a defined bridge; durable position records preserve a format-specific anchor. It does not prove every callback is race-safe or that BookFusion's WebView keeps only one chapter in memory. Exact chapter preloading and resource eviction remain unknown.

### Storage/download evidence

A recovered DownloadWorker path uses OkHttp and copies a response stream to a destination file in 8 KiB buffers. This avoids holding the entire network response in a single byte array in that worker path. It does not prove that the destination is a temporary file, that writes are atomically promoted, that a checksum is validated, or that all download routes use this worker. A worker fragment classifies some IO failures as retryable, but universal retry and recovery guarantees are not established.

### Safe adaptation

Keep Crimson's Readium EPUB navigator and Media3 audio engine. Adapt the principles, not proprietary internals:
- stable, versioned EPUB locators tied to a specific file/edition;
- explicit reader lifecycle and stale callback rejection;
- visual selection/highlight projections separate from chapter content;
- bounded local resource caching and clear ownership of temporary downloads;
- durable transfer states, integrity verification and no deletion of the only original before verified backup.

## 3. Crimson baseline and the gap to measure

Current intended engine ownership:
- PDF: Android `PdfRenderer` in `PdfReader.kt`.
- EPUB: Readium Kotlin Toolkit in `ReadiumReaderActivity.kt`.
- MOBI: bounded legacy KF7/PalmDOC parser and `MobiReader.kt`; DRM, KF8/AZW3 and HUFF/CDIC are rejected.
- Audiobooks: Media3 service and session.
- Comics: dedicated archive/image-page reader is a new feature, not an EPUB/PDF mode.

The existing implementation should not be replaced because a competitor ships a different native library. The correct question is whether Crimson can open, navigate and restore a very large book within a measured memory budget without loading the entire publication into memory.

## 4. Required heavy-book benchmark protocol

Use independently authored fixtures only, with deterministic page/chapter IDs and known image dimensions. Run on the same device/API/ABI profile for Crimson and permitted competitor hands-on tests. Record exact app version, device RAM, Android API, ABI, file SHA-256, file bytes, page/chapter count, image dimensions, and every test step. Competitor runtime tests remain a separate authorized task; no current LightReader/BookFusion runtime measurements are claimed.

### PDF corpus

- Text PDF: 1,000+ pages.
- Scanned PDF: 500+ pages with large full-page images (include 300 DPI and oversize scans).
- Mixed PDF: vector text, images, links and nested outline.
- Edge fixtures: rotated/cropped pages, unusually tall/wide pages, malformed page, encrypted/DRM file (must fail safely without bypass).

### EPUB corpus

- Reflowable book with 500+ XHTML spine items.
- Long chapters, repeated headings/anchors and large embedded images.
- Fixed-layout EPUB and RTL publication.
- Oversized/corrupt archive entry and missing-resource fixtures.
- Reflow tests after font-size, orientation and viewport changes.

### Measurements and scenarios

1. Cold open, first visible page/chapter latency, next/previous navigation latency.
2. Rapid forward/backward paging and random page jumps.
3. Repeated chapter jumps and EPUB TOC navigation.
4. Rotate/recreate activity, background/foreground, lock/unlock and return after memory pressure.
5. Force-stop/relaunch and verify exact or explicitly approximate location.
6. Open/close 20 large books in succession to expose retained descriptors, WebViews, bitmaps or native allocations.
7. Low-memory callback while several pages are cached.
8. Offline open after the original source URI is unavailable, when the app owns a verified local/cloud cache.
9. Corrupt one source copy and confirm no false success or silent position reassignment.

Record PSS, Java heap, native heap, graphics/bitmap allocation where available, peak and steady-state memory, page decode time, frame jank, IO bytes, active descriptors, cache hit/miss and cancellation counts. Define acceptance thresholds from the actual target phone and available memory, not invented universal numbers. Keep original files intact on every failure.

### Expected implementation properties

- Render only the visible page plus a small configurable neighbor window.
- Downsample to the display target for normal viewing; do not decode a full-resolution scanned page into an unbounded bitmap.
- Use region/tile decoding for zoomed, very large images when the source format/decoder supports it.
- Cancel previous page/chapter jobs when navigation changes; only publish a result if its page/session generation is still current.
- Close PDF pages, renderers, descriptors, archive streams and WebViews deterministically.
- Keep caches bounded by bytes, not just item count; evict only derived, reconstructible data and never an unverified original.
- Keep EPUB spine/resource loading lazy; do not pre-parse or retain every chapter DOM at once without a measured reason.
- Persist a format-specific locator and checkpoint after meaningful navigation, with revision guards against stale writes.

## 5. Comic reader research

The initial product format target should be:
- **CBZ**: ZIP archive containing image pages.
- **CBR**: RAR archive containing image pages.

A comic reader is its own image-page engine. It needs natural filename ordering (e.g. 2 before 10), cover selection, single/double-page modes, left-to-right/right-to-left and vertical reading, page bookmarks/progress, zoom/pan, and optional `ComicInfo.xml` metadata. It should not extract every page to permanent storage.

### Candidate architecture

- CBZ: index the ZIP central directory, validate paths and entry count/sizes, then open/decode only the requested page.
- CBR: **libarchive is the leading candidate for a controlled spike**, not yet an approved dependency. Its upstream describes a streaming, BSD-licensed archive library, reads RAR and RAR5 with format limitations, and documents Android NDK/CMake builds. The design is stream-oriented, not true random access for every archive, so benchmark index/reopen costs and solid RAR archives before deciding whether to cache selected pages or use a bounded temporary page file. Pin a release, verify its exact BSD-2-Clause notices and Android ABI outputs, and test malformed, multi-volume, encrypted and unsupported RAR variants. Do not adopt Junrar or an APK-derived implementation until UnRAR licensing terms and use restrictions are reviewed. Do not copy Bubble2 code: its repository declares GPL-3.0.
  - References: [libarchive project and formats](https://github.com/libarchive/libarchive), [libarchive Android build guide](https://github.com/libarchive/libarchive/wiki/BuildInstructions), [Bubble2 license](https://github.com/andreltrigo/bubble2).
- Image decoding: use Android platform decoders with bounds-first sampling; use region decoding for huge zoomable pages where supported. Android documents `BitmapRegionDecoder` as decoding only a requested rectangle, and recommends scaled decoding to avoid oversized bitmap allocations: [large bitmap guidance](https://developer.android.com/topic/performance/graphics/load-bitmap.html), [BitmapRegionDecoder API](https://developer.android.com/reference/android/graphics/BitmapRegionDecoder).
- Comic-specific layout/navigation stays separate from the EPUB spine and PDF page session, while sharing library identity, storage, progress, bookmarks and backup contracts.

Potential implementation references for investigation only: [Bubble2](https://github.com/andreltrigo/bubble2) (GPL-3.0, do not copy into Crimson without explicit licensing decision); [Junrar](https://github.com/junrar/junrar) (UnRAR-derived license restriction, not a default dependency); [Libarchive](https://github.com/libarchive/libarchive) (review the exact version/build/license and Android NDK packaging before selecting).

## 6. Conclusions

- LightReader's most promising lead is explicit page-view/resource lifecycle. Its real cache behavior is still unknown.
- BookFusion's most useful leads are its EPUB CFI/DOM bridge, separate overlay layer, native PDF page path, and streaming download worker. Its large-book memory policy is still unknown.
- Crimson should retain Readium and Android PdfRenderer while adding benchmark coverage and bounded page/resource lifecycles.
- Comic reading should be a separate engine for CBZ/CBR with its own page ordering and image decoding.
- No proprietary APK code, assets, database schema, binary, or undocumented server protocol should be copied.
