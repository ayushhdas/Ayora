package com.example.service

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.DualSyncApp
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Android Quick Settings Tile showing DualSync's active external output name and live sync delay
 * (e.g. `Mivi Fort S60 • 220ms`), allowing instant dual-output or playback toggling from the shade.
 */
class DualSyncTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observeJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
        observeJob?.cancel()
        val controller = (applicationContext as? DualSyncApp)?.container?.controller ?: return
        observeJob = tileScope.launch {
            combine(
                controller.diagnostics,
                controller.audioConfig,
                controller.playbackState
            ) { diag, cfg, pb -> Triple(diag, cfg, pb) }
                .collect { refreshTile() }
        }
    }

    override fun onStopListening() {
        observeJob?.cancel()
        observeJob = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val controller = (applicationContext as? DualSyncApp)?.container?.controller
        if (controller == null) {
            launchAppFromTile()
            return
        }
        val diag = controller.diagnostics.value
        val pb = controller.playbackState.value
        when {
            diag.externalConnected && pb.isPlaying -> {
                // Toggle Tablet Speaker dual-split on/off live while music continues seamlessly
                controller.updateAudioConfig { it.copy(speakerRouteEnabled = !it.speakerRouteEnabled) }
            }
            pb.currentTrack != null -> {
                controller.togglePlayPause()
            }
            else -> {
                launchAppFromTile()
            }
        }
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val controller = (applicationContext as? DualSyncApp)?.container?.controller
        val diag = controller?.diagnostics?.value
        val cfg = controller?.audioConfig?.value
        val pb = controller?.playbackState?.value

        val isDualMode = cfg?.dualOutputModeEnabled == true
        val delayMs = cfg?.delayMs ?: 220
        val outputName = if (diag != null && diag.externalConnected &&
            diag.externalRoutedName.isNotBlank() &&
            diag.externalRoutedName != "No External Output"
        ) {
            diag.externalRoutedName
        } else {
            "Tablet Speaker"
        }

        tile.label = "Ayora"
        tile.subtitle = when {
            isDualMode -> "$outputName • ${delayMs}ms"
            pb?.isPlaying == true -> pb.currentTrack?.title?.take(22) ?: outputName
            else -> "$outputName • Ready"
        }
        tile.icon = Icon.createWithResource(this, R.drawable.ic_qs_dualsync)
        tile.state = when {
            diag == null -> Tile.STATE_INACTIVE
            (isDualMode && diag.isDualActive) || (pb?.isPlaying == true) -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }

    @Suppress("DEPRECATION")
    private fun launchAppFromTile() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                404,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        fun requestTileUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, DualSyncTileService::class.java)
                )
            }
        }
    }
}
