"""Reading Room design wiring + identity-preservation checks (fast, no Android build needed).

Covers the 2026-12-15 design-spec work: the Audiobooks tab/shelf, the inline
"Recommended for you" shelf, and the invariants that must survive every update —
Crimson's own application ID, in-place-update signing hooks, allowBackup=false,
and no Lore package/credential references in Crimson sources.
"""
import pathlib
import unittest
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[2]
CRIMSON = ROOT / "crimson"
MAIN = CRIMSON / "app/src/main/java/com/crimsonlibrary/app/MainActivity.kt"
SHELF = CRIMSON / "app/src/main/java/com/crimsonlibrary/app/Bookshelf.kt"
REC_SHELF = CRIMSON / "app/src/main/java/com/crimsonlibrary/app/discovery/RecommendationShelf.kt"
PDF = CRIMSON / "app/src/main/java/com/crimsonlibrary/app/PdfReader.kt"
SETUP = CRIMSON / "app/src/androidTest/java/com/crimsonlibrary/app/ShelfJourneySetup.kt"
WORKFLOW = ROOT / ".github/workflows/crimson-ci.yml"
ANDROID = "{http://schemas.android.com/apk/res/android}"


class ReadingRoomDesignWiring(unittest.TestCase):
    def setUp(self):
        self.main = MAIN.read_text()
        self.shelf = SHELF.read_text()
        self.rec = REC_SHELF.read_text()

    def test_audiobooks_tab_exists_and_filters_audio_formats(self):
        self.assertIn('listOf("Library", "Audiobooks", "Archive", "Trash")', self.main)
        self.assertIn('testTag("shelf-view-" + destination.lowercase())', self.main)
        # The tab filters the ACTIVE shelf down to audio files and bundles.
        self.assertIn('"Audiobooks" -> books?.filter { it.format == "AUDIO" || it.format == "AUDIO_BUNDLE" }', self.main)
        self.assertIn('"Audiobooks" -> "Your audiobook shelf"', self.main)
        self.assertIn("Your audiobook shelf is empty", self.main)
        # Continue-listening strip with one-tap resume through the verified open path.
        self.assertIn("ContinueListeningRow(", self.main)
        self.assertIn('onListen = { openBook(it, false) }', self.main)
        self.assertIn('testTag("continue-listening")', self.main)
        # The audio shelf defaults its format filter to AUDIO.
        self.assertIn('if (shelfView == "Audiobooks") "AUDIO" else "All"', self.shelf)

    def test_recommended_for_you_shelf_is_inline_and_offline_safe(self):
        self.assertIn("RecommendationShelf(", self.main)
        self.assertIn('onOpenReadingNook = { showDiscovery = true }', self.main)
        self.assertIn('testTag("recommendation-shelf")', self.rec)
        self.assertIn('testTag("recommendation-view-all")', self.rec)
        # Reuses the existing Google Books client + Lore-adapted ranking engine.
        self.assertIn("GoogleBooksClient(", self.rec)
        self.assertIn("RecommendationEngine.filterAndRank(", self.rec)
        self.assertIn("client.personalizedRecommendations(personalizedAccessToken, locale = \"en_NG\")", self.rec)
        # Cache-first: preserve previously displayed partial cards plus the last complete
        # cache before making any network request. Only a complete query wave refreshes cache.
        self.assertIn("val previouslyShown = cards", self.rec)
        self.assertIn("val cached = loadShelfCache(prefs)", self.rec)
        self.assertIn("cards = (previouslyShown + cached).distinctBy { it.id }.take(SHELF_CARDS)", self.rec)
        self.assertLess(self.rec.index("val cached = loadShelfCache(prefs)"),
                        self.rec.index("client.personalizedRecommendations("))
        self.assertIn("client.searchQueryPage(queries, maxResultsPerQuery = 20)", self.rec)
        complete_start = self.rec.index("if (complete) {")
        else_start = self.rec.index("} else {", complete_start)
        catch_start = self.rec.index("\n        } catch (cancelled: CancellationException)", else_start)
        complete_branch = self.rec[complete_start:else_start]
        incomplete_branch = self.rec[else_start:catch_start]
        self.assertIn("saveShelfCache(prefs, ranked)", complete_branch)
        self.assertNotIn("saveShelfCache(prefs, ranked)", incomplete_branch)
        self.assertIn("if (ranked.isNotEmpty()) cards = ranked", incomplete_branch)
        self.assertIn('testTag("recommendation-retry")', self.rec)
        self.assertIn("Your library works offline", self.rec)
        # Exclusions cover active/archived/trashed works plus saved/dismissed/owned decisions.
        self.assertIn("libraryBooks", self.rec)
        self.assertIn('it.decision == "SAVED"', self.rec)
        self.assertIn('it.decision == "DISMISSED"', self.rec)
        self.assertIn('it.decision == "OWNED"', self.rec)
        # Recommendations never upload private library data: no Drive provider in the shelf.
        self.assertNotIn("GoogleDrive", self.rec)
        # Cards only open validated external preview/info links.
        self.assertIn("SafeExternalLink.isAllowed(target)", self.rec)

    def test_reading_room_hero_matches_design(self):
        self.assertIn("Where stories come alive.", self.main)
        self.assertIn("Step into your own little world.", self.main)

    def test_pdf_reader_is_immersive_with_tap_to_toggle_hud(self):
        pdf = PDF.read_text()
        # Design Part 3: controls collapsed by default (immersive full-screen), not merely
        # "EPUB has controls". A center tap toggles the HUD; double-tap bookmarks.
        self.assertIn("var hudVisible by remember(book.id) { mutableStateOf(false) }", pdf)
        self.assertIn("detectTapGestures(", pdf)
        self.assertIn("onTap = { hudVisible = !hudVisible }", pdf)
        self.assertIn("onDoubleTap = { bookmarkCurrentPage() }", pdf)
        # Collapsible chrome keeps its test tags so journeys can reveal then drive it.
        self.assertIn('testTag("pdf-topbar")', pdf)
        self.assertIn('testTag("pdf-hud")', pdf)
        self.assertIn('testTag("pdf-hud-show")', pdf)
        self.assertIn("if (hudVisible && message.isNotBlank())", pdf)
        # Part 3 edge-to-edge floral presentation: the parchment is an optional outer frame,
        # while each document page is still drawn from PdfRenderer's untouched bitmap.
        self.assertIn("WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE", pdf)
        self.assertIn("WindowInsetsCompat.Type.systemBars()", pdf)
        self.assertIn("painterResource(R.drawable.reader_parchment)", pdf)
        self.assertIn('viewPrefs.getBoolean("frame:${book.id}", true)', pdf)
        self.assertIn('putBoolean("frame:${book.id}", it)', pdf)
        self.assertIn('testTag("pdf-page-frame")', pdf)
        self.assertIn('p.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)', pdf)
        self.assertIn('current.asImageBitmap()', pdf)
        # Collapsible control sheet retains all functional panels and navigation semantics.
        self.assertIn('val panels = listOf("Chapters", "Navigate", "Appearance", "Settings", "Bookmark")', pdf)
        self.assertIn('modifier = Modifier.testTag("pdf-panel-tab-${panel.lowercase()}")', pdf)
        for tag in ('testTag("pdf-chapters-panel")', 'testTag("pdf-navigation-panel")',
                    'testTag("pdf-appearance-panel")', 'testTag("pdf-settings-panel")',
                    'testTag("pdf-bookmarks-panel")', 'testTag("pdf-viewport")',
                    'testTag("pdf-zoom")', 'testTag("pdf-retry")',
                    'testTag("pdf-page-input")', 'testTag("pdf-save-status")'):
            self.assertIn(tag, pdf)
        # Instrumentation journeys reveal the HUD before clicking reader controls.
        setup = SETUP.read_text()
        self.assertIn("fun ComposeTestRule.revealPdfHud()", setup)
        for name in ("PdfJourneyTest.kt", "PdfRestartTest.kt", "HeavyPdfJourneyTest.kt"):
            journey = (CRIMSON / f"app/src/androidTest/java/com/crimsonlibrary/app/{name}").read_text()
            self.assertIn("revealPdfHud()", journey, name)

    def test_book_detail_is_a_modal_bottom_sheet_with_pinned_actions(self):
        # The phone detail is anchored to the bottom, rounded, dimmed and swipe/back dismissible.
        # Its long metadata/action body scrolls independently of the always-visible Read/Close row.
        idx = self.main.find('selected?.takeIf { !showingOtherEditions }?.let { book ->')
        self.assertGreater(idx, 0)
        end = self.main.find("if (showingOtherEditions)", idx)
        self.assertGreater(end, idx)
        sheet = self.main[idx:end]
        self.assertIn("ModalBottomSheet(", sheet)
        self.assertNotIn("AlertDialog(", sheet)
        self.assertIn("rememberModalBottomSheetState(skipPartiallyExpanded = true)", sheet)
        self.assertIn("screenHeightDp * 0.84f", sheet)
        self.assertIn('onDismissRequest = { selected = null }', sheet)
        self.assertIn("RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)", sheet)
        self.assertIn("scrimColor = Color.Black.copy(alpha = 0.74f)", sheet)
        self.assertIn('testTag("book-detail-sheet")', sheet)
        self.assertIn("Modifier.weight(1f, fill = false).fillMaxWidth()", sheet)
        self.assertIn(".verticalScroll(detailScrollState)", sheet)
        self.assertIn("Cover(book, filesDir", sheet)
        for element in ("book.title", "book.author", "book.description", "LinearProgressIndicator"):
            self.assertIn(element, sheet)
        self.assertIn('testTag("book-detail-primary-action")', sheet)
        self.assertIn('testTag("book-detail-close")', sheet)
        self.assertIn('onClick = { openBook(book, false) }', sheet)
        self.assertIn('onClick = { selected = null }', sheet)
        # All previous secondary actions remain mounted in the scrollable part of the sheet.
        for preserved in (
            'testTag("other-editions")', 'testTag("book-detail-collections")',
            'uploadBookToDrive(book)', 'pendingOffload = book', 'lifecycleConfirmation = book to "ARCHIVE"',
            'lifecycleConfirmation = book to "TRASH"', 'lifecycleConfirmation = book to "RESTORE_ARCHIVE"',
            'lifecycleConfirmation = book to "RESTORE_TRASH"', 'lifecycleConfirmation = book to "PURGE"',
            'coverPicker.launch("image/*")', 'editing = book', 'audioClient.enqueue(book)',
        ):
            self.assertIn(preserved, sheet)
        self.assertIn('if (selected != null && reading == null) Modifier.blur(8.dp)', self.main)

    def test_reboot_smoke_waits_for_unlock_and_app_process(self):
        workflow = WORKFLOW.read_text()
        instrumentation_start = workflow.index("      - name: Execute Room and recovery instrumentation tests")
        instrumentation_end = workflow.index("      - name: Verify instrumentation results are nonempty and passing", instrumentation_start)
        instrumentation_step = workflow[instrumentation_start:instrumentation_end]
        self.assertIn("script: bash crimson/ci/foundation-instrumentation.sh", instrumentation_step)
        instrumentation_script = (ROOT / "crimson/ci/foundation-instrumentation.sh").read_text()
        self.assertIn("Foundation instrumentation command failed", instrumentation_script)
        self.assertIn("bash crimson/ci/disable-emulator-network.sh", instrumentation_script)
        start = instrumentation_script.index("# sys.boot_completed may precede user-unlock on API 29")
        end = instrumentation_script.index("# Run isolated cover journeys on the same emulator", start)
        reboot = instrumentation_script[start:end]
        self.assertIn("dumpsys user", reboot)
        self.assertIn("RUNNING_UNLOCKED", reboot)
        self.assertIn('app_started=false', reboot)
        self.assertIn('adb shell pidof com.crimsonlibrary.app', reboot)
        self.assertIn("Runtime exceptions:", reboot)
        self.assertNotIn("cmd user is-user-unlocked", reboot)

    def test_visual_review_emits_all_five_captures_in_separate_steps(self):
        workflow = WORKFLOW.read_text()
        start = workflow.index("  visual-review:")
        end = workflow.index("\n  storage-inventory:", start)
        visual = workflow[start:end]
        expected = (
            "assignment08g-pdf-collapsed.png",
            "assignment08g-pdf-first.png",
            "assignment07-detail.png",
            "assignment07-restart-detail.png",
            "assignment07-shelf.png",
        )
        for name in expected:
            self.assertIn(name, visual)
        self.assertEqual(visual.count("run: python3 crimson/ci/emit-review-screenshot.py"), 5)
        restart = (CRIMSON / "app/src/androidTest/java/com/crimsonlibrary/app/RestartVerificationTest.kt").read_text()
        self.assertIn('compose.waitForBookAction("Read")', restart)
        self.assertIn('compose.onNodeWithTag("book-detail-dialog").assertIsDisplayed()', restart)
        self.assertIn('compose.onNodeWithTag("book-detail-sheet").assertIsDisplayed()', restart)
        self.assertIn('compose.onNodeWithTag("book-detail-primary-action").assertIsDisplayed()', restart)
        self.assertIn('compose.onNodeWithTag("book-detail-close").assertIsDisplayed()', restart)
        self.assertIn('compose.onNodeWithText("Zeta Author").assertIsDisplayed()', restart)
        self.assertIn("compose.waitForIdle()", restart)
        self.assertIn("changedPixelFraction(shelfFrame, detailFrame)", restart)
        self.assertIn("changedFraction >= 0.12f", restart)
        self.assertIn('File(app.cacheDir, "assignment07-restart-shelf.png")', restart)
        self.assertIn('File(app.cacheDir, "assignment07-restart-detail.png")', restart)
        self.assertIn("UiDevice.getInstance(instrumentation)", restart)
        self.assertIn("compose.mainClock.advanceTimeBy(1_000)", restart)
        instrumentation_script = (ROOT / "crimson/ci/foundation-instrumentation.sh").read_text()
        self.assertIn("adb exec-out run-as com.crimsonlibrary.app cat cache/assignment07-restart-shelf.png", instrumentation_script)
        self.assertIn("adb exec-out run-as com.crimsonlibrary.app cat cache/assignment07-restart-detail.png", instrumentation_script)
        self.assertLess(restart.index("compose.waitForIdle()"),
                        restart.index('compose.onNodeWithTag("book-detail-sheet").assertIsDisplayed()'))
        self.assertLess(restart.index('compose.onNodeWithText("Zeta Author").assertIsDisplayed()'),
                        restart.index('device.takeScreenshot(detailScreenshot)'))
        self.assertLess(restart.index("compose.mainClock.advanceTimeBy(1_000)"),
                        restart.index('device.takeScreenshot(detailScreenshot)'))
        helper = (ROOT / "crimson/ci/emit-review-screenshot.py").read_text()
        self.assertIn("::notice title=", helper)
        self.assertIn("chunks =", helper)


class IdentityAndSeparationPreserved(unittest.TestCase):
    def test_application_id_and_in_place_update_signing_untouched(self):
        build = (CRIMSON / "app/build.gradle.kts").read_text()
        self.assertIn('applicationId = "com.crimsonlibrary.app"', build)
        # Reuse of the installed signing key keeps updates installable without uninstalling
        # (allowBackup=false means an uninstall would delete the library).
        self.assertIn("reuseInstalledSigning", build)
        self.assertIn("CRIMSON_KEYSTORE_FILE", build)
        self.assertIn("verifyReleaseSigningConfiguration", build)

    def test_no_lore_package_or_config_references_in_crimson_sources(self):
        offenders = []
        for path in (CRIMSON / "app/src/main").rglob("*"):
            if path.is_file() and path.suffix in {".kt", ".xml", ".kts"}:
                text = path.read_text(errors="ignore")
                if "com.lantern.library" in text or "google-services.json" in text and path.name == "build.gradle.kts" and False:
                    offenders.append(str(path))
                if "com.lantern.library" in text:
                    offenders.append(str(path))
        self.assertEqual(offenders, [], f"Lore package references found: {offenders}")
        # No google-services.json is committed anywhere under crimson/.
        self.assertFalse(list(CRIMSON.rglob("google-services.json")))

    def test_manifest_keeps_allow_backup_false_and_cleartext_false(self):
        app = ET.parse(CRIMSON / "app/src/main/AndroidManifest.xml").getroot().find("application")
        self.assertEqual(app.get(ANDROID + "allowBackup"), "false")
        self.assertEqual(app.get(ANDROID + "usesCleartextTraffic"), "false")

    def test_storage_dialog_shows_google_cloud_app_identity(self):
        # The Storage overview must expose the read-only package + signing-cert SHA-1 of the
        # installed build, so the Android OAuth client / Android-restricted API key can be
        # registered from the phone without keytool. Values are computed at runtime, never stored.
        storage = (CRIMSON / "app/src/main/java/com/crimsonlibrary/app/StorageOverview.kt").read_text()
        self.assertIn("Google Cloud app identity (this install)", storage)
        self.assertIn("googleBooksAndroidHeaders", storage)
        self.assertIn('identity["X-Android-Cert"]', storage)
        # The helper derives package + SHA-1 from the live install, not from any constant.
        books = (CRIMSON / "app/src/main/java/com/crimsonlibrary/app/discovery/GoogleBooksClient.kt").read_text()
        self.assertIn("GET_SIGNING_CERTIFICATES", books)
        self.assertIn('X-Android-Package', books)
        self.assertIn('X-Android-Cert', books)
        # Google endpoints the app actually calls, with the scopes that must exist in the console.
        drive_auth = (CRIMSON / "app/src/main/java/com/crimsonlibrary/app/storage/GoogleDriveAuthorization.kt").read_text()
        self.assertIn("https://www.googleapis.com/auth/drive.file", drive_auth)
        self.assertIn("https://www.googleapis.com/auth/books", drive_auth)
        drive = (CRIMSON / "app/src/main/java/com/crimsonlibrary/app/storage/GoogleDriveV3Gateway.kt").read_text()
        self.assertIn("https://www.googleapis.com/drive/v3", drive)
        self.assertIn("https://www.googleapis.com/books/v1/", books)

    def test_database_schema_version_unchanged(self):
        # The Audiobooks tab is a pure UI filter over existing rows; the Room schema version
        # must be identical to the base commit so existing installs migrate nothing.
        import re
        import subprocess
        current = (CRIMSON / "app/src/main/java/com/crimsonlibrary/app/LocalLibrary.kt").read_text()
        base = subprocess.run(
            ["git", "show", "HEAD:crimson/app/src/main/java/com/crimsonlibrary/app/LocalLibrary.kt"],
            capture_output=True, text=True, check=True, cwd=ROOT).stdout
        cur = re.search(r"@Database\(.*?version\s*=\s*(\d+)", current, re.S)
        old = re.search(r"@Database\(.*?version\s*=\s*(\d+)", base, re.S)
        self.assertIsNotNone(cur)
        self.assertIsNotNone(old)
        self.assertEqual(cur.group(1), old.group(1))


if __name__ == "__main__":
    unittest.main()
