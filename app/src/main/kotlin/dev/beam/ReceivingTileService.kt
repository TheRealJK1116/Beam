package dev.beam

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.beam.data.settings.SettingsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * A Quick Settings tile that switches receiving on and off, so it can be changed without opening
 * the app. It changes the same setting as the Receiving switch in Settings and shows the same
 * state, so the two cannot disagree.
 */
class ReceivingTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching: Job? = null

    private val container get() = (application as BeamApplication).container

    override fun onStartListening() {
        super.onStartListening()
        watching?.cancel()
        watching = scope.launch {
            container.settingsSnapshot.collect { render(it) }
        }
    }

    override fun onStopListening() {
        watching?.cancel()
        watching = null
        super.onStopListening()
    }

    override fun onClick() {
        scope.launch {
            val receiving = container.settingsSnapshot.value.receivingEnabled
            container.settings.setReceivingEnabled(!receiving)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun render(settings: SettingsState) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.tile_receiving)
        tile.state = if (settings.receivingEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
