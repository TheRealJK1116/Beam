package dev.beam

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import dev.beam.ui.CodeActivity

/** The long-press launcher shortcut to this phone's code. Added or removed to match the setting. */
object CodeShortcut {

    private const val ID = "show_code"

    fun sync(context: Context, enabled: Boolean) {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        runCatching {
            if (enabled) {
                val label = context.getString(R.string.code_open)
                manager.dynamicShortcuts = listOf(
                    ShortcutInfo.Builder(context, ID)
                        .setShortLabel(label)
                        .setLongLabel(label)
                        .setIcon(Icon.createWithResource(context, R.drawable.ic_tile_receiving))
                        .setIntent(Intent(Intent.ACTION_VIEW, null, context, CodeActivity::class.java))
                        .build(),
                )
            } else {
                manager.removeDynamicShortcuts(listOf(ID))
            }
        }.onFailure { android.util.Log.w("BeamShortcuts", "Could not update the code shortcut", it) }
    }
}
