# Cost & subscription comparison (prices fetched 2026; verify before quoting users)

| Option | Recurring cost | What you get | Lock-in risk |
|---|---|---|---|
| BookFusion Casual | $1.99/mo ($18.99/yr) | 5 GB cloud library | vendor quota; downgrade forces deletion to fit caps [DOC] |
| BookFusion Advanced | $4.99/mo ($47.99/yr) | 20 GB, family of 2, realistic TTS | same |
| BookFusion Power | $9.99/mo ($95.99/yr) | 100 GB, 4 GB files, family of 5 | same |
| Kavita+ (optional) | $4/mo per server | external metadata/scrobbling only; base free forever [DOC] | none for base |
| BookOrbit self-host | ~$0 (own hardware/power) | everything, unlimited | none; you are the operator |
| Moon+ Pro | one-off (Play listing) | reader features, no storage | none |
| PocketBook Cloud | free tier | sync storage | provider |
| Google Drive (Crimson option) | user already pays / free 15 GB shared | appdata folder invisible to quotas UI but counts on Drive quota | provider, mitigated by abstraction |
| Object storage (Crimson option) | ≈$0.005–0.023/GB/mo (S3-compatible class) | 100 GB ≈ $0.50–2.30/mo | low with S3 API portability |

**Blueprint conclusion:** Crimson's default should cost the user $0 recurring (their existing Drive/WebDAV/NAS), with an optional bring-your-own-S3 path; a BookFusion-style hosted tier, if ever offered, must adopt the Kavita+ rule — never gate base features or the user's own files.
