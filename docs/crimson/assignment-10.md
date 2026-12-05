# Assignment 10: audiobook increment

## Scope and evidence

Application commit tested: `a28981a5b28603db1c0dcf27d2982f8547db4063`. These are generated-fixture/API 29 emulator results, not real-device certification or universal format claims. [Focused audiobook run 47457649307](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47457649307) passed JVM tests, debug/test APK builds and offline emulator journeys. [Debug APK artifact](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47457649307/artifacts/15906356049) corresponds to that application commit.

- Played and advanced generated MP3 (libmp3lame), M4A AAC, M4B AAC, raw ADTS AAC, FLAC, OGG Vorbis and grouped PCM WAV, after importing from a provider, deleting its source and asserting emulator network disconnection. This demonstrates those fixtures only, not all profiles, containers or devices.
- Generated MP3 ID3 CHAP and M4B Nero `chpl` chapters: details list, next/previous navigation and sleep at the next embedded boundary passed. Other embedded chapter representations, including QuickTime chapter tracks, are not established. File-track navigation is the fallback.
- Grouped WAV ZIP: natural ordering, track navigation, track-end sleep, timed sleep (15-minute UI selection with deadline shortened in the test), and active track/position restoration after force-stop passed. Room 7→8 migration was tested on API 29. ZIP originals remain authoritative, extracted files are disposable cache.
- Two-book queue playback, transition and separate progress passed. Queue contents are not restored after process death; the active book is restored and newly queued books start from the beginning.
- [Existing audiobook integration 47457649005](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47457649005) passed its generated WAV background/screen-off, notification and force-stop checks. Actual headset, Bluetooth, lock-screen interaction and physical-device behavior are **not verified**; API 33+ notification permission behavior is not verified on this API 29 emulator.
- Regression runs passed for [HTML](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47457649087), [documents](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47457649075) and [PDF](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47457649091). Foundation status should be checked separately.

## Implementation and limitations

Media3 service/session provides local playback, focus/noisy-device handling, notification controls, speed and seeking. The compact/expanded player and details integrate with the existing library, collections and series. Position, track, duration, speed and completion are saved with revision guards; current embedded chapter is derived from position. Private original files are retained. The validator checks audio track, duration and first-sample encryption flags, but cannot certify every unsupported/encrypted file: a later encrypted sample or unsupported codec may fail at playback. No DRM circumvention is attempted.

Chapter parsing is bounded and handles ID3 CHAP or MP4 Nero `chpl` only. Chapter sleep is checked periodically and track sleep pauses after auto-transition, not at an exact sample. Playback, UI and restoration on real devices and diverse third-party audiobook files remain unverified. Import completion under genuine process death, provider integrity issues, release license review and overall offline acceptance remain open; see `known-issues.md`. There is no general book deletion UI.
