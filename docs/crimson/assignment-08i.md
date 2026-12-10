# Assignment 08I — local audiobook playback

## Delivered

The existing verified local importer accepts audio candidates (MP3, M4A, M4B, AAC, FLAC, OGG, WAV), validates a real Android audio track/duration, verifies the source twice, hashes, detects duplicates and copies to private storage using the existing journal/recovery flow. The original provider file is never deleted. Android metadata title/artist and embedded cover are extracted when available. Files not parseable as audio are rejected; a recognized extension is not proof of decoding support. Current import ceiling is 512 MiB.

Audiobooks are `Book`/`BookFile` shelf items and can be filtered as AUDIO. A Media3 ExoPlayer/MediaSessionService supplies a background session, audio focus and headphone-disconnect handling, Media3 notification/lock-screen integration, play/pause, ±15-second seeks, speed, compact Now Playing and an expanded plum/rose player with optional artwork. Restoration reconnects the last active audio in a paused state after app process recreation; the user can resume. An independent Room listening record stores file ID, position/duration milliseconds, speed, last-played time, completion and monotonic revision; saves occur periodically and on seek, pause, speed change, completion and service shutdown. It does not write EPUB/PDF reading positions.

## Verification and scope

[Focused CI 47391870092](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47391870092) PASS JVM tests/build and API 29 emulator generated WAV import, invalid file rejection, duplicate detection, private-copy use after source deletion, play/pause, ±15s seek, speed, background progress, screen-off progress, notification play/pause, offline force-stop and new-process visible-time restoration. Connectivity is asserted offline in seed and restart. Two DB tests passed: v6→v7 migration (reconstructed v6 schema) and revision/ebook-progress independence. The 90-second WAV is generated PCM, not a broad audio corpus. [Player screenshot](evidence/08i-player.jpg) is a real emulator capture, visually inspected; the test WAV has no artwork.

[47387276783](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47387276783) failed an exact displayed-time assertion after force-stop. Subsequent [47388490858](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47388490858) and [47390345134](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47390345134) passed. The service now avoids checkpointing transient media-transition positions and error states; the earlier intermittent mismatch's precise cause is not established. Do not treat a few passes as universal process-death proof.

The existing PR foundation workflow also ran automatically and [47391870173](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47391870173) passed; an earlier [47391103692](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47391103692) failed the existing shelf viewport assertion, before test playback was explicitly stopped during fixture cleanup.

Only **WAV** has actual emulator playback evidence. MP3, M4A, M4B, AAC, FLAC and OGG remain **UNVERIFIED**, and accepting an audio track is not a guarantee that its codec/profile plays. Audiobook chapters, sleep timer, multi-file books and audio bookmarks are not implemented. API 33+ notification permission and lock-screen control on physical devices are unverified. Abrupt process death between checkpoints can lose up to the checkpoint interval; no claim of lossless recovery. The original 08G EPUB/PDF acceptance results are unchanged. Overall offline acceptance remains FAIL.

## Changed files

* `AudioMetadata.kt`, `FileInspector.kt`, `ImportJournal.kt`, `LocalLibrary.kt`: audio validation, metadata, verified import/recovery and Room v7 with `listening_positions` / v6→v7 migration.
* `AudioPlaybackService.kt`, `AudioPlayer.kt`, `MainActivity.kt`, `Bookshelf.kt`, app manifest and `app/build.gradle.kts`: Media3 service/session, player interface, shelf routing, permissions and dependencies.
* `AudioJourneyTest.kt`, `AudioRestartTest.kt`, `LibraryDatabaseTest.kt`, `LegacyMigrationRestartTest.kt`, `FileInspectorTest.kt`, debug `FixtureProvider.kt`: targeted tests and existing migration-path updates.
* `.github/workflows/crimson-audio.yml`: focused audio unit/build and emulator journey; the existing foundation workflow can still run automatically for PR changes. `docs/crimson/known-issues.md` records open issues.

Next: validate additional real MP3/M4B/AAC/FLAC/OGG files on devices, test codec failures and API 33+ notifications, and add genuine chapter navigation when supported without fabricating chapters. Review Media3/transitive license and packaged notices before release.
