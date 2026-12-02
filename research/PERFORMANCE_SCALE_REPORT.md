# Performance scale report — SANDBOX ONLY (not Android)
Executable: `research/verification/scale.py`. Python 3.11/SQLite FTS5, synthetic metadata (seed 11; titles/authors/series/tags/descriptions, sizes 0.3–80 MB metadata-only — file bytes not created, so I/O of real libraries is not represented). Peak RSS = Python process, not app memory.

| Books | Import | FTS index | Search ×100 | Dup scan | DB | DB zip | Export | Restore | Peak RSS |
|---|---|---|---|---|---|---|---|---|---|
| 10,000 | 0.07s | 0.05s | 17ms | 0.012s | 3.4MB | 0.8MB | 0.07s | 0.02s | 37MB |
| 25,000 | 0.15s | 0.08s | 21ms | 0.022s | 8.6MB | 2.0MB | 0.15s | 0.04s | 77MB |
| 50,000 | 0.31s | 0.17s | 37ms | 0.045s | 17.6MB | 4.0MB | 0.31s | 0.08s | 143MB |
| 100,000 | 0.65s | 0.35s | 78ms | 0.098s | 35.1MB | 8.0MB | 0.60s | 0.16s | 265MB |

Scaling is near-linear; even 100k books (far beyond personal libraries) keeps search <1ms/query and backup <1s *for metadata*. Limitations: (1) no real file hashing (at ~1GB/s CPU, a 22GB library ≈ minutes on flash — background job); (2) solid-colour synthetic covers flatter thumbnail cost (7.66 ms measured in Assignment 03); (3) Android Room, flash I/O, thermal limits unmeasured — **blocked, requires device**; (4) FTS content-table joins on Android SQLite may differ. Conclusion: SQLite capacity is not a Crimson risk at any plausible scale; Android validation is still owed.

## Assignment 05 addendum
No new scale runs were needed: Assignment 04 covered 10k–100k with near-linear results. Android reproduction requires: JDK17+SDK34, the corpus generator ported to a Room instrumentation test, a mid-range device, cold/warm runs, and flash-real file bytes (hashing is the dominant real cost: budget ~22 GB ≈ minutes). Until then all numbers remain **sandbox-synthetic**. File-size distribution note: metadata tests used sizes as data only; a byte-real 100k library is impractical (≈TB) and unnecessary — personal libraries are ≤10k.
