# Cross-application feature matrix

Key: ● yes · ◐ partial/tier-gated · ○ no · ? unknown. Label type in brackets.

| Capability | BookFusion | BookOrbit | PocketBook | Moon+ | Calibre | Kavita | Lore |
|---|---|---|---|---|---|---|---|
| Cloud library of own files | ● [DOC] | ◐ self-host | ● PocketBook Cloud | ○ (Dropbox files) | ○ | ◐ self-host | ● Drive appdata |
| Offline reading | ● all tiers | ● | ● | ● | ● | ● | ● |
| Progress sync | ● | ● KOReader [DOC] | ● | ◐ Dropbox/WebDAV backup | ○ | ● | ● Firestore |
| Bookmark/annotation sync | ● | ● | ● | ◐ backup | ○ | ● | ● Firestore |
| Audiobooks | TTS/read-along ● | formats ● (m4b/mp3/flac) | MP3/M4B ● | TTS ● | ○ | ○ | ○ |
| Self-hostable | ○ | ● Docker | ○ | ○ | ● desktop | ● Docker | ○ |
| Format breadth (see FORMAT_MATRIX) | 4+ | 17 | 26 | 20+ | widest | 8+ | 2 |
| Conversion | ○ | ○ | ○ | ○ | ● ● | kepubify ◐ | ○ |
| Duplicate detection | ? [UNK] | format-priority grouping [OBS] | ? | ? | ● [OBS] | ◐ series | ○ |
| Full-library export | ? [UNK] | ● files+pg_dump | ◐ Files app | ◐ | ● | ● backup | ◐ Drive files |
| Social/sharing | loans/family ● | multi-user ● | ○ | ○ | ○ | multi-user ● | ○ |
| OPDS | ○ | ○ | ○ | ● client | ◐ server | ● | ○ |
| Free tier limits | 10 books | none (own server) | cloud free | ads (free) | none | none base | none |
| Cost | $1.99–$9.99/mo | own hosting | free + store | one-off Pro | free | $4/mo optional + | free |
