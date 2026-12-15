package com.crimsonlibrary.app

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ClipDrawable
import android.util.TypedValue
import android.os.Bundle
import android.text.TextUtils
import android.view.ActionMode
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.app.AlertDialog
import android.app.Dialog
import android.animation.ValueAnimator
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.HorizontalScrollView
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

// Reader chrome colours, taken from the approved walkthrough frame: navy surround (#0A0B19),
// a lifted plum surface (#171220) for the header and controls, cream lettering and the rose
// accent used for the progress fill.
private val SCREEN_BACKGROUND: Int = 0xFF0A0B19.toInt()
private val CHROME_SURFACE: Int = 0xFF171220.toInt()
private val CHROME_CHIP: Int = 0xFF2A2130.toInt()
private val PAGE_FALLBACK: Int = 0xFFF4E3CB.toInt()
private val CREAM: Int = 0xFFF6EBEE.toInt()
private val MUTED_TEXT: Int = 0xFFC9B6BE.toInt()
private val ROSE_ACCENT: Int = 0xFFBF6477.toInt()
private val TRACK_LIGHT: Int = 0xFFEFEFF0.toInt()
private val CHIP_EDGE: Int = 0xFF353240.toInt()
// Sheet surface and pill colours sampled from the approved walkthrough frames: a warm plum
// panel (top #271F2C fading to #18121C) carrying lighter warm-plum pills with a pale rose edge.
private val PANEL_TOP: Int = 0xFF2A2132.toInt()
private val PANEL_BOTTOM: Int = 0xFF18121C.toInt()
private val BUTTON_FILL: Int = 0xFF462D39.toInt()
private val BUTTON_STROKE: Int = 0xFFC9A5AD.toInt()

// The page art is the bundled parchment frame. Readium paints its own page background, so the
// frame only shows through when the document is made transparent and re-set to the serif face
// the walkthrough uses. The style element is reused by id, so re-applying is idempotent.
private val PAGE_STYLE_SCRIPT: String = """
(function () {
  var id = 'crimson-page-style';
  var style = document.getElementById(id);
  if (!style) {
    style = document.createElement('style');
    style.id = id;
    (document.head || document.documentElement).appendChild(style);
  }
  style.textContent = [
    'html, body { background: transparent !important; }',
    'body { font-family: Georgia, "Noto Serif", serif !important; color: #3B2C26 !important; }',
    'p, li, div, td, span { font-family: inherit !important; }',
    'p { line-height: 1.6 !important; text-align: left !important; }',
    'h1, h2, h3, h4 { font-family: Georgia, serif !important; color: #2E2029 !important; line-height: 1.18 !important; }',
    'h1 { font-size: 1.75em !important; }',
    'img { max-width: 100% !important; height: auto !important; }'
  ].join('\n');
  return 'ok';
})()
""".trimIndent()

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
    private lateinit var progressChapter: TextView
    private lateinit var progressPercent: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var bookTitle: TextView
    private var styledHref: String? = null
    private var lastAnchor: Locator? = null
    private var checkpointSequence = 0L
    private var closing = false
    private var reflowInProgress = false
    private var restoreLocked = false
    private var settingsJob: Job? = null
    private var pageTurning = false
    private var pageCard: FrameLayout? = null
    // Captured the moment the selection action mode starts, so the passage can still be
    // highlighted after the selection has been dismissed by opening the Navigate sheet.
    private var pendingSelectionDraft: EpubHighlightDraft? = null
    private var readLease: com.crimsonlibrary.app.storage.StorageCoordinator.Lease? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // Fragment constructors require a live Publication. Reopen it from the durable book ID
        // after process recreation instead of asking FragmentManager to restore a stale instance.
        super.onCreate(null)
        // Chrome follows the approved walkthrough: a navy surround, one parchment page card,
        // a header bar carrying the book title, a progress row beneath the page and a labelled
        // control strip. The navigator and its checkpointing remain independent of the chrome.
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(SCREEN_BACKGROUND)
            setPadding(10.dp(), 10.dp(), 10.dp(), 8.dp())
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(CHROME_SURFACE, 14)
            setPadding(4.dp(), 4.dp(), 4.dp(), 4.dp())
        }
        fun iconButton(icon: Int, desc: String, click: () -> Unit): View = FrameLayout(this).apply {
            minimumWidth = 48.dp()
            minimumHeight = 48.dp()
            background = roundedStroke(Color.TRANSPARENT, CHIP_EDGE, 10)
            isClickable = true
            isFocusable = true
            contentDescription = desc
            addView(ImageView(this@ReadiumReaderActivity).apply {
                setImageResource(icon)
                imageTintList = ColorStateList.valueOf(CREAM)
            }, FrameLayout.LayoutParams(22.dp(), 22.dp(), Gravity.CENTER))
            setOnClickListener { click() }
        }
        header.addView(iconButton(R.drawable.ic_crimson_back, "Library") { finish() })
        bookTitle = TextView(this).apply {
            text = "Crimson"
            setTextColor(CREAM)
            textSize = 17f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
            setPadding(12.dp(), 0, 12.dp(), 0)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
        }
        header.addView(bookTitle, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(iconButton(R.drawable.ic_crimson_heart, "Add bookmark") { addBookmark() })
        root.addView(header, LinearLayout.LayoutParams(-1, -2))

        // The navigator renders onto the parchment frame, inset so the painted border stays clear
        // of the text column. The card keeps the walkthrough page's 0.541 width/height proportion
        // with square corners; the reshaped parchment asset supplies the botanical edge at the
        // same proportion, so the floral border is not stretched.
        val pageCard = FrameLayout(this).apply {
            setBackgroundColor(PAGE_FALLBACK)
        }
        this.pageCard = pageCard
        pageCard.addView(ImageView(this).apply {
            setImageResource(R.drawable.reader_parchment)
            scaleType = ImageView.ScaleType.FIT_XY
            contentDescription = "Parchment page"
        }, FrameLayout.LayoutParams(-1, -1))
        val inset = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22.dp(), 26.dp(), 22.dp(), 2.dp())
        }
        val container = FragmentContainerView(this).apply {
            id = View.generateViewId()
            contentDescription = "EPUB document"
            setBackgroundColor(Color.TRANSPARENT)
        }
        inset.addView(container, LinearLayout.LayoutParams(-1, 0, 1f))
        pageCard.addView(inset, FrameLayout.LayoutParams(-1, -1))
        val pageFrame = FrameLayout(this)
        root.addView(pageFrame, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = 8.dp(); bottomMargin = 6.dp() })
        pageFrame.addView(pageCard, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        // Fit the reference 0.541 aspect inside the available box, capped at the box: on tall
        // phones the page is ~95% of the screen width exactly like the walkthrough frame; on
        // squat 16:9 screens it shrinks proportionally instead of stretching.
        pageFrame.addOnLayoutChangeListener { frame, _, _, _, _, _, _, _, _ ->
            val boxW = frame.width
            val boxH = frame.height
            if (boxW <= 0 || boxH <= 0) return@addOnLayoutChangeListener
            val h = minOf(boxH, (boxW / 0.541).toInt())
            val w = (h * 0.541).toInt()
            val params = pageCard.layoutParams
            if (params.width != w || params.height != h) {
                params.width = w
                params.height = h
                pageCard.layoutParams = params
            }
            // Text stays inside the gold rule and above the dense bottom florals.
            val padH = (w * 0.085).toInt()
            val padTop = (h * 0.055).toInt()
            val padBottom = (h * 0.09).toInt()
            if (inset.paddingLeft != padH || inset.paddingTop != padTop || inset.paddingBottom != padBottom) {
                inset.setPadding(padH, padTop, padH, padBottom)
            }
        }

        status = TextView(this).apply { text = "Opening EPUB\u2026"; setTextColor(MUTED_TEXT); textSize = 11f; setPadding(6.dp(), 2.dp(), 6.dp(), 2.dp()) }
        val legacyWarning = TextView(this).apply {
            setTextColor(0xFFF3C3CB.toInt()); textSize = 11f; setPadding(6.dp(), 2.dp(), 6.dp(), 2.dp()); visibility = View.GONE
        }
        root.addView(legacyWarning)
        fun restoreOutcome(quality: RestoreQuality, explanation: String) {
            legacyWarning.text = "${quality.name}: $explanation"
            legacyWarning.visibility = View.VISIBLE
        }

        val progressRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(6.dp(), 4.dp(), 6.dp(), 2.dp())
        }
        progressChapter = TextView(this).apply { text = ""; setTextColor(MUTED_TEXT); textSize = 10f }
        progressPercent = TextView(this).apply { text = ""; setTextColor(CREAM); textSize = 10f; gravity = Gravity.END }
        val trackFill = GradientDrawable().apply { setColor(TRACK_LIGHT); cornerRadius = 3.dp().toFloat() }
        val trackBase = GradientDrawable().apply { setColor(TRACK_LIGHT); cornerRadius = 3.dp().toFloat() }
        progressBar = android.widget.SeekBar(this).apply {
            max = 100; progress = 0
            splitTrack = false
            thumb = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ROSE_ACCENT)
                setSize(13.dp(), 13.dp())
            }
            progressDrawable = android.graphics.drawable.LayerDrawable(
                arrayOf(trackBase, ClipDrawable(trackFill, Gravity.LEFT, ClipDrawable.HORIZONTAL))
            ).apply {
                setId(0, android.R.id.background)
                setId(1, android.R.id.progress)
                setLayerHeight(0, 6.dp()); setLayerGravity(0, Gravity.CENTER_VERTICAL)
                setLayerHeight(1, 6.dp()); setLayerGravity(1, Gravity.CENTER_VERTICAL)
            }
            contentDescription = "Reading progress"
            // Presentation only: the reader scrolls by gesture, the bar reflects progression.
            setOnTouchListener { _, _ -> true }
        }
        progressRow.addView(progressChapter, LinearLayout.LayoutParams(-2, -2))
        progressRow.addView(progressBar, LinearLayout.LayoutParams(0, 20.dp(), 1f).apply { leftMargin = 10.dp(); rightMargin = 10.dp() })
        progressRow.addView(progressPercent, LinearLayout.LayoutParams(-2, -2))
        root.addView(progressRow)
        root.addView(status)

        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun tab(label: String, icon: Int, click: () -> Unit) {
            strip.addView(TextView(this).apply {
                text = label
                setTextColor(MUTED_TEXT)
                textSize = 10.5f
                gravity = Gravity.CENTER
                setPadding(0, 4.dp(), 0, 4.dp())
                minHeight = 48.dp()
                val drawable = getDrawable(icon)?.mutate()
                drawable?.setTint(MUTED_TEXT)
                drawable?.setBounds(0, 0, 16.dp(), 16.dp())
                setCompoundDrawables(null, drawable, null, null)
                compoundDrawablePadding = 2.dp()
                isClickable = true
                isFocusable = true
                setOnClickListener { click() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        tab("Chapters", R.drawable.ic_crimson_list) { showContents() }
        tab("Navigate", R.drawable.ic_crimson_search) { showNavigation() }
        tab("Appearance", R.drawable.ic_crimson_moon) { showSettings(appearance = true) }
        tab("Settings", R.drawable.ic_crimson_gear) { showSettings() }
        tab("Bookmarks", R.drawable.ic_crimson_heart) { showBookmarks() }
        root.addView(strip)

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
                bookTitle.text = row.title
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
                        menu.add(Menu.NONE, 1001, 0, "Highlight").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                        val bridgeAtSelection = annotationBridge
                        if (bridgeAtSelection != null) {
                            lifecycleScope.launch {
                                runCatching { bridgeAtSelection.captureSelection() }.getOrNull()
                                    ?.let { pendingSelectionDraft = it }
                            }
                        }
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
                clearPageBackground(nav)
                applyPageStyle(nav)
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
                    if (styledHref != location.href.toString()) {
                        styledHref = location.href.toString()
                        val order = publication?.readingOrder
                        val index = order?.indexOfFirst { it.href.toString() == location.href.toString() } ?: -1
                        if (order != null && index >= 0) progressChapter.text = "${index + 1} / ${order.size}"
                        applyPageStyle(nav)
                    }
                }
            } catch (e: CancellationException) { throw e }
              catch (e: Exception) { status.text = "Unable to open EPUB: ${e.message ?: "unknown error"}" }
        }
    }

    override fun onDestroy() {
        closing = true
        pageCard?.animate()?.cancel()
        pageCard = null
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

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()

    private fun rounded(fill: Int, radius: Int): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = radius.dp().toFloat()
    }

    private fun roundedStroke(fill: Int, stroke: Int, radius: Int): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = radius.dp().toFloat()
        setStroke(1.dp(), stroke)
    }

    private fun webViewUnder(view: View?): android.webkit.WebView? = when (view) {
        null -> null
        is android.webkit.WebView -> view
        is android.view.ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { webViewUnder(view.getChildAt(it)) }
        else -> null
    }

    /** Let the parchment frame show through the rendered document. */
    private fun clearPageBackground(nav: EpubNavigatorFragment) {
        webViewUnder(nav.view)?.setBackgroundColor(Color.TRANSPARENT)
    }

    private suspend fun applyPageStyle(nav: EpubNavigatorFragment) {
        runCatching { nav.evaluateJavascript(PAGE_STYLE_SCRIPT) }
    }

    private fun parseLocator(value: String): Locator? = runCatching { Locator.fromJSON(JSONObject(value)) }.getOrNull()
    private fun legacyLocator(pub: Publication, oldPosition: Int): Locator? =
        pub.readingOrder.getOrNull(oldPosition.coerceAtLeast(0) / 10000)?.let { pub.locatorFromLink(it) }

    private fun checkpoint(anchor: Locator, percent: Int) {
        progressBar.progress = percent
        progressPercent.text = "$percent%"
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
        showReaderSheet("Chapters", entries.map { it.first }) { index -> navigator?.go(entries[index].second) }
    }

    // Controls remain native and accessible; the sheet overlays the reader rather than
    // replacing the navigator or its current locator. All choices dismiss it.
    private fun showReaderSheet(title: String, choices: List<String>, onChoice: (Int) -> Unit) {
        val dialog = Dialog(this)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dp(), 16.dp(), 20.dp(), 16.dp())
            background = GradientDrawable().apply {
                colors = intArrayOf(PANEL_TOP, PANEL_BOTTOM)
                orientation = GradientDrawable.Orientation.TOP_BOTTOM
                cornerRadius = 2.dp().toFloat()
            }
        }
        panel.addView(TextView(this).apply {
            text = title; textSize = 22f; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            setTextColor(CREAM); setPadding(4.dp(), 2.dp(), 4.dp(), 12.dp())
        })
        val compact = title == "Settings"
        if (compact) panel.addView(TextView(this).apply {
            text = "Text size"; textSize = 11f; setTextColor(MUTED_TEXT)
            setPadding(4.dp(), 0, 4.dp(), 6.dp())
        })
        // Short chapter titles share one compact row. Large text and long titles use
        // the scrollable list, rather than truncating accessible chapter names.
        val shortChapters = title == "Chapters" && choices.size in 1..2 &&
            choices.all { it.length <= 24 } && resources.configuration.fontScale <= 1.3f
        val list = LinearLayout(this).apply {
            orientation = if (compact || shortChapters) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        }
        fun item(label: String, action: () -> Unit) = TextView(this).apply {
            text = label; textSize = 14f; setTextColor(CREAM); gravity = Gravity.CENTER
            setPadding(14.dp(), 8.dp(), 14.dp(), 8.dp()); minHeight = 48.dp(); minWidth = 48.dp()
            background = GradientDrawable().apply {
                setColor(BUTTON_FILL)
                setStroke(2.dp(), BUTTON_STROKE)
                cornerRadius = 24.dp().toFloat()
            }
            isClickable = true; isFocusable = true
            setOnClickListener { dialog.dismiss(); action() }
        }
        choices.forEachIndexed { index, label ->
            val choice = item(label) { onChoice(index) }
            if (shortChapters) {
                // One line like the walkthrough pills; the full chapter name stays the
                // accessibility text even when the label shrinks to fit.
                choice.setPadding(4.dp(), 8.dp(), 4.dp(), 8.dp())
                choice.maxLines = 1
                choice.ellipsize = TextUtils.TruncateAt.END
                choice.setAutoSizeTextTypeUniformWithConfiguration(
                    10, 14, 1, TypedValue.COMPLEX_UNIT_SP
                )
            }
            list.addView(choice, if (shortChapters) {
                LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = 6.dp() }
            } else {
                LinearLayout.LayoutParams(if (compact) -2 else -1, -2).apply {
                    if (compact) rightMargin = 6.dp() else bottomMargin = 6.dp()
                }
            })
        }
        if (shortChapters) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(list, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(item("Done") {}.apply { setPadding(8.dp(), 8.dp(), 8.dp(), 8.dp()) }, LinearLayout.LayoutParams(56.dp(), -2))
            panel.addView(row, LinearLayout.LayoutParams(-1, -2))
        } else if (compact) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(list, LinearLayout.LayoutParams(-2, -2))
            row.addView(item("Done") {}, LinearLayout.LayoutParams(-2, -2))
            panel.addView(HorizontalScrollView(this).apply { addView(row) }, LinearLayout.LayoutParams(-1, -2))
        } else {
            panel.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * (if (title == "Navigate") 0.50f else 0.40f)).toInt().coerceAtMost((choices.size * 54).dp())))
            panel.addView(item("Done") {}, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 6.dp() })
        }
        dialog.setContentView(panel)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        }
        dialog.show()
        // The walkthrough panel sits inside the page edges and runs to the bottom of the
        // screen, covering the progress row and control strip while it is raised.
        val card = pageCard
        if (card != null) {
            dialog.window?.let { window ->
                val params = window.attributes
                params.width = (card.width * 0.934).toInt()
                params.height = WindowManager.LayoutParams.WRAP_CONTENT
                params.y = 0
                window.attributes = params
            }
        }
    }

    private fun showNavigation() {
        showReaderSheet("Navigate", listOf("Previous", "Next", "Highlight", "Highlights", "Bookmark")) { index ->
            when (index) {
                0 -> turnPage(forward = false)
                1 -> turnPage(forward = true)
                2 -> saveHighlight()
                3 -> showHighlights()
                4 -> addBookmark()
            }
        }
    }

    private fun turnPage(forward: Boolean) {
        val nav = navigator ?: return
        val card = pageCard ?: return
        if (pageTurning) return
        pendingSelectionDraft = null
        fun move() { if (forward) nav.goForward() else nav.goBackward() }
        if (!ValueAnimator.areAnimatorsEnabled()) { move(); return }
        pageTurning = true
        val direction = if (forward) -1f else 1f
        card.cameraDistance = 8000f * resources.displayMetrics.density
        card.pivotX = if (forward) 0f else card.width.toFloat()
        card.animate().rotationY(direction * 75f).setDuration(120).withEndAction {
            if (isFinishing || isDestroyed) { card.rotationY = 0f; pageTurning = false; return@withEndAction }
            move()
            card.rotationY = -direction * 75f
            card.pivotX = if (forward) card.width.toFloat() else 0f
            card.animate().rotationY(0f).setDuration(160).withEndAction { pageTurning = false }.start()
        }.start()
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
                val draft = captured ?: pendingSelectionDraft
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
                pendingSelectionDraft = null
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
    private fun showSettings(appearance: Boolean = false) {
        val labels = arrayOf("A−", "A+", "Light", "Dark", "Sepia", "Tighter spacing", "Wider spacing", "Narrower margins", "Wider margins")
        val indices = if (appearance) (2..8).toList() else (0..1).toList()
        showReaderSheet(if (appearance) "Appearance" else "Settings", indices.map { labels[it] }) { selected ->
            val which = indices[selected]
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
            val nav = navigator ?: return@showReaderSheet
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
        }
    }


}
