package com.crimson.library

import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import androidx.lifecycle.lifecycleScope
import androidx.room.Room
import com.crimson.library.data.BookmarkEntity
import com.crimson.library.data.LibraryDatabase
import com.crimson.library.data.ReadingPositionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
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

@OptIn(ExperimentalReadiumApi::class)
class EpubReaderActivity : FragmentActivity() {
    private val database by lazy {
        Room.databaseBuilder(applicationContext, LibraryDatabase::class.java, "crimson-library.db")
            .addMigrations(
                LibraryDatabase.MIGRATION_1_2,
                LibraryDatabase.MIGRATION_2_3,
                LibraryDatabase.MIGRATION_3_4,
                LibraryDatabase.MIGRATION_4_5,
                LibraryDatabase.MIGRATION_5_6
            )
            .build()
    }
    private var publication: Publication? = null
    private var navigator: EpubNavigatorFragment? = null
    private var editionId: String? = null
    private var status: TextView? = null
    private var latestLocator: Locator? = null
    private var checkpointRevision = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(null)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xfff2e5cd.toInt())
        }
        val toolbar = LinearLayout(this)
        fun action(label: String, click: () -> Unit) {
            toolbar.addView(Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 12f
                minWidth = 0
                setOnClickListener { click() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        action("Library") { finish() }
        action("Contents") { showContents() }
        action("Bookmark") { addBookmark() }
        action("Marks") { showBookmarks() }
        action("Previous") { navigator?.goBackward() }
        action("Next") { navigator?.goForward() }
        root.addView(toolbar)
        status = TextView(this).apply {
            text = "Opening your book…"
            setTextColor(0xff392d2b.toInt())
            setPadding(14, 6, 14, 6)
        }
        root.addView(status)
        val container = FragmentContainerView(this).apply {
            id = View.generateViewId()
            contentDescription = "EPUB pages"
        }
        root.addView(container, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        val filePath = intent.getStringExtra(EXTRA_FILE_PATH) ?: run { finish(); return }
        editionId = intent.getStringExtra(EXTRA_EDITION_ID) ?: run { finish(); return }
        lifecycleScope.launch {
            try {
                val file = File(filePath)
                require(file.isFile) { "The imported EPUB file is missing." }
                val saved = withContext(Dispatchers.IO) {
                    database.libraryDao().getPosition(editionId!!)
                }
                val initialLocator = saved?.locator?.let { raw ->
                    runCatching { Locator.fromJSON(JSONObject(raw)) }.getOrNull()
                }
                val retriever = AssetRetriever(contentResolver, DefaultHttpClient())
                val opened = withContext(Dispatchers.IO) {
                    val asset = retriever.retrieve(file.toUrl()).getOrElse {
                        error("Could not read this EPUB: $it")
                    }
                    PublicationOpener(EpubParser()).open(asset, allowUserInteraction = false).getOrElse {
                        error("This EPUB could not be opened: $it")
                    }
                }
                require(opened.conformsTo(Publication.Profile.EPUB) && opened.readingOrder.isNotEmpty()) {
                    "This file is not a supported EPUB publication."
                }
                publication = opened
                val factory = EpubNavigatorFactory(opened).createFragmentFactory(
                    initialLocator = initialLocator
                )
                supportFragmentManager.fragmentFactory = factory
                supportFragmentManager.beginTransaction()
                    .add(container.id, EpubNavigatorFragment::class.java, null, TAG_NAVIGATOR)
                    .commitNow()
                val nav = supportFragmentManager.findFragmentByTag(TAG_NAVIGATOR) as EpubNavigatorFragment
                navigator = nav
                status?.text = "CRIMSON · READING"
                nav.currentLocator.collectLatest { locator ->
                    latestLocator = locator
                    val progress = ((locator.locations.totalProgression ?: 0.0) * 100)
                        .toInt().coerceIn(0, 100)
                    saveLocator(locator, progress)
                }
            } catch (error: Exception) {
                status?.text = "Unable to open EPUB: ${error.message ?: "unknown error"}"
            }
        }
    }

    private fun saveLocator(locator: Locator, progress: Int) {
        val id = editionId ?: return
        val revision = ++checkpointRevision
        val encoded = locator.toJSON().toString()
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                database.libraryDao().savePosition(
                    ReadingPositionEntity(
                        id = id,
                        editionId = id,
                        locator = encoded,
                        progress = (progress / 100f).coerceIn(0f, 1f),
                        updatedAt = System.currentTimeMillis(),
                        revision = revision
                    )
                )
            }.onFailure {
                withContext(Dispatchers.Main) {
                    status?.text = "Position could not be saved"
                }
            }
        }
    }

    private fun showContents() {
        val pub = publication ?: return
        val entries = mutableListOf<Pair<String, Link>>()
        fun visit(links: List<Link>, depth: Int) {
            links.forEach { link ->
                entries += ("  ".repeat(depth) + (link.title ?: link.href.toString())) to link
                visit(link.children, depth + 1)
            }
        }
        visit(pub.tableOfContents.ifEmpty { pub.readingOrder }, 0)
        if (entries.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle("Contents")
            .setItems(entries.map { it.first }.toTypedArray()) { _, index ->
                navigator?.go(entries[index].second)
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showBookmarks() {
        val id = editionId ?: return
        lifecycleScope.launch {
            val marks = withContext(Dispatchers.IO) {
                database.libraryDao().observeBookmarks(id).first()
            }
            if (marks.isEmpty()) {
                AlertDialog.Builder(this@EpubReaderActivity)
                    .setMessage("No bookmarks in this book yet.")
                    .setPositiveButton("Close", null)
                    .show()
                return@launch
            }
            AlertDialog.Builder(this@EpubReaderActivity)
                .setTitle("Bookmarks")
                .setItems(marks.map { it.label }.toTypedArray()) { _, index ->
                    val target = runCatching { Locator.fromJSON(JSONObject(marks[index].locator)) }.getOrNull()
                    if (target != null) navigator?.go(target)
                    else status?.text = "That bookmark location is unavailable"
                }
                .setNegativeButton("Close", null)
                .show()
        }
    }
    private fun addBookmark() {
        val id = editionId ?: return
        val locator = latestLocator ?: navigator?.currentLocator?.value ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            database.libraryDao().insertBookmark(
                BookmarkEntity(
                    id = UUID.randomUUID().toString(),
                    editionId = id,
                    locator = locator.toJSON().toString(),
                    label = locator.title ?: "Reading position",
                    createdAt = System.currentTimeMillis()
                )
            )
            withContext(Dispatchers.Main) {
                status?.text = "Bookmark saved"
            }
        }
    }

    override fun onPause() {
        latestLocator?.let { locator ->
            val progress = ((locator.locations.totalProgression ?: 0.0) * 100)
                .toInt().coerceIn(0, 100)
            saveLocator(locator, progress)
        }
        super.onPause()
    }

    companion object {
        const val EXTRA_EDITION_ID = "crimson.epub.edition_id"
        const val EXTRA_FILE_PATH = "crimson.epub.file_path"
        private const val TAG_NAVIGATOR = "crimson.epub.navigator"
    }
}
