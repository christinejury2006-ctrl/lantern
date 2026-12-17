package com.crimsonlibrary.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.IntentSenderRequest
import com.crimsonlibrary.app.storage.GoogleDriveAuthorization
import com.crimsonlibrary.app.storage.GoogleDriveStorageProvider
import com.crimsonlibrary.app.storage.GoogleDriveV3Gateway
import com.crimsonlibrary.app.storage.CloudLibraryManifest
import com.crimsonlibrary.app.storage.CloudLibraryState
import com.crimsonlibrary.app.storage.CloudLibraryStateCodec
import com.crimsonlibrary.app.storage.exportCloudLibraryState
import com.crimsonlibrary.app.storage.mergeCloudLibraryState
import com.crimsonlibrary.app.storage.CloudCatalogueMaterializer
import com.crimsonlibrary.app.storage.CloudPayloadCache
import com.crimsonlibrary.app.storage.cleanupInterruptedCloudPayloads
import com.crimsonlibrary.app.storage.ManifestCollection
import com.crimsonlibrary.app.storage.ManifestBookmark
import com.crimsonlibrary.app.storage.ManifestReadingProgress
import com.crimsonlibrary.app.storage.ManifestListeningProgress
import com.crimsonlibrary.app.storage.ManifestLibraryState
import com.crimsonlibrary.app.storage.ManifestAnnotation
import com.crimsonlibrary.app.storage.RemoteObject
import com.crimsonlibrary.app.storage.StorageBudgetPolicy
import com.crimsonlibrary.app.discovery.GoogleBooksDiscoveryDialog
import com.crimsonlibrary.app.discovery.GenreCatalog
import com.crimsonlibrary.app.discovery.RecommendationShelf
import com.crimsonlibrary.app.notifications.CrimsonNotificationStore
import com.crimsonlibrary.app.notifications.CrimsonNotificationCategory
import com.crimsonlibrary.app.notifications.CrimsonNotificationChannels
import com.crimsonlibrary.app.notifications.CrimsonFirebase
import com.crimsonlibrary.app.notifications.NotificationCenterDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.UUID

private val checkpointScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

@OptIn(ExperimentalMaterial3Api::class)
@androidx.media3.common.util.UnstableApi
class MainActivity : ComponentActivity() {
    private var notificationCenterRequested by mutableStateOf(false)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        notificationCenterRequested = intent.getBooleanExtra("openNotificationCenter", false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.crimsonlibrary.app.storage.StorageMutationGate.configure(filesDir, cacheDir, noBackupFilesDir)
        notificationCenterRequested = intent?.getBooleanExtra("openNotificationCenter", false) == true
        CrimsonNotificationChannels.ensureCreated(this)
        val dao = LibraryDatabase.get(applicationContext).library()
        val importer = LocalImporter(applicationContext, dao)
        setContent {
            MaterialTheme(colorScheme = crimsonDarkColorScheme()) {
                var showSplash by rememberSaveable { mutableStateOf(!notificationCenterRequested) }
                LaunchedEffect(notificationCenterRequested) {
                    if (notificationCenterRequested) showSplash = false
                }
                if (showSplash) {
                    CrimsonSplash(onFinished = { showSplash = false })
                } else {
                val scope = rememberCoroutineScope()
                val audioClient = remember { AudioClient(applicationContext) }
                var audioExpanded by remember { mutableStateOf(false) }
                DisposableEffect(audioClient) { onDispose { audioClient.close() } }
                val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
                var coverTarget by remember { mutableStateOf<ShelfItem?>(null) }
                var driveAccessToken by remember { mutableStateOf<String?>(null) }
                var booksAccessToken by remember { mutableStateOf<String?>(null) }
                // Survive rotation/recreation so a connection result is not replaced by a
                // stale default while the Google consent screen is in front of the app.
                var booksStatus by rememberSaveable { mutableStateOf("Not connected") }
                var driveStatus by rememberSaveable { mutableStateOf("Not authorized") }
                var driveUploadBusy by remember { mutableStateOf(false) }
                var driveDiscoveryBusy by remember { mutableStateOf(false) }
                var driveRemoteObjects by remember { mutableStateOf<List<RemoteObject>>(emptyList()) }
                var pendingRemoteRestore by remember { mutableStateOf<RemoteObject?>(null) }
                var driveRestoreBusy by remember { mutableStateOf(false) }
                fun googleAuthorizationDetail(error: Throwable): String =
                    com.crimsonlibrary.app.storage.GoogleDriveAuthorization.describe(error)
                val driveAuthorizationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
                    if (result.resultCode == android.app.Activity.RESULT_OK && result.data != null) {
                        runCatching { GoogleDriveAuthorization.accessToken(GoogleDriveAuthorization.resultFromIntent(this@MainActivity, result.data!!)) }
                            .onSuccess { token ->
                                driveAccessToken = token
                                driveStatus = "Drive permission granted for this session. Verified backups are ready."
                                CrimsonNotificationStore.record(applicationContext, CrimsonNotificationCategory.ACCOUNT,
                                    "Google Drive connected", "Crimson can now discover and verify your cloud library.")
                            }
                            .onFailure { error -> driveStatus = "Google Drive authorization failed: " + googleAuthorizationDetail(error) }
                    } else {
                        // RESULT_CANCELED is also returned for a resolution that never reached
                        // the consent screen (recreated activity, unregistered OAuth client or
                        // signing certificate, disabled API). Never report it as a user choice.
                        android.util.Log.w("CrimsonGoogleAuth",
                            "Drive authorization resultCode=" + result.resultCode + " data=" + (result.data != null))
                        driveStatus = "Google Drive connection didn't finish. Checking existing access…"
                        runCatching { GoogleDriveAuthorization.client(this@MainActivity).authorize(GoogleDriveAuthorization.request()) }
                            .onSuccess { task ->
                                task.addOnSuccessListener { authorization ->
                                    if (authorization.hasResolution()) {
                                        driveStatus = "Google Drive connection didn't finish. Google returned no authorization; this is not the same as declining. Tap Connect Drive to try again."
                                    } else {
                                        runCatching { GoogleDriveAuthorization.accessToken(authorization) }
                                            .onSuccess { token ->
                                                driveAccessToken = token
                                                driveStatus = "Drive permission granted for this session. Verified backups are ready."
                                            }
                                            .onFailure { error -> driveStatus = "Drive authorization failed: " + googleAuthorizationDetail(error) }
                                    }
                                }.addOnFailureListener { error -> driveStatus = "Drive authorization failed: " + googleAuthorizationDetail(error) }
                            }
                            .onFailure { error -> driveStatus = "Drive authorization failed: " + googleAuthorizationDetail(error) }
                    }
                }
                val requestDriveAuthorization: () -> Unit = {
                    driveStatus = "Requesting Google Drive access…"
                    runCatching { GoogleDriveAuthorization.client(this@MainActivity).authorize(GoogleDriveAuthorization.request()) }
                        .onSuccess { task ->
                            task.addOnSuccessListener { authorization ->
                                if (authorization.hasResolution()) {
                                    val pendingIntent = authorization.pendingIntent
                                    if (pendingIntent == null) driveStatus = "Google Drive authorization needs another attempt."
                                    else driveAuthorizationLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
                                } else {
                                    runCatching { GoogleDriveAuthorization.accessToken(authorization) }
                                        .onSuccess { token ->
                                            driveAccessToken = token
                                            driveStatus = "Drive permission granted for this session. Transfers are not connected yet."
                                        }
                                        .onFailure { error -> driveStatus = "Google Drive authorization failed: " + googleAuthorizationDetail(error) }
                                }
                            }.addOnFailureListener { error -> driveStatus = "Google Drive authorization failed: " + googleAuthorizationDetail(error) }
                        }
                        .onFailure { error -> driveStatus = "Google Drive authorization failed: " + googleAuthorizationDetail(error) }
                }

                val booksAuthorizationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
                    if (result.resultCode == android.app.Activity.RESULT_OK && result.data != null) {
                        runCatching { GoogleDriveAuthorization.accessToken(GoogleDriveAuthorization.resultFromIntent(this@MainActivity, result.data!!)) }
                            .onSuccess { token ->
                                booksAccessToken = token
                                booksStatus = "Personalized Google Books recommendations connected for this session."
                            }
                            .onFailure { error -> booksStatus = "Google Books authorization failed: " + googleAuthorizationDetail(error) }
                    } else {
                        android.util.Log.w("CrimsonGoogleAuth",
                            "Books authorization resultCode=" + result.resultCode + " data=" + (result.data != null))
                        booksStatus = "Google Books connection didn't finish. Checking existing access…"
                        // A lost resolution must not be reported as a cancellation. If Google
                        // already granted the scope it returns a token here without a prompt.
                        runCatching { GoogleDriveAuthorization.client(this@MainActivity).authorize(GoogleDriveAuthorization.booksRequest()) }
                            .onSuccess { task ->
                                task.addOnSuccessListener { authorization ->
                                    if (authorization.hasResolution()) {
                                        booksStatus = "Google Books connection didn't finish. Google returned no authorization; this is not the same as declining. Tap Connect Google Books to try again."
                                    } else {
                                        runCatching { GoogleDriveAuthorization.accessToken(authorization) }
                                            .onSuccess { token ->
                                                booksAccessToken = token
                                                booksStatus = "Personalized Google Books recommendations connected for this session."
                                            }
                                            .onFailure { error -> booksStatus = "Google Books authorization failed: " + googleAuthorizationDetail(error) }
                                    }
                                }.addOnFailureListener { error -> booksStatus = "Google Books authorization failed: " + googleAuthorizationDetail(error) }
                            }
                            .onFailure { error -> booksStatus = "Google Books authorization failed: " + googleAuthorizationDetail(error) }
                    }
                }
                val requestBooksAuthorization: () -> Unit = {
                    booksStatus = "Requesting Google Books access…"
                    runCatching { GoogleDriveAuthorization.client(this@MainActivity).authorize(GoogleDriveAuthorization.booksRequest()) }
                        .onSuccess { task ->
                            task.addOnSuccessListener { authorization ->
                                if (authorization.hasResolution()) {
                                    val pendingIntent = authorization.pendingIntent
                                    if (pendingIntent == null) booksStatus = "Google Books authorization needs another attempt."
                                    else booksAuthorizationLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
                                } else {
                                    runCatching { GoogleDriveAuthorization.accessToken(authorization) }
                                        .onSuccess { token ->
                                            booksAccessToken = token
                                            booksStatus = "Personalized Google Books recommendations connected for this session."
                                        }
                                        .onFailure { error -> booksStatus = "Google Books authorization failed: " + googleAuthorizationDetail(error) }
                                }
                            }.addOnFailureListener { error -> booksStatus = "Google Books authorization failed: " + googleAuthorizationDetail(error) }
                        }
                        .onFailure { error -> booksStatus = "Google Books authorization failed: " + googleAuthorizationDetail(error) }
                }
                val books by dao.shelf().collectAsState(initial = null)
                val archivedBooks by dao.archivedShelf().collectAsState(initial = null)
                val trashedBooks by dao.trashShelf().collectAsState(initial = null)
                var shelfView by remember { mutableStateOf("Library") }
                var lifecycleConfirmation by remember { mutableStateOf<Pair<ShelfItem, String>?>(null) }
                val collections by dao.collections().collectAsState(initial = emptyList())
                val allBookTitles by dao.allBookTitles().collectAsState(initial = emptyList())
                val cloudCopies by dao.cloudCopies().collectAsState(initial = emptyList())
                val memberships by dao.collectionMemberships().collectAsState(initial = emptyList())
                val workEditionLinks by dao.workEditionLinks().collectAsState(initial = emptyList())
                var editionNotice by remember { mutableStateOf<String?>(null) }
                var query by remember { mutableStateOf("") }
                val focusManager = LocalFocusManager.current
                val shelfState = rememberSaveableStateHolder()
                var selected by remember { mutableStateOf<ShelfItem?>(null) }
                var showingOtherEditions by remember { mutableStateOf(false) }
                var reading by remember { mutableStateOf<ShelfItem?>(null) }
                var resolvedCloudFiles by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
                var pendingCloudOpen by remember { mutableStateOf<ShelfItem?>(null) }
                var pendingOffload by remember { mutableStateOf<ShelfItem?>(null) }
                var offloadBusy by remember { mutableStateOf(false) }
                var cloudOpenBusy by remember { mutableStateOf(false) }
                var activeReadLease by remember { mutableStateOf<com.crimsonlibrary.app.storage.StorageCoordinator.Lease?>(null) }
                val epubLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                    activeReadLease?.close()
                    activeReadLease = null
                }
                DisposableEffect(Unit) { onDispose { activeReadLease?.close(); activeReadLease = null } }
                val closeReader: () -> Unit = {
                    reading?.let { current ->
                        resolvedCloudFiles = resolvedCloudFiles - current.id
                    }
                    reading = null
                    activeReadLease?.close()
                    activeReadLease = null
                }
                var editing by remember { mutableStateOf<ShelfItem?>(null) }
                var collectionBook by remember { mutableStateOf<ShelfItem?>(null) }
                var collectionBooks by remember { mutableStateOf<List<ShelfItem>>(emptyList()) }
                var showCollections by remember { mutableStateOf(false) }
                var showStorageInventory by remember { mutableStateOf(false) }
                var showLicenses by remember { mutableStateOf(false) }
                var showStorage by remember { mutableStateOf(false) }
                var editionConflicts by remember { mutableStateOf<List<com.crimsonlibrary.app.storage.EditionConflict>>(emptyList()) }
                var reviewingCloudEdition by remember { mutableStateOf(false) }
                var editionReconcileBusy by remember { mutableStateOf(false) }
                var queueBackupBusy by remember { mutableStateOf(false) }
                var libraryStateBackupBusy by remember { mutableStateOf(false) }
                var libraryStateBackupPending by remember { mutableStateOf(false) }
                fun backupLibraryState(prefix: String) {
                    val token = driveAccessToken
                    if (token.isNullOrBlank()) return
                    if (libraryStateBackupBusy) {
                        libraryStateBackupPending = true
                        return
                    }
                    libraryStateBackupBusy = true
                    scope.launch {
                        val file = File(cacheDir, prefix + UUID.randomUUID() + ".json")
                        try {
                            val provider = GoogleDriveStorageProvider(GoogleDriveV3Gateway(applicationContext) { token })
                            val genreIds = getSharedPreferences("crimson_google_books_discovery", MODE_PRIVATE)
                                .getStringSet("genre_ids", emptySet()).orEmpty().toList()
                            val encoded = CloudLibraryStateCodec.encode(dao.exportCloudLibraryState().copy(recommendationGenreIds = genreIds))
                            file.writeBytes(encoded.bytes)
                            val uploaded = provider.uploadLibraryState(file, encoded.sha256)
                            val verified = provider.verifyRemote(uploaded.objectId, encoded.sha256)
                            require(verified.objectType == GoogleDriveStorageProvider.LIBRARY_STATE_TYPE &&
                                verified.objectKey == GoogleDriveStorageProvider.LIBRARY_STATE_KEY &&
                                verified.sizeBytes == file.length() && verified.sha256.equals(encoded.sha256, true)) {
                                "Global library-state backup verification failed."
                            }
                            driveStatus = "Library organization backed up and independently verified in Google Drive."
                            CrimsonNotificationStore.record(applicationContext, CrimsonNotificationCategory.SYNC,
                                "Library organization backed up", "Your collections and library organization were verified in Google Drive.")
                        } catch (failure: Exception) {
                            if (failure is kotlinx.coroutines.CancellationException) throw failure
                            driveStatus = "Could not back up library organization: " + (failure.message ?: "unknown error")
                        } finally {
                            file.delete()
                            libraryStateBackupBusy = false
                            if (libraryStateBackupPending) {
                                libraryStateBackupPending = false
                                backupLibraryState("library-state-auto-")
                            }
                        }
                    }
                }
                var confirmQueueRestore by remember { mutableStateOf(false) }
                var showDiscovery by remember { mutableStateOf(getSharedPreferences("crimson_google_books_discovery", MODE_PRIVATE).getStringSet("genre_ids", emptySet()).isNullOrEmpty()) }
                var showNotifications by remember { mutableStateOf(notificationCenterRequested) }
                LaunchedEffect(notificationCenterRequested) {
                    if (notificationCenterRequested) showNotifications = true
                }
                var notificationItems by remember { mutableStateOf(CrimsonNotificationStore.all(applicationContext)) }
                LaunchedEffect(showNotifications) {
                    if (showNotifications) notificationItems = CrimsonNotificationStore.all(applicationContext)
                }
                var storageSnapshot by remember { mutableStateOf<StorageSnapshot?>(null) }
                var storageLoading by remember { mutableStateOf(false) }
                var storageError by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(showStorage) {
                    if (showStorage) {
                        storageLoading = true
                        storageError = null
                        try {
                            storageSnapshot = inspectCrimsonStorage(filesDir, cacheDir, getDatabasePath("crimson-library.db"))
                        } catch (error: Exception) {
                            storageSnapshot = null
                            storageError = error.message ?: "Unknown storage measurement error"
                        } finally {
                            storageLoading = false
                        }
                    }
                }
                var importing by remember { mutableStateOf(false) }
                var importStage by remember { mutableStateOf("") }
                var message by remember { mutableStateOf("") }
                val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                    val target = coverTarget
                    coverTarget = null
                    if (uri != null && target != null) scope.launch {
                        var replacementPath: String? = null
                        try {
                            replacementPath = CoverStore.importCover(applicationContext, uri)
                            val changed = dao.updateCoverPath(target.id, replacementPath)
                            if (changed == 1) {
                                CoverStore.deleteOwned(applicationContext, target.coverPath)
                                message = "Cover updated for ${target.title}."
                            } else {
                                CoverStore.deleteOwned(applicationContext, replacementPath)
                                message = "The book changed before its cover could be saved. Try again."
                            }
                        } catch (error: Exception) {
                            replacementPath?.let { CoverStore.deleteOwned(applicationContext, it) }
                            message = "Could not update cover: ${error.message ?: "unsupported image"}"
                        }
                    }
                }
                var pendingImportUris by remember { mutableStateOf<List<android.net.Uri>>(emptyList()) }
                var pendingImportBytes by remember { mutableLongStateOf(0L) }
                var pendingImportCloudFirst by remember { mutableStateOf(false) }
                var cloudFirstImportMode by remember { mutableStateOf(false) }
                var saveError by remember { mutableStateOf<String?>(null) }
                var latestRequested by remember { mutableLongStateOf(0L) }
                val positionSaver = remember(dao) { PositionSaver { id, pos, opened, rev -> dao.savePosition(id, pos, opened, rev) } }
                var recoveryComplete by remember { mutableStateOf(false) }
                var damaged by remember { mutableStateOf<Set<String>>(emptySet()) }
                LaunchedEffect(Unit) {
                    try {
                        // Token refresh is opportunistic. It must never block or abort offline
                        // library recovery, and every startup cleanup belongs inside this guard.
                        runCatching { CrimsonFirebase.refreshDeviceToken(applicationContext) }
                        withContext(Dispatchers.IO) { cleanupInterruptedCloudPayloads(cacheDir) }
                        val issues = importer.recover() + withContext(Dispatchers.IO) {
                            com.crimsonlibrary.app.storage.OffloadJournal.recoverRetained(filesDir) { retained ->
                                val matching = dao.filesForBook(retained.bookId).singleOrNull {
                                    it.sha256.equals(retained.sha256, ignoreCase = true)
                                }
                                when {
                                    matching == null -> false
                                    matching.relativePath == retained.relativePath -> true
                                    matching.relativePath.startsWith(".cloud-only-") ->
                                        dao.updateFileRelativePath(matching.id, retained.relativePath) == 1
                                    else -> false
                                }
                            }
                            com.crimsonlibrary.app.storage.OffloadJournal.recoverCompleted(filesDir) { completed ->
                                val matching = dao.filesForBook(completed.bookId).singleOrNull {
                                    it.relativePath.startsWith(".cloud-only-") &&
                                        it.sha256.equals(completed.sha256, ignoreCase = true)
                                }
                                val remote = dao.cloudCopy(completed.bookId)
                                if (matching == null || remote == null || !remote.verified ||
                                    remote.objectId != completed.remoteObjectId ||
                                    !remote.sha256.equals(completed.sha256, ignoreCase = true)) {
                                    false
                                } else {
                                    com.crimsonlibrary.app.storage.StorageMutationGate.mutex.withLock {
                                        com.crimsonlibrary.app.storage.discardCloudPayload(cacheDir, completed.bookId)
                                        if (matching.format == "AUDIO_BUNDLE") {
                                            check(AudioBundle.clearCachedTracks(applicationContext, completed.bookId))
                                        }
                                    }
                                    true
                                }
                            }
                            com.crimsonlibrary.app.storage.OffloadJournal.inspect(filesDir)
                        }
                        damaged = importer.auditFiles()
                        message = (issues + if (damaged.isNotEmpty()) listOf("${damaged.size} book file(s) are missing or changed; originals were not deleted.") else emptyList()).joinToString("\n")
                        recoveryComplete = true
                    } catch (e: Exception) {
                        message = "Library recovery failed; no files were removed. Restart to retry: ${e.message ?: "unknown error"}"
                    }
                }
                val executeImports: (List<android.net.Uri>, Boolean) -> Unit = { uris, allowOverBudget ->
                    if (uris.isNotEmpty()) scope.launch {
                        importing = true
                        val results = mutableListOf<String>()
                        try {
                            for ((index, uri) in uris.withIndex()) {
                                message = "Importing ${index + 1} of ${uris.size}…"
                                val result = importer.importFile(uri, allowOverBudget) { stage ->
                                    withContext(Dispatchers.Main) { importStage = "${index + 1} of ${uris.size} · $stage" }
                                }
                                if (result.startsWith("Storage confirmation required:")) {
                                    // A provider may under-report SIZE. Ask again using the
                                    // measured byte count and retry only this and later files.
                                    pendingImportUris = uris.drop(index)
                                    var remainingEstimate = Regex("actual size (\\d+) bytes").find(result)
                                        ?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                                    uris.drop(index + 1).forEach { remainingUri ->
                                        val assessment = importer.assessBudget(remainingUri, remainingEstimate)
                                        val next = assessment.estimatedAdditionalBytes ?: (512L * 1024L * 1024L)
                                        remainingEstimate = if (Long.MAX_VALUE - remainingEstimate < next) Long.MAX_VALUE
                                            else remainingEstimate + next
                                    }
                                    pendingImportBytes = remainingEstimate
                                    message = results.joinToString("\n")
                                    break
                                }
                                if (result.startsWith("Import blocked:")) {
                                    results += result
                                    break
                                }
                                results += result
                                if (result.startsWith("Imported:")) CrimsonNotificationStore.record(
                                    applicationContext, CrimsonNotificationCategory.LIBRARY, "Book added to your library",
                                    result.removePrefix("Imported:").trim()
                                )
                            }
                            damaged = importer.auditFiles()
                            if (pendingImportUris.isEmpty()) message = results.joinToString("\n")
                        } finally { importing = false; importStage = "" }
                    }
                }
                val executeCloudImports: (List<android.net.Uri>, Boolean) -> Unit = { uris, allowOverBudget ->
                    if (uris.isNotEmpty()) scope.launch {
                        importing = true
                        val results = mutableListOf<String>()
                        try {
                            val token = driveAccessToken?.takeIf { it.isNotBlank() }
                                ?: error("Authorize Google Drive in Storage before importing directly to your cloud library.")
                            val gateway = GoogleDriveV3Gateway(applicationContext) { token }
                            val provider = GoogleDriveStorageProvider(gateway)
                            for ((index, uri) in uris.withIndex()) {
                                message = "Cloud-importing ${index + 1} of ${uris.size}…"
                                val result = importer.importCloudFirst(uri, provider, allowOverBudget) { stage ->
                                    withContext(Dispatchers.Main) { importStage = "${index + 1} of ${uris.size} · $stage" }
                                }
                                if (result.startsWith("Storage confirmation required:")) {
                                    pendingImportUris = uris.drop(index)
                                    pendingImportCloudFirst = true
                                    var remainingEstimate = Regex("actual size (\\d+) bytes").find(result)
                                        ?.groupValues?.getOrNull(1)?.toLongOrNull()
                                        ?: importer.assessBudget(uri).estimatedAdditionalBytes
                                        ?: (512L * 1024L * 1024L)
                                    uris.drop(index + 1).forEach { remainingUri ->
                                        val next = importer.assessBudget(remainingUri, remainingEstimate).estimatedAdditionalBytes
                                            ?: (512L * 1024L * 1024L)
                                        remainingEstimate = if (Long.MAX_VALUE - remainingEstimate < next) Long.MAX_VALUE
                                            else remainingEstimate + next
                                    }
                                    pendingImportBytes = remainingEstimate
                                    results += "Waiting for confirmation before staging the remaining cloud-first imports."
                                    break
                                }
                                results += result
                                if (result.startsWith("Imported to Google Drive (cloud-only):")) CrimsonNotificationStore.record(
                                    applicationContext, CrimsonNotificationCategory.SYNC, "Cloud-only import complete",
                                    result.removePrefix("Imported to Google Drive (cloud-only):").trim()
                                )
                                if (result.startsWith("Import blocked:") || result.startsWith("Cloud-first import failed")) break
                            }
                            damaged = importer.auditFiles()
                            message = results.joinToString("\n")
                            if (showStorage) storageSnapshot = inspectCrimsonStorage(filesDir, cacheDir, getDatabasePath("crimson-library.db"))
                        } catch (failure: Exception) {
                            message = failure.message ?: "Cloud-first import could not be completed."
                        } finally { importing = false; importStage = "" }
                    }
                }
                val openBook: (ShelfItem, Boolean) -> Unit = { book, confirmedOverBudget ->
                    if (!cloudOpenBusy && !importing && !offloadBusy && !driveRestoreBusy && !driveUploadBusy) scope.launch {
                        cloudOpenBusy = true
                        var openingLease: com.crimsonlibrary.app.storage.StorageCoordinator.Lease? = null
                        try {
                            openingLease = com.crimsonlibrary.app.storage.BookAccess.read(applicationContext, book.id)
                                ?: error("This book is being offloaded. Please try again.")
                            val originalsRoot = File(filesDir, "originals").canonicalFile
                            val original = File(originalsRoot, book.relativePath).canonicalFile
                            require(original.parentFile == originalsRoot) { "Invalid local book path." }
                            val authorizedToken = driveAccessToken
                            val localIsTrusted = original.isFile && book.id !in damaged
                            val cloudCopy = if (localIsTrusted) null else dao.cloudCopy(book.id)
                                ?: error("This book has no verified Google Drive backup. Reconnect or restore it first.")
                            if (cloudCopy != null) require(cloudCopy.verified && cloudCopy.providerId == GoogleDriveStorageProvider.PROVIDER_ID) {
                                "Only a verified Google Drive copy can be used for cloud-only opening."
                            }
                            var resolved = original
                            if (cloudCopy != null) {
                                val token = authorizedToken?.takeIf { it.isNotBlank() }
                                val gateway = GoogleDriveV3Gateway(applicationContext) {
                                    token ?: error("Authorize Google Drive to download this cloud-only book.")
                                }
                                val provider = GoogleDriveStorageProvider(gateway)
                                val cache = CloudPayloadCache(cacheDir, provider, gateway::sha256)
                                // A previously verified cache is already on-device. Reusing it adds
                                // zero bytes and should work offline without demanding Drive auth.
                                val cached = cache.existingVerified(book.id, book.sha256)
                                if (cached != null) {
                                    require(cached.length() == book.bytes) { "The cached book does not match its catalogue size." }
                                    resolved = cached
                                } else {
                                    com.crimsonlibrary.app.storage.StorageMutationGate.mutex.withLock {
                                    if (token == null) error("Authorize Google Drive to download this cloud-only book.")
                                    val remote = provider.inspect(cloudCopy.objectId)
                                        ?: error("The Google Drive copy is no longer available.")
                                    require(remote.objectType == "original" && remote.objectKey == book.id &&
                                        remote.sizeBytes == book.bytes && cloudCopy.sizeBytes == book.bytes &&
                                        remote.sha256.equals(book.sha256, true)) {
                                        "The cloud copy does not match this book's saved catalogue checksum."
                                    }
                                    val snapshot = inspectCrimsonStorage(filesDir, cacheDir, getDatabasePath("crimson-library.db"))
                                    val currentPayload = snapshot.originalsBytes + snapshot.coversBytes + snapshot.recoveryBytes + snapshot.cacheBytes
                                    val decision = StorageBudgetPolicy.evaluate(currentPayload, cloudCopy.sizeBytes)
                                    if (decision == StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD) {
                                        error("Opening this book would reach the 1 GiB device protection limit. Clear local cache or offload another verified copy first.")
                                    }
                                    if (decision == StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION && !confirmedOverBudget) {
                                        pendingCloudOpen = book
                                        return@launch
                                    }
                                    val admission = withContext(Dispatchers.IO) {
                                        com.crimsonlibrary.app.storage.StorageMutationGate.coordinator(filesDir, cacheDir).reserve(cloudCopy.sizeBytes, confirmedOverBudget)
                                    }
                                    when (admission) {
                                        is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Rejected -> {
                                            if (admission.decision == StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION) { pendingCloudOpen = book; return@launch }
                                            error("Opening this book would reach the 1 GiB device protection limit.")
                                        }
                                        is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Granted -> try {
                                            resolved = cache.resolve(book.id, cloudCopy.objectId, book.sha256, expectedRemote = remote)
                                        } finally { admission.reservation.close() }
                                    }
                                    }
                                }
                                if (book.format == "AUDIO_BUNDLE") {
                                    val proofValid = withContext(Dispatchers.IO) {
                                        runCatching { com.crimsonlibrary.app.storage.AudioBundleProof.verify(cacheDir, book.id, book.sha256, book.bytes, resolved) }.isSuccess
                                    }
                                    if (!proofValid) {
                                        require(token != null) { "Reconnect Google Drive to verify the audiobook track mapping." }
                                        val admission = withContext(Dispatchers.IO) {
                                            com.crimsonlibrary.app.storage.StorageMutationGate.coordinator(filesDir, cacheDir).reserve(2L * 1024 * 1024, confirmedOverBudget)
                                        }
                                        when (admission) {
                                            is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Rejected -> {
                                                if (admission.decision == StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION) { pendingCloudOpen = book; return@launch }
                                                error("Audiobook verification would reach the 1 GiB protection limit.")
                                            }
                                            is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Granted -> try {
                                                val remote = provider.inspect(cloudCopy.objectId) ?: error("The Drive audiobook is unavailable.")
                                                require(remote.objectType == "original" && remote.objectKey == book.id && remote.sizeBytes == book.bytes &&
                                                    remote.sha256.equals(book.sha256, true)) { "The cloud audiobook no longer matches the catalogue." }
                                                val manifest = com.crimsonlibrary.app.storage.GroupedAudioCloud.fetchManifest(provider, remote, cacheDir)
                                                withContext(Dispatchers.IO) { com.crimsonlibrary.app.storage.AudioBundleProof.save(cacheDir, manifest, resolved) }
                                            } finally { admission.reservation.close() }
                                        }
                                    }
                                }
                                if (book.format == "AUDIO_BUNDLE") {
                                    val required = withContext(Dispatchers.IO) {
                                        com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex.build(resolved, book.sha256)
                                            .tracks.sumOf { it.sizeBytes }.coerceAtLeast(1L)
                                    }
                                    val admission = withContext(Dispatchers.IO) {
                                        com.crimsonlibrary.app.storage.StorageMutationGate.coordinator(filesDir, cacheDir)
                                            .reserve(required, confirmedOverBudget)
                                    }
                                    when (admission) {
                                        is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Rejected -> {
                                            if (admission.decision == StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION) {
                                                pendingCloudOpen = book
                                                return@launch
                                            }
                                            error("Audiobook tracks would reach the 1 GiB protection limit.")
                                        }
                                        is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Granted ->
                                            admission.reservation.close()
                                    }
                                }
                                if (cloudCopy != null) resolvedCloudFiles = resolvedCloudFiles + (book.id to resolved.absolutePath)
                            }
                            selected = null
                            latestRequested = 0L
                            saveError = null
                            if (book.format == "EPUB") {
                                epubLauncher.launch(android.content.Intent(this@MainActivity, ReadiumReaderActivity::class.java)
                                    .putExtra("bookId", book.id)
                                    .putExtra("payloadPath", if (cloudCopy != null) resolved.absolutePath else ""))
                                activeReadLease?.close()
                                activeReadLease = openingLease
                                openingLease = null
                                resolvedCloudFiles = resolvedCloudFiles - book.id
                            } else if (book.format in listOf("AUDIO", "AUDIO_BUNDLE")) {
                                if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(this@MainActivity, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                audioClient.open(book, cloudFileAvailable = cloudCopy != null, confirmedOverPreferred = confirmedOverBudget); audioExpanded = true
                            } else {
                                activeReadLease?.close()
                                activeReadLease = openingLease
                                openingLease = null
                                reading = book
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            message = failure.message ?: "Could not open this book."
                        } finally { openingLease?.close(); cloudOpenBusy = false }
                    }
                }
                val ensureCloudCover: suspend (ShelfItem, GoogleDriveStorageProvider, GoogleDriveV3Gateway) -> Pair<String?, String?> = { book, provider, gateway ->
                    val relative = book.coverPath
                    if (relative.isNullOrBlank()) null to null else {
                        val coversRoot = File(filesDir, "covers").canonicalFile
                        val cover = File(filesDir, relative).canonicalFile
                        require(cover.parentFile == coversRoot && cover.isFile) {
                            "The current cover is missing or invalid. It was not removed; repair it before backup."
                        }
                        run {
                            val hash = gateway.sha256(cover)
                            val existing = provider.listCovers().firstOrNull {
                                it.objectKey == "cover:" + book.id && it.sha256.equals(hash, true)
                            }
                            val remote = if (existing != null) provider.verifyRemote(existing.objectId, hash)
                                else provider.uploadCover(cover, book.id, hash)
                            require(remote.objectType == "cover" && remote.objectKey == "cover:" + book.id &&
                                remote.sha256.equals(hash, true) && remote.sizeBytes == cover.length()) {
                                "The cloud cover could not be independently verified."
                            }
                            ("cover:" + book.id) to hash
                        }
                    }
                }
                val offloadBook: (ShelfItem) -> Unit = { book ->
                    if (!offloadBusy && !cloudOpenBusy && !driveUploadBusy && !driveRestoreBusy && !queueBackupBusy && !audioClient.loading && audioClient.controller != null && !audioClient.queueRestoring && !importing && reading?.id != book.id && getSharedPreferences("reader-state", MODE_PRIVATE).getString("activeBookId", null) != book.id) scope.launch {
                        offloadBusy = true
                        try {
                            val originalsRoot = File(filesDir, "originals").canonicalFile
                            val localFile = File(originalsRoot, book.relativePath).canonicalFile
                            require(localFile.parentFile == originalsRoot && localFile.isFile) { "The local original is not available to offload." }
                            val gateway = GoogleDriveV3Gateway(applicationContext) {
                                driveAccessToken ?: error("Reconnect Google Drive and retry.")
                            }
                            val provider = GoogleDriveStorageProvider(gateway)
                            val cloudCopy = dao.cloudCopy(book.id) ?: error("Back up this book to Google Drive before offloading it.")
                            require(cloudCopy.verified && cloudCopy.providerId == GoogleDriveStorageProvider.PROVIDER_ID) {
                                "Only a previously verified Google Drive copy can be offloaded."
                            }
                            val localHash = gateway.sha256(localFile)
                            require(localHash.equals(book.sha256, true)) { "The local original changed. It was retained." }
                            val remote = provider.verifyRemote(cloudCopy.objectId, book.sha256)
                            require(remote.objectType == "original" && remote.objectKey == book.id && remote.sizeBytes == localFile.length()) {
                                "The remote original does not match this local book. It was retained."
                            }
                            val bookmarks = dao.manifestBookmarks(book.id).map {
                                ManifestBookmark(it.id, it.position, it.label, it.createdAt, it.locator)
                            }
                            val collections = dao.manifestCollections(book.id).map {
                                ManifestCollection(it.id, it.name)
                            }
                            val annotations = if (book.format.equals("EPUB", ignoreCase = true)) {
                                dao.manifestEpubAnnotations(book.id).map { item ->
                                    ManifestAnnotation(item.id, item.locatorJson, item.quote, item.tintArgb,
                                        item.anchorVersion, item.createdAt, item.updatedAt)
                                }
                            } else emptyList()
                            val isAudio = book.format in listOf("AUDIO", "AUDIO_BUNDLE")
                            val audioFile = if (isAudio) dao.audioForBook(book.id)
                                ?: error("The audiobook file record is missing.") else null
                            if (audioFile != null) {
                                require(audioFile.relativePath == book.relativePath && audioFile.sha256.equals(book.sha256, true) &&
                                    audioFile.bytes == book.bytes) { "The audiobook file identity changed; it was retained." }
                            }
                            val bundleIndex = when (book.format) {
                                "AUDIO" -> { withContext(Dispatchers.IO) { AudioMetadata.validate(localFile) }; null }
                                "AUDIO_BUNDLE" -> withContext(Dispatchers.IO) {
                                    com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex.build(localFile, localHash)
                                }
                                else -> null
                            }
                            val audioState = dao.manifestListeningPositions(book.id).map { state ->
                                ManifestListeningProgress(state.fileId, state.positionMs, state.durationMs,
                                    state.speed, state.lastPlayed, state.completed, state.revision, state.trackIndex)
                            }
                            if (isAudio) require(audioState.all { it.fileKey == audioFile?.id }) {
                                "The saved listening checkpoint belongs to a different audiobook file."
                            }
                            val bundleMapping = if (bundleIndex != null) {
                                val audioId = requireNotNull(audioFile).id
                                val byTrack = dao.audioTrackPositions(audioId).associateBy { it.trackIndex }.toMutableMap()
                                audioState.singleOrNull()?.let { active ->
                                    val previous = byTrack[active.trackIndex]
                                    if (previous == null || active.revision > previous.revision) {
                                        byTrack[active.trackIndex] = AudioTrackPosition(audioId, active.trackIndex,
                                            active.positionMs, active.durationMs, active.speed, active.lastPlayedEpochMillis,
                                            active.completed, active.revision)
                                    }
                                }
                                val progress = byTrack.values.sortedBy { it.trackIndex }.map {
                                    com.crimsonlibrary.app.audiocloud.AudioCloudProgress(it.trackIndex, it.positionMs,
                                        it.durationMs, it.speed.toDouble(), it.completed, it.revision, it.lastPlayed)
                                }
                                com.crimsonlibrary.app.storage.GroupedAudioCloud.mapping(book.id, bundleIndex, progress)
                            } else null
                            val (coverObjectKey, coverSha256) = ensureCloudCover(book, provider, gateway)
                            val currentLibraryBook = dao.getBook(book.id) ?: error("The book was removed while preparing its backup.")
                            require(currentLibraryBook.coverPath == book.coverPath) { "The cover changed during backup. The local original was retained; retry offload." }
                            val manifest = CloudLibraryManifest(
                                schemaVersion = CloudLibraryManifest.EDITIONS_VERSION,
                                workId = dao.workEditionLink(book.id)?.workId,
                                audioBundleSnapshot = bundleMapping,
                                libraryState = ManifestLibraryState(currentLibraryBook.libraryState, currentLibraryBook.importedAt,
                                    currentLibraryBook.archivedAt, currentLibraryBook.trashedAt),
                                bookId = book.id,
                                originalObjectKey = remote.objectKey,
                                coverObjectKey = coverObjectKey,
                                coverSha256 = coverSha256,
                                originalSha256 = book.sha256,
                                originalSizeBytes = remote.sizeBytes,
                                displayName = remote.displayName,
                                mimeType = remote.mimeType,
                                format = book.format,
                                title = currentLibraryBook.title,
                                author = currentLibraryBook.author,
                                description = currentLibraryBook.description,
                                isbn = currentLibraryBook.isbn, asin = currentLibraryBook.asin, publisher = currentLibraryBook.publisher,
                                publicationDate = currentLibraryBook.publicationDate, language = currentLibraryBook.language,
                                series = currentLibraryBook.series,
                                seriesNumber = currentLibraryBook.seriesNumber,
                                collections = collections,
                                bookmarks = bookmarks,
                                annotations = annotations,
                                readingProgress = ManifestReadingProgress(
                                    currentLibraryBook.position, currentLibraryBook.progressPercent, currentLibraryBook.epubScrollOffset, currentLibraryBook.epubLocator,
                                    currentLibraryBook.status, currentLibraryBook.lastOpened, currentLibraryBook.positionRevision
                                ),
                                listeningProgress = audioState,
                                updatedAtEpochMillis = System.currentTimeMillis()
                            )
                            val manifestFile = File(cacheDir, "offload-manifest-" + UUID.randomUUID() + ".json")
                            try {
                                manifestFile.writeText(manifest.toJson(), Charsets.UTF_8)
                                require(manifestFile.length() <= 2L * 1024L * 1024L) { "The catalogue manifest is too large to safely discover on another device." }
                                val manifestHash = gateway.sha256(manifestFile)
                                val uploadedManifest = provider.uploadManifest(manifestFile, book.id, manifestHash)
                                val verifiedManifest = provider.verifyRemote(uploadedManifest.objectId, manifestHash)
                                require(verifiedManifest.objectType == "manifest" && verifiedManifest.objectKey == "manifest:" + book.id && verifiedManifest.sizeBytes == manifestFile.length()) {
                                    "The catalogue manifest could not be independently verified. The local original was retained."
                                }
                            } finally { manifestFile.delete() }
                            // Upload global state separately from per-book manifests.
                            val selectedGenres = getSharedPreferences("crimson_google_books_discovery", MODE_PRIVATE)
                                .getStringSet("genre_ids", emptySet()).orEmpty().toList()
                            val libraryState = dao.exportCloudLibraryState().copy(recommendationGenreIds = selectedGenres)
                            val libraryStateEncoded = CloudLibraryStateCodec.encode(libraryState)
                            val libraryStateFile = File(cacheDir, "library-state-" + UUID.randomUUID() + ".json")
                            try {
                                libraryStateFile.writeBytes(libraryStateEncoded.bytes)
                                val uploadedState = provider.uploadLibraryState(libraryStateFile, libraryStateEncoded.sha256)
                                val verifiedState = provider.verifyRemote(uploadedState.objectId, libraryStateEncoded.sha256)
                                require(verifiedState.objectType == GoogleDriveStorageProvider.LIBRARY_STATE_TYPE &&
                                    verifiedState.objectKey == GoogleDriveStorageProvider.LIBRARY_STATE_KEY &&
                                    verifiedState.sizeBytes == libraryStateFile.length() &&
                                    verifiedState.sha256.equals(libraryStateEncoded.sha256, true)) {
                                    "The global library-state backup could not be independently verified. The local original was retained."
                                }
                            } finally { libraryStateFile.delete() }
                            val evictionLease = com.crimsonlibrary.app.storage.BookAccess.offload(applicationContext, book.id)
                                ?: error("This book is open or has a pending position save. The local original was retained.")
                            var localCachesCleared = true
                            try {
                                require(reading?.id != book.id && getSharedPreferences("reader-state", MODE_PRIVATE).getString("activeBookId", null) != book.id) {
                                    "This book is open. The local original was retained."
                                }
                                val expectedFile = dao.filesForBook(book.id).singleOrNull {
                                    it.relativePath == book.relativePath && it.sha256.equals(book.sha256, true) && it.format == book.format
                                } ?: error("The local file record changed. The original was retained.")
                                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                                val journal = withContext(Dispatchers.IO) {
                                    com.crimsonlibrary.app.storage.OffloadJournal.begin(filesDir, book.id, expectedFile.relativePath, expectedFile.sha256, remote.objectId)
                                }
                                var catalogueMarkedCloudOnly = false
                                try {
                                    val removed = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                                        dao.markVerifiedOriginalCloudOnlyIfUnchanged(currentLibraryBook, expectedFile, cloudCopy, manifest, filesDir)
                                    }
                                    check(removed) { "The book or reading state changed during backup. The local original was retained; retry offload." }
                                    catalogueMarkedCloudOnly = true
                                    if (localFile.exists() && !localFile.delete()) {
                                        val restored = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                                            dao.updateFileRelativePath(expectedFile.id, expectedFile.relativePath) == 1
                                        }
                                        if (restored) {
                                            catalogueMarkedCloudOnly = false
                                            error("The verified cloud backup is ready, but the local file could not be removed. The local catalogue path was restored; retry offload.")
                                        }
                                        error("The verified cloud backup is ready, but local cleanup failed. The original remains on disk and the offload journal was retained for recovery.")
                                    }
                                } finally {
                                    if (!catalogueMarkedCloudOnly && localFile.isFile) journal.delete()
                                }
                                localCachesCleared = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                                    runCatching {
                                        com.crimsonlibrary.app.storage.StorageMutationGate.mutex.withLock {
                                            com.crimsonlibrary.app.storage.discardCloudPayload(cacheDir, book.id)
                                            if (book.format == "AUDIO_BUNDLE") {
                                                check(AudioBundle.clearCachedTracks(applicationContext, book.id)) {
                                                    "Some extracted audiobook tracks could not be cleared."
                                                }
                                            }
                                        }
                                    }.isSuccess
                                }
                                journal.delete()
                            } finally { evictionLease.close() }
                            val latest = inspectCrimsonStorage(filesDir, cacheDir, getDatabasePath("crimson-library.db"))
                            storageSnapshot = latest
                            driveStatus = if (localCachesCleared) {
                                "Local original offloaded. Google Drive original and latest catalogue manifest were independently verified. The book remains in your cloud library."
                            } else {
                                "Local original offloaded and verified, but some cached payload or extracted audiobook tracks could not be cleared from temporary storage."
                            }
                            message = driveStatus
                            damaged = damaged - book.id
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            message = failure.message ?: "Offloading failed. The local original was retained unless deletion had already completed."
                        } finally { offloadBusy = false }
                    }
                }
                val uploadBookToDrive: (ShelfItem) -> Unit = { book ->
                    if (driveAccessToken.isNullOrBlank()) {
                        driveStatus = "Authorize Google Drive in Storage before backing up a book."
                    } else if (!driveUploadBusy) {
                        scope.launch {
                            driveUploadBusy = true
                            driveStatus = "Preparing verified upload for " + book.title
                            try {
                                val originalsRoot = File(filesDir, "originals").canonicalFile
                                val localFile = File(originalsRoot, book.relativePath).canonicalFile
                                require(localFile.parentFile == originalsRoot && localFile.isFile) { "The local original is missing or its path is invalid." }
                                val authorizedToken = driveAccessToken ?: error("Reconnect Google Drive and retry.")
                                val gateway = GoogleDriveV3Gateway(applicationContext) { authorizedToken }
                                val provider = GoogleDriveStorageProvider(gateway)
                                val checksum = gateway.sha256(localFile)
                                val isAudio = book.format in listOf("AUDIO", "AUDIO_BUNDLE")
                                require(checksum.equals(book.sha256, ignoreCase = true) && localFile.length() == book.bytes) {
                                    "The original changed since import; its local file was retained."
                                }
                                val bundleIndex = if (book.format == "AUDIO_BUNDLE") withContext(Dispatchers.IO) {
                                    com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex.build(localFile, checksum)
                                } else null
                                if (book.format == "AUDIO") withContext(Dispatchers.IO) { AudioMetadata.validate(localFile) }
                                val mime = when (book.format.uppercase()) {
                                    "PDF" -> "application/pdf"
                                    "EPUB" -> "application/epub+zip"
                                    "MOBI" -> "application/x-mobipocket-ebook"
                                    ComicArchive.CBZ -> "application/vnd.comicbook+zip"
                                    ComicArchive.CBR -> "application/x-cbr"
                                    "AUDIO" -> "audio/*"
                                    "AUDIO_BUNDLE" -> "application/zip"
                                    else -> "application/octet-stream"
                                }
                                val remote = provider.upload(localFile, book.id, book.title, mime, checksum, book.format) { sent, total ->
                                    driveStatus = "Uploading " + book.title + ": " + ((sent * 100L) / total.coerceAtLeast(1L)) + "%"
                                }
                                require(gateway.sha256(localFile).equals(checksum, true) && localFile.length() == book.bytes) {
                                    "The original changed during upload; its local file was retained."
                                }
                                driveStatus = "Book verified. Preparing its cover and library manifest…"
                                val (coverObjectKey, coverSha256) = ensureCloudCover(book, provider, gateway)
                                val bookmarks = dao.manifestBookmarks(book.id).map {
                                    ManifestBookmark(it.id, it.position, it.label, it.createdAt, it.locator)
                                }
                                val collections = dao.manifestCollections(book.id).map {
                                    ManifestCollection(it.id, it.name)
                                }
                                val annotations = if (book.format.equals("EPUB", ignoreCase = true)) {
                                    dao.manifestEpubAnnotations(book.id).map { item ->
                                        ManifestAnnotation(item.id, item.locatorJson, item.quote, item.tintArgb,
                                            item.anchorVersion, item.createdAt, item.updatedAt)
                                    }
                                } else emptyList()
                                val audioState = dao.manifestListeningPositions(book.id).map { state ->
                                    ManifestListeningProgress(
                                        fileKey = state.fileId,
                                        positionMs = state.positionMs,
                                        durationMs = state.durationMs,
                                        speed = state.speed,
                                        lastPlayedEpochMillis = state.lastPlayed,
                                        completed = state.completed,
                                        revision = state.revision,
                                        trackIndex = state.trackIndex
                                    )
                                }
                                if (isAudio) {
                                    val audioFile = dao.audioForBook(book.id) ?: error("The audiobook file record is missing.")
                                    require(audioFile.sha256.equals(checksum, true) && audioFile.bytes == book.bytes &&
                                        audioState.all { it.fileKey == audioFile.id }) {
                                        "The audiobook checkpoint no longer matches its original. The local file was retained."
                                    }
                                }
                                val bundleMapping = if (bundleIndex != null) {
                                    val audioFile = dao.audioForBook(book.id) ?: error("The audiobook file record is missing.")
                                    val byTrack = dao.audioTrackPositions(audioFile.id).associateBy { it.trackIndex }.toMutableMap()
                                    // Include a newer current checkpoint if it raced the per-track read.
                                    audioState.singleOrNull()?.let { active ->
                                        val previous = byTrack[active.trackIndex]
                                        if (previous == null || active.revision > previous.revision) {
                                            byTrack[active.trackIndex] = AudioTrackPosition(audioFile.id, active.trackIndex,
                                                active.positionMs, active.durationMs, active.speed, active.lastPlayedEpochMillis,
                                                active.completed, active.revision)
                                        }
                                    }
                                    val progress = byTrack.values.sortedBy { it.trackIndex }.map {
                                        com.crimsonlibrary.app.audiocloud.AudioCloudProgress(it.trackIndex, it.positionMs,
                                            it.durationMs, it.speed.toDouble(), it.completed, it.revision, it.lastPlayed)
                                    }
                                    com.crimsonlibrary.app.storage.GroupedAudioCloud.mapping(book.id, bundleIndex, progress)
                                } else null
                                val currentLibraryBook = dao.getBook(book.id) ?: error("The book was removed while preparing its backup.")
                                require(currentLibraryBook.coverPath == book.coverPath) { "The cover changed while preparing backup. Retry to include the latest cover." }
                                val manifest = CloudLibraryManifest(
                                    schemaVersion = CloudLibraryManifest.EDITIONS_VERSION,
                                    workId = dao.workEditionLink(book.id)?.workId,
                                    audioBundleSnapshot = bundleMapping,
                                    libraryState = ManifestLibraryState(currentLibraryBook.libraryState, currentLibraryBook.importedAt,
                                        currentLibraryBook.archivedAt, currentLibraryBook.trashedAt),
                                    bookId = book.id,
                                    originalObjectKey = remote.objectKey,
                                    coverObjectKey = coverObjectKey,
                                    coverSha256 = coverSha256,
                                    originalSha256 = checksum,
                                    originalSizeBytes = remote.sizeBytes,
                                    displayName = remote.displayName,
                                    mimeType = remote.mimeType,
                                    format = book.format,
                                    title = currentLibraryBook.title,
                                    author = currentLibraryBook.author,
                                    description = currentLibraryBook.description,
                                    isbn = currentLibraryBook.isbn, asin = currentLibraryBook.asin, publisher = currentLibraryBook.publisher,
                                    publicationDate = currentLibraryBook.publicationDate, language = currentLibraryBook.language,
                                    series = currentLibraryBook.series,
                                    seriesNumber = currentLibraryBook.seriesNumber,
                                    collections = collections,
                                    bookmarks = bookmarks,
                                    annotations = annotations,
                                    readingProgress = ManifestReadingProgress(
                                        position = currentLibraryBook.position,
                                        progressPercent = currentLibraryBook.progressPercent,
                                        epubScrollOffset = currentLibraryBook.epubScrollOffset,
                                        epubLocator = currentLibraryBook.epubLocator,
                                        status = currentLibraryBook.status,
                                        lastOpenedEpochMillis = currentLibraryBook.lastOpened,
                                        revision = currentLibraryBook.positionRevision
                                    ),
                                    listeningProgress = audioState,
                                    updatedAtEpochMillis = System.currentTimeMillis()
                                )
                                manifest.validateFor(remote)
                                val manifestFile = File(cacheDir, "manifest-" + book.id + ".json")
                                try {
                                    manifestFile.writeText(manifest.toJson(), Charsets.UTF_8)
                                    require(manifestFile.length() <= 2L * 1024L * 1024L) { "The catalogue manifest is too large to safely discover on another device." }
                                    val manifestHash = gateway.sha256(manifestFile)
                                    val uploadedManifest = provider.uploadManifest(manifestFile, book.id, manifestHash)
                                    val verifiedManifest = provider.verifyRemote(uploadedManifest.objectId, manifestHash)
                                    require(verifiedManifest.objectType == "manifest" && verifiedManifest.objectKey == "manifest:" + book.id &&
                                        verifiedManifest.sizeBytes == manifestFile.length()) { "The uploaded catalogue manifest could not be independently verified." }
                                } finally {
                                    manifestFile.delete()
                                }
                                dao.saveCloudCopy(CloudCopy(
                                    bookId = book.id, providerId = remote.providerId, objectId = remote.objectId,
                                    objectKey = remote.objectKey, displayName = remote.displayName, mimeType = remote.mimeType,
                                    sizeBytes = remote.sizeBytes, sha256 = checksum, verified = remote.verified
                                ))
                                driveStatus = "Verified book and catalogue manifest backed up to Google Drive: " + book.title + ". Local original retained."
                                CrimsonNotificationStore.record(applicationContext, CrimsonNotificationCategory.SYNC,
                                    "Book backup verified", book.title + " is safely stored in Google Drive. The local original was retained.")
                            } catch (failure: Exception) {
                                driveStatus = failure.message ?: "Google Drive upload failed. Local original retained."
                            } finally { driveUploadBusy = false }
                        }
                    }
                }
                val refreshDriveLibrary: () -> Unit = {
                    val authorizedToken = driveAccessToken
                    if (authorizedToken.isNullOrBlank()) {
                        driveStatus = "Authorize Google Drive before discovering your cloud library."
                    } else if (!driveDiscoveryBusy && !editionReconcileBusy) {
                        scope.launch {
                            driveDiscoveryBusy = true
                            reviewingCloudEdition = false
                            editionConflicts = emptyList()
                            driveStatus = "Discovering your Crimson books in Google Drive…"
                            try {
                                val provider = GoogleDriveStorageProvider(GoogleDriveV3Gateway(applicationContext) { authorizedToken })
                                val discovered = provider.listObjects()
                                val manifests = provider.listManifests()
                                val libraryStates = provider.listLibraryStates()
                                val uniqueOriginals = discovered.groupBy { it.objectKey }.filterValues { it.size == 1 }.mapValues { it.value.single() }
                                val uniqueManifests = manifests.groupBy { it.objectKey }.filterValues { it.size == 1 }.values.map { it.single() }
                                val ambiguousCount = discovered.size - uniqueOriginals.size + manifests.size - uniqueManifests.size
                                var rejectedManifestCount = 0
                                val manifestByBook = uniqueManifests.mapNotNull { remoteManifest ->
                                    try {
                                        require(remoteManifest.sizeBytes in 1L..(2L * 1024L * 1024L)) {
                                            "Manifest exceeds the safe metadata size limit."
                                        }
                                        val temp = File(cacheDir, "discover-manifest-" + java.util.UUID.randomUUID() + ".json")
                                        try {
                                            val verified = provider.download(remoteManifest.objectId, temp)
                                            require(temp.length() <= 2L * 1024L * 1024L) { "Downloaded manifest exceeds the safe metadata size limit." }
                                            com.crimsonlibrary.app.storage.validateDownloadedAuxiliary(remoteManifest, verified, "manifest")
                                            val parsed = CloudLibraryManifest.fromJson(temp.readText(Charsets.UTF_8))
                                            require(remoteManifest.objectKey == "manifest:" + parsed.originalObjectKey)
                                            val original = uniqueOriginals[parsed.originalObjectKey]
                                                ?: error("The manifest has no matching remote original.")
                                            parsed.validateFor(original)
                                            parsed.bookId to parsed
                                        } finally { temp.delete() }
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (_: Exception) { rejectedManifestCount++; null }
                                }.toMap()
                                val catalogueEntries = manifestByBook.values.mapNotNull { manifest ->
                                    uniqueOriginals[manifest.originalObjectKey]?.let { it to manifest }
                                }
                                val materialized = withContext(Dispatchers.IO) {
                                    CloudCatalogueMaterializer(dao).materialize(catalogueEntries)
                                }
                                val uniqueLibraryStates = libraryStates.filter {
                                    it.objectKey == GoogleDriveStorageProvider.LIBRARY_STATE_KEY &&
                                        it.objectType == GoogleDriveStorageProvider.LIBRARY_STATE_TYPE &&
                                        it.sizeBytes in 1L..CloudLibraryState.MAX_BYTES &&
                                        it.sha256?.matches(Regex("(?i)^[a-f0-9]{64}$")) == true
                                }
                                val newestLibraryStateTime = uniqueLibraryStates.mapNotNull { it.createdAtEpochMillis }.maxOrNull()
                                val newestLibraryStateCandidates = if (newestLibraryStateTime == null) uniqueLibraryStates
                                    else uniqueLibraryStates.filter { it.createdAtEpochMillis == newestLibraryStateTime }
                                val newestLibraryState = newestLibraryStateCandidates
                                    .distinctBy { it.sha256 }
                                    .singleOrNull()
                                val restoredLibraryState = if (newestLibraryState != null) {
                                    val remoteState = newestLibraryState
                                    val stateFile = File(cacheDir, "discover-library-state-" + UUID.randomUUID() + ".json")
                                    try {
                                        val verified = provider.download(remoteState.objectId, stateFile)
                                        com.crimsonlibrary.app.storage.validateDownloadedAuxiliary(remoteState, verified,
                                            GoogleDriveStorageProvider.LIBRARY_STATE_TYPE)
                                        val state = CloudLibraryStateCodec.decode(stateFile.readBytes(),
                                            requireNotNull(remoteState.sha256))
                                        withContext(Dispatchers.IO) { dao.mergeCloudLibraryState(state) }
                                        if (state.recommendationGenreIds.isNotEmpty()) {
                                            val discoveryPrefs = getSharedPreferences("crimson_google_books_discovery", MODE_PRIVATE)
                                            discoveryPrefs.edit()
                                                .putStringSet("genre_ids", state.recommendationGenreIds.toSet())
                                                .putString("subjects", GenreCatalog.labels(state.recommendationGenreIds.toSet()).joinToString(", "))
                                                .apply()
                                        }
                                        true
                                    } finally { stateFile.delete() }
                                } else false
                                editionConflicts = withContext(Dispatchers.IO) {
                                    com.crimsonlibrary.app.storage.CloudEditionReconciliation.find(dao, catalogueEntries)
                                }
                                val restoredCovers = try {
                                    val covers = provider.listCovers()
                                    withContext(Dispatchers.IO) {
                                        val restorer = com.crimsonlibrary.app.storage.CloudCoverRestorer(applicationContext, dao, provider)
                                        catalogueEntries.count { (_, manifest) -> restorer.restoreMissing(manifest, covers) }
                                    }
                                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (_: Exception) { 0 }
                                driveRemoteObjects = uniqueOriginals.values.map { original ->
                                    val manifest = manifestByBook[original.objectKey]
                                    if (manifest != null && manifest.originalSha256.equals(original.sha256, ignoreCase = true)) {
                                        original.copy(displayName = manifest.title, bookFormat = manifest.format)
                                    } else original
                                }.sortedBy { it.displayName.lowercase() }
                                val enriched = driveRemoteObjects.count { item ->
                                    discovered.firstOrNull { source -> source.objectKey == item.objectKey }?.displayName != item.displayName
                                }
                                val entryWord = if (materialized.added == 1) "entry" else "entries"
                                driveStatus = if (discovered.isEmpty() && !restoredLibraryState) "No Crimson book backups were found in this Drive folder."
                                    else "Found ${discovered.size} cloud book(s). Read ${enriched} verified catalogue manifest(s). Added ${materialized.added} metadata-only shelf ${entryWord}, restored global library state: $restoredLibraryState, and $restoredCovers cover(s); book payloads were not downloaded." +
                                        (if (ambiguousCount > 0) " $ambiguousCount ambiguous Drive object(s) were skipped for review." else "") +
                                        (if (rejectedManifestCount > 0) " $rejectedManifestCount catalogue manifest(s) failed verification and were skipped; local files were left untouched." else "")
                            } catch (failure: Exception) {
                                driveStatus = failure.message ?: "Could not discover the Google Drive library."
                            } finally { driveDiscoveryBusy = false }
                        }
                    }
                }
                val restoreRemoteBook: (RemoteObject, Boolean) -> Unit = { remote, confirmedOverBudget ->
                    val authorizedToken = driveAccessToken
                    if (authorizedToken.isNullOrBlank()) {
                        driveStatus = "Authorize Google Drive before restoring a book."
                    } else if (!driveRestoreBusy) {
                        scope.launch {
                            driveRestoreBusy = true
                            var destination: File? = null
                            var ownedRestoreStage: File? = null
                            var restoredCoverFile: File? = null
                            var restoreReservation: com.crimsonlibrary.app.storage.StorageCoordinator.Reservation? = null
                            try {
                                com.crimsonlibrary.app.storage.StorageMutationGate.mutex.withLock {
                                val existing = dao.getBook(remote.objectKey)
                                if (existing != null) {
                                    val expectedSha = remote.sha256
                                    val existingFile = expectedSha?.let { hash ->
                                        dao.filesForBook(existing.id).firstOrNull { it.sha256.equals(hash, ignoreCase = true) }
                                    }
                                    if (existingFile == null) {
                                        driveStatus = "A local catalogue record already uses this ID but its file identity differs. Existing data was preserved."
                                    } else {
                                        val originalsRoot = File(filesDir, "originals").canonicalFile
                                        originalsRoot.mkdirs()
                                        val localRelativePath = if (existingFile.relativePath.startsWith(".cloud-only-")) {
                                            remote.objectKey
                                        } else existingFile.relativePath
                                        val target = File(originalsRoot, localRelativePath).canonicalFile
                                        require(target.parentFile == originalsRoot) { "Invalid existing cloud catalogue path." }
                                        if (target.isFile && existing.id !in damaged) {
                                            driveStatus = "This book's verified local original is already present."
                                        } else {
                                            // Never replace even a damaged original automatically. It may be
                                            // the user's only recoverable copy and requires manual review.
                                            require(!target.exists()) { "A local file already occupies this library path; it was retained for review." }
                                            val snapshot = inspectCrimsonStorage(filesDir, cacheDir, getDatabasePath("crimson-library.db"))
                                            val restoreBytes = if (existingFile.format == "AUDIO_BUNDLE") {
                                                require(remote.sizeBytes <= Long.MAX_VALUE - 2L * 1024L * 1024L)
                                                remote.sizeBytes + 2L * 1024L * 1024L
                                            } else remote.sizeBytes
                                            val decision = StorageBudgetPolicy.evaluate(
                                                snapshot.originalsBytes + snapshot.coversBytes + snapshot.recoveryBytes + snapshot.cacheBytes,
                                                restoreBytes
                                            )
                                            if (decision == StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD) {
                                                driveStatus = "Restore blocked: this book would take local originals to 1 GiB or more."
                                            } else if (decision == StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION && !confirmedOverBudget) {
                                                pendingRemoteRestore = remote
                                            } else {
                                                val admission = withContext(Dispatchers.IO) {
                                                    com.crimsonlibrary.app.storage.StorageMutationGate.coordinator(filesDir, cacheDir)
                                                        .reserve(restoreBytes, confirmedOverBudget)
                                                }
                                                when (admission) {
                                                    is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Rejected -> {
                                                        if (admission.decision == StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION) {
                                                            pendingRemoteRestore = remote
                                                        } else {
                                                            driveStatus = "Restore blocked because another storage operation reserved the remaining device capacity."
                                                        }
                                                        return@launch
                                                    }
                                                    is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Granted ->
                                                        restoreReservation = admission.reservation
                                                }
                                                val provider = GoogleDriveStorageProvider(GoogleDriveV3Gateway(applicationContext) { authorizedToken })
                                                val bundleManifest = if (existingFile.format == "AUDIO_BUNDLE") {
                                                    com.crimsonlibrary.app.storage.GroupedAudioCloud.fetchManifest(provider, remote, cacheDir)
                                                } else null
                                                val stagingRoot = File(cacheDir, "cloud-payloads").canonicalFile
                                                stagingRoot.mkdirs()
                                                val staging = File(stagingRoot, ".restore-existing-" + UUID.randomUUID() + ".partial").canonicalFile
                                                require(staging.parentFile == stagingRoot && !staging.exists()) { "Invalid restore staging path." }
                                                destination = staging
                                                driveStatus = "Restoring local original for " + existing.title + "…"
                                                val downloaded = provider.downloadSnapshot(remote, staging) { received, total ->
                                                    driveStatus = "Restoring " + existing.title + ": " +
                                                        if (total != null && total > 0L) ((received * 100L) / total).toString() + "%" else received.toString() + " bytes"
                                                }
                                                val downloadedSha = downloaded.sha256
                                                    ?: error("The restored original has no verified SHA-256 checksum.")
                                                require(downloadedSha.equals(existingFile.sha256, ignoreCase = true) &&
                                                    downloaded.sizeBytes == existingFile.bytes) {
                                                    "The restored original does not match this cloud catalogue entry."
                                                }
                                                if (existingFile.format == "AUDIO") {
                                                    withContext(Dispatchers.IO) { AudioMetadata.validate(staging) }
                                                } else if (bundleManifest != null) {
                                                    withContext(Dispatchers.IO) { com.crimsonlibrary.app.storage.GroupedAudioCloud.verifyArchive(bundleManifest, staging) }
                                                }
                                                com.crimsonlibrary.app.storage.publishRestoredFile(staging, target)
                                                destination = target
                                                staging.delete()
                                                check(dao.updateFileRelativePath(existingFile.id, localRelativePath) == 1) {
                                                    "The restored original could not be linked to its catalogue record."
                                                }
                                                destination = null
                                                dao.saveCloudCopy(CloudCopy(
                                                    bookId = existing.id, providerId = downloaded.providerId,
                                                    objectId = downloaded.objectId, objectKey = downloaded.objectKey,
                                                    displayName = downloaded.displayName, mimeType = downloaded.mimeType,
                                                    sizeBytes = downloaded.sizeBytes, sha256 = downloadedSha,
                                                    verified = true, updatedAt = downloaded.createdAtEpochMillis ?: System.currentTimeMillis()
                                                ))
                                                driveStatus = "Restored the verified local original for existing cloud catalogue entry: " + existing.title
                                                CrimsonNotificationStore.record(applicationContext, CrimsonNotificationCategory.DOWNLOADS,
                                                    "Book restored", existing.title + " was verified and restored to this device.")
                                            }
                                        }
                                    }
                                } else {
                                    val provider = GoogleDriveStorageProvider(GoogleDriveV3Gateway(applicationContext) { authorizedToken })
                                    // The manifest is downloaded while the original is still staged, so reserve
                                    // both payloads together before either transfer begins.
                                    val matchingManifests = provider.listManifests().filter {
                                        it.objectKey == "manifest:" + remote.objectKey
                                    }
                                    require(matchingManifests.size <= 1) { "Multiple catalogue manifests match this book; no data was restored." }
                                    if (remote.bookFormat.equals("AUDIO_BUNDLE", ignoreCase = true)) {
                                        require(matchingManifests.size == 1) { "A unique grouped audiobook manifest is required." }
                                    }
                                    val manifestObject = matchingManifests.firstOrNull()
                                    val manifestBytes = if (manifestObject != null) {
                                        require(manifestObject.sizeBytes in 1L..(2L * 1024L * 1024L)) {
                                            "The catalogue manifest exceeds the safe metadata size limit."
                                        }
                                        // Reserve the full allowed size because Drive metadata can change
                                        // between listing and the later bounded manifest download.
                                        2L * 1024L * 1024L
                                    } else 0L
                                    val restoreBytes = if (Long.MAX_VALUE - remote.sizeBytes < manifestBytes) {
                                        Long.MAX_VALUE
                                    } else remote.sizeBytes + manifestBytes
                                    val snapshot = inspectCrimsonStorage(filesDir, cacheDir, getDatabasePath("crimson-library.db"))
                                    val decision = StorageBudgetPolicy.evaluate(
                                        snapshot.originalsBytes + snapshot.coversBytes + snapshot.recoveryBytes + snapshot.cacheBytes,
                                        restoreBytes
                                    )
                                    if (decision == StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD) {
                                        driveStatus = "Restore blocked: this book would take local originals to 1 GiB or more. Remove other local copies first."
                                    } else if (decision == StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION && !confirmedOverBudget) {
                                        pendingRemoteRestore = remote
                                    } else {
                                        val admission = withContext(Dispatchers.IO) {
                                            com.crimsonlibrary.app.storage.StorageMutationGate.coordinator(filesDir, cacheDir)
                                                .reserve(restoreBytes, confirmedOverBudget)
                                        }
                                        when (admission) {
                                            is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Rejected -> {
                                                if (admission.decision == StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION) {
                                                    pendingRemoteRestore = remote
                                                } else {
                                                    driveStatus = "Restore blocked because another storage operation reserved the remaining device capacity."
                                                }
                                                return@launch
                                            }
                                            is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Granted ->
                                                restoreReservation = admission.reservation
                                        }
                                        require(remote.sha256?.isNotBlank() == true) { "This Drive item has no SHA-256 metadata and cannot be safely restored yet." }
                                        val originalsRoot = File(filesDir, "originals").canonicalFile
                                        originalsRoot.mkdirs()
                                        val target = File(originalsRoot, remote.objectKey).canonicalFile
                                        require(target.parentFile == originalsRoot) { "Invalid cloud catalogue path." }
                                        require(!target.exists()) { "A local file already occupies this library path; it was retained." }
                                        // Download into a recoverable private staging file. Never stream
                                        // directly into the canonical originals path: a process death would
                                        // otherwise leave a partial file that blocks every later restore.
                                        val stagingRoot = File(cacheDir, "cloud-payloads").canonicalFile
                                        stagingRoot.mkdirs()
                                        val staging = File(stagingRoot, ".restore-" + UUID.randomUUID() + ".partial").canonicalFile
                                        require(staging.parentFile == stagingRoot && !staging.exists()) { "Invalid restore staging path." }
                                        ownedRestoreStage = staging
                                        driveStatus = "Restoring " + remote.displayName + "…"
                                        val downloaded = provider.downloadSnapshot(remote, staging) { received, total ->
                                            driveStatus = "Restoring " + remote.displayName + ": " +
                                                if (total != null && total > 0L) ((received * 100L) / total).toString() + "%" else received.toString() + " bytes"
                                        }
                                        // The Drive object may have changed since discovery. Do not silently
                                        // restore a different payload under the previously displayed shelf item.
                                        com.crimsonlibrary.app.storage.validateDownloadedOriginal(remote, downloaded)
                                        var restoredManifest: CloudLibraryManifest? = null
                                        if (manifestObject != null) {
                                            val manifestFile = File(cacheDir, "restore-manifest-" + java.util.UUID.randomUUID() + ".json")
                                            try {
                                                val manifestDownload = provider.download(manifestObject.objectId, manifestFile)
                                                require(manifestFile.length() <= 2L * 1024L * 1024L) { "Downloaded manifest exceeds the safe metadata size limit." }
                                                com.crimsonlibrary.app.storage.validateDownloadedAuxiliary(manifestObject, manifestDownload, "manifest")
                                                val parsed = CloudLibraryManifest.fromJson(manifestFile.readText(Charsets.UTF_8))
                                                val validated = parsed.validateFor(remote)
                                                if (validated.format.equals("AUDIO_BUNDLE", ignoreCase = true)) {
                                                    require(matchingManifests.size == 1 && manifestDownload.objectType == "manifest" &&
                                                        manifestDownload.objectKey == "manifest:" + remote.objectKey &&
                                                        manifestDownload.sizeBytes == manifestObject.sizeBytes &&
                                                        manifestDownload.sha256.equals(manifestObject.sha256, ignoreCase = true)) {
                                                        "The grouped audiobook manifest changed during restore."
                                                    }
                                                }
                                                require(validated.originalSha256.equals(downloaded.sha256, ignoreCase = true)) {
                                                    "The manifest checksum does not match the restored book."
                                                }
                                                restoredManifest = validated
                                            } finally {
                                                manifestFile.delete()
                                            }
                                        }
                                        val format = restoredManifest?.format?.uppercase() ?: remote.bookFormat?.uppercase() ?: when {
                                            remote.mimeType == "application/pdf" -> "PDF"
                                            remote.mimeType == "application/epub+zip" -> "EPUB"
                                            remote.mimeType == "application/x-mobipocket-ebook" -> "MOBI"
                                            remote.mimeType == "application/vnd.comicbook+zip" || remote.displayName.endsWith(".cbz", true) -> ComicArchive.CBZ
                                            remote.mimeType == "application/x-cbr" || remote.mimeType == "application/x-rar-compressed" || remote.mimeType == "application/vnd.comicbook-rar" || remote.mimeType == "application/vnd.rar" || remote.displayName.endsWith(".cbr", true) -> ComicArchive.CBR
                                            remote.mimeType.startsWith("audio/") -> "AUDIO"
                                            remote.displayName.endsWith(".mobi", true) -> "MOBI"
                                            else -> error("Crimson cannot identify this book format safely.")
                                        }
                                        if (format == "AUDIO") {
                                            require(restoredManifest != null) { "An audiobook requires its matching catalogue manifest for restore." }
                                            withContext(Dispatchers.IO) { AudioMetadata.validate(staging) }
                                        } else if (format == "AUDIO_BUNDLE") {
                                            val bundleManifest = requireNotNull(restoredManifest) { "A grouped audiobook requires its matching manifest." }
                                            withContext(Dispatchers.IO) { com.crimsonlibrary.app.storage.GroupedAudioCloud.verifyArchive(bundleManifest, staging) }
                                        }
                                        var restoredCoverPath: String? = null
                                        val manifestCoverKey = restoredManifest?.coverObjectKey
                                        val manifestCoverHash = restoredManifest?.coverSha256
                                        if (manifestCoverKey != null && manifestCoverHash != null) {
                                            runCatching {
                                                val coverRemote = provider.listCovers().filter { it.objectKey == manifestCoverKey }.singleOrNull()
                                                    ?: error("The backed-up cover is missing or ambiguous.")
                                                require(coverRemote.sizeBytes in 1L..(8L * 1024L * 1024L)) { "The cloud cover exceeds the 8 MiB cover limit." }
                                                val coverSnapshot = inspectCrimsonStorage(filesDir, cacheDir, getDatabasePath("crimson-library.db"))
                                                val coverBudget = StorageBudgetPolicy.evaluate(
                                                    coverSnapshot.originalsBytes + coverSnapshot.coversBytes + coverSnapshot.recoveryBytes + coverSnapshot.cacheBytes,
                                                    coverRemote.sizeBytes
                                                )
                                                require(coverBudget == StorageBudgetPolicy.Decision.ALLOW_WITHIN_BUDGET) {
                                                    "The cover was left in Google Drive to preserve the phone storage budget."
                                                }
                                                val coverAdmission = withContext(Dispatchers.IO) {
                                                    com.crimsonlibrary.app.storage.StorageMutationGate.coordinator(filesDir, cacheDir)
                                                        .reserve(coverRemote.sizeBytes, confirmedOverPreferred = false)
                                                }
                                                val coverReservation = when (coverAdmission) {
                                                    is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Granted -> coverAdmission.reservation
                                                    is com.crimsonlibrary.app.storage.StorageCoordinator.Admission.Rejected ->
                                                        error("The cover was left in Google Drive because another operation reserved the remaining storage budget.")
                                                }
                                                try {
                                                require(coverRemote.sha256.equals(manifestCoverHash, ignoreCase = true)) {
                                                    "The cloud cover checksum does not match its manifest."
                                                }
                                                val coverExtension = when (coverRemote.mimeType) {
                                                    "image/png" -> "png"
                                                    "image/webp" -> "webp"
                                                    "image/gif" -> "gif"
                                                    else -> "jpg"
                                                }
                                                val coversRoot = File(filesDir, "covers").canonicalFile
                                                coversRoot.mkdirs()
                                                val coverFile = File(coversRoot, UUID.randomUUID().toString() + "." + coverExtension).canonicalFile
                                                require(coverFile.parentFile == coversRoot && !coverFile.exists())
                                                restoredCoverFile = coverFile
                                                val coverDownloaded = provider.download(coverRemote.objectId, coverFile)
                                                com.crimsonlibrary.app.storage.validateDownloadedAuxiliary(coverRemote, coverDownloaded, "cover")
                                                require(coverDownloaded.sha256.equals(manifestCoverHash, true)) {
                                                    "The restored cover failed integrity verification."
                                                }
                                                restoredCoverPath = "covers/" + coverFile.name
                                                } finally { coverReservation.close() }
                                            }.onFailure {
                                                restoredCoverFile?.delete()
                                                restoredCoverFile = null
                                                restoredCoverPath = null
                                            }
                                        }
                                        val title = restoredManifest?.title
                                            ?: remote.displayName.substringBeforeLast('.', remote.displayName).ifBlank { remote.displayName }
                                        val restoredFile = BookFile(
                                            UUID.randomUUID().toString(), remote.objectKey, format,
                                            remote.objectKey, downloaded.sizeBytes, downloaded.sha256!!
                                        )
                                        val restoredBook = Book(
                                            id = remote.objectKey,
                                            title = title,
                                            author = restoredManifest?.author ?: "Unknown author",
                                            description = restoredManifest?.description.orEmpty(),
                                            importedAt = restoredManifest?.libraryState?.importedAtEpochMillis ?: System.currentTimeMillis(),
                                            libraryState = restoredManifest?.libraryState?.state ?: "ACTIVE",
                                            archivedAt = restoredManifest?.libraryState?.archivedAtEpochMillis,
                                            trashedAt = restoredManifest?.libraryState?.trashedAtEpochMillis,
                                            coverPath = restoredCoverPath,
                                            status = restoredManifest?.readingProgress?.status ?: "UNREAD",
                                            position = restoredManifest?.readingProgress?.position ?: 0,
                                            lastOpened = restoredManifest?.readingProgress?.lastOpenedEpochMillis ?: 0L,
                                            positionRevision = restoredManifest?.readingProgress?.revision ?: 0L,
                                            progressPercent = restoredManifest?.readingProgress?.progressPercent ?: 0,
                                            epubScrollOffset = restoredManifest?.readingProgress?.epubScrollOffset ?: 0,
                                            epubLocator = restoredManifest?.readingProgress?.epubLocator,
                                            series = restoredManifest?.series.orEmpty(),
                                            seriesNumber = restoredManifest?.seriesNumber,
                                            isbn = restoredManifest?.isbn, asin = restoredManifest?.asin,
                                            publisher = restoredManifest?.publisher,
                                            publicationDate = restoredManifest?.publicationDate,
                                            language = restoredManifest?.language
                                        )
                                        // Publish only after the original and its metadata have been
                                        // validated. createLink fails atomically if the target appeared.
                                        com.crimsonlibrary.app.storage.publishRestoredFile(staging, target)
                                        destination = target
                                        dao.addRestoredBook(
                                            restoredBook,
                                            restoredFile,
                                            CloudCopy(
                                                bookId = remote.objectKey, providerId = downloaded.providerId,
                                                objectId = downloaded.objectId, objectKey = downloaded.objectKey,
                                                displayName = downloaded.displayName, mimeType = downloaded.mimeType,
                                                sizeBytes = downloaded.sizeBytes, sha256 = downloaded.sha256,
                                                verified = true, updatedAt = downloaded.createdAtEpochMillis ?: System.currentTimeMillis()
                                            ),
                                            restoredManifest
                                        )
                                        destination = null
                                        staging.delete()
                                        ownedRestoreStage = null
                                        driveStatus = if (restoredManifest == null) {
                                            "Restored and verified: " + remote.displayName + ". No catalogue manifest was found, so only basic file metadata was restored."
                                        } else {
                                            "Restored book, metadata, bookmarks and library state: " + remote.displayName
                                        }
                                    }
                                }
                                }
                            } catch (failure: Exception) {
                                destination?.delete()
                                ownedRestoreStage?.delete()
                                restoredCoverFile?.delete()
                                driveStatus = failure.message ?: "The cloud book could not be restored."
                            } finally {
                                restoreReservation?.close()
                                driveRestoreBusy = false
                            }
                        }
                    }
                }
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                    val cloudFirst = cloudFirstImportMode
                    cloudFirstImportMode = false
                    if (uris.isNotEmpty() && cloudFirst) {
                        executeCloudImports(uris, false)
                    } else if (uris.isNotEmpty()) scope.launch {
                        var selectedBytes = 0L
                        val assessments = uris.map { uri ->
                            val assessment = importer.assessBudget(uri, selectedBytes)
                            val next = assessment.estimatedAdditionalBytes ?: (512L * 1024L * 1024L)
                            selectedBytes = if (Long.MAX_VALUE - selectedBytes < next) Long.MAX_VALUE else selectedBytes + next
                            assessment
                        }
                        val blocked = assessments.any { it.decision == StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD }
                        val needsConfirmation = assessments.any { it.decision == StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION }
                        if (blocked) {
                            message = "One or more selected books would reach the 1 GiB local protection threshold. Back up or offload books before importing them."
                        } else if (needsConfirmation) {
                            pendingImportUris = uris
                            pendingImportBytes = assessments.sumOf { it.estimatedAdditionalBytes ?: (512L * 1024L * 1024L) }
                        } else {
                            executeImports(uris, false)
                        }
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxSize().then(
                        if (selected != null && reading == null) Modifier.blur(8.dp) else Modifier
                    ),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val current = reading
                    if (current != null) {
                        if (current.format == "EPUB") {
                            EpubReader(current, resolvedCloudFiles[current.id]?.let { File(it) } ?: File(filesDir, "originals/${current.relativePath}"), dao, saveError,
                                onPosition = { position, percent, scrollOffset ->
                                    val revision = PositionClock.next(current.positionRevision)
                                    latestRequested = revision
                                    saveError = "Saving position…"
                                    com.crimsonlibrary.app.storage.launchBookCheckpoint(applicationContext, current.id, checkpointScope) {
                                        val result = PositionSaver { id, pos, opened, rev -> dao.saveEpubPosition(id, pos, percent, scrollOffset, opened, rev) }
                                            .save(current.id, position, System.currentTimeMillis(), revision)
                                        withContext(Dispatchers.Main) {
                                            if (revision == latestRequested) saveError = when (result) {
                                                is PositionSaveResult.Committed -> "Position saved"
                                                is PositionSaveResult.Superseded -> "Position was not saved; a newer checkpoint exists."
                                                is PositionSaveResult.Failed -> "Could not save position. Your last saved position may be older."
                                            }
                                        }
                                    }
                                }, onBack = closeReader)
                        } else if (current.format == "PDF") PdfReader(current, resolvedCloudFiles[current.id]?.let { File(it) } ?: File(filesDir, "originals/${current.relativePath}"), dao, onBack = closeReader)
                        else if (current.format == "MOBI") MobiReader(current, resolvedCloudFiles[current.id]?.let { File(it) } ?: File(filesDir, "originals/${current.relativePath}"), dao, saveError,
                            onPosition = { position, percent ->
                                val revision = PositionClock.next(current.positionRevision)
                                latestRequested = revision
                                saveError = "Saving position…"
                                com.crimsonlibrary.app.storage.launchBookCheckpoint(applicationContext, current.id, checkpointScope) {
                                    val result = PositionSaver { id, pos, opened, rev -> dao.savePdfPosition(id, pos, percent, opened, rev) }.save(current.id, position, System.currentTimeMillis(), revision)
                                    withContext(Dispatchers.Main) {
                                        if (revision == latestRequested) saveError = when (result) {
                                            is PositionSaveResult.Committed -> "Position saved"
                                            is PositionSaveResult.Superseded -> "Position was not saved; a newer checkpoint exists."
                                            is PositionSaveResult.Failed -> "Could not save position. Your last saved position may be older."
                                        }
                                    }
                                }
                            }, onBack = closeReader)
                        else if (current.format in listOf(ComicArchive.CBZ, ComicArchive.CBR)) ComicReader(current,
                            resolvedCloudFiles[current.id]?.let { File(it) } ?: File(filesDir, "originals/${current.relativePath}"), dao, saveError,
                            onPosition = { position, percent ->
                                val revision = PositionClock.next(current.positionRevision)
                                latestRequested = revision
                                saveError = "Saving position…"
                                com.crimsonlibrary.app.storage.launchBookCheckpoint(applicationContext, current.id, checkpointScope) {
                                    val result = PositionSaver { id, pos, opened, rev -> dao.savePdfPosition(id, pos, percent, opened, rev) }
                                        .save(current.id, position, System.currentTimeMillis(), revision)
                                    withContext(Dispatchers.Main) {
                                        if (revision == latestRequested) saveError = when (result) {
                                            is PositionSaveResult.Committed -> "Position saved"
                                            is PositionSaveResult.Superseded -> "Position was not saved; a newer checkpoint exists."
                                            is PositionSaveResult.Failed -> "Could not save position. Your last saved position may be older."
                                        }
                                    }
                                }
                            }, onBack = closeReader)
                        else UnsupportedFormatReader(current, onBack = closeReader)
                    } else {
                        shelfState.SaveableStateProvider("shelf") {
                        Column(Modifier.fillMaxSize().padding(20.dp)) {
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                            // A retained-import or error notice can outgrow a short window.
                            // Uncapped, the header consumed the whole column and the shelf was
                            // laid out with zero height, so no book could be shown at all.
                            // Cap the header and let it scroll, always keeping room for books.
                            val headerMax = if (maxHeight > 320.dp) maxHeight - 220.dp else maxHeight * 0.5f
                            Column(Modifier.fillMaxWidth().heightIn(max = headerMax).verticalScroll(rememberScrollState())) {
                            Text("CRIMSON", style = MaterialTheme.typography.headlineMedium,
                                fontFamily = FontFamily.Serif, letterSpacing = 1.sp)
                            // Reading Room hero (design parts 1–2): the serif tagline sits directly
                            // under the wordmark, above the private-library eyebrow and shelf title.
                            Text("Where stories come alive.", style = MaterialTheme.typography.titleMedium,
                                fontFamily = FontFamily.Serif, color = Color(CrimsonPalette.ROSE),
                                modifier = Modifier.testTag("reading-room-hero"))
                            Text("Step into your own little world.", style = MaterialTheme.typography.bodySmall,
                                color = Color(CrimsonPalette.ON_SURFACE_MUTED))
                            AudioNowPlaying(audioClient, audioExpanded, onExpand = { audioExpanded = true }, onClose = { audioExpanded = false })
                            Text("YOUR PRIVATE LIBRARY", style = MaterialTheme.typography.labelSmall,
                                color = Color(CrimsonPalette.ROSE), letterSpacing = 1.5.sp)
                            Spacer(Modifier.height(22.dp))
                            Text(when (shelfView) { "Archive" -> "Your Archive"; "Trash" -> "Your Trash"; "Audiobooks" -> "Your audiobook shelf"; else -> "Your reading shelf" },
                                style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Serif)
                            Spacer(Modifier.height(14.dp))
                            OutlinedTextField(query, { query = it }, label = { Text("Search titles, authors, series or details") },
                                modifier = Modifier.fillMaxWidth().testTag("shelf-search"), singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }))
                            Spacer(Modifier.height(10.dp))
                            ActionFlow(Modifier.fillMaxWidth().testTag("shelf-actions")) {
                                Button(onClick = { picker.launch(arrayOf("application/pdf", "application/epub+zip", "application/octet-stream", "application/zip", "application/x-mobipocket-ebook", "application/vnd.comicbook+zip", "application/x-cbr", "application/x-rar-compressed", "application/vnd.comicbook-rar", "application/vnd.rar", "audio/*")) }, enabled = !importing && recoveryComplete) {
                                    Text(if (importing) "Importing…" else "Import books")
                                }
                                if (!driveAccessToken.isNullOrBlank()) {
                                    TextButton(onClick = {
                                        cloudFirstImportMode = true
                                        picker.launch(arrayOf("application/pdf", "application/epub+zip", "application/octet-stream", "application/zip", "application/vnd.comicbook+zip", "application/x-cbr", "application/x-rar-compressed", "application/vnd.comicbook-rar", "application/vnd.rar"))
                                    }, enabled = !importing && recoveryComplete && !driveUploadBusy && !driveRestoreBusy) {
                                        Text("Import to Drive")
                                    }
                                }
                                TextButton(onClick = { collectionBook = null; showCollections = true }, modifier = Modifier.testTag("manage-collections")) { Text("✿ Collections") }
                                TextButton(onClick = { showDiscovery = true }, modifier = Modifier.testTag("open-reading-nook")) { Text("Reading Nook") }
                                TextButton(onClick = {
                                    notificationItems = CrimsonNotificationStore.all(applicationContext)
                                    showNotifications = true
                                    notificationCenterRequested = true
                                    if (android.os.Build.VERSION.SDK_INT >= 33 &&
                                        androidx.core.content.ContextCompat.checkSelfPermission(this@MainActivity, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                        notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }, modifier = Modifier.semantics { contentDescription = "Notifications" }.testTag("open-notifications")) {
                                    val unread = notificationItems.count { !it.read }
                                    Text(if (unread == 0) "🔔" else "🔔 $unread")
                                }
                                TextButton(onClick = { showStorage = true }, modifier = Modifier.testTag("manage-storage")) { Text("Storage") }
                                TextButton(onClick = { showStorageInventory = true }, modifier = Modifier.testTag("storage-inventory")) { Text("Local files") }
                                TextButton(onClick = { showLicenses = true }, modifier = Modifier.testTag("open-licenses").semantics { contentDescription = "Licences and notices" }) { Text("Licences") }
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Library", "Audiobooks", "Archive", "Trash").forEach { destination ->
                                    FilterChip(selected = shelfView == destination, onClick = { shelfView = destination; query = "" }, label = { Text(destination) }, modifier = Modifier.testTag("shelf-view-" + destination.lowercase()))
                                }
                            }

                            // Audiobooks tab (Reading Room design): a "Continue listening" strip of
                            // in-progress audiobooks with one-tap resume sits above the audiobook shelf.
                            if (shelfView == "Audiobooks") {
                                val inProgress = (books.orEmpty())
                                    .filter { it.format == "AUDIO" || it.format == "AUDIO_BUNDLE" }
                                    .filter { it.progressPercent in 1..99 }
                                    .sortedByDescending { it.lastOpened }
                                if (inProgress.isNotEmpty()) {
                                    ContinueListeningRow(inProgress, filesDir, onListen = { openBook(it, false) })
                                }
                            }
                            // "Recommended for you" shelf on the home view (design parts 1–2): Google
                            // Books cards rendered inline under the shelf header; cache-first and
                            // offline-safe, so it never blocks the private library below.
                            if (shelfView == "Library" && recoveryComplete) {
                                RecommendationShelf(
                                    dao = dao,
                                    libraryBooks = (books.orEmpty() + archivedBooks.orEmpty() + trashedBooks.orEmpty()).distinctBy { it.id },
                                    excludedTitles = allBookTitles,
                                    personalizedAccessToken = booksAccessToken,
                                    onOpenReadingNook = { showDiscovery = true },
                                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                                )
                            }

                            if (importing) {
                                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                                Text(importStage.ifBlank { "Preparing import…" }, style = MaterialTheme.typography.bodySmall)
                            }
                            if (message.isNotBlank() && !importing) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(message, modifier = Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall)
                                    Row {
                                        TextButton(onClick = { message = "" }) { Text("Dismiss") }
                                        TextButton(onClick = { picker.launch(arrayOf("application/pdf", "application/epub+zip", "application/octet-stream", "application/zip", "application/x-mobipocket-ebook", "application/vnd.comicbook+zip", "application/x-cbr", "application/x-rar-compressed", "application/vnd.comicbook-rar", "application/vnd.rar", "audio/*")) }, enabled = recoveryComplete) { Text("Retry: select files") }
                                    }
                                }
                            }
                            }
                            }
                            val shelf = when (shelfView) {
                                "Archive" -> archivedBooks
                                "Trash" -> trashedBooks
                                // The Audiobooks tab is a dedicated shelf over the same ACTIVE
                                // catalogue rows: audio files and audiobook bundles only.
                                "Audiobooks" -> books?.filter { it.format == "AUDIO" || it.format == "AUDIO_BUNDLE" }
                                else -> books
                            }
                            if (!recoveryComplete || shelf == null) Text("Checking library and retained imports…", modifier = Modifier.padding(top = 20.dp))
                            else LibraryShelf(shelf, query, damaged, filesDir, collections, memberships, onSelect = { selected = it }, shelfView = shelfView, onBulkAction = { selectedBooks, action ->
                                if (action == "COLLECTIONS") {
                                    collectionBook = null
                                    collectionBooks = selectedBooks
                                    showCollections = true
                                } else scope.launch {
                                    val ids = selectedBooks.map { it.id }
                                    val changed = when (action) {
                                        "ARCHIVE" -> dao.archiveBooks(ids)
                                        "TRASH" -> dao.moveBooksToTrash(ids)
                                        "RESTORE_ARCHIVE" -> dao.restoreArchivedBooks(ids)
                                        "RESTORE_TRASH" -> dao.restoreTrashedBooks(ids)
                                        else -> 0
                                    }
                                    message = "$changed of ${selectedBooks.size} book(s) updated."
                                }
                            }, emptyMessage = when (shelfView) { "Archive" -> "Your Archive is empty."; "Trash" -> "Your Trash is empty."; "Audiobooks" -> "Your audiobook shelf is empty. Import audio files (MP3, M4A, M4B, OGG) or audiobook bundles and they will appear here to listen."; else -> "Your shelf is empty. Import books from your device to begin." })
                        }
                        }
                    }
                }
                selected?.takeIf { !showingOtherEditions }?.let { book ->
                    androidx.compose.runtime.LaunchedEffect(book.id) {
                        android.util.Log.i("CrimsonShelf", "detail dialog composed for ${book.id}")
                    }
                    val editionCandidates = (books.orEmpty() + archivedBooks.orEmpty() + trashedBooks.orEmpty()).distinctBy { it.id }
                    val workId = workEditionLinks.firstOrNull { it.bookId == book.id }?.workId
                    val linkedIds = workEditionLinks.filter { it.workId == workId && workId != null }.map { it.bookId }.toSet()
                    val otherEditions = remember(book, editionCandidates, linkedIds) {
                        (editionCandidates.filter { it.id != book.id && it.id in linkedIds } + LibraryCatalogue.possibleOtherEditions(book, editionCandidates)).distinctBy { it.id }
                    }
                    val screenHeightDp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
                    val detailSheetMaxHeight = (screenHeightDp * 0.84f).dp
                    val detailScrollState = rememberScrollState()
                    ModalBottomSheet(
                        onDismissRequest = { selected = null },
                        modifier = Modifier.testTag("book-detail-dialog"),
                        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
                        containerColor = Color(0xFF1B1119),
                        contentColor = Color(CrimsonPalette.ON_SURFACE),
                        scrimColor = Color.Black.copy(alpha = 0.74f),
                        tonalElevation = 0.dp,
                        dragHandle = {
                            Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp).height(8.dp), contentAlignment = Alignment.Center) {
                                Box(Modifier.size(width = 40.dp, height = 4.dp)
                                    .background(Color(0xFF906976), RoundedCornerShape(50)))
                            }
                        }
                    ) {
                        Column(Modifier.fillMaxWidth().heightIn(max = detailSheetMaxHeight).testTag("book-detail-sheet")) {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("BOOK DETAILS", style = MaterialTheme.typography.labelSmall,
                                        color = Color(CrimsonPalette.ROSE), letterSpacing = 1.6.sp)
                                    Text("${book.format} · ${book.bytes} bytes", style = MaterialTheme.typography.bodySmall,
                                        color = Color(CrimsonPalette.ON_SURFACE_MUTED))
                                }
                                IconButton(onClick = { selected = null }, modifier = Modifier.testTag("book-detail-dismiss")) {
                                    Text("×", style = MaterialTheme.typography.headlineMedium, color = Color(CrimsonPalette.ON_SURFACE))
                                }
                            }
                            Column(
                                Modifier.weight(1f, fill = false).fillMaxWidth()
                                    .verticalScroll(detailScrollState).padding(horizontal = 24.dp)
                            ) {
                                Spacer(Modifier.height(4.dp))
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    Box(
                                        Modifier.width(138.dp).height(184.dp)
                                            .shadow(18.dp, RoundedCornerShape(5.dp))
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(Color(0xFF35131C))
                                    ) {
                                        Cover(book, filesDir, Modifier.fillMaxSize().padding(start = 6.dp))
                                        Box(Modifier.align(Alignment.CenterStart).width(6.dp).fillMaxHeight()
                                            .background(Color(0x66510F1F)))
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                Text(book.title, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge,
                                    fontFamily = FontFamily.Serif, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("by ${book.author}", Modifier.fillMaxWidth().padding(top = 2.dp),
                                    style = MaterialTheme.typography.bodyMedium, color = Color(CrimsonPalette.ON_SURFACE_MUTED),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (book.description.isNotBlank()) {
                                    Text(book.description, Modifier.fillMaxWidth().padding(top = 10.dp),
                                        style = MaterialTheme.typography.bodySmall, color = Color(CrimsonPalette.ON_SURFACE_MUTED),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                }
                                Spacer(Modifier.height(12.dp))
                                val progressVerb = if (book.format in listOf("AUDIO", "AUDIO_BUNDLE")) "listened" else "read"
                                Text("${book.progressPercent.coerceIn(0, 100)}% $progressVerb · ${book.format}",
                                    Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelMedium,
                                    color = Color(CrimsonPalette.ON_SURFACE_MUTED), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                LinearProgressIndicator(
                                    progress = book.progressPercent.coerceIn(0, 100) / 100f,
                                    modifier = Modifier.fillMaxWidth().padding(top = 7.dp).height(3.dp),
                                    color = Color(0xFFE62443), trackColor = Color(0xFF48232D)
                                )
                                Spacer(Modifier.height(14.dp))
                                if (book.format in listOf("AUDIO", "AUDIO_BUNDLE")) AudiobookDetails(book, dao, filesDir)
                                val editionDetails = listOfNotNull(
                                    book.isbn?.let { "ISBN: $it" }, book.asin?.let { "ASIN: $it" },
                                    book.publisher?.let { "Publisher: $it" },
                                    book.publicationDate?.let { "Published: $it" },
                                    book.language?.let { "Language: $it" }
                                )
                                if (editionDetails.isNotEmpty()) Text(editionDetails.joinToString(" · "),
                                    Modifier.fillMaxWidth().padding(top = 8.dp), style = MaterialTheme.typography.bodySmall,
                                    color = Color(CrimsonPalette.ON_SURFACE_MUTED))
                                TextButton(onClick = { editionNotice = null; showingOtherEditions = true }, modifier = Modifier.testTag("other-editions")) {
                                    Text("Editions (${otherEditions.size})")
                                }
                                if (book.series.isNotBlank()) Text("Series: ${book.series}" + (book.seriesNumber?.let { " · #$it" } ?: ""))
                                val names = collections.filter { collection -> memberships.any { it.collectionId == collection.id && it.bookId == book.id } }.joinToString { it.name }
                                if (names.isNotBlank()) Text("Collections: $names", style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(8.dp))
                                // Secondary operations stay in the scrollable sheet body; the two
                                // design-critical actions below remain pinned and visible.
                                ActionFlow(Modifier.fillMaxWidth()) {
                                    if (driveAccessToken != null && shelfView != "Trash") {
                                        val hasLocalPayload = File(filesDir, "originals/" + book.relativePath).isFile
                                        if (hasLocalPayload) {
                                            TextButton(onClick = { uploadBookToDrive(book) }, enabled = !driveUploadBusy && !offloadBusy) {
                                                Text(if (driveUploadBusy) "Backing up…" else "Back up to Drive")
                                            }
                                        }
                                        if (cloudCopies.any { it.bookId == book.id && it.verified } && hasLocalPayload) {
                                            TextButton(onClick = { pendingOffload = book; selected = null },
                                                enabled = !offloadBusy && !cloudOpenBusy && !driveUploadBusy && !driveRestoreBusy && !queueBackupBusy && !audioClient.loading && audioClient.controller != null && !audioClient.queueRestoring && reading?.id != book.id) { Text("Remove local copy") }
                                        } else if (cloudCopies.any { it.bookId == book.id && it.verified } && !hasLocalPayload) {
                                            Text("Cloud-only copy", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    if (shelfView == "Library") {
                                        TextButton(onClick = { lifecycleConfirmation = book to "ARCHIVE"; selected = null }) { Text("Archive") }
                                        TextButton(onClick = { lifecycleConfirmation = book to "TRASH"; selected = null }) { Text("Move to Trash") }
                                    } else if (shelfView == "Archive") {
                                        TextButton(onClick = { lifecycleConfirmation = book to "RESTORE_ARCHIVE"; selected = null }) { Text("Restore") }
                                        TextButton(onClick = { lifecycleConfirmation = book to "TRASH"; selected = null }) { Text("Move to Trash") }
                                    } else {
                                        TextButton(onClick = { lifecycleConfirmation = book to "RESTORE_TRASH"; selected = null }) { Text("Restore") }
                                        TextButton(onClick = { lifecycleConfirmation = book to "PURGE"; selected = null },
                                            modifier = Modifier.testTag("book-delete-permanently")) { Text("Delete permanently") }
                                    }
                                }
                                ActionFlow(Modifier.fillMaxWidth()) {
                                    if (book.format in listOf("AUDIO", "AUDIO_BUNDLE")) TextButton(onClick = {
                                        selected = null
                                        if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(this@MainActivity, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                        audioClient.enqueue(book); message = "Adding audiobook to queue from the beginning…"
                                    }) { Text("Queue") }
                                    TextButton(onClick = { coverTarget = book; coverPicker.launch("image/*") }) { Text("Change cover") }
                                    TextButton(onClick = { selected = null; collectionBook = book; showCollections = true }, modifier = Modifier.testTag("book-detail-collections")) { Text("Collections") }
                                    TextButton(onClick = { selected = null; editing = book }) { Text("Edit details") }
                                }
                            }
                            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { openBook(book, false) },
                                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("book-detail-primary-action"),
                                    enabled = (book.id !in damaged || cloudCopies.any { it.bookId == book.id && it.verified }) && !cloudOpenBusy,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE62443), contentColor = Color(0xFFFFF8F0))
                                ) {
                                    Text(if (cloudOpenBusy) "Opening…" else if (book.format in listOf("AUDIO", "AUDIO_BUNDLE")) "Listen" else "Read")
                                }
                                OutlinedButton(
                                    onClick = { selected = null },
                                    modifier = Modifier.fillMaxWidth().height(46.dp).testTag("book-detail-close"),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Color(0xFF684954)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(CrimsonPalette.ON_SURFACE))
                                ) { Text("Close") }
                            }
                        }
                    }
                }
                if (showingOtherEditions) selected?.let { book ->
                    val editionCandidates = (books.orEmpty() + archivedBooks.orEmpty() + trashedBooks.orEmpty()).distinctBy { it.id }
                    val workId = workEditionLinks.firstOrNull { it.bookId == book.id }?.workId
                    val linkedIds = workEditionLinks.filter { it.workId == workId && workId != null }.map { it.bookId }.toSet()
                    val options = (editionCandidates.filter { it.id != book.id && it.id in linkedIds } +
                        LibraryCatalogue.possibleOtherEditions(book, editionCandidates)).distinctBy { it.id }
                    val shelfNames = buildMap {
                        books.orEmpty().forEach { put(it.id, "Library") }
                        archivedBooks.orEmpty().forEach { put(it.id, "Archive") }
                        trashedBooks.orEmpty().forEach { put(it.id, "Trash") }
                    }
                    OtherEditionsDialog(book, options,
                        onDismiss = { showingOtherEditions = false }, onSelect = { edition ->
                            shelfView = shelfNames[edition.id] ?: shelfView
                            selected = edition; showingOtherEditions = false
                        },
                        linkedIds = linkedIds, notice = editionNotice, searchableBooks = editionCandidates, shelfNames = shelfNames,
                        onLink = { edition -> scope.launch {
                            editionNotice = try {
                                if (dao.linkEditions(book.id, edition.id)) {
                                    backupLibraryState("library-state-auto-")
                                    "Editions linked on this device."
                                } else "Unable to link: a book is missing or belongs to another work."
                            } catch (_: Exception) { "Could not link editions; no existing books were changed." }
                        } },
                        onUnlink = { edition -> scope.launch {
                            editionNotice = try {
                                if (dao.unlinkEditions(book.id, edition.id)) {
                                    backupLibraryState("library-state-auto-")
                                    "Edition unlinked on this device."
                                } else "Edition was already unlinked."
                            } catch (_: Exception) { "Could not unlink edition." }
                        } })
                }
                if (showStorageInventory) StorageInventoryDialog { showStorageInventory = false }
                if (showLicenses) LicensesDialog { showLicenses = false }
                if (showNotifications) NotificationCenterDialog(
                    items = notificationItems,
                    onDismiss = { showNotifications = false; notificationCenterRequested = false },
                    onRead = { id ->
                        CrimsonNotificationStore.markRead(applicationContext, id)
                        notificationItems = CrimsonNotificationStore.all(applicationContext)
                    },
                    onMarkAllRead = {
                        CrimsonNotificationStore.markAllRead(applicationContext)
                        notificationItems = CrimsonNotificationStore.all(applicationContext)
                    },
                    onClear = {
                        CrimsonNotificationStore.clear(applicationContext)
                        notificationItems = emptyList()
                    },
                    onSettings = {
                        startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                        )
                    }
                )
                if (showCollections) CollectionsDialog(dao, collections, memberships, collectionBook, onDismiss = { showCollections = false; collectionBook = null; collectionBooks = emptyList() }, selectedBooks = collectionBooks, onLibraryStateChanged = { backupLibraryState("library-state-auto-") })
                if (showDiscovery) GoogleBooksDiscoveryDialog(
                    dao = dao,
                    excludedTitles = allBookTitles,
                    excludedBooks = (books.orEmpty() + archivedBooks.orEmpty() + trashedBooks.orEmpty()).distinctBy { it.id },
                    personalizedAccessToken = booksAccessToken,
                    personalizedStatus = booksStatus,
                    onConnectPersonalized = requestBooksAuthorization,
                    onLibraryStateChanged = { backupLibraryState("library-state-auto-") },
                    onDismiss = { showDiscovery = false }
                )
                if (showStorage) StorageOverviewDialog(storageSnapshot, storageLoading, storageError, driveStatus, !driveAccessToken.isNullOrBlank(), cloudCopies.filter { it.verified }.sumOf { it.sizeBytes }, driveRemoteObjects, driveDiscoveryBusy, requestDriveAuthorization, refreshDriveLibrary, { remote -> restoreRemoteBook(remote, false) },
                    onBackupLibraryState = { backupLibraryState("library-state-manual-") }, libraryStateBusy = libraryStateBackupBusy, onBackupQueue = {
                        val token = driveAccessToken
                        if (!queueBackupBusy && !token.isNullOrBlank()) scope.launch {
                            queueBackupBusy = true
                            try {
                                val snapshot = audioClient.portableQueue()
                                val provider = GoogleDriveStorageProvider(GoogleDriveV3Gateway(applicationContext) { token })
                                com.crimsonlibrary.app.storage.AudioQueueBackup.upload(provider, filesDir, cacheDir, snapshot)
                                driveStatus = "Listening queue backed up to Google Drive."
                            } catch (failure: Exception) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                driveStatus = "Could not back up listening queue: " + (failure.message ?: "unknown error")
                            } finally { queueBackupBusy = false }
                        }
                    }, onRestoreQueue = { confirmQueueRestore = true }, queueBusy = queueBackupBusy,
                    editionConflictCount = editionConflicts.size, onReviewEditions = { reviewingCloudEdition = true }) { showStorage = false }
                if (reviewingCloudEdition && editionConflicts.isNotEmpty()) {
                    val proposal = editionConflicts.first()
                    CloudEditionReviewDialog(proposal, editionConflicts.size, editionReconcileBusy,
                        onApply = {
                            if (!editionReconcileBusy) scope.launch {
                                editionReconcileBusy = true
                                try {
                                    val applied = withContext(Dispatchers.IO) { com.crimsonlibrary.app.storage.CloudEditionReconciliation.apply(dao, proposal) }
                                    if (applied) {
                                        editionConflicts = editionConflicts.filterNot { it.bookId == proposal.bookId }
                                        driveStatus = "Edition decision applied. Back up this book again to save your choice."
                                    } else {
                                        editionConflicts = editionConflicts.filterNot { it.bookId == proposal.bookId }
                                        driveStatus = "The local edition or file changed. Discover the cloud library again before reviewing it."
                                    }
                                    if (editionConflicts.isEmpty()) reviewingCloudEdition = false
                                } catch (failure: Exception) {
                                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                                    driveStatus = "Could not apply the edition decision: " + (failure.message ?: "unknown error")
                                } finally { editionReconcileBusy = false }
                            }
                        }, onSkip = {
                            editionConflicts = editionConflicts.filterNot { it.bookId == proposal.bookId }
                            if (editionConflicts.isEmpty()) reviewingCloudEdition = false
                        }, onDismiss = { reviewingCloudEdition = false })
                }
                if (confirmQueueRestore) AlertDialog(onDismissRequest = { confirmQueueRestore = false },
                    title = { Text("Replace your listening queue?") },
                    text = { Text("Restoring replaces the current queue and leaves playback paused. Crimson may download missing verified audiobooks and extract grouped tracks, using temporary storage above the 200 MiB preferred budget. The 1 GiB protection limit still applies. Discover the cloud library first. Downloads may remain cached if restoration fails.") },
                    confirmButton = { TextButton(onClick = {
                        confirmQueueRestore = false
                        val token = driveAccessToken
                        if (!queueBackupBusy && !offloadBusy && !token.isNullOrBlank()) scope.launch {
                            queueBackupBusy = true
                            try {
                                val expectedQueue = audioClient.queueIdentity()
                                val gateway = GoogleDriveV3Gateway(applicationContext) { token }
                                val provider = GoogleDriveStorageProvider(gateway)
                                val snapshot = com.crimsonlibrary.app.storage.AudioQueueBackup.download(provider, filesDir, cacheDir)
                                com.crimsonlibrary.app.storage.CloudQueueSources.prepare(snapshot, dao, provider, filesDir, cacheDir, gateway::sha256)
                                audioClient.restorePortableQueue(snapshot, expectedQueue)
                                driveStatus = "Listening queue restored and paused."
                            } catch (failure: Exception) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                driveStatus = "Could not restore listening queue: " + (failure.message ?: "unknown error")
                            } finally { queueBackupBusy = false }
                        }
                    }, enabled = !queueBackupBusy && !offloadBusy && !driveAccessToken.isNullOrBlank()) { Text("Restore queue") } }, dismissButton = { TextButton(onClick = { confirmQueueRestore = false }) { Text("Cancel") } })
                if (pendingImportUris.isNotEmpty()) {
                    AlertDialog(
                        onDismissRequest = { pendingImportUris = emptyList(); pendingImportBytes = 0L },
                        title = { Text(if (pendingImportCloudFirst) "Use temporary staging for cloud import?" else "Use more local storage?") },
                        text = { Text("These selected books are estimated at ${pendingImportBytes / (1024L * 1024L)} MiB. This exceeds Crimson's 200 MiB default device-resident payload budget. Cloud-first import uses a temporary staging copy, uploads and verifies the Drive original and catalogue manifest, then removes the staging file. Crimson still blocks staging that would reach 1 GiB. Continue?") },
                        confirmButton = { TextButton(onClick = {
                            val uris = pendingImportUris
                            val cloudFirst = pendingImportCloudFirst
                            pendingImportUris = emptyList()
                            pendingImportBytes = 0L
                            pendingImportCloudFirst = false
                            if (cloudFirst) executeCloudImports(uris, true) else executeImports(uris, true)
                        }) { Text("Continue") } },
                        dismissButton = { TextButton(onClick = { pendingImportUris = emptyList(); pendingImportBytes = 0L; pendingImportCloudFirst = false }) { Text("Cancel") } }
                    )
                }
                pendingOffload?.let { book ->
                    AlertDialog(
                        onDismissRequest = { pendingOffload = null },
                        title = { Text("Offload this book from this phone?") },
                        text = { Text("Crimson will re-check the local checksum, independently verify the Google Drive original and latest catalogue manifest, then remove only the local original. Your catalogue record, bookmarks, reading progress and audiobook track checkpoints stay on this phone. Every audiobook in the background queue is protected from offload while queued. The book will need an internet connection to open again.") },
                        confirmButton = { TextButton(onClick = {
                            pendingOffload = null
                            offloadBook(book)
                        }, enabled = !offloadBusy) { Text("Verify and offload") } },
                        dismissButton = { TextButton(onClick = { pendingOffload = null }) { Text("Keep local copy") } }
                    )
                }
                pendingCloudOpen?.let { book ->
                    AlertDialog(
                        onDismissRequest = { pendingCloudOpen = null },
                        title = { Text("Use temporary storage to open this book?") },
                        text = { Text("Opening ${book.title} needs temporary storage for a verified download or audiobook tracks. This exceeds the 200 MiB default device budget, but remains below the 1 GiB protection limit. Temporary reader copies may be cleared when you leave; audio cache may remain for offline playback and can be removed by Android.") },
                        confirmButton = { TextButton(onClick = {
                            pendingCloudOpen = null
                            openBook(book, true)
                        }) { Text("Download and open") } },
                        dismissButton = { TextButton(onClick = { pendingCloudOpen = null }) { Text("Cancel") } }
                    )
                }
                pendingRemoteRestore?.let { remote ->
                    AlertDialog(
                        onDismissRequest = { pendingRemoteRestore = null },
                        title = { Text("Restore beyond the default storage budget?") },
                        text = { Text("${remote.displayName} is larger than the 200 MiB default local budget. Restoring it will use phone storage. Crimson will still block a restore that would reach 1 GiB. Continue?") },
                        confirmButton = { TextButton(onClick = {
                            pendingRemoteRestore = null
                            restoreRemoteBook(remote, true)
                        }) { Text("Restore anyway") } },
                        dismissButton = { TextButton(onClick = { pendingRemoteRestore = null }) { Text("Cancel") } }
                    )
                }
                lifecycleConfirmation?.let { (book, action) ->
                    val movingToTrash = action == "TRASH"
                    val heading = when (action) {
                        "ARCHIVE" -> "Archive this book?"
                        "TRASH" -> "Move this book to Trash?"
                        "PURGE" -> "Delete this book permanently?"
                        else -> "Restore this book?"
                    }
                    AlertDialog(
                        onDismissRequest = { lifecycleConfirmation = null },
                        title = { Text(heading) },
                        text = { Text(when (action) {
                            "ARCHIVE" -> "The book will leave your main shelf. Its file, reading progress, bookmarks and collection links will be retained. You can restore it later."
                            "TRASH" -> "The book will leave your shelf and move to Trash. Its private file and reading data will remain untouched. You can restore it, or delete it permanently from Trash."
                            "PURGE" -> "The book, its private file, cached payloads, cover, reading progress, bookmarks and collection links will be removed from this device. Any Google Drive backup is deleted first. This cannot be undone."
                            "RESTORE_ARCHIVE" -> "The book will return to your main shelf with its existing reading data."
                            else -> "The book will be restored to its previous shelf. Its private file and reading data have been retained."
                        }) },
                        confirmButton = { TextButton(onClick = {
                            lifecycleConfirmation = null
                            if (action == "PURGE") {
                                scope.launch {
                                    message = "Deleting…"
                                    try {
                                        val copies = withContext(Dispatchers.IO) { dao.cloudCopiesForBook(book.id) }
                                        val token = driveAccessToken?.takeIf { it.isNotBlank() }
                                        if (copies.isNotEmpty() && token == null) {
                                            message = "Reconnect Google Drive to remove this book's cloud backup. Nothing was deleted."
                                            return@launch
                                        }
                                        val cloud = token?.let { authorized ->
                                            GoogleDriveStorageProvider(GoogleDriveV3Gateway(applicationContext) { authorized })
                                        }
                                        val result = LibraryPurge.purge(
                                            this@MainActivity, dao, book, filesDir, cacheDir,
                                            deleteRemote = { copy ->
                                                val active = cloud ?: throw LibraryPurge.PurgeException(
                                                    "Reconnect Google Drive to remove this book's cloud backup. Nothing was deleted."
                                                )
                                                active.delete(copy.objectId)
                                            },
                                            deleteAuxiliary = { purgedBookId ->
                                                // A backed-up book also owns `manifest:<bookId>` and
                                                // `cover:<bookId>` objects. Leaving them behind keeps its
                                                // metadata and artwork in the account and makes every later
                                                // discovery report a rejected catalogue manifest. Device-wide
                                                // objects (library state, listening queue) are left alone.
                                                // LibraryPurge only calls this for books with a cloud copy,
                                                // so a purely local delete never needs the network.
                                                val active = cloud
                                                if (active != null) {
                                                    val manifest = active.listManifests()
                                                        .firstOrNull { it.objectKey == "manifest:$purgedBookId" }
                                                    if (manifest != null) active.delete(manifest.objectId)
                                                    val cover = active.listCovers()
                                                        .firstOrNull { it.objectKey == "cover:$purgedBookId" }
                                                    if (cover != null) active.delete(cover.objectId)
                                                }
                                            }
                                        )
                                        message = if (result.leftoverFiles == 0) {
                                            "Book deleted permanently."
                                        } else {
                                            "Book deleted, but ${result.leftoverFiles} file(s) could not be removed from this device."
                                        }
                                        storageSnapshot = inspectCrimsonStorage(filesDir, cacheDir, getDatabasePath("crimson-library.db"))
                                    } catch (failure: LibraryPurge.PurgeException) {
                                        message = failure.message ?: "The book could not be deleted."
                                    } catch (failure: Exception) {
                                        message = "The book could not be deleted: ${failure.message ?: "storage error"}"
                                    }
                                }
                            } else scope.launch {
                                val changed = when (action) {
                                    "ARCHIVE" -> dao.archiveBook(book.id)
                                    "TRASH" -> dao.moveBookToTrash(book.id)
                                    "RESTORE_ARCHIVE" -> dao.restoreArchivedBook(book.id)
                                    else -> dao.restoreTrashedBook(book.id)
                                }
                                message = if (changed == 1) when (action) {
                                    "ARCHIVE" -> "Moved to Archive."
                                    "TRASH" -> "Moved to Trash. Your original file is still retained."
                                    else -> "Book restored."
                                } else "The book could not be updated. Refresh and try again."
                            }
                        }) { Text(
                            if (action == "PURGE") "Delete permanently"
                            else if (movingToTrash) "Move to Trash"
                            else if (action.startsWith("RESTORE")) "Restore"
                            else "Archive"
                        ) } },
                        dismissButton = { TextButton(onClick = { lifecycleConfirmation = null }) { Text("Cancel") } }
                    )
                }
                editing?.let { book ->
                    var title by remember(book.id) { mutableStateOf(book.title) }
                    var author by remember(book.id) { mutableStateOf(book.author) }
                    var description by remember(book.id) { mutableStateOf(book.description) }
                    var series by remember(book.id) { mutableStateOf(book.series) }
                    var seriesNumber by remember(book.id) { mutableStateOf(book.seriesNumber?.toString() ?: "") }
                    var isbn by remember(book.id) { mutableStateOf(book.isbn.orEmpty()) }
                    var asin by remember(book.id) { mutableStateOf(book.asin.orEmpty()) }
                    var publisher by remember(book.id) { mutableStateOf(book.publisher.orEmpty()) }
                    var publicationDate by remember(book.id) { mutableStateOf(book.publicationDate.orEmpty()) }
                    var language by remember(book.id) { mutableStateOf(book.language.orEmpty()) }
                    val numberValid = CatalogueRules.validSeriesNumber(series, seriesNumber)
                    val identifiersValid = CatalogueRules.validEditionIdentifiers(isbn, asin)
                    var saving by remember(book.id) { mutableStateOf(false) }
                    var editError by remember(book.id) { mutableStateOf<String?>(null) }
                    AlertDialog(
                        onDismissRequest = { if (!saving) editing = null },
                        title = { Text("Edit book details") },
                        text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                            OutlinedTextField(title, { title = it }, label = { Text("Title") }, modifier = Modifier.testTag("edit-title"), singleLine = true, isError = title.isBlank())
                            OutlinedTextField(author, { author = it }, label = { Text("Author") }, modifier = Modifier.testTag("edit-author"), singleLine = true)
                            OutlinedTextField(description, { description = it }, label = { Text("Description") }, maxLines = 3)
                            OutlinedTextField(series, { series = it }, label = { Text("Series (optional)") }, modifier = Modifier.testTag("edit-series"), singleLine = true)
                            OutlinedTextField(seriesNumber, { seriesNumber = it }, label = { Text("Series number (optional)") }, modifier = Modifier.testTag("edit-series-number"), singleLine = true, isError = !numberValid, keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                            OutlinedTextField(isbn, { isbn = it }, label = { Text("ISBN (optional)") }, singleLine = true, isError = isbn.isNotBlank() && CatalogueRules.normaliseIsbn(isbn) == null)
                            OutlinedTextField(asin, { asin = it }, label = { Text("ASIN (optional)") }, singleLine = true, isError = asin.isNotBlank() && CatalogueRules.normaliseAsin(asin) == null)
                            OutlinedTextField(publisher, { publisher = it }, label = { Text("Publisher (optional)") }, singleLine = true)
                            OutlinedTextField(publicationDate, { publicationDate = it }, label = { Text("Publication date (optional)") }, singleLine = true)
                            OutlinedTextField(language, { language = it }, label = { Text("Language (optional)") }, singleLine = true)
                            if (!numberValid) Text("Enter a positive number and series name.", color = MaterialTheme.colorScheme.error)
                            if (!identifiersValid) Text("Enter a valid ISBN-10/13 or a 10-character ASIN.", color = MaterialTheme.colorScheme.error)
                            if (editError != null) Text(editError.orEmpty(), color = MaterialTheme.colorScheme.error)
                        } },
                        confirmButton = { TextButton(enabled = !saving && title.isNotBlank() && numberValid && identifiersValid, onClick = {
                            saving = true
                            val cleanTitle = title.trim()
                            val cleanAuthor = author.trim().ifBlank { "Unknown author" }
                            scope.launch {
                                try {
                                    if (dao.updateCatalogueMetadata(
                                        book.id, cleanTitle, cleanAuthor, description.trim(), series.trim(),
                                        seriesNumber.toIntOrNull(), isbn.takeIf { it.isNotBlank() }?.let(CatalogueRules::normaliseIsbn),
                                        asin.takeIf { it.isNotBlank() }?.let(CatalogueRules::normaliseAsin),
                                        publisher.trim().takeIf { it.isNotEmpty() },
                                        publicationDate.trim().takeIf { it.isNotEmpty() },
                                        language.trim().lowercase().takeIf { it.isNotEmpty() }
                                    ) == 1) {
                                        editing = null
                                        message = "Book details saved."
                                    } else editError = "Book no longer exists."
                                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                                  catch (e: Exception) { editError = "Could not save details. Please try again." }
                                finally { saving = false }
                            }
                        }) { Text(if (saving) "Saving…" else "Save") } },
                        dismissButton = { TextButton(enabled = !saving, onClick = { editing = null }) { Text("Cancel") } }
                    )
                }
                } // splash gate
            }
        }
    }
}

@Composable
private fun UnsupportedFormatReader(book: ShelfItem, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("This format is not supported by Crimson", style = MaterialTheme.typography.titleLarge)
        Text("${book.format} files are outside the current library format set. Your stored original has not been deleted.", modifier = Modifier.padding(vertical = 12.dp))
        TextButton(onClick = onBack) { Text("← Back to library") }
    }
}

/**
 * Header actions wrap onto a second line on a phone instead of being clipped by a
 * horizontally scrolling row. Kept as a small wrapper so the single opt-in for
 * [FlowRow] does not spread across MainActivity.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionFlow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    // FlowRowScope stays internal to this helper so callers do not have to opt in to the
    // experimental layout API themselves.
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) { content() }
}

/**
 * "Continue listening" strip for the Audiobooks tab: in-progress audiobooks in a touch-sized
 * horizontal row, each with its cover, listening progress and a one-tap resume button that goes
 * through the same verified open path as the book detail dialog (cloud check, budget admission).
 */
@Composable
private fun ContinueListeningRow(
    books: List<ShelfItem>,
    filesDir: File,
    onListen: (ShelfItem) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text("CONTINUE LISTENING", style = MaterialTheme.typography.labelSmall,
            color = Color(CrimsonPalette.ROSE), letterSpacing = 1.5.sp)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .testTag("continue-listening"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            books.forEach { book ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(CrimsonPalette.SURFACE_HIGH),
                    border = BorderStroke(1.dp, Color(CrimsonPalette.OUTLINE_SOFT)),
                    modifier = Modifier.width(248.dp).testTag("continue-listening-" + book.id)
                ) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(book, filesDir, Modifier.width(44.dp).height(62.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(book.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Serif,
                                color = Color(CrimsonPalette.ON_SURFACE))
                            Text("${book.progressPercent}% listened", style = MaterialTheme.typography.labelSmall,
                                color = Color(CrimsonPalette.ROSE_STRONG))
                            LinearProgressIndicator(
                                progress = { (book.progressPercent.coerceIn(0, 100)) / 100f },
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { onListen(book) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("listen-" + book.id)) { Text("▶") }
                    }
                }
            }
        }
    }
}
