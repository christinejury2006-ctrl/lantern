package com.crimsonlibrary.app

import android.os.Bundle
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.app.AlertDialog
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.toUrl
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.epub.EpubParser
import java.io.File
import java.util.UUID

// Checkpoints continue after the reader activity leaves; only a completed Room update is acknowledged.
private val readerCheckpointScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

internal enum class RestoreQuality { EXACT, APPROXIMATE, UNAVAILABLE, SOURCE_CHANGED }

@OptIn(ExperimentalReadiumApi::class)
class ReadiumReaderActivity : FragmentActivity() {
    private val dao by lazy { LibraryDatabase.get(applicationContext).library() }
    private val annotationRepository by lazy { EpubAnnotationRepository(dao) }
    private var activeFileAssetId: String? = null
    private var activeReaderSessionId: String? = null
    private var annotationBridge: ReadiumEpubAnnotationBridge? = null
    private val preferences by lazy { getSharedPreferences("epub-reader-settings", MODE_PRIVATE) }
    private var publication: Publication? = null
    private var navigator: EpubNavigatorFragment? = null
    private var book: Book? = null
    private lateinit var status: TextView
    private var lastAnchor: Locator? = null
    private var checkpointSequence = 0L
    private var closing = false
    private var reflowInProgress = false
    private var restoreLocked = false
    private var settingsJob: Job? = null
    private var readLease: com.crimsonlibrary.app.storage.StorageCoordinator.Lease? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // Fragment constructors require a live Publication. Reopen it from the durable book ID
        // after process recreation instead of asking FragmentManager to restore a stale instance.
        super.onCreate(null)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xfff5e9d1.toInt()) }
        val toolbar = LinearLayout(this)
        fun action(label: String, click: () -> Unit) {
            toolbar.addView(Button(this).apply { text = label; isAllCaps = false; textSize = 12f; minWidth = 0; setPadding(2, 0, 2, 0); setOnClickListener { click() } }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        action("Library") { finish() }
        action("Contents") { showContents() }
        action("Marks") { showBookmarks() }
        action("Highlight") { saveHighlight() }
        action("Highlights") { showHighlights() }
        action("Aa") { showSettings() }
        root.addView(toolbar)
        status = TextView(this).apply { text = "Opening EPUB…"; setTextColor(0xff392d2b.toInt()); setPadding(16, 4, 16, 4) }
        root.addView(status)
        val legacyWarning = TextView(this).apply {
            setTextColor(0xff7a1d32.toInt()); setPadding(16, 4, 16, 4); visibility = View.GONE
        }
        root.addView(legacyWarning)
        fun restoreOutcome(quality: RestoreQuality, explanation: String) {
            legacyWarning.text = "${quality.name}: $explanation"
            legacyWarning.visibility = View.VISIBLE
        }
        val container = FragmentContainerView(this).apply { id = View.generateViewId(); contentDescription = "EPUB document" }
        root.addView(container, LinearLayout.LayoutParams(-1, 0, 1f))
        val footer = LinearLayout(this)
        fun footerButton(label: String, click: () -> Unit) {
            footer.addView(Button(this).apply { text = label; isAllCaps = false; textSize = 12f; minWidth = 0; setPadding(2, 0, 2, 0); setOnClickListener { click() } }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        footerButton("Previous") { navigator?.goBackward() }
        footerButton("Bookmark") { addBookmark() }
        footerButton("Next") { navigator?.goForward() }
        root.addView(footer)
        setContentView(root)
        val id = intent.getStringExtra("bookId") ?: run { finish(); return }
        readLease = com.crimsonlibrary.app.storage.BookAccess.read(applicationContext, id)
        if (readLease == null) { status.text = "This book is being offloaded. Please try again."; finish(); return }
        getSharedPreferences("reader-state", MODE_PRIVATE).edit().putString("activeBookId", id).apply()
        lifecycleScope.launch {
            try {
                val row = withContext(Dispatchers.IO) { dao.getBook(id) } ?: error("Book no longer exists")
                val record = withContext(Dispatchers.IO) { dao.allFiles().firstOrNull { it.bookId == id && it.format == "EPUB" } } ?: error("EPUB file not found")
                activeFileAssetId = record.id
                val requestedPayload = intent.getStringExtra("payloadPath").orEmpty()
                val file = if (requestedPayload.isNotBlank()) File(requestedPayload).canonicalFile
                    else File(filesDir, "originals/${record.relativePath}").canonicalFile
                val cacheRoot = File(cacheDir, "cloud-payloads").canonicalFile
                if (requestedPayload.isNotBlank()) {
                    require(file.parentFile == cacheRoot) { "Invalid temporary cloud payload path." }
                }
                if (!file.isFile) {
                    restoreOutcome(RestoreQuality.UNAVAILABLE, "EPUB file is unavailable; saved position was retained.")
                    error("EPUB file is unavailable")
                }
                // Do not apply or overwrite a saved locator against different bytes at the
                // same path. Verify off the main thread before opening the publication.
                val matches = withContext(Dispatchers.IO) {
                    com.crimsonlibrary.app.storage.withBookReadLease(applicationContext, id) {
                        ImportJournal.matches(file, PendingImport(record.id, "", record.format, record.bytes, record.sha256))
                    }
                }
                if (!matches) {
                    restoreOutcome(RestoreQuality.SOURCE_CHANGED, "EPUB file changed or is corrupt; saved position was retained.")
                    error("EPUB file changed or is corrupt; saved position was retained")
                }
                val http = DefaultHttpClient()
                val retriever = AssetRetriever(contentResolver, http)
                val opened = withContext(Dispatchers.IO) {
                    com.crimsonlibrary.app.storage.withBookReadLease(applicationContext, id) {
                        val asset = retriever.retrieve(file.toUrl()).getOrElse { error("Cannot open EPUB file: $it") }
                        PublicationOpener(EpubParser()).open(asset, allowUserInteraction = false).getOrElse { error("Cannot parse EPUB: $it") }
                    }
                }
                publication = opened
                require(opened.conformsTo(Publication.Profile.EPUB) && opened.readingOrder.isNotEmpty()) { "Unsupported EPUB" }
                book = row
                val saved = row.epubLocator?.let { raw ->
                    parseLocator(raw) ?: run {
                        restoreOutcome(RestoreQuality.UNAVAILABLE, "Saved reading location is invalid; it was retained.")
                        error("Saved reading location is invalid; it was retained")
                    }
                }
                if (saved != null && opened.readingOrder.none { opened.locatorFromLink(it)?.href == saved.href }) {
                    restoreOutcome(RestoreQuality.UNAVAILABLE, "Saved resource is missing; position was retained.")
                    error("Saved resource is missing; position was retained")
                }
                val initial = saved ?: legacyLocator(opened, row.position)
                if (saved == null && row.position > 0 && initial == null) {
                    restoreOutcome(RestoreQuality.UNAVAILABLE, "Earlier position cannot be mapped; it was retained.")
                    error("Earlier position cannot be mapped; it was retained")
                }
                restoreLocked = saved != null
                lastAnchor = saved
                val customSelectionActionModeCallback = object : ActionMode.Callback {
                    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                        menu.add(Menu.NONE, 1001, 0, "Highlight")
                        return true
                    }
                    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false
                    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                        if (item.itemId != 1001) return false
                        // Use the same save path as the toolbar action. Capturing the
                        // selection here used to announce "Highlight saved" without
                        // persisting anything, so the highlight vanished on reopen.
                        // saveHighlight() clears the selection when it finishes, which also
                        // dismisses this action mode; finishing it here would wipe the
                        // selection before the save coroutine has read it.
                        saveHighlight()
                        return true
                    }
                    override fun onDestroyActionMode(mode: ActionMode) = Unit
                }
                val factory = EpubNavigatorFactory(opened).createFragmentFactory(
                    initialLocator = initial,
                    initialPreferences = readerPreferences(),
                    configuration = EpubNavigatorFragment.Configuration {
                        selectionActionModeCallback = customSelectionActionModeCallback
                    }
                )
                supportFragmentManager.fragmentFactory = factory
                supportFragmentManager.beginTransaction().add(container.id, EpubNavigatorFragment::class.java, null, "epub").commitNow()
                val nav = supportFragmentManager.findFragmentByTag("epub") as EpubNavigatorFragment
                navigator = nav
                val sessionId = UUID.randomUUID().toString()
                activeReaderSessionId = sessionId
                annotationBridge = ReadiumEpubAnnotationBridge(nav, record.id, sessionId)
                val restoredRead = withContext(Dispatchers.IO) {
                    runCatching { annotationRepository.read(record.id) }
                }
                val restoredResult = restoredRead.getOrNull()?.let { annotationBridge?.render(it) }
                if (saved == null && row.position > 0) {
                    restoreOutcome(RestoreQuality.APPROXIMATE, "Earlier position mapped to its chapter; the exact passage is unavailable.")
                }
                status.text = when {
                    restoredRead.isFailure -> "Reading · saved highlights need recovery"
                    restoredResult?.unsupportedIds?.isNotEmpty() == true ->
                        "Reading · ${restoredResult.unsupportedIds.size} highlight(s) need recovery"
                    else -> "Reading"
                }
                nav.currentLocator.collectLatest { location ->
                    if (restoreLocked && saved != null) {
                        val quote = saved.text.highlight?.takeIf { it.isNotBlank() }
                        val selector = saved.locations.otherLocations["cssSelector"] as? String
                        val confirmed = withTimeoutOrNull(10000) {
                            while (true) {
                                val current = nav.currentLocator.value
                                if (current.href == saved.href && captureIfCurrent(current, { nav.currentLocator.value }) {
                                        if (quote != null) textQuoteVisible(nav, quote, selector)
                                        else nav.firstVisibleElementLocator() != null
                                    } == true) return@withTimeoutOrNull true
                                delay(100)
                            }
                            @Suppress("UNREACHABLE_CODE") false
                        } ?: false
                        if (!confirmed) {
                            restoreOutcome(RestoreQuality.UNAVAILABLE, "Could not confirm the saved passage; position was retained.")
                            return@collectLatest
                        }
                        restoreLocked = false
                        if (quote != null) restoreOutcome(RestoreQuality.EXACT, "Saved passage is visible.")
                        else restoreOutcome(RestoreQuality.APPROXIMATE, "Saved resource was opened without an exact text quote.")
                    }
                    // WebView layout and Readium's visible-element query can briefly disagree.
                    // Retry while the same locator is current; collectLatest cancels on navigation.
                    if (reflowInProgress) return@collectLatest
                    var anchor = visibleTextLocator(nav, location)
                    var attempts = 0
                    while (anchor == null && attempts++ < 40 && !reflowInProgress) {
                        delay(200)
                        anchor = visibleTextLocator(nav, location)
                    }
                    if (reflowInProgress) return@collectLatest
                    // Never overwrite a passage-level checkpoint with a transient text-capture
                    // failure. A progression-only fallback is reserved for genuinely textless pages.
                    if (anchor == null) {
                        val textless = nav.evaluateJavascript("(() => !!document.body && !document.body.innerText.trim())()") == "true"
                        if (!textless || nav.firstVisibleElementLocator() == null) {
                            status.text = "Could not save exact position; try moving slightly."
                            return@collectLatest
                        }
                        anchor = location
                    }
                    lastAnchor = anchor
                    val percent = ((location.locations.totalProgression ?: 0.0) * 100).toInt().coerceIn(0, 100)
                    checkpoint(anchor, percent)
                }
            } catch (e: CancellationException) { throw e }
              catch (e: Exception) { status.text = "Unable to open EPUB: ${e.message ?: "unknown error"}" }
        }
    }

    override fun onDestroy() {
        closing = true
        activeReaderSessionId = null
        activeFileAssetId = null
        annotationBridge = null
        val active = getSharedPreferences("reader-state", MODE_PRIVATE).getString("activeBookId", null)
        if (active == intent.getStringExtra("bookId")) {
            getSharedPreferences("reader-state", MODE_PRIVATE).edit().remove("activeBookId").apply()
        }
        publication?.close()
        publication = null
        readLease?.close()
        readLease = null
        super.onDestroy()
    }

    private fun parseLocator(value: String): Locator? = runCatching { Locator.fromJSON(JSONObject(value)) }.getOrNull()
    private fun legacyLocator(pub: Publication, oldPosition: Int): Locator? =
        pub.readingOrder.getOrNull(oldPosition.coerceAtLeast(0) / 10000)?.let { pub.locatorFromLink(it) }

    private fun checkpoint(anchor: Locator, percent: Int) {
        if (restoreLocked) return
        val current = book ?: return
        val revision = PositionClock.next(current.positionRevision)
        checkpointSequence = revision
        val json = anchor.toJSON().toString()
        val approximate = anchor.text.highlight.isNullOrBlank()
        status.text = "$percent% · Saving…"
        com.crimsonlibrary.app.storage.launchBookCheckpoint(applicationContext, current.id, readerCheckpointScope) {
            val result = runCatching { dao.saveEpubLocator(current.id, json, percent, System.currentTimeMillis(), revision) }
            withContext(Dispatchers.Main) {
                if (!closing && checkpointSequence == revision) status.text = when {
                    result.isFailure -> "$percent% · Could not save position"
                    result.getOrNull() == 1 -> if (approximate) "$percent% · Approximate position saved" else "$percent% · Position saved"
                    else -> "$percent% · Newer position exists"
                }
            }
        }
    }

    private fun showContents() {
        val pub = publication ?: return
        val entries = mutableListOf<Pair<String, Link>>()
        fun visit(links: List<Link>, depth: Int) { links.forEach { link -> entries += ("  ".repeat(depth) + (link.title ?: link.href.toString())) to link; visit(link.children, depth + 1) } }
        visit(pub.tableOfContents.ifEmpty { pub.readingOrder }, 0)
        AlertDialog.Builder(this).setTitle("Contents").setItems(entries.map { it.first }.toTypedArray()) { _, index -> navigator?.go(entries[index].second) }.setNegativeButton("Close", null).show()
    }

    private fun addBookmark() {
        val nav = navigator ?: return
        val current = book ?: return
        lifecycleScope.launch {
            val location = nav.currentLocator.value
            val textAnchor = visibleTextLocator(nav, location)
            val textless = textAnchor == null && nav.evaluateJavascript("(() => !!document.body && !document.body.innerText.trim())()") == "true"
            val anchor = textAnchor ?: if (textless) location else null
            if (anchor == null) { status.text = "Could not capture bookmark; try moving slightly."; return@launch }
            try {
                withContext(Dispatchers.IO) { dao.addBookmark(Bookmark(UUID.randomUUID().toString(), current.id, 0, nav.currentLocator.value.title ?: "Bookmark", locator = anchor.toJSON().toString())) }
                status.text = if (textless) "Approximate bookmark saved" else "Bookmark saved"
            } catch (e: CancellationException) { throw e } catch (e: Exception) { status.text = "Could not save bookmark" }
        }
    }

    private fun saveHighlight() {
        val bridge = annotationBridge ?: run { status.text = "EPUB is still opening"; return }
        val expectedFileId = activeFileAssetId ?: return
        val expectedSessionId = activeReaderSessionId ?: return
        lifecycleScope.launch {
            try {
                var captured: EpubHighlightDraft? = null
                repeat(15) {
                    if (captured == null) {
                        captured = bridge.captureSelection()
                        if (captured == null) delay(100)
                    }
                }
                val draft = captured
                if (draft == null) {
                    status.text = "Select a passage first, then choose Highlight"
                    return@launch
                }
                if (!EpubAnnotationRecordPolicy.belongsToActiveSession(
                        draft, expectedFileId, expectedSessionId
                    ) || expectedFileId != activeFileAssetId || expectedSessionId != activeReaderSessionId
                ) {
                    status.text = "Selection changed books; highlight was not saved"
                    return@launch
                }
                val record = EpubHighlightRecord(
                    id = draft.id,
                    fileAssetId = draft.fileAssetId,
                    locatorJson = draft.locatorJson,
                    quote = draft.quote,
                    tintArgb = draft.tintArgb,
                    anchorVersion = draft.anchorVersion
                )
                withContext(Dispatchers.IO) { annotationRepository.upsert(expectedFileId, record) }
                val currentRecords = withContext(Dispatchers.IO) { annotationRepository.read(expectedFileId) }
                val result = bridge.render(currentRecords)
                bridge.clearSelection()
                status.text = if (draft.id in result.appliedIds) {
                    "Highlight saved"
                } else {
                    "Highlight saved · display needs recovery"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status.text = "Could not save highlight: ${e.message ?: "storage error"}"
            }
        }
    }

    private fun showHighlights() {
        val fileId = activeFileAssetId ?: return
        if (annotationBridge == null) return
        lifecycleScope.launch {
            try {
                val records = withContext(Dispatchers.IO) { annotationRepository.read(fileId) }
                if (records.isEmpty()) {
                    AlertDialog.Builder(this@ReadiumReaderActivity)
                        .setMessage("No saved highlights in this EPUB yet.")
                        .setPositiveButton("Close", null).show()
                    return@launch
                }
                AlertDialog.Builder(this@ReadiumReaderActivity)
                    .setTitle("Highlights")
                    .setItems(records.map { it.quote.replace(Regex("\\s+"), " ").take(100) }.toTypedArray()) { _, index ->
                        val record = records[index]
                        val target = parseLocator(record.locatorJson)
                        if (target != null && record.fileAssetId == activeFileAssetId) {
                            navigator?.go(target)
                        } else {
                            status.text = "Highlight location needs recovery"
                        }
                    }
                    .setNegativeButton("Close", null).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status.text = "Could not open highlights: ${e.message ?: "storage error"}"
            }
        }
    }

    private fun showBookmarks() {
        val current = book ?: return
        val pub = publication ?: return
        lifecycleScope.launch {
            val marks = dao.bookmarks(current.id).first()
            if (marks.isEmpty()) { AlertDialog.Builder(this@ReadiumReaderActivity).setMessage("No bookmarks yet.").setPositiveButton("Close", null).show(); return@launch }
            AlertDialog.Builder(this@ReadiumReaderActivity).setTitle("Bookmarks").setItems(marks.map { it.label + if (it.locator == null) " (legacy chapter)" else "" }.toTypedArray()) { _, index ->
                val mark = marks[index]
                val target = mark.locator?.let(::parseLocator) ?: legacyLocator(pub, mark.position)
                if (target != null) navigator?.go(target) else status.text = "Bookmark location unavailable"
            }.setNegativeButton("Close", null).show()
        }
    }

    private fun readerPreferences(): EpubPreferences = EpubPreferences(
        scroll = true, fontSize = preferences.getInt("fontSize", 20).coerceIn(14, 32) / 20.0,
        lineHeight = preferences.getFloat("spacing", 1.5f).toDouble(),
        pageMargins = preferences.getFloat("margins", 1f).toDouble(),
        theme = when (preferences.getString("theme", "Sepia")) { "Dark" -> Theme.DARK; "Light" -> Theme.LIGHT; else -> Theme.SEPIA }
    )
    private fun showSettings() {
        val labels = arrayOf("A−", "A+", "Light", "Dark", "Sepia", "Tighter spacing", "Wider spacing", "Narrower margins", "Wider margins")
        AlertDialog.Builder(this).setTitle("Reading settings").setItems(labels) { _, which ->
            val edit = preferences.edit()
            when (which) {
                0 -> edit.putInt("fontSize", (preferences.getInt("fontSize", 20) - 2).coerceAtLeast(14))
                1 -> edit.putInt("fontSize", (preferences.getInt("fontSize", 20) + 2).coerceAtMost(32))
                in 2..4 -> edit.putString("theme", labels[which])
                5 -> edit.putFloat("spacing", (preferences.getFloat("spacing", 1.5f) - 0.1f).coerceAtLeast(1.2f))
                6 -> edit.putFloat("spacing", (preferences.getFloat("spacing", 1.5f) + 0.1f).coerceAtMost(2f))
                7 -> edit.putFloat("margins", (preferences.getFloat("margins", 1f) - 0.2f).coerceAtLeast(0.2f))
                8 -> edit.putFloat("margins", (preferences.getFloat("margins", 1f) + 0.2f).coerceAtMost(2f))
            }
            edit.apply()
            val nav = navigator ?: return@setItems
            settingsJob?.cancel()
            settingsJob = lifecycleScope.launch {
                reflowInProgress = true
                try {
                    val currentLocation = nav.currentLocator.value
                    val previous = lastAnchor?.takeIf { it.href == currentLocation.href }
                    val previousVisible = previous?.text?.highlight?.let { quote ->
                        textQuoteVisible(nav, quote, previous.locations.otherLocations["cssSelector"] as? String)
                    } ?: false
                    val anchor = visibleTextLocator(nav, currentLocation) ?: previous?.takeIf { previousVisible }
                    val property = when (which) {
                        0, 1 -> "--USER__fontSize"
                        in 2..4 -> "--USER__appearance"
                        5, 6 -> "--USER__lineHeight"
                        else -> "--USER__pageMargins"
                    }
                    val probe = "getComputedStyle(document.documentElement).getPropertyValue(" + JSONObject.quote(property) + ")"
                    val before = nav.evaluateJavascript(probe)
                    nav.submitPreferences(readerPreferences())
                    // Settings are delivered to the WebView asynchronously. Do not navigate back
                    // until its CSS property has actually changed (or the bounded wait expires).
                    withTimeoutOrNull(2500) {
                        while (nav.evaluateJavascript(probe) == before) delay(50)
                    }
                    if (anchor != null) {
                        nav.go(anchor)
                        val visible = anchor.text.highlight?.let { quote ->
                            withTimeoutOrNull(3000) {
                                while (!textQuoteVisible(nav, quote, anchor.locations.otherLocations["cssSelector"] as? String)) delay(50)
                                true
                            } ?: false
                        } ?: true
                        if (visible) {
                            lastAnchor = anchor
                            val percent = ((nav.currentLocator.value.locations.totalProgression ?: 0.0) * 100).toInt().coerceIn(0, 100)
                            checkpoint(anchor, percent)
                        } else status.text = "Could not confirm the same passage after layout change"
                    }
                } finally { reflowInProgress = false }
            }
        }.setNegativeButton("Close", null).show()
    }


}
