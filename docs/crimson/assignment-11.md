# Assignment 11: audiobook reliability — partial

**Completion gate not met.** Physical hardware and several interruption/failure paths remain unverified; the generic foundation instrumentation suite also failed. This report does not claim device certification.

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
