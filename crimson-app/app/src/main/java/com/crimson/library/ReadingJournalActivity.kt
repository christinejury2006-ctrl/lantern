package com.crimson.library

import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.room.Room
import com.crimson.library.data.LibraryDatabase
import com.crimson.library.data.ReadingJournalEntryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class ReadingJournalActivity : ComponentActivity() {
    companion object {
        const val EXTRA_EDITION_ID = "journal_edition_id"
        const val EXTRA_TITLE = "journal_title"
        const val EXTRA_LOCATOR = "journal_locator"
        const val EXTRA_LOCATION_LABEL = "journal_location_label"
    }
    private val database by lazy {
        Room.databaseBuilder(applicationContext, LibraryDatabase::class.java, "crimson-library.db")
            .addMigrations(LibraryDatabase.MIGRATION_1_2, LibraryDatabase.MIGRATION_2_3,
                LibraryDatabase.MIGRATION_3_4, LibraryDatabase.MIGRATION_4_5,
                LibraryDatabase.MIGRATION_5_6, LibraryDatabase.MIGRATION_6_7,
                LibraryDatabase.MIGRATION_7_8).build()
    }
    private lateinit var editionId: String
    private lateinit var locator: String
    private lateinit var locationLabel: String
    private lateinit var title: String
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        editionId = intent.getStringExtra(EXTRA_EDITION_ID) ?: run { finish(); return }
        locator = intent.getStringExtra(EXTRA_LOCATOR) ?: "start"
        locationLabel = intent.getStringExtra(EXTRA_LOCATION_LABEL) ?: "Current reading position"
        title = intent.getStringExtra(EXTRA_TITLE) ?: "Reading journal"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 20, 22, 16)
            setBackgroundColor(android.graphics.Color.rgb(39, 23, 42))
        }
        root.addView(TextView(this).apply {
            text = "CRIMSON  /  READING JOURNAL"; textSize = 11f; letterSpacing = .14f
            setTextColor(android.graphics.Color.rgb(214, 154, 168))
        })
        root.addView(TextView(this).apply {
            text = title; textSize = 25f; typeface = android.graphics.Typeface.SERIF
            setTextColor(android.graphics.Color.rgb(242, 229, 205)); setPadding(0, 16, 0, 4)
        })
        root.addView(TextView(this).apply {
            text = locationLabel; textSize = 12f
            setTextColor(android.graphics.Color.rgb(214, 154, 168)); setPadding(0, 0, 0, 18)
        })
        root.addView(TextView(this).apply {
            text = "＋  NEW JOURNAL ENTRY"; textSize = 12f
            setTextColor(android.graphics.Color.rgb(242, 229, 205)); setPadding(0, 14, 0, 18)
            setOnClickListener { editEntry(null) }
        })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(android.widget.ScrollView(this).apply { addView(list) },
            LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(TextView(this).apply {
            text = "‹  BACK TO READING"; textSize = 11f
            setTextColor(android.graphics.Color.rgb(214, 154, 168)); setPadding(0, 18, 0, 8)
            setOnClickListener { finish() }
        })
        setContentView(root)
        refresh()
    }

    private fun refresh() {
        lifecycleScope.launch {
            val entries = withContext(Dispatchers.IO) {
                database.libraryDao().observeJournalEntries(editionId).first()
            }
            list.removeAllViews()
            if (entries.isEmpty()) list.addView(TextView(this@ReadingJournalActivity).apply {
                text = "Your reading journal is empty. Save a thought, a passage, or a quote while it is still fresh."
                textSize = 15f; setTextColor(android.graphics.Color.rgb(214, 154, 168))
                setPadding(0, 22, 0, 22)
            })
            entries.forEach { entry ->
                val card = LinearLayout(this@ReadingJournalActivity).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(14, 14, 14, 14)
                    setBackgroundColor(android.graphics.Color.rgb(49, 31, 49))
                    setOnClickListener { editEntry(entry) }
                }
                card.addView(TextView(this@ReadingJournalActivity).apply {
                    text = "${entry.kind}  ·  ${entry.locator}"; textSize = 10f
                    setTextColor(android.graphics.Color.rgb(214, 154, 168))
                })
                if (!entry.excerpt.isNullOrBlank()) card.addView(TextView(this@ReadingJournalActivity).apply {
                    text = "“${entry.excerpt}”"; textSize = 15f
                    typeface = android.graphics.Typeface.SERIF
                    setTextColor(android.graphics.Color.rgb(242, 229, 205)); setPadding(0, 8, 0, 5)
                })
                card.addView(TextView(this@ReadingJournalActivity).apply {
                    text = entry.content; textSize = 14f
                    setTextColor(android.graphics.Color.rgb(242, 229, 205))
                })
                list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12 })
            }
        }
    }

    private fun editEntry(existing: ReadingJournalEntryEntity?) {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 8, 20, 0) }
        val type = Spinner(this).apply {
            adapter = ArrayAdapter(this@ReadingJournalActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("Note", "Quote", "Highlight"))
            setSelection(when (existing?.kind) { "QUOTE" -> 1; "HIGHLIGHT" -> 2; else -> 0 })
        }
        val excerpt = EditText(this).apply {
            hint = "Passage or quote (optional)"; setText(existing?.excerpt.orEmpty()); minLines = 2
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val content = EditText(this).apply {
            hint = "Your thoughts..."; setText(existing?.content.orEmpty()); minLines = 4; gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        panel.addView(type); panel.addView(excerpt); panel.addView(content)
        val dialog = AlertDialog.Builder(this).setTitle(if (existing == null) "Add to your journal" else "Edit journal entry")
            .setView(panel).setPositiveButton("Save", null).setNegativeButton("Cancel", null)
            .apply { if (existing != null) setNeutralButton("Delete", null) }.create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val thought = content.text.toString().trim()
                val quote = excerpt.text.toString().trim().ifBlank { null }
                if (thought.isBlank() && quote.isNullOrBlank()) { content.error = "Add a thought or passage first"; return@setOnClickListener }
                val now = System.currentTimeMillis()
                val entry = ReadingJournalEntryEntity(
                    existing?.id ?: UUID.randomUUID().toString(), editionId, existing?.locator ?: locator,
                    listOf("NOTE", "QUOTE", "HIGHLIGHT")[type.selectedItemPosition], quote, thought,
                    existing?.createdAt ?: now, now
                )
                lifecycleScope.launch(Dispatchers.IO) {
                    database.libraryDao().upsertJournalEntry(entry)
                    withContext(Dispatchers.Main) { dialog.dismiss(); refresh() }
                }
            }
            if (existing != null) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                AlertDialog.Builder(this).setMessage("Delete this journal entry?")
                    .setNegativeButton("Keep", null).setPositiveButton("Delete") { _, _ ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            database.libraryDao().deleteJournalEntry(existing.id)
                            withContext(Dispatchers.Main) { dialog.dismiss(); refresh() }
                        }
                    }.show()
            }
        }
        dialog.show()
    }
}
