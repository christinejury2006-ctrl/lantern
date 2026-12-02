# Storage provider reality (prices/limits checked Dec 2026 — re-verify before shipping)

**Reminder enforced throughout: Google's free 15 GB is shared across Drive + Gmail + Photos. `appDataFolder` lives inside that same quota — it is hidden, not extra. No provider below gives unlimited free storage.**

| Provider | Genuinely free? | Limits | API / auth | Deletion | Portability | Offline | Hidden costs |
|---|---|---|---|---|---|---|---|
| Android local / SAF | Yes (device storage) | device capacity; SAF grant can be revoked | SAF/`ContentResolver`, persisted URI grants | user/app deletes copy; originals elsewhere untouched | copy-out always possible | full | none; device loss = loss without backup |
| Google Drive (folder) | 15 GB shared quota, then paid (Google One 100 GB ≈ $1.99/mo class) | file ≤5 TB; API quotas per project | Drive API, OAuth, `drive.file` scope = app-created/picker-selected only | trash → permanent after 30 days | excellent (files visible) | Drive app caches; API needs own cache | quota shared with Gmail/Photos fills silently |
| Drive appDataFolder | Same 15 GB (not additional) | hidden from user UI | same OAuth | app/user can wipe | poor (invisible to user) | same | users can't see/recover files manually |
| WebDAV (self/other) | depends — free if user's NAS/server exists | server-defined | DAV + basic/app passwords | server-defined | excellent (open protocol) | client must cache | user runs server (power, maintenance) |
| S3-compatible | No — usage-paid (e.g. ≈$0.005–0.023/GB/mo storage; requests/egress vary; some have free tiers w/ egress fees) | effectively elastic | S3 API, access keys | immediate, versioning optional | excellent (de-facto standard) | client cache | egress on every cloud read; per-request fees |
| Self-hosted BookOrbit-style | Hardware the user already owns | disk size | HTTP API/OPDS-ish, own auth | user-controlled | total (files+DB export) | LAN/offline via downloads | electricity, admin burden, AGPL if reusing BookOrbit code |

## Realistic totals (storage only; egress at ~1 full-library re-read/yr)
| Library | Google One | S3-class @$0.015/GB | WebDAV on own NAS | Local-only |
|---|---|---|---|---|
| 15 GB | $0 if quota truly free (rarely is), else 100 GB tier ≈$24/yr | ≈$2.70/yr + requests | $0 marginal | $0 |
| 22 GB (Exp corpus) | ≈$24/yr | ≈$4/yr + egress | $0 | $0 |
| 50 GB | ≈$24/yr | ≈$9/yr + egress | $0 | $0 |
| 100 GB | ≈$24/yr (100 GB tier) | ≈$18/yr + egress | $0 | $0 |

## Decision implications
Default = local/SAF (free, offline, sovereign). Optional providers in order: WebDAV (user infrastructure), Drive folder via picker (visible files beat appDataFolder for books; reserve appData for tiny manifests), S3 (power users). Egress makes "stream from cloud every read" expensive anywhere — Crimson downloads/caches, never streams books per-page from object storage.
