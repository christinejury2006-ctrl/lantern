# Reference points — Google Play Books, Lore, Trove

## Google Play Books [DOC/known model]
Upload-your-own-EPUB/PDF cloud library tied to a Google account; progress syncs everywhere; no subscription. Borrow: zero-config "uploads appear everywhere". Reject: hard dependence on one provider's account and storage (Crimson must be provider-independent — see blueprint §6).

## Lore (existing implementation — read from repo README, not modified)
Native Android + browser demo; EPUB/PDF reader with page turn, bookmarks, page themes, fonts; sync = Firestore (library, progress, bookmarks, settings) + Google Drive `drive.appdata` (EPUB/PDF files) for reinstall-restore; Studio web-to-EPUB. Crimson inherits: verified-backup sync model, appdata-folder privacy, restore-on-reinstall. Crimson must fix: single-provider (Google) coupling for both data planes.

## Trove
No references to "Trove" exist anywhere in this repository (searched). Treated as an unnamed concept; no claims made. If Trove specifications exist elsewhere they were not available to this study — flagged as an evidence gap, per instructions.
