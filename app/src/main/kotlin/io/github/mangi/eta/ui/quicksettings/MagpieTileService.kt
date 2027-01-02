package io.github.mangi.eta.ui.quicksettings

import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.magpie.MagpieController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 控制中心「应用快捷开关」：Magpie 网关开关（TOGGLEABLE_TILE）。 */
class MagpieTileService : TileService() {
    private val main = Handler(Looper.getMainLooper())

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        tile.label = getString(R.string.qs_tile_magpie_label)
        tile.contentDescription = getString(R.string.qs_tile_magpie_label)
        tile.state = if (lastKnownRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
        workScope.launch {
            val st = runCatching { MagpieController.status() }.getOrNull() ?: return@launch
            if (!st.installed) return@launch
            lastKnownRunning = st.running
            main.post { applyState(st.running) }
        }
    }

    override fun onClick() {
        super.onClick()
        val target = !lastKnownRunning
        lastKnownRunning = target
        applyState(target)
        workScope.launch {
            runCatching {
                MagpieController.control(
                    if (target) MagpieController.Action.Start else MagpieController.Action.Stop,
                )
            }
            val now = runCatching { MagpieController.status() }.getOrNull()?.running ?: target
            lastKnownRunning = now
            main.post { applyState(now) }
        }
    }

    private fun applyState(running: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    private companion object {
        val workScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        @Volatile
        var lastKnownRunning = false
    }
}
