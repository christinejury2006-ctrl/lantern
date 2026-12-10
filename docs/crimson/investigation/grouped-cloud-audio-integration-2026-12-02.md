# Grouped cloud-audio playback integration — 2026-12-02

Follow-up to `0faa175`; see the commit containing this report for the exact revision. Staged dirty shared files from HEAD-derived snapshots without replacing shared working copies.

## Implemented, not yet verified
- `storage/AudioBundleProof.kt`: caches the downloaded grouped-audio manifest only after its complete archive digest, size, ordered track identities and track checksums match; verifies it again when reused. Does not delete the original. A missing, invalid or ambiguous mapping fails closed.
- `MainActivity.kt`: grouped cloud-only open resolves the verified archive, fetches/validates its manifest if no valid local proof exists, and checks temporary download/mapping/extraction admission. The user can explicitly approve over the 200 MiB preferred budget, but never the 1 GiB threshold.
- `AudioItems.kt`, `AudioPlayer.kt`: cloud grouped playback requires matching cached archive and proof, reserves track extraction before preparing the Media3 queue, and can reuse surviving verified files offline. Service restarts use the same verification; automatic restart cannot silently approve an over-preferred-budget extraction and may require reopening from the shelf. Android may evict cache; a lost archive/proof or track files needs redownload or local restore.
- `androidTest/.../storage/AudioBundleProofTest.kt`: adds archive/track proof validation and tamper cases (not run).

## Limits / evidence
- `python3 crimson/tests/check_phase0.py` passed 4. Tree-sitter syntax checks on new proof, audio items and isolated main block passed; neither compilation nor type checking. `git diff --cached --check` before commit.
- No Java/Android SDK/emulator/adb; no Android compilation, instrumented tests, actual Media3 playback/service restart, live Drive or physical-device checks were run. These integrations require end-to-end validation before release.
- Audiobook offload remains intentionally blocked; queue cloud restore still requires local originals; background queue restart can require renewed storage approval; grouped cache lifetime/cleanup and corrupt-proof recovery need work. Storage limits only cover participating writers and in-process leases, not global crash/power-loss atomicity. Drive same-key overwrite remains non-transactional. Edition-link cloud reconciliation and broader acceptance gates remain unfinished. This is not a claim of complete project delivery.
