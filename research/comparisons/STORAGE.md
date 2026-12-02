# Storage comparison

| App | Where originals live | Where metadata lives | Device copy | Local removal loses cloud? | Evidence |
|---|---|---|---|---|---|
| BookFusion | vendor cloud ("uploaded files count toward storage") | vendor [UNK] | offline download [DOC] | No — cloud is canonical | BF-2 |
| BookOrbit | user's server disk (mounted volumes) | PostgreSQL on same server [OBS] | browser cache / downloads | No — server canonical | BO-1, BO-4 |
| PocketBook | PocketBook Cloud / Drive / Dropbox | app+cloud [INF] | device download | Only if never synced (dev reply) | PB-1 |
| Moon+ | device SD | device | n/a | Yes unless Dropbox/WebDAV backup made | MR-2 |
| Calibre | library folder (Author/Title) | SQLite inside library | n/a (desktop) | n/a | CA-1 |
| Kavita | server folders (watched) | SQLite config dir [OBS] | streamed/downloaded | No — server canonical | KV-1 |
| Lore | Drive `drive.appdata` | Firestore | app storage | No if synced | repo README |

**Design conclusion for Crimson:** canonical originals in a user-chosen folder (local, Drive-appdata-style, or any WebDAV/S3-compatible endpoint); metadata in a local SQLite DB that is itself backed up beside the files; device copies are a disposable LRU cache. Storage accounting must count originals only (BookFusion's one good billing idea) and be visible in-app.
