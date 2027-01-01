package dev.beam.data.settings

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * User-visible settings.
 *
 * The per-install id lives in `DeviceIdentity` in the app module, not here. There used to be a
 * second copy in this store, and the two could drift apart.
 */
data class SettingsState(
    val receivingEnabled: Boolean = true,
    /**
     * Whether a tap is accepted while the screen is off. Off means the phone must be awake
     * (screen on, possibly still locked) before another phone can beam to it.
     */
    val screenOffReceiving: Boolean = true,
    /**
     * Devices the user trusts. A beam from a trusted device that has completed here before is
     * accepted without asking. Empty by default, so everyone is asked until the user opts in.
     */
    val trustedDevices: Set<String> = emptySet(),
    /** Use QR codes instead of taps. Also forced on, separately, for a phone with no NFC. */
    val qrOnlyMode: Boolean = false,
    /** The home screen button that shows this phone's code. */
    val showCodeButton: Boolean = true,
    /** The long-press launcher shortcut that shows this phone's code. */
    val codeShortcut: Boolean = true,
    /** Show how long until the code on the code screen refreshes. */
    val codeCountdown: Boolean = true,
    /** Vibrate when phones meet and when a beam finishes. */
    val hapticFeedback: Boolean = true,
    /** Open the speed and time-left details by default while a beam runs. */
    val showTransferDetails: Boolean = false,
    /** Show the last thing sent as a card on the home screen. */
    val offerSendAgain: Boolean = true,
    /** Cancel and Decline buttons on the progress and offer notifications. */
    val notificationActions: Boolean = true,
    /** Which file browser the Open Beam folder button uses. See [FileBrowsers]. */
    val fileBrowser: String = FileBrowsers.AUTO,
    val deviceName: String = Build.MODEL ?: "Android phone",
    /** Wi-Fi Direct is the preferred radio; switching it off leaves Nearby as the only one. */
    val wifiDirectEnabled: Boolean = true,
    /** Nearby Connections is the fallback radio. It needs Play Services and can prompt for Bluetooth. */
    val nearbyEnabled: Boolean = true,
    /** Debug builds only; the Dev screen routes beams through FakeTransport when true. */
    val simulationEnabled: Boolean = false,
)

/** File browsers the Open Beam folder button can use. [AUTO] tries each one in turn. */
object FileBrowsers {
    const val AUTO = "auto"
    const val MATERIAL_FILES = "me.zhanghai.android.files"
    const val FILES_BY_GOOGLE = "com.google.android.apps.nbu.files"
    const val SAMSUNG_MY_FILES = "com.sec.android.app.myfiles"
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "beam_settings")

class BeamSettings(context: Context) {

    private val store = context.applicationContext.dataStore

    val state: Flow<SettingsState> = store.data.map { prefs ->
        SettingsState(
            receivingEnabled = prefs[Keys.receiving] ?: true,
            screenOffReceiving = prefs[Keys.screenOffReceiving] ?: true,
            trustedDevices = prefs[Keys.trusted] ?: emptySet(),
            qrOnlyMode = prefs[Keys.qrOnlyMode] ?: false,
            showCodeButton = prefs[Keys.showCodeButton] ?: true,
            codeShortcut = prefs[Keys.codeShortcut] ?: true,
            codeCountdown = prefs[Keys.codeCountdown] ?: true,
            hapticFeedback = prefs[Keys.hapticFeedback] ?: true,
            showTransferDetails = prefs[Keys.showTransferDetails] ?: false,
            offerSendAgain = prefs[Keys.offerSendAgain] ?: true,
            notificationActions = prefs[Keys.notificationActions] ?: true,
            fileBrowser = prefs[Keys.fileBrowser]?.takeIf { it.isNotBlank() } ?: FileBrowsers.AUTO,
            deviceName = prefs[Keys.deviceName]?.takeIf { it.isNotBlank() } ?: (Build.MODEL ?: "Android phone"),
            wifiDirectEnabled = prefs[Keys.wifiDirect] ?: true,
            nearbyEnabled = prefs[Keys.nearby] ?: true,
            simulationEnabled = prefs[Keys.simulation] ?: false,
        )
    }

    suspend fun setReceivingEnabled(enabled: Boolean) = edit { it[Keys.receiving] = enabled }

    suspend fun setScreenOffReceiving(enabled: Boolean) = edit { it[Keys.screenOffReceiving] = enabled }

    /** Trusts or un-trusts a device. Trusted devices are accepted without asking. */
    suspend fun setTrusted(peerStableId: String, trusted: Boolean) = edit {
        val current = it[Keys.trusted] ?: emptySet()
        it[Keys.trusted] = if (trusted) current + peerStableId else current - peerStableId
    }

    /** Clearing history clears trust with it, so a device is not silently accepted later. */
    suspend fun clearTrustedDevices() = edit { it.remove(Keys.trusted) }

    suspend fun setQrOnlyMode(enabled: Boolean) = edit { it[Keys.qrOnlyMode] = enabled }

    suspend fun setShowCodeButton(enabled: Boolean) = edit { it[Keys.showCodeButton] = enabled }

    suspend fun setCodeShortcut(enabled: Boolean) = edit { it[Keys.codeShortcut] = enabled }

    suspend fun setCodeCountdown(enabled: Boolean) = edit { it[Keys.codeCountdown] = enabled }

    suspend fun setHapticFeedback(enabled: Boolean) = edit { it[Keys.hapticFeedback] = enabled }

    suspend fun setShowTransferDetails(enabled: Boolean) = edit { it[Keys.showTransferDetails] = enabled }

    suspend fun setOfferSendAgain(enabled: Boolean) = edit { it[Keys.offerSendAgain] = enabled }

    suspend fun setNotificationActions(enabled: Boolean) = edit { it[Keys.notificationActions] = enabled }

    suspend fun setFileBrowser(packageName: String) = edit { it[Keys.fileBrowser] = packageName }

    suspend fun setSimulationEnabled(enabled: Boolean) = edit { it[Keys.simulation] = enabled }

    /*
     * The two radio switches refuse to turn off the last radio on. Checked inside the same
     * edit as the write, so two switches flipped at once cannot both see the other as on and
     * leave Beam with nothing.
     */
    suspend fun setWifiDirectEnabled(enabled: Boolean) {
        store.edit { prefs ->
            if (!enabled && prefs[Keys.nearby] == false) return@edit
            prefs[Keys.wifiDirect] = enabled
        }
    }

    suspend fun setNearbyEnabled(enabled: Boolean) {
        store.edit { prefs ->
            if (!enabled && prefs[Keys.wifiDirect] == false) return@edit
            prefs[Keys.nearby] = enabled
        }
    }

    suspend fun setDeviceName(name: String) = edit {
        // The name travels in a size-capped NFC token; keep it short at the source.
        it[Keys.deviceName] = name.trim().take(32)
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        store.edit(block)
    }

    private object Keys {
        val receiving = booleanPreferencesKey("receiving_enabled")
        val deviceName = stringPreferencesKey("device_name")
        val simulation = booleanPreferencesKey("simulation_enabled")
        val fileBrowser = stringPreferencesKey("file_browser")
        val screenOffReceiving = booleanPreferencesKey("screen_off_receiving")
        val trusted = stringSetPreferencesKey("trusted_devices")
        val qrOnlyMode = booleanPreferencesKey("qr_only_mode")
        val showCodeButton = booleanPreferencesKey("show_code_button")
        val codeShortcut = booleanPreferencesKey("code_shortcut")
        val codeCountdown = booleanPreferencesKey("code_countdown")
        val hapticFeedback = booleanPreferencesKey("haptic_feedback")
        val showTransferDetails = booleanPreferencesKey("show_transfer_details")
        val offerSendAgain = booleanPreferencesKey("offer_send_again")
        val notificationActions = booleanPreferencesKey("notification_actions")
        val wifiDirect = booleanPreferencesKey("wifi_direct_enabled")
        val nearby = booleanPreferencesKey("nearby_enabled")
    }
}
