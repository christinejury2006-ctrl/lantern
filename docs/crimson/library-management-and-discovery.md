# Crimson library management and discovery

## Catalogue browsing

The active shelf, Archive and Trash use the same non-destructive catalogue query pipeline. Search terms are ANDed and match title, author, description, series, format, ISBN, ASIN, publisher, publication date and language. Search is local and works offline.

Available filters:
- Format: EPUB, PDF, DOCX, MOBI, AZW3, AUDIO, TXT, HTML and HTML_BUNDLE.
- Reading state: Unread, Reading and Finished.
- Collection membership.

Available sort orders:
- Recently imported.
- Last opened.
- Title.
- Author.
- Series, then series volume number, with books outside a series after named series.
- Reading progress.
- Publisher and language.

The result count reflects the current filtered view. Changing a filter never mutates a book or its original file.

## Duplicate review

Possible duplicate candidates use validated ISBN/ASIN matches first. When neither record has an edition identifier, normalized title/author is a conservative fallback. Records with different known identifiers are not grouped merely because their titles and authors match. The shelf labels the evidence as a matching ISBN, matching ASIN, or title/author-only match so users know why a pair was flagged. This is a review aid, not an identity decision: Crimson never merges, overwrites or deletes candidates automatically.

## Collections and bulk actions

Collections are references to catalogue book IDs. They do not copy, move or delete original files. A single book or a multi-selection can be assigned to or removed from a collection. Multi-selection assignment is applied in one Room transaction. Multi-selection also supports bulk archive, restore and move-to-trash. Bulk lifecycle changes use one Room update statement per action and retain book files, bookmarks and progress.

## Metadata and covers

EPUB metadata is read from its package document, including ISBN/ASIN identifiers validated where possible, publisher, publication date and language. HTML reads bounded standard/Open Graph metadata including edition identifiers, publisher, publication date and language. DOCX metadata currently reads title/author from core properties; TXT uses bounded best-effort extraction. Edition fields are stored separately from title/author and are included in version 2 cloud manifests. Version 1 manifests remain readable, with absent edition fields left null. Standalone HTML metadata prefers Open Graph/title and standard author/description fields, then falls back to document title, heading and body text. TXT uses a short first non-empty line as a possible title and the following opening text as a description.

HTML/TXT metadata reads are limited to a 2 MiB prefix. This avoids loading a very large imported document solely to populate the catalogue. PDF currently receives a generated first-page cover, but embedded PDF title/author metadata is not yet extracted. MOBI/AZW3 metadata extraction also remains outstanding.

Users can replace a cover from an image picker. Cover input is limited to 8 MiB, must decode as a raster image, is checked against an 80-megapixel ceiling, downsampled to at most 1200×1800 and atomically stored in private app storage. A previous Crimson-owned cover is removed only after the database points to the replacement.

## Reading Nook

Reading Nook is a separate discovery surface, not part of the owned-books shelf. Saving a recommendation removes it from the current recommendation list and triggers replenishment. The target remains 12 visible recommendations where the source can provide enough results. Wishlist and dismissed states remain distinct from owned-book catalogue records. Online and cached/offline results use the same eligibility rules: owned titles, saved wishlist items and dismissed recommendations are excluded, and duplicate Google Books volume IDs are collapsed.

## Remaining work

- Extend edition metadata extraction to DOCX, PDF, MOBI/AZW3; validate additional identifier schemes and normalize publisher/date values.
- Better MOBI/AZW3 metadata extraction and PDF document metadata.
- More robust cover recovery, including embedded HTML bundle covers and cloud manifest cover repair.
- Add an explicit duplicate-review detail view showing the exact ISBN/ASIN/title-author evidence before the user takes any action.
- Full bulk collection assignment and shelf lifecycle emulator acceptance on the current branch.
- Reading Nook replenishment acceptance across empty, exhausted and offline result sets, including the owned-title exclusion path.
- Accessibility and narrow-screen acceptance for the expanded shelf controls.
