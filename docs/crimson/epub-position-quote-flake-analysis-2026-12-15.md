# "Position quote not visible" (EpubReaderJourneyTest.kt:145) — flake analysis, 2026-12-15

## Verdict: test-side race, not an app defect (and not introduced by this branch)

### The failing assertion
`EpubReaderJourneyTest.opensNavigatesBookmarksAndRestoresImportedEpub`, line 145:

```kotlin
assertTrue("Position quote not visible", ReadiumTestProbe.waitForQuote(instrumentation, savedQuote, savedSelector))
```

It runs immediately after `repeat(4) { device.swipe(...) }`. Just before it, the test
`waitUntil`s for the **DB** row `books.epubLocator` to have a `#passage-N` cssSelector,
progression > 0.01 and a non-blank highlight — then latches that quote/selector and requires
the quote to be **visible in the WebView viewport right now** (30 s poll, never scrolls).

### Why the latch can be stale (the race)
The app writes `epubLocator` from `nav.currentLocator.collectLatest { ... }` in
`ReadiumReaderActivity.kt`:

1. `collectLatest` **cancels the previous collector block on every new page emission** —
   during 4 rapid swipes, in-flight capture blocks for intermediate pages are cancelled.
2. The block itself retries `visibleTextLocator` for up to 40 × 200 ms before giving up
   ("Could not save exact position; try moving slightly") — deliberately **never overwriting
   a good checkpoint with a transient capture failure**.
3. The write is asynchronous: `checkpoint()` → `launchBookCheckpoint` → `dao.saveEpubLocator`
   guarded by `positionRevision` (`LocalLibrary.kt:530`).

The fixture's second chapter has 80 paragraphs `id="passage-N"`, so an **intermediate** page's
checkpoint satisfies the test's `waitUntil` predicate exactly like the final page's. If the test
polls the DB after an intermediate checkpoint lands but before the final page's checkpoint is
written (or after the final block was cancelled mid-retry), it latches a quote whose passage is
no longer on screen; `waitForQuote` then polls for 30 s and fails. On a faster/less loaded
emulator the final write wins the race and the test passes.

The `epub-location` job runs this test with **animations enabled**
(`crimson/ci/epub-location.sh` sets `animator_duration_scale 1` etc. for the transition video),
which widens the race window; the broad foundation suite runs with animations disabled and the
same code passes there.

### Evidence it is not an app defect / not from this branch
1. `git diff 06c4335..HEAD` touches **no** EPUB/Readium/WebView file — `EpubReaderJourneyTest.kt`,
   `ReadiumReaderActivity.kt`, `ReadiumTextLocator.kt`, `BookCheckpoint.kt` are byte-identical to
   base `06c4335`.
2. Head `6ec3101` (run 49651193407): `epub-location` **success**. Head `6f12bdc` (run
   49654177359) differs only by a docs commit, yet `epub-location` failed with the same
   assertion — identical code, opposite outcome ⇒ non-deterministic.
3. The identical failure (`AssertionError: Position quote not visible`,
   `EpubReaderJourneyTest.kt:145`) occurs on branches that do not contain this branch's changes:
   run 49614955963 (`arena/d23de769-lantern`, job 152794223727), run 49613441886
   (`arena/bcd8a6a2-lantern`, job 152788758762), run 49549877516 (job 152560927274).
4. Across the last ~19 integrated runs the job is roughly 50/50 pass/fail with the same message,
   independent of branch — a flake signature, not a regression signature.
5. The restore path itself is separately guarded in the app: on reopen, `restoreLocked` requires
   the saved quote to become visible within 10 s before declaring `RestoreQuality.EXACT`
   ("Saved passage is visible"), and the `EpubRestartTest` iterations 1–3 in `epub-location.sh`
   exercise exactly that reopen path — those passed in the failing run (the failure happened
   before the restart segment, at line 145).

### Residual app-side caveat (by design, not a defect)
If the final page's anchor capture fails all 8 s of retries, no checkpoint is written for that
page, so a reopen restores to the last successfully captured passage. The app deliberately
prefers a slightly older exact position over a wrong one, and announces it in the status line.
This is a durability preference, not incorrect behaviour.

### Non-weakening fix (recommended, not applied unless requested)
Make the latch deterministic instead of relaxing the assertion: after the swipes, wait until the
DB locator is **stable** — two identical consecutive reads ~1 s apart (same cssSelector and
highlight) — before latching, and keep `waitForQuote` unchanged (still requires viewport
visibility, still 30 s, still never scrolls). Optionally also assert that the latched selector
equals the selector of the currently visible passage. This converts the flake into a
deterministic pass/fail without weakening any check.
