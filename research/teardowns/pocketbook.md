# PocketBook Reader — Teardown (Priority 3)

**Evidence:** [DOC] Google Play + App Store listings and public descriptions fetched. Closed source; internals [UNK].

## Findings
- **Formats [DOC]:** 26 book+audio formats: EPUB, PDF, FB2, MOBI, DJVU, DOCX, RTF, TXT, HTML, CBZ/CBR, MP3/M4B audiobooks; Adobe DRM (EPUB/PDF) and LCP supported — uniquely willing to handle *protected* books.
- **Cloud [DOC]:** free PocketBook Cloud syncs books (incl. audiobooks), positions, notes, bookmarks across devices. Google Drive browser built in; Dropbox files "easily connected" into one consolidated library; Google Books import; "export files from Google Drive to PocketBook Cloud" (5.7/5.8 release notes).
- **Offline [DOC/OBS]:** books can be downloaded for fully offline reading; deleting the app loses local books unless synced to PocketBook Cloud/Dropbox or backed up via Files (developer reply, Play Store) — i.e. local deletion ≠ cloud loss only if the user opted into cloud sync.
- **Organisation [DOC]:** collections by author/topic, grouping by file type, multipage highlights, reading statistics lite; PDF Reflow; built-in store of free books.

## Borrow for Crimson
1. Treat consumer cloud drives (Google Drive app-data/folder, Dropbox) as *file backends*, app keeps metadata locally — exactly Lore's existing model.
2. "Download all books from cloud to device in one click" (device-migration UX).
3. Format breadth incl. comics and LCP-style protected content awareness.
4. Multiformat grouping in the library (group by file type).

## Reject / improve
- Collections not syncing reliably (user reports) — Crimson must sync organisation metadata with the same guarantees as progress.
- Font-size control quirks reported in reviews — reader controls need direct-manipulation correctness.

**Sources:** PB-1..PB-3.
