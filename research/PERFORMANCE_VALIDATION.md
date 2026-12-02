# Performance validation — sandbox results (NOT Android results)

Environment: this Linux sandbox (Python 3.11/SQLite FTS5, Pillow). **Synthetic sandbox numbers only — no Android device was available; do not quote these as phone performance.** Prior 1,000-book experiment retained (`experiments/EXPERIMENTS.md` Exp 01: index 9 ms, search ≈0.07 ms/query).

## 10,000-book run (seed 7, larger records: long titles, descriptions up to 200 chars, tags, series)
| Test | Result |
|---|---|
| Insert 10k metadata rows | 0.038 s |
| FTS5 rebuild | 0.031 s |
| Search (100 queries, avg) | 0.108 ms/query |
| Duplicate detection (GROUP BY sha256 over 10k) | 7.1 ms, 0 dup groups (as constructed) |
| DB size / zlib-compressed | 3.68 MB / 0.75 MB |
| Export (read+compress) | 0.056 s |
| Import (decompress+load+count=10,000 verified) | 0.014 s |
| SHA-256 throughput | ≈987 MB/s (200 MB in-memory) |
| Cover thumbnail 800×1200→200×300 JPEG | 7.66 ms/image (≈130/s) |

## Interpretation & limits
At 10k books every portable-DB operation is sub-second even before optimisation; the design risk is not SQLite, it is (a) file hashing of real multi-GB libraries (987 MB/s is in-memory CPU speed — real flash I/O will be 3–10× slower; budget background hashing), (b) thumbnail decode of real covers (synthetic solid-colour covers compress trivially), (c) Android-main-thread discipline. Required on-device rerun before Phase-1 gate: same corpus generator on a mid-range phone, Room (not raw sqlite3), cold start, low-storage device.
