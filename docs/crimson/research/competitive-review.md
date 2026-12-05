# Competitive research: initial public-source review

2026-12-02. This is a desk review of public descriptions, **not a hands-on teardown**. Vendor claims and advertised capabilities have not been independently verified on a device; pricing/features can change. No implementation has been copied. Conclusions are design questions, not evidence about undocumented internal architecture.

## 1. BookFusion — storage and offline
- Vendor says DRM-free uploads live in its cloud library, and downloaded books can be read offline with progress and annotations synchronized on reconnect. Free capacity is currently advertised as 10 books, 3 devices and a 50 MB maximum file; paid tiers advertise storage and higher limits. Sources: [features](https://www.bookfusion.com/features), [pricing](https://www.bookfusion.com/pricing), [upload instructions](https://docs.bookfusion.com/docs/Building%20Your%20Library/uploading-books-web).
- Lesson to test for Crimson: distinguish owned originals, local availability, upload state and reading progress; clearly communicate quotas and offline status. The public pages do **not** establish exact eviction, verification, encryption, resumability or conflict behavior. These need a real test, not speculation.

## 2. PocketBook Reader — formats and cloud
- PocketBook's [app page](https://pocketbook.ch/en-ch/app) lists EPUB, PDF, MOBI, DOCX, basic HTML and other formats, plus MP3/M4B and customizable reading; [FAQ](https://pocketbook.de/en/faq-ebooks-hoerbuchdownloads) describes Cloud syncing across devices. The FAQ also describes e-reader formats; do not confuse those with app-specific support.
- Lesson: present per-format capability/DRM limitations clearly. Offline/cache lifecycle, Drive integration and ownership semantics are **not verified** here; require hands-on testing.

## 3. Moon+ Reader — reading experience
- The [Google Play listing](https://play.google.com/store/apps/details?id=com.flyersoft.moonreader&hl=en_US) advertises multiple formats, typography, gesture mappings, bookmarks/annotations and Dropbox/WebDAV progress backup. Claims are not a usability test and may differ by version/tier.
- Lesson: expose powerful options progressively and make chapter, position, appearance, settings and bookmarks easy to reach without covering the text. Test each underlying reader engine separately.

## 4. calibre — metadata and organization
- [Official overview](https://calibre-ebook.com/about) describes title, author, cover, tags, description and metadata editing/search, as well as multiple library views. It is a desktop tool, not an Android UX equivalent.
- Lesson: separate logical works from editions/files and preserve user-edited metadata; never mutate imported originals silently. Investigate how edits are exported rather than assuming metadata precedence.

## 5. Kavita — indexing and grouping
- [Official EPUB metadata guide](https://wiki.kavitareader.com/guides/metadata/epubs/) describes EPUB OPF fields, creator roles, series and collections. Its [calibre guide](https://wiki.kavitareader.com/guides/external-tools/calibre/) discusses arranging series and library structure.
- Lesson: inspect embedded metadata first and retain source/provenance; test missing or conflicting series info. Kavita is a server product and is not proof of Crimson's offline indexing behavior.

## 6. BookOrbit — ownership/self-hosting
- [BookOrbit project README](https://github.com/bookorbit/bookorbit/blob/main/README.md) describes self-hosted files, server, metadata and readers; its [F-Droid listing](https://f-droid.org/en/packages/com.bookorbit/) describes an Android client, offline downloads and a required server. This server/client model is not equivalent to a standalone offline-first Android app.
- Lesson: explicit storage ownership and portable originals matter, but self-hosting has operational costs. We have not verified its source-code implementation, deletion safeguards or sync semantics. Its client is listed as AGPL-3.0; do not copy code without legal review.

## Follow-up teardown protocol
With permission and devices/accounts, test version/date, exact steps and screenshots: fresh offline import; disconnect during upload/download; free-space accounting; local removal versus cloud deletion; restart and account expiry; same file twice; two-device conflicts; export; original byte hashes. Record observations separately from vendor claims and never upload private books without consent.
