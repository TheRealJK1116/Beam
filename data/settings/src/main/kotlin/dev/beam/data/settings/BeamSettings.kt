package dev.beam.data.settings

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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
    val autoAcceptKnownDevices: Boolean = false,
    val deviceName: String = Build.MODEL ?: "Android phone",
    /** Debug builds only; the Dev screen routes beams through FakeTransport when true. */
    val simulationEnabled: Boolean = false,
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "beam_settings")

class BeamSettings(context: Context) {

    private val store = context.applicationContext.dataStore

    val state: Flow<SettingsState> = store.data.map { prefs ->
        SettingsState(
            receivingEnabled = prefs[Keys.receiving] ?: true,
            autoAcceptKnownDevices = prefs[Keys.autoAccept] ?: false,
            deviceName = prefs[Keys.deviceName]?.takeIf { it.isNotBlank() } ?: (Build.MODEL ?: "Android phone"),
            simulationEnabled = prefs[Keys.simulation] ?: false,
        )
    }

    suspend fun setReceivingEnabled(enabled: Boolean) = edit { it[Keys.receiving] = enabled }

    suspend fun setAutoAcceptKnownDevices(enabled: Boolean) = edit { it[Keys.autoAccept] = enabled }

    suspend fun setSimulationEnabled(enabled: Boolean) = edit { it[Keys.simulation] = enabled }

    suspend fun setDeviceName(name: String) = edit {
        // The name travels in a size-capped NFC token; keep it short at the source.
        it[Keys.deviceName] = name.trim().take(32)
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        store.edit(block)
    }

    private object Keys {
        val receiving = booleanPreferencesKey("receiving_enabled")
        val autoAccept = booleanPreferencesKey("auto_accept_known")
        val deviceName = stringPreferencesKey("device_name")
        val simulation = booleanPreferencesKey("simulation_enabled")
    }
}
