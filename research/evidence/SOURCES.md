# Evidence & source register
Fetched or inspected for this study (Dec 2026). [OBS]=source inspected · [DOC]=official docs/marketing · [INF]=inference, labelled in reports.

| ID | Source | Type | Used for |
|---|---|---|---|
| BF-1 | bookfusion.com/pricing (all chunks) | DOC | plan caps: Free 10 books/50MB, Casual 5GB $1.99, Advanced 20GB $4.99, Power 100GB $9.99; sync on all tiers |
| BF-2 | BookFusion pricing FAQ | DOC | storage counts uploaded cloud files; downgrade must fit caps |
| BF-3 | docs.bookfusion.com — Uploading on Web, Supported Formats | DOC | upload flow, DRM-free only, free=10 books |
| BO-1 | BookOrbit repo (local clone /tmp/refs/bookorbit): packages/types, docker-compose | OBS | NestJS+Vue+PostgreSQL/pgvector, DEFAULT_FORMAT_PRIORITY, format-priority.ts, Foliate-js vendored reader |
| BO-2 | bookorbit.app/migration | DOC | overlay migrations, MIGRATION_IMPORT_ROOT safety |
| BO-3 | Third-party BookOrbit migration write-ups (GitHub) | DOC | pg_dump+.env+files backup/restore, Refresh covers+Scan |
| BO-4 | Helm chart for BookOrbit (GitHub santisbon/books) | OBS | 3-archive backup consistency caveat |
| PB-1 | PocketBook Reader — Google Play + App Store listings | DOC | 26 formats, PocketBook Cloud, Drive/Dropbox, DRM/LCP, dev reply on local loss |
| PB-2 | PCMag reader roundup | DOC | Drive/Dropbox/OneDrive access pattern |
| MR-1 | Moon+ Reader — Google Play (Pro) | DOC | gestures, 5 flip + 5 auto-scroll, themes, stats |
| MR-2 | moondownload.com | DOC | format list, Dropbox/WebDAV sync, OPDS/Calibre |
| CA-1 | Calibre repo (local clone /tmp/refs/calibre): src/calibre/db, ebooks/metadata | OBS | duplicates surfaced not merged, metadata sources, FTS |
| KV-1 | Kavita repo (local clone /tmp/refs/kavita): Kavita.API/Services, Kavita.Database | OBS | scanner services, SQLite, backup service, OPDS/Kobo/KOReader |
| KV-2 | wiki.kavitareader.com Kavita+ | DOC | $4/mo, base never gated policy |
| KV-3 | kavitareader.com | DOC | scope: manga/comics/EPUB/PDF, readers |

Not accessed (honest gaps): BookFusion/PocketBook/Moon+ internals (closed source), any target app binary or user account, the supplied Crimson concept video (absent from repo), Trove (no references exist in repo), BookOrbit cover/pagination runtime behaviour beyond source structure.
