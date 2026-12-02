# Backup during active imports — isolated PoC report
**Label: EXECUTED (sandbox, Python sqlite3 = same SQLite engine/file format Room uses; Android/Room path UNTESTED).** Suite: `research/verification/backup_during_import_tests.py` — 6/6 PASS.

| Case | Result |
|---|---|
| B1 backup before import | 50 committed rows, integrity ok |
| B2 backup *during* uncommitted import (separate connection) | snapshot contains exactly the last committed state (50), integrity ok — **never a torn/partial import** |
| B2b backup after commit | all 100 rows — snapshots are atomic pre- or post-transaction |
| B3 process killed mid-import | DB intact, uncommitted transaction rolled back by WAL recovery |
| B4 process killed mid-backup | partial file without manifest is invalid; source untouched |
| B5 restore after interrupted ops | manifest hash verified, 100 rows restored |

## Findings
1. SQLite Online Backup API from a **separate connection** yields a consistent last-committed snapshot concurrent with a writer. Room equivalent: `VACUUM INTO` or backup API on a fresh `SupportSQLiteOpenHelper` connection.
2. ⚠️ Backup attempted on the **same connection that holds an open write transaction hangs** (observed: first version of this PoC deadlocked until timed out). Implementation rule: never snapshot from the DAO/transaction connection; snapshot service opens its own connection and sets a busy timeout.
3. Manifest written **last** (after DB + files + checksums) is the validity marker; anything without it is garbage to clean, never to restore.

## Recommended strategy (for the development workstream)
Imports run in one Room transaction per book (file staged → hash → row insert → rename). Backups: pause new import starts (in-flight import may finish), open separate connection, checkpoint, snapshot to staging dir, hash files, write manifest last, fsync, atomic rename of backup dir. Restore mirrors this (staging → verify → swap), per Assignment 04 matrix.
