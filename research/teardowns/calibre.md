# Calibre — Teardown (Priority 5)

**Evidence:** [OBS] open-source repo inspected locally (Python, `src/calibre`). 

## Findings (observed in tree)
- **Library model:** one book record ↔ many format files; `src/calibre/db/` is a layered DB (backend.py, cache.py, fields.py, fts/ full-text search, adding.py with explicit duplicate handling: `Duplicates` list + `add_duplicates` flag — duplicates are *surfaced*, never silently merged).
- **Metadata:** `src/calibre/ebooks/metadata/` parsers per format (epub.py, fb2.py, docx.py, archive.py…) plus pluggable **metadata sources** (`metadata/sources/`: amazon, google, openlibrary, edelweiss, identify.py aggregator) for download-metadata enrichment; `author_mapper.py` normalises author names.
- **Conversion:** the largest format-conversion engine in the field (any→any among its formats incl. MOBI/AZW3/EPUB/PDF/DOCX/FB2); conversion is offline, desktop-class and out of scope for the phone — but its *contract* (fail loudly, keep original) is borrowable.
- **File organisation:** library folder = Author/Title/format files with `metadata.opf` + `cover.jpg` beside the books; this on-disk layout doubles as the interchange format (BookFusion and BookOrbit both import it).

## Borrow for Crimson
1. Book↔editions model: multiple formats/editions under one logical book, ranked by a format priority (BookOrbit's `DEFAULT_FORMAT_PRIORITY` is this idea, simplified).
2. Duplicate detection at import (hash + metadata), presented for decision — never auto-merge.
3. Metadata pipeline: embedded-parser first, external sources second, user edits stored as an overlay in the DB (BookOrbit's "never edit book files" default mirrors Calibre-Web/BookOrbit practice).
4. Full-text search index built during import (Calibre `db/fts`).
5. `metadata.opf`-style sidecar export = provider-independent library interchange.

## Reject
- Desktop-scale conversion on-device (CPU/battery); convert at import on desktop/server only, or ship best-format selection instead.
- Calibre's folder-per-book mutation of originals — Crimson keeps user files pristine and stores its library copy content-addressed.

**Sources:** CA-1. Local clone: /tmp/refs/calibre.
