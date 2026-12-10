# Crimson reader capability registry

Crimson's user-approved product scope is deliberately limited to **PDF, EPUB, legacy MOBI, audiobooks and comics**. DOCX, TXT, HTML/HTM and AZW3/KF8 are not supported. A format label does not guarantee that every file variant or DRM-protected publication will open.

| Format | Reader and current implementation | Verification and limitations |
|---|---|---|
| PDF | Android `PdfRenderer`; page navigation, bookmarks, progress restore and bounded raster rendering | API 29 emulator journeys include navigation, zoom and force-stop restore. Large scanned-document memory behavior and real-device diversity still need broader benchmarking. |
| EPUB | Readium Kotlin Toolkit; publication navigation, saved locators, bookmarks and file-scoped annotations | Existing offline navigation and restore journeys. Complex real-world EPUBs, changed publications and image-only progression still have known limitations. |
| MOBI | Dedicated legacy KF7 parser/reader, separate from the EPUB engine | One independently authored legacy CP1252 sample passed an API 29 offline journey. Only unencrypted BOOKMOBI versions 1–7 with uncompressed/PalmDOC text are supported. HUFF/CDIC, DRM and AZW3/KF8 are excluded. |
| Audiobooks | AndroidX Media3 ExoPlayer and MediaSessionService; single audio files and grouped audio ZIP imports | Generated MP3, M4A/M4B, AAC, FLAC, OGG and WAV fixtures have API 29 coverage. Physical Bluetooth/headset routes and broad device codec compatibility remain unverified. |
| Comics | Dedicated CBZ/CBR image-page reader. CBZ uses streaming ZIP entry access; CBR uses Junrar read-only extraction. Pages are naturally sorted, decoded one at a time to a bounded raster, and page progress/bookmarks are stored in the shared catalogue. | A CBZ offline import/read/bookmark/resume emulator journey is now part of CI. CBR uses the same page model and RAR4/RAR5 extraction library but still needs a real independently authored CBR fixture and emulator acceptance. Very large solid RAR performance has not yet been benchmarked. |

## Comic archive safety and memory policy

- Supported image entries: JPEG, PNG, WebP, GIF and BMP.
- Maximum archive entry count: 50,000.
- Maximum comic page count: 20,000.
- Maximum uncompressed page size: 96 MiB.
- Maximum total uncompressed image-page bytes: 2 GiB.
- Maximum decoded pixel count per page: 120 million pixels.
- A selected page is extracted to a temporary cache file, bounds-checked, downsampled to a maximum 2,400-pixel dimension, decoded, and the temporary file is deleted.
- The app does not unpack every page or retain the whole comic as decoded bitmaps.
- Password-protected and multi-volume CBR archives are rejected. Solid RAR page access may require replaying earlier entries and can be slower on later pages.

Junrar is used as a read-only RAR extractor. Its UnRAR license permits handling RAR archives but prohibits using the code to recreate a RAR-compatible archiver. Crimson does not create or modify RAR archives. See [Junrar's license](https://github.com/junrar/junrar/blob/master/LICENSE).

## Cross-format guarantees

All supported readers use format-specific engines. The shared library layer owns import verification, metadata, covers, bookmarks, progress, collections, offline storage, cloud backup and migration. A unified library does not mean forcing every file format through one renderer.

The storage/import path retains an app-private original and checksum. Cloud-first imports and restore must validate the same supported-format allowlist. Never reintroduce retired formats as side routes or separate acceptance workflows.
