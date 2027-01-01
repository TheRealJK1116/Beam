package dev.beam.ui

import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.foundation.combinedClickable
import kotlinx.coroutines.withContext
import dev.beam.BEAM_FOLDER_NAME
import dev.beam.data.settings.FileBrowsers
import kotlinx.coroutines.Dispatchers
import androidx.compose.material.icons.filled.ContentCopy
import dev.beam.QrPolicy
import dev.beam.CodeShortcut
import dev.beam.BeamRadios
import kotlinx.coroutines.flow.first
import androidx.lifecycle.lifecycleScope
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CallMade
import androidx.compose.material.icons.filled.CallReceived
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.widget.Toast
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.beam.BeamApplication
import dev.beam.BeamContainer
import dev.beam.BeamDebug
import dev.beam.BeamPermissions
import dev.beam.R
import dev.beam.ReceivedFile
import dev.beam.core.model.PayloadManifest
import dev.beam.data.history.TransferRecord
import dev.beam.ui.theme.BeamTheme
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/**
 * Beam's only conventional screen: what has been beamed, and the handful of settings. The app
 * itself is the tap; this is the part you open when you want to find a file again.
 */
class MainActivity : ComponentActivity() {

    private val container get() = (application as BeamApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch {
            val settings = container.settings.state.first()
            CodeShortcut.sync(
                this@MainActivity,
                QrPolicy.qrOnly(settings.qrOnlyMode, BeamRadios.hasNfc(this@MainActivity)) || settings.codeShortcut,
            )
        }

        setContent {
            BeamTheme {
                val navController = rememberNavController()
                val permissions = rememberPermissionUiState()

                // Ask once on first launch so the common case needs no thought; if anything
                // is still missing afterwards the banner explains and offers a way back.
                var askedOnce by rememberSaveable { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    if (!askedOnce) {
                        askedOnce = true
                        if (!permissions.ready) permissions.act()
                    }
                }

                NavHost(navController, startDestination = "home") {
                    composable("home") {
                        HomeScreen(
                            container = container,
                            permissions = permissions,
                            onOpenSettings = { navController.navigate("settings") },
                            onOpenReceived = { navController.navigate("received") },
                            onOpenCode = { this@MainActivity.startActivity(Intent(this@MainActivity, CodeActivity::class.java)) },
                        )
                    }
                    composable("received") {
                        ReceivedScreen(
                            container = container,
                            onBack = { navController.popBackStack() },
                            onOpenCode = { this@MainActivity.startActivity(Intent(this@MainActivity, CodeActivity::class.java)) },
                        )
                    }
                    composable("settings") {
                        SettingsScreen(
                            container = container,
                            onBack = { navController.popBackStack() },
                            onOpenDev = { navController.navigate("dev") },
                        )
                    }
                    composable("dev") {
                        DevScreen(
                            container = container,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ permissions

// ------------------------------------------------------------------------ home

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    container: BeamContainer,
    permissions: PermissionUiState,
    onOpenSettings: () -> Unit,
    onOpenReceived: () -> Unit,
    onOpenCode: () -> Unit,
) {
    val history by remember { container.database.transfers().recent() }
        .collectAsState(initial = emptyList())
    val context = LocalContext.current
    val settings by container.settingsSnapshot.collectAsState()
    val qrOnly = QrPolicy.qrOnly(settings.qrOnlyMode, BeamRadios.hasNfc(context))
    val showCode = qrOnly || settings.showCodeButton

    // Beam used to be reachable only from the share sheet, which made it both undiscoverable
    // and impossible to start a beam from the app you are looking at.
    var showChooser by remember { mutableStateOf(false) }
    var composingText by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(HistoryFilter.ALL) }
    val lastSent by container.lastSent.collectAsState()
    val scope = rememberCoroutineScope()

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> if (uris.isNotEmpty()) context.startBeam(uris) }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { tree -> if (tree != null) context.startBeamFolder(tree) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    if (showCode) {
                        IconButton(onClick = onOpenCode) {
                            Icon(Icons.Default.QrCode, stringResource(R.string.code_open))
                        }
                    }
                    IconButton(onClick = onOpenReceived) {
                        Icon(Icons.Default.Inbox, stringResource(R.string.received_title))
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, stringResource(R.string.title_settings))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showChooser = true },
                icon = { Icon(Icons.Default.NearMe, contentDescription = null) },
                text = { Text(stringResource(R.string.action_send_something)) },
            )
        },
    ) { insets ->
        if (showChooser) {
            SendChooser(
                onDismiss = { showChooser = false },
                onFiles = { showChooser = false; filePicker.launch(arrayOf("*/*")) },
                onFolder = { showChooser = false; folderPicker.launch(null) },
                onText = { showChooser = false; composingText = true },
            )
        }

        if (composingText) {
            TextComposer(
                onDismiss = { composingText = false },
                onSend = { text ->
                    composingText = false
                    context.startBeamText(text)
                },
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(
                top = insets.calculateTopPadding() + 8.dp,
                bottom = insets.calculateBottomPadding() + 96.dp,
                start = 16.dp,
                end = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { DeclinedTapBanner(container.declinedTaps) }
            item { PermissionBanner(permissions) }
            // After the permission banner: being allowed to beam comes before the switches
            // that beaming then needs.
            item { RadioBanner(qrOnly = qrOnly) }

            lastSent?.takeIf { settings.offerSendAgain }?.let { last ->
                item {
                    SendAgainCard(last.label) {
                        context.startActivity(
                            Intent(context, SendActivity::class.java).putExtra(SEND_AGAIN_EXTRA, true)
                        )
                    }
                }
            }

            if (history.isEmpty()) {
                item { EmptyHistory(Modifier.height(320.dp)) }
            } else {
                item { HistoryFilterChips(selected = filter, onSelect = { filter = it }) }
                val shown = history.filteredBy(filter)
                if (shown.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.history_filter_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                }
                items(shown, key = { it.id }) { record ->
                    HistoryRow(
                        record,
                        onOpen = { context.openReceived(record) },
                        onDelete = {
                            scope.launch {
                                container.database.transfers().delete(record.id)
                                // Deleting the beam you sent also removes the Send again card.
                                if (container.coordinator.lastRecordedSend.value == record.id) {
                                    container.coordinator.lastRecordedSend.value = null
                                    container.lastSent.value = null
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyHistory(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            stringResource(R.string.home_empty_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.home_empty_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun HistoryRow(
    record: TransferRecord,
    onOpen: () -> Unit,
    onShare: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    // Only a received file that still has somewhere to point can be opened; a sent file
    // belongs to whatever app it came from, and a failed one has nothing behind it.
    val openable = !record.outgoing && record.succeeded && !record.primaryUri.isNullOrBlank()
    // A note or link is text, so it can go on the clipboard without another app.
    val copyable = openable &&
        (record.kind == PayloadManifest.Kind.TEXT.name || record.kind == PayloadManifest.Kind.URL.name)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // A long press asks before removing the row. Only history is changed; the file stays.
    var confirmDelete by remember { mutableStateOf(false) }
    val longClick: (() -> Unit)? = if (onDelete != null) ({ confirmDelete = true }) else null

    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.history_delete_title)) },
            text = { Text(stringResource(R.string.history_delete_text)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    Card(
        modifier = if (openable || onDelete != null) {
            Modifier.combinedClickable(
                onClick = { if (openable) onOpen() },
                onLongClick = longClick,
            )
        } else {
            Modifier
        },
        colors = CardDefaults.cardColors(
            containerColor = if (record.succeeded) {
                MaterialTheme.colorScheme.surfaceContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
        ),
    ) {
        ListItem(
            colors = androidx.compose.material3.ListItemDefaults.colors(
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
            ),
            leadingContent = {
                Icon(
                    if (record.outgoing) Icons.Default.CallMade else Icons.Default.CallReceived,
                    contentDescription = null,
                )
            },
            headlineContent = { Text(record.label) },
            trailingContent = if (openable && (copyable || onShare != null)) {
                {
                    Row {
                        if (copyable) {
                            IconButton(onClick = { scope.launch { context.copyReceivedText(record) } }) {
                                Icon(Icons.Default.ContentCopy, stringResource(R.string.received_copy))
                            }
                        }
                        if (onShare != null) {
                            IconButton(onClick = onShare) {
                                Icon(Icons.Default.Share, stringResource(R.string.received_share))
                            }
                        }
                    }
                }
            } else {
                null
            },
            supportingContent = {
                val when_ = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                    .format(Date(record.completedAt))
                Text(
                    buildString {
                        append(record.peerName)
                        if (record.sizeBytes > 0) append(" · ${record.sizeBytes.formatBytes()}")
                        append(" · $when_")
                        record.failureReason?.let { append(" · $it") }
                    }
                )
            },
        )
    }
}

/** What can be beamed, offered where the user is already looking. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SendChooser(
    onDismiss: () -> Unit,
    onFiles: () -> Unit,
    onFolder: () -> Unit,
    onText: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        ListItem(
            leadingContent = { Icon(Icons.Default.InsertDriveFile, null) },
            headlineContent = { Text(stringResource(R.string.send_files)) },
            modifier = Modifier.clickable(onClick = onFiles),
        )
        ListItem(
            leadingContent = { Icon(Icons.Default.Folder, null) },
            headlineContent = { Text(stringResource(R.string.send_folder)) },
            supportingContent = { Text(stringResource(R.string.send_folder_sub)) },
            modifier = Modifier.clickable(onClick = onFolder),
        )
        ListItem(
            leadingContent = { Icon(Icons.Default.TextFields, null) },
            headlineContent = { Text(stringResource(R.string.send_text)) },
            modifier = Modifier.clickable(onClick = onText),
        )
        Spacer(Modifier.height(24.dp))
    }
}

/** A scrap of text or a link, without having to find an app to share it from. */
@Composable
private fun TextComposer(onDismiss: () -> Unit, onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.send_text)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(stringResource(R.string.send_text_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                )
                TextButton(onClick = { clipboard.getText()?.text?.let { text = it } }) {
                    Text(stringResource(R.string.action_paste))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSend(text) }, enabled = text.isNotBlank()) {
                Text(stringResource(R.string.action_send))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/**
 * Hands the chosen files to [SendActivity] as an ordinary share intent, so the in-app path and
 * the share-sheet path converge immediately and there is only one send flow to maintain.
 */
private fun Context.startBeam(uris: List<Uri>) {
    val intent = Intent(this, SendActivity::class.java).apply {
        type = "*/*"
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (uris.size == 1) {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_STREAM, uris.single())
        } else {
            action = Intent.ACTION_SEND_MULTIPLE
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
    }
    startActivity(intent)
}

/**
 * Opens a received file in whatever app handles it.
 *
 * The URI was recorded when the file was committed and has been sitting unused ever since,
 * which meant Beam could tell you something had arrived but not show it to you.
 */
/** Sends a received file on to another app. Only the file itself is shared, with read access. */
private fun Context.shareReceived(record: TransferRecord) {
    val uri = record.primaryUri?.takeIf { it.isNotBlank() }?.let(Uri::parse) ?: return
    val intent = Intent(Intent.ACTION_SEND)
        .setType(ReceivedFile.mimeType(contentResolver, uri, record.label))
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { startActivity(Intent.createChooser(intent, null)) }
        .onFailure { Toast.makeText(this, getString(R.string.history_cannot_open), Toast.LENGTH_SHORT).show() }
}

/** Everything this phone has received, newest first, with open and share on each. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReceivedScreen(container: BeamContainer, onBack: () -> Unit, onOpenCode: () -> Unit) {
    val history by remember { container.database.transfers().recent() }
        .collectAsState(initial = emptyList())
    val received = remember(history) { history.filter { !it.outgoing } }
    val context = LocalContext.current
    val settings by container.settingsSnapshot.collectAsState()
    // The same rule as Home: the code is offered in QR-only mode, or when it is switched on.
    val showCode = QrPolicy.qrOnly(settings.qrOnlyMode, BeamRadios.hasNfc(context)) || settings.showCodeButton
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.received_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = { context.openBeamFolder(settings.fileBrowser) }) {
                        Icon(Icons.Default.FolderOpen, stringResource(R.string.received_open_folder))
                    }
                    if (showCode) {
                        IconButton(onClick = onOpenCode) {
                            Icon(Icons.Default.QrCode, stringResource(R.string.code_open))
                        }
                    }
                },
            )
        },
    ) { insets ->
        if (received.isEmpty()) {
            Text(
                stringResource(R.string.received_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(insets).padding(24.dp),
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(
                    top = insets.calculateTopPadding() + 8.dp,
                    bottom = insets.calculateBottomPadding() + 16.dp,
                    start = 16.dp,
                    end = 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(received, key = { it.id }) { record ->
                    HistoryRow(
                        record,
                        onOpen = { context.openReceived(record) },
                        onShare = { context.shareReceived(record) },
                        onDelete = {
                            scope.launch {
                                container.database.transfers().delete(record.id)
                                // Deleting the beam you sent also removes the Send again card.
                                if (container.coordinator.lastRecordedSend.value == record.id) {
                                    container.coordinator.lastRecordedSend.value = null
                                    container.lastSent.value = null
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SendAgainCard(label: String, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        ListItem(
            colors = androidx.compose.material3.ListItemDefaults.colors(
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
            ),
            leadingContent = { Icon(Icons.Default.NearMe, contentDescription = null) },
            headlineContent = { Text(stringResource(R.string.send_again)) },
            supportingContent = { Text(label) },
        )
    }
}

@Composable
private fun HistoryFilterChips(selected: HistoryFilter, onSelect: (HistoryFilter) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HistoryFilter.entries.forEach { option ->
            androidx.compose.material3.FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = {
                    Text(
                        stringResource(
                            when (option) {
                                HistoryFilter.ALL -> R.string.filter_all
                                HistoryFilter.SENT -> R.string.filter_sent
                                HistoryFilter.RECEIVED -> R.string.filter_received
                                HistoryFilter.FAILED -> R.string.filter_failed
                            }
                        )
                    )
                },
            )
        }
    }
}

/** Puts a received note or link on the clipboard. The file is read off the main thread. */
private suspend fun Context.copyReceivedText(record: TransferRecord) {
    val uri = record.primaryUri?.takeIf { it.isNotBlank() }?.let(Uri::parse) ?: return
    val text = withContext(Dispatchers.IO) {
        runCatching { contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
    }
    val clipboard = getSystemService(android.content.ClipboardManager::class.java)
    if (text.isNullOrBlank() || clipboard == null) {
        Toast.makeText(this, getString(R.string.received_copy_failed), Toast.LENGTH_SHORT).show()
        return
    }
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Beam", text.trim()))
    Toast.makeText(this, getString(R.string.received_copied), Toast.LENGTH_SHORT).show()
}

/** File browsers Beam hands a folder to, tried in this order before any generic viewer. */
private val knownFileBrowsers = listOf(
    FileBrowsers.MATERIAL_FILES,
    FileBrowsers.FILES_BY_GOOGLE,
    FileBrowsers.SAMSUNG_MY_FILES,
)

/**
 * Opens Download/Beam in a file browser. Each known browser is asked by package first, then any
 * app that declares a folder viewer. Each candidate is checked with resolveActivity, because some
 * phones show their own "cannot open" message without raising an error. If none will take the
 * folder, the system folder picker opens on it instead.
 */
private fun Context.openBeamFolder(chosenBrowser: String) {
    val authority = "com.android.externalstorage.documents"
    val downloads = android.os.Environment.DIRECTORY_DOWNLOADS
    val beamFolder = android.provider.DocumentsContract.buildDocumentUri(authority, "primary:$downloads/$BEAM_FOLDER_NAME")
    val types = listOf("resource/folder", "inode/directory", android.provider.DocumentsContract.Document.MIME_TYPE_DIR)

    fun view(type: String, package_: String? = null): Intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(beamFolder, type)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .also { if (package_ != null) it.setPackage(package_) }

    // Samsung My Files takes a plain path, not a URI, through its own action. It goes first so
    // that a Samsung phone opens the folder itself rather than the app's main screen.
    val folderPath = java.io.File(
        android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
        BEAM_FOLDER_NAME,
    ).path
    val samsungMyFiles = Intent("samsung.myfiles.intent.action.LAUNCH_MY_FILES")
        .setPackage("com.sec.android.app.myfiles")
        .putExtra("samsung.myfiles.intent.extra.START_PATH", folderPath)

    // A browser picked in Settings is the only one tried. On Automatic, every known browser is,
    // and then any app that declares a folder viewer.
    val chosen = chosenBrowser.takeIf { it != FileBrowsers.AUTO }
    val candidates = buildList {
        if (chosen == null || chosen == FileBrowsers.SAMSUNG_MY_FILES) add(samsungMyFiles)
        addAll((chosen?.let { listOf(it) } ?: knownFileBrowsers).flatMap { pkg -> types.map { view(it, pkg) } })
        if (chosen == null) addAll(types.map { view(it) })
    }
    val viewer = candidates.firstOrNull {
        packageManager.resolveActivity(it, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY) != null
    }
    if (viewer != null && runCatching { startActivity(viewer) }.isSuccess) return

    val picker = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        .putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, beamFolder)
    if (runCatching { startActivity(picker) }.isSuccess) return

    Toast.makeText(this, getString(R.string.history_cannot_open), Toast.LENGTH_SHORT).show()
}

private fun Context.openReceived(record: TransferRecord) {
    val uri = record.primaryUri?.takeIf { it.isNotBlank() }?.let(Uri::parse) ?: return

    // A note or link is stored as a text file. A link is opened in the browser only because
    // the user asked for it here, and only if it is a web address.
    if (record.kind == PayloadManifest.Kind.URL.name || record.kind == PayloadManifest.Kind.TEXT.name) {
        val text = runCatching {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()?.trim()

        if (record.kind == PayloadManifest.Kind.URL.name) {
            val link = text?.let(Uri::parse)?.takeIf { it.scheme == "http" || it.scheme == "https" }
            if (link != null) {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, link)) }
                    .onFailure { Toast.makeText(this, getString(R.string.history_cannot_open), Toast.LENGTH_SHORT).show() }
            } else {
                Toast.makeText(this, getString(R.string.history_cannot_open), Toast.LENGTH_SHORT).show()
            }
            return
        }

        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "text/plain").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure {
            Toast.makeText(this, getString(R.string.history_cannot_open), Toast.LENGTH_SHORT).show()
        }
        return
    }

    val type = ReceivedFile.mimeType(contentResolver, uri, record.label)

    // No check for install permission before an APK, deliberately. Opening one is not the same
    // as installing it - a file manager or an inspector will happily show you what is inside,
    // and none of those need Beam to be an allowed install source. Gating on it would refuse
    // to open a file that three apps on the phone can open. If the installer is what you pick,
    // the system asks for what it needs at that point, in its own words.
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, type)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    runCatching { startActivity(intent) }
        .onFailure {
            // Nothing on the device claims this type; say so rather than doing nothing.
            Toast.makeText(this, getString(R.string.history_cannot_open), Toast.LENGTH_SHORT).show()
        }
}


/** A folder travels as its tree URI; SendActivity walks it off the main thread. */
private fun Context.startBeamFolder(tree: Uri) {
    // The picker's grant is transient and dies with the process. Taking it persistably means
    // a SendActivity restored from the task stack can still read the folder instead of
    // throwing SecurityException halfway through enumerating it.
    runCatching {
        contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    startActivity(
        Intent(this, SendActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(IntentPayloads.EXTRA_TREE_URI, tree.toString())
        }
    )
}

private fun Context.startBeamText(text: String) {
    startActivity(
        Intent(this, SendActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
    )
}
