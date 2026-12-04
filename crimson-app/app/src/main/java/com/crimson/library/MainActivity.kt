package com.crimson.library

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.LocalLibrary
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.room.Room
import com.crimson.library.data.*
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF241019)
private val Plum = Color(0xFF381725)
private val Wine = Color(0xFF67283F)
private val Rose = Color(0xFFC77C91)
private val Paper = Color(0xFFF5EDE7)
private val Muted = Color(0xFFBDA9B0)

class MainActivity : ComponentActivity() {
    private val database by lazy {
        Room.databaseBuilder(applicationContext, LibraryDatabase::class.java, "crimson-library.db").build()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CrimsonTheme {
                val rows by database.libraryDao().observeLibrary().collectAsState(initial = emptyList())
                CrimsonHome(rows = rows, onImport = ::importTextFile, onOpen = ::openText)
            }
        }
    }

    private fun importTextFile(uri: Uri) {
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val resolver = contentResolver
                    val displayName = resolver.query(uri, null, null, null, null)?.use { cursor ->
                        val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (cursor.moveToFirst() && index >= 0) cursor.getString(index) else null
                    } ?: "Imported text.txt"
                    require(displayName.substringAfterLast('.', "").equals("txt", true)) {
                        "This first import milestone accepts TXT files only."
                    }
                    val id = UUID.randomUUID().toString()
                    val directory = File(filesDir, "books").apply { mkdirs() }
                    val destination = File(directory, "$id.txt")
                    try {
                        val sourceDigest = MessageDigest.getInstance("SHA-256")
                        resolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(destination).use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    sourceDigest.update(buffer, 0, count)
                                    output.write(buffer, 0, count)
                                }
                                output.fd.sync()
                            }
                        } ?: error("The selected document could not be opened.")
                        require(destination.isFile && destination.length() > 0L) {
                            "The selected document is empty or could not be copied."
                        }
                        val sourceHash = sourceDigest.digest().toHex()
                        val destinationHash = sha256(destination)
                        check(sourceHash == destinationHash) {
                            "The private copy did not pass its integrity check."
                        }
                        val now = System.currentTimeMillis()
                        val title = displayName.substringBeforeLast('.').ifBlank { "Untitled" }
                        val work = WorkEntity(id, title, createdAt = now)
                        val edition = EditionEntity(UUID.randomUUID().toString(), id, "TXT", createdAt = now)
                        val asset = FileAssetEntity(
                            id = UUID.randomUUID().toString(),
                            editionId = edition.id,
                            originalFilename = displayName,
                            internalPath = destination.absolutePath,
                            mimeType = resolver.getType(uri),
                            sizeBytes = destination.length(),
                            sha256 = destinationHash,
                            importedAt = now
                        )
                        database.libraryDao().insertImportedBook(work, edition, asset)
                    } catch (error: Throwable) {
                        destination.delete()
                        throw error
                    }
                }
            }.onFailure { error ->
                android.widget.Toast.makeText(this@MainActivity, error.message ?: "Import failed", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openText(row: LibraryRow) {
        lifecycleScope.launch {
            val content = withContext(Dispatchers.IO) {
                runCatching { File(row.internalPath).readText(Charsets.UTF_8) }
                    .getOrElse { "This imported file is unavailable. Its catalogue record has been preserved." }
            }
            setContent {
                CrimsonTheme {
                    TextReaderScreen(title = row.title, content = content, onBack = {
                        setContent {
                            CrimsonTheme {
                                val rows by database.libraryDao().observeLibrary().collectAsState(initial = emptyList())
                                CrimsonHome(rows = rows, onImport = ::importTextFile, onOpen = ::openText)
                            }
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun CrimsonTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(
            primary = Rose, onPrimary = Ink, background = Ink,
            surface = Plum, onSurface = Paper, onBackground = Paper
        ),
        content = content
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CrimsonHome(rows: List<LibraryRow>, onImport: (Uri) -> Unit, onOpen: (LibraryRow) -> Unit) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImport(uri)
    }
    Scaffold(
        containerColor = Ink,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("CRIMSON", color = Paper, fontSize = 12.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                        Text("Your private library", color = Muted, fontSize = 12.sp)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Ink)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Plum) {
                val labels = listOf("Library", "Listen", "Journal", "Profile")
                val icons = listOf(Icons.Outlined.LocalLibrary, Icons.Outlined.Headphones, Icons.Outlined.MenuBook, Icons.Outlined.Book)
                labels.forEachIndexed { index, label ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(icons[index], contentDescription = label) },
                        label = { Text(label) }
                    )
                }
            }
        },
        floatingActionButton = {
            if (selectedTab == 0) {
                ExtendedFloatingActionButton(
                    onClick = { picker.launch(arrayOf("text/plain")) },
                    containerColor = Rose,
                    contentColor = Ink,
                    icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                    text = { Text("Import TXT") }
                )
            }
        }
    ) { padding ->
        if (selectedTab != 0) {
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(labelsForTab(selectedTab), color = Paper, fontSize = 28.sp, fontFamily = FontFamily.Serif)
                Text("This section will use the same Crimson catalogue.", color = Muted)
            }
        } else {
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(12.dp))
                Text("THE READING ROOM", color = Rose, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Text("A library that travels with you.", color = Paper, fontSize = 27.sp, fontFamily = FontFamily.Serif)
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Your collection", color = Paper, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text("${rows.size} editions", color = Muted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))
                if (rows.isEmpty()) {
                    Card(colors = CardDefaults.cardColors(containerColor = Plum), shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Your shelves are waiting.", color = Paper, fontSize = 21.sp, fontFamily = FontFamily.Serif)
                            Text("Start with a TXT book. Crimson copies it into private app storage and keeps its catalogue record on this device.", color = Muted)
                            Button(onClick = { picker.launch(arrayOf("text/plain")) }) { Text("Import your first book") }
                        }
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(rows, key = { it.assetId }) { row ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Plum),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth().clickable { onOpen(row) }
                            ) {
                                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.height(58.dp).background(Wine, RoundedCornerShape(9.dp)).padding(horizontal = 13.dp), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Outlined.Book, contentDescription = null, tint = Paper)
                                    }
                                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                                        Text(row.title, color = Paper, fontWeight = FontWeight.SemiBold)
                                        Text("${row.format} · ${row.originalFilename}", color = Muted, fontSize = 12.sp)
                                    }
                                    Text("OPEN", color = Rose, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun labelsForTab(index: Int) = listOf("Library", "Listen", "Journal", "Profile").getOrElse(index) { "Library" }

@Composable
private fun TextReaderScreen(title: String, content: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Color(0xFFF4EBDD)).padding(22.dp)) {
        Text("‹  LIBRARY", color = Wine, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onBack() })
        Spacer(Modifier.height(24.dp))
        Text(title, color = Color(0xFF2D2020), fontFamily = FontFamily.Serif, fontSize = 27.sp)
        Spacer(Modifier.height(18.dp))
        LazyColumn {
            item {
                Text(content, color = Color(0xFF342C29), fontFamily = FontFamily.Serif, fontSize = 18.sp, lineHeight = 29.sp)
            }
        }
    }
}


private fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().toHex()
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
