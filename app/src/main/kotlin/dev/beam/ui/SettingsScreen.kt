package dev.beam.ui

import androidx.compose.material3.HorizontalDivider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import dev.beam.QrPolicy
import dev.beam.CodeShortcut
import dev.beam.BeamRadios
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.Role
import dev.beam.data.settings.FileBrowsers
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.beam.BeamContainer
import dev.beam.BeamDebug
import dev.beam.BeamPermissions
import dev.beam.R
import kotlinx.coroutines.launch

private const val PROJECT_URL = "https://github.com/TheRealJK1116/Beam"

/**
 * Everything the user can change, and the state of what Beam needs from the phone.
 *
 * Radios come first because they decide what a tap can do. Permissions and battery are shown
 * as status with a way to fix them, rather than as switches, since Beam cannot change them
 * itself and should not pretend it can.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(
    container: BeamContainer,
    onBack: () -> Unit,
    onOpenDev: () -> Unit,
) {
    val context = LocalContext.current
    val settings by container.settingsSnapshot.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri -> if (uri != null) scope.launch { exportHistory(context, container, uri) } }
    var nameDraft by remember(settings.deviceName) { mutableStateOf(settings.deviceName) }
    var confirmClear by remember { mutableStateOf(false) }
    val records by remember { container.database.transfers().succeeded() }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val peers = remember(records) { dev.beam.data.history.KnownPeers.from(records) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { insets ->
        Column(
            Modifier
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SectionHeader(stringResource(R.string.setting_connections))

            // Each switch is locked while it is the only radio on, so Beam is never left
            // with nothing to move files over. The repository enforces the same rule.
            SettingSwitch(
                title = stringResource(R.string.setting_wifi_direct),
                subtitle = stringResource(R.string.setting_wifi_direct_sub),
                checked = settings.wifiDirectEnabled,
                enabled = !settings.wifiDirectEnabled || settings.nearbyEnabled,
                onChange = { scope.launch { container.settings.setWifiDirectEnabled(it) } },
            )
            SettingSwitch(
                title = stringResource(R.string.setting_nearby),
                subtitle = stringResource(R.string.setting_nearby_sub),
                checked = settings.nearbyEnabled,
                enabled = !settings.nearbyEnabled || settings.wifiDirectEnabled,
                onChange = { scope.launch { container.settings.setNearbyEnabled(it) } },
            )
            Text(
                stringResource(R.string.setting_keep_one_radio),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(12.dp))
            val hasNfc = BeamRadios.hasNfc(context)
            val qrOnly = QrPolicy.qrOnly(settings.qrOnlyMode, hasNfc)
            SettingSwitch(
                title = stringResource(R.string.setting_qr_only),
                subtitle = stringResource(
                    if (hasNfc) R.string.setting_qr_only_sub else R.string.setting_qr_only_no_nfc_sub,
                ),
                checked = qrOnly,
                // Without NFC there is nothing to switch away from, so this stays on.
                enabled = hasNfc,
                onChange = {
                    scope.launch {
                        container.settings.setQrOnlyMode(it)
                        CodeShortcut.sync(context, QrPolicy.qrOnly(it, hasNfc) || settings.codeShortcut)
                    }
                },
            )
            SettingSwitch(
                title = stringResource(R.string.setting_show_code_button),
                subtitle = stringResource(R.string.setting_show_code_button_sub),
                checked = settings.showCodeButton || qrOnly,
                enabled = !qrOnly,
                onChange = { scope.launch { container.settings.setShowCodeButton(it) } },
            )
            SettingSwitch(
                title = stringResource(R.string.setting_code_shortcut),
                subtitle = stringResource(R.string.setting_code_shortcut_sub),
                checked = settings.codeShortcut || qrOnly,
                enabled = !qrOnly,
                onChange = {
                    scope.launch {
                        container.settings.setCodeShortcut(it)
                        CodeShortcut.sync(context, it)
                    }
                },
            )
            SettingSwitch(
                title = stringResource(R.string.setting_code_countdown),
                subtitle = stringResource(R.string.setting_code_countdown_sub),
                checked = settings.codeCountdown,
                onChange = { scope.launch { container.settings.setCodeCountdown(it) } },
            )
            var cameraOn by remember { mutableStateOf(hasCamera(context)) }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { cameraOn = hasCamera(context) }
            StatusRow(
                title = stringResource(R.string.setting_camera),
                status = stringResource(if (cameraOn) R.string.setting_camera_on else R.string.setting_camera_off),
                action = if (cameraOn) null else stringResource(R.string.action_open_settings),
                onAction = { context.launchSafely(appDetailsIntent(context)) },
            )


            Spacer(Modifier.height(12.dp))
            SectionHeader(stringResource(R.string.setting_transfers_section))
            SettingSwitch(
                title = stringResource(R.string.setting_details),
                subtitle = stringResource(R.string.setting_details_sub),
                checked = settings.showTransferDetails,
                onChange = { scope.launch { container.settings.setShowTransferDetails(it) } },
            )
            SettingSwitch(
                title = stringResource(R.string.setting_offer_send_again),
                subtitle = stringResource(R.string.setting_offer_send_again_sub),
                checked = settings.offerSendAgain,
                onChange = { scope.launch { container.settings.setOfferSendAgain(it) } },
            )
            SettingSwitch(
                title = stringResource(R.string.setting_haptics),
                subtitle = stringResource(R.string.setting_haptics_sub),
                checked = settings.hapticFeedback,
                onChange = { scope.launch { container.settings.setHapticFeedback(it) } },
            )
            SettingSwitch(
                title = stringResource(R.string.setting_notification_actions),
                subtitle = stringResource(R.string.setting_notification_actions_sub),
                checked = settings.notificationActions,
                onChange = { scope.launch { container.settings.setNotificationActions(it) } },
            )

            SectionHeader(stringResource(R.string.setting_receiving_section))

            SettingSwitch(
                title = stringResource(R.string.setting_receiving),
                subtitle = stringResource(R.string.setting_receiving_sub),
                checked = settings.receivingEnabled,
                onChange = { scope.launch { container.settings.setReceivingEnabled(it) } },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.setting_file_browser),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(R.string.setting_file_browser_sub),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            listOf(
                FileBrowsers.AUTO to R.string.file_browser_auto,
                FileBrowsers.MATERIAL_FILES to R.string.file_browser_material_files,
                FileBrowsers.FILES_BY_GOOGLE to R.string.file_browser_files_by_google,
                FileBrowsers.SAMSUNG_MY_FILES to R.string.file_browser_samsung_my_files,
            ).forEach { (packageName, label) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = settings.fileBrowser == packageName,
                            onClick = { scope.launch { container.settings.setFileBrowser(packageName) } },
                            role = Role.RadioButton,
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = settings.fileBrowser == packageName, onClick = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(label))
                }
            }

            SettingSwitch(
                title = stringResource(R.string.setting_screen_off_receiving),
                subtitle = stringResource(
                    if (qrOnly) R.string.setting_screen_off_receiving_qr_sub
                    else R.string.setting_screen_off_receiving_sub,
                ),
                checked = settings.screenOffReceiving,
                // QR-only mode refuses taps outright, so this setting has no effect while it is on.
                enabled = !qrOnly,
                onChange = { scope.launch { container.settings.setScreenOffReceiving(it) } },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.setting_trusted),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                stringResource(R.string.devices_intro),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TrustedDevicesTable(
                peers = peers,
                trusted = settings.trustedDevices,
                onTrust = { id, trusted -> scope.launch { container.settings.setTrusted(id, trusted) } },
            )

            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = nameDraft,
                onValueChange = { nameDraft = it.take(32) },
                label = { Text(stringResource(R.string.setting_device_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                onClick = { scope.launch { container.settings.setDeviceName(nameDraft) } },
                enabled = nameDraft.isNotBlank() && nameDraft != settings.deviceName,
            ) { Text(stringResource(R.string.action_save)) }

            Spacer(Modifier.height(12.dp))
            SectionHeader(stringResource(R.string.setting_device))

            val permissionsReady = BeamPermissions.isReady(context)
            StatusRow(
                title = stringResource(R.string.setting_permissions),
                status = stringResource(
                    if (permissionsReady) R.string.setting_permissions_ok
                    else R.string.setting_permissions_missing
                ),
                action = if (permissionsReady) null else stringResource(R.string.action_open_settings),
                onAction = { context.launchSafely(appDetailsIntent(context)) },
            )

            val exempt = BeamPermissions.isExemptFromBatteryOptimisation(context)
            StatusRow(
                title = stringResource(R.string.setting_battery),
                status = stringResource(
                    if (exempt) R.string.setting_battery_ok else R.string.setting_battery_restricted
                ),
                action = if (exempt) null else stringResource(R.string.action_allow_background),
                onAction = { context.launchSafely(batteryIntent(context)) },
            )

            StatusRow(
                title = stringResource(R.string.setting_notifications),
                status = stringResource(R.string.setting_notifications_sub),
                action = stringResource(R.string.action_open_settings),
                onAction = { context.launchSafely(notificationsIntent(context)) },
            )

            Spacer(Modifier.height(12.dp))

            TextButton(onClick = { exportLauncher.launch("beam-history.csv") }) {
                Text(stringResource(R.string.setting_export_history))
            }
            TextButton(onClick = { confirmClear = true }) {
                Text(stringResource(R.string.setting_clear_history))
            }

            if (BeamDebug.IS_SIMULATION_AVAILABLE) {
                TextButton(onClick = onOpenDev) { Text(stringResource(R.string.setting_developer)) }
            }

            Spacer(Modifier.height(24.dp))
            SectionHeader(stringResource(R.string.section_about))
            AboutSection(
                version = context.appVersion(),
                onOpenSource = { context.launchSafely(sourceIntent()) },
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.setting_clear_confirm_title)) },
            text = { Text(stringResource(R.string.setting_clear_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch {
                        container.database.transfers().clear()
                        container.coordinator.lastRecordedSend.value = null
                        container.lastSent.value = null
                        container.settings.clearTrustedDevices()
                    }
                }) { Text(stringResource(R.string.action_clear)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun AboutSection(version: String, onOpenSource: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.about_tagline),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.about_version, version), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.about_licence), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.about_privacy),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onOpenSource) { Text(stringResource(R.string.about_source)) }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
    )
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun StatusRow(
    title: String,
    status: String,
    action: String?,
    onAction: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                status,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Start,
            )
        }
        if (action != null) {
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

// The intents below are the platform's own screens. Beam asks for the user to act there and
// never changes these settings itself.

private fun appDetailsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

private fun batteryIntent(context: Context): Intent =
    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))

private fun notificationsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

private fun sourceIntent(): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(PROJECT_URL))

/** A settings screen that is missing on some OEM build must not crash the app. */
private fun Context.launchSafely(intent: Intent) {
    runCatching { startActivity(intent) }
}

private fun Context.appVersion(): String = runCatching {
    packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
}.getOrDefault("")

/** Writes history to the file the user chose. Runs off the main thread; reports the outcome. */
private suspend fun exportHistory(
    context: android.content.Context,
    container: BeamContainer,
    uri: android.net.Uri,
) {
    val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val records = container.database.transfers().all()
            val out = context.contentResolver.openOutputStream(uri) ?: error("no output stream")
            out.bufferedWriter().use { it.write(dev.beam.data.history.HistoryCsv.render(records)) }
        }.onFailure { android.util.Log.w("BeamSettings", "History export failed", it) }
            .isSuccess
    }
    android.widget.Toast.makeText(
        context,
        context.getString(if (ok) R.string.setting_export_done else R.string.setting_export_failed),
        android.widget.Toast.LENGTH_SHORT,
    ).show()
}

/**
 * Devices you have beamed with, one per row, with auto-accept as a switch on each. It sits in the
 * Receiving section so trust is next to the switches it works with.
 */
@Composable
private fun TrustedDevicesTable(
    peers: List<dev.beam.data.history.KnownPeer>,
    trusted: Set<String>,
    onTrust: (String, Boolean) -> Unit,
) {
    if (peers.isEmpty()) {
        Text(
            stringResource(R.string.devices_empty),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        return
    }

    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.table_device),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            stringResource(R.string.table_auto_accept),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    peers.forEach { peer ->
        HorizontalDivider()
        val date = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM)
            .format(java.util.Date(peer.lastCompletedAt))
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(peer.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.devices_row_sub, peer.beams, date),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = peer.stableId in trusted,
                onCheckedChange = { onTrust(peer.stableId, it) },
            )
        }
    }
}
