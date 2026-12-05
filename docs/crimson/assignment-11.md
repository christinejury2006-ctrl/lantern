# Assignment 11: audiobook reliability and 11B follow-up

**Historical Assignment 11 report:** the original gate was incomplete. The 11B update below supersedes the historical queue, focus and foundation results. Physical-device testing remains unverified; this report does not claim device certification.

## Architecture and changes

- `AudioPlaybackService.kt` persists one versioned queue snapshot in the existing `audio-session` preferences: ordered Media3 IDs and track names, current ID/index and position, speed, repeat and shuffle. It reconstructs entries from Room book/file records and private originals, filters missing entries, and never applies a missing current track's position to a different item. Restore is paused. A controller that populates the player during asynchronous restore wins. Room remains the source of per-book, revision-guarded listening checkpoints; no database schema change or migration was introduced.
- `AudioPlayer.kt` surfaces a warning when entries cannot be restored. `AudioChapters.kt` adds bounded FLAC Vorbis-comment `CHAPTERnnn`/`CHAPTERnnnNAME` parsing with sorted timestamps, duplicate and invalid handling. Existing ID3 and MP4 parsers remain. The Media3 session, audio focus and noisy handling were retained.
- `AudioQueueRecoveryTest.kt` and `audio-expansion.sh` stage two grouped books, force-stop, `kill -9` and missing-source recovery. `AudioChapterMalformedTest.kt` tests absent/malformed metadata, sorting, duplicate and invalid FLAC comments. `AudioQueueTest.kt` injects an Android noisy broadcast. `audio-api33.sh` and its workflow test notification permission denied/granted and existing playback journey.

## Verified

Application/test commit: `1fcb1e9949e91c5ecf83f985ac3a1e470275b555`. Fresh debug build and [APK artifact](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47503067104/artifacts/15925652700).

- [API 29 focused audio run 47503067104](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47503067104): JVM and APK builds, two multi-track books restored in order after force-stop and after an actual `kill -9`, second book/second track and approximately 9 seconds retained, paused state retained. Deleting the first book's private original before relaunch left the second book's tracks and position intact. The test uses generated WAV ZIPs; it does not cover an unavailable current book.
- Same run: generated MP3/libmp3lame, M4A/M4B AAC, raw ADTS AAC, FLAC, OGG Vorbis and grouped PCM WAV playback, independent checkpoints, sleep timer, ID3/MP4/FLAC chapter navigation, missing/malformed chapter fallback and Room 7→8 migration. File formats are fixture-specific, not universal compatibility.
- [API 33 run 47503067081](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47503067081): denied POST_NOTIFICATIONS with queue playback and a simulated noisy broadcast; granted permission with background/screen-off playback and notification pause/play controls. The broadcast is not a physical unplug or Bluetooth disconnect.
- [API 29 existing audio integration](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47503067064), [HTML](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47503067077), [PDF](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47503067142) and [document](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47503067046) targeted workflows passed.

## Chapter compatibility

| Metadata | Status |
| --- | --- |
| ID3 CHAP | Generated MP3 titles, timestamps and navigation/sleep verified on API 29. |
| MP4 Nero `chpl` | Generated M4B titles, timestamps and navigation/sleep verified on API 29. |
| FLAC Vorbis comments `CHAPTERnnn` and `CHAPTERnnnNAME` | Generated FLAC playback/navigation/sleep and synthetic ordering/invalid/duplicate tests passed on API 29. Limited to `HH:MM:SS.mmm` and three to six digit IDs. |
| QuickTime chapter tracks, OGG comments and other metadata | Not implemented or verified. Track navigation is the fallback; no chapters are invented. |

## Partially verified / not verified

- Queue position is snapshotted at intervals while playing; abrupt termination can lose roughly the latest two seconds. Repeat/shuffle, reboot, malformed stored JSON, active missing item, inaccessible mid-playback file, different versions of a track with the same ID/title, and extreme/racing queue mutations need targeted tests. Shuffle's exact randomized playback order is not saved. Reconstructed entries are validated by ID/title and file presence, not hash. Missing items are skipped and a warning is shown; position is not transferred to another item.
- There is no physical wired headset, Bluetooth or real-device testing. Incoming calls, competing focus owners/ducking/resume, service-stop, lock-screen, notification behavior when permission is denied beyond playback/no crash, and reconnect/session-duplication cases are not fully tested. Decoder errors, unsupported codecs and disappearing files need further isolated recovery tests.
- [Foundation 47503067116](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47503067116) failed generic API 29 instrumentation: three audio tests and a MOBI test require separately seeded/staged fixtures, and a library UI journey timed out. The newly staged queue tests are skipped outside their harness. This is not a successful consolidated full-suite regression.
- Overall offline/import acceptance and release notices remain open as recorded in `known-issues.md`. No Android migration was made for this assignment.

## Assignment 11B follow-up (current evidence)

Tested commit: `bf544e013b41e8c9b6ec8d193d579f0590ccd7c6`. [Fresh debug APK](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47528254834/artifacts/15936790870). No Room schema version change or migration was made.

### Verified — API 29 emulator

[Focused audio run 47528254834](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47528254834) built the debug and instrumentation APKs and passed:

- Missing **current track**: a test-only modified ZIP removes the selected second track, then force-stop/relaunch reconstructs three remaining items in order. The first available item is selected at zero and **paused**, a specific warning tells the user to choose or press play, and the removed track's separate checkpoint is unchanged. Modifying the ZIP is test fixture manipulation, not production original replacement.
- Missing **current book / multiple tracks**: deletion of the current test book's original removes both of its tracks. The two tracks of the other book remain ordered and paused at zero; the affected book's checkpoint remains unchanged. Missing a non-current book also passed. The service now suppresses checkpointing the fallback until an explicit seek/play.
- Actual emulator reboot: boot ID changed; after boot, an explicit app relaunch restored both books, all four tracks, the second book's second track, approximately nine seconds, and paused state. This is **not** automatic service startup or automatic playback after reboot. Force-stop and process kill recovery also passed.
- Focus: a separately installed test APK with a different Android UID requested transient focus twice and abandoned it; playback paused and resumed each time. Its permanent focus request stopped playback, which did not restart when focus was abandoned. A separate same-process transient requester was used to stop the service during an interruption; the test checked that the service disappeared, released focus, reconnected, and observed paused restoration. Two simultaneous controllers were checked against one running playback service. This exercises specific paths, not all possible session races or phone-call policies.
- Generated MP3, AAC in M4A/M4B and ADTS, FLAC, OGG Vorbis, and grouped WAV regression, chapters/sleep, malformed chapter handling and migration. The same run covers a simulated noisy-route broadcast, not real headset removal.

[Android 13 run 47528254905](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47528254905) passed denied notification permission playback and, with permission granted, notification pause/play plus background/screen-off playback.

### Verified — broad regression and failure investigation

[Foundation run 47528254995](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47528254995) passed the broad API 29 suite and its separately staged recovery journeys; [audiobook](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47528254866), [document/MOBI](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47528254873), [PDF](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47528254929), and [HTML](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47528254875) focused workflows passed. Fixture-dependent audio restart/format/chapter and MOBI journeys are explicitly skipped only in the generic foundation invocation and run in their dedicated fixture-seeding workflows; their assertions were not removed.

The earlier fixture failures came from running those staged tests without their generated audio, seeded MOBI, or prior force-stop seed. The library UI timeout was caused by expecting two cards to be composed together in a lazy list. Its test now scrolls to each item and checks their scroll/viewport ordering rather than discarding the sort assertion. No evidence tied that timeout to Assignment 11 playback changes. A subsequent audio regression exposed a separate checkpoint-vs-book-deletion race: the Room file-existence check and checkpoint write now share one transaction, with a deletion test.

### Partially verified and not verified

- Wired headset and Bluetooth unplug/reconnect, hardware media keys, speaker routing and real lock-screen behavior: **not verified**, because physical hardware was unavailable. The noisy broadcast is simulated. Incoming phone calls, actual Bluetooth control metadata, ducking and races across multiple simultaneous sessions remain unverified.
- The two-controller check confirms one running service for that scenario, not a mathematical guarantee against duplicate sessions in every race. Reboot with unavailable files is covered by separate reboot and missing-file tests, not a combined reboot-with-missing fixture. Repeated focus and permanent focus came from the separate test APK; service destruction during interruption used the same-process focus requester.
- Queue position still checkpoints approximately every two seconds while playing. Missing entries are dropped from the rebuilt snapshot, so returning a formerly missing file does not automatically reinsert it. Device diversity, corruption during active decoding and broader offline/import acceptance remain open.
