package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat.MediaStyle
import com.example.DualSyncApp
import com.example.MainActivity
import com.example.R
import com.example.audio.DualAudioConfig
import com.example.data.library.TrackArtworkFetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Foreground MediaSession service for Ayora providing lock-screen artwork & controls,
 * seekbar scrubbing, Bluetooth AVRCP metadata/button support, and instant
 * ACTION_AUDIO_BECOMING_NOISY pause safety when wired IEMs or Bluetooth disconnect.
 */
class DualSyncMediaService : Service() {

    companion object {
        const val CHANNEL_ID = "ayora_media_playback"
        const val NOTIFICATION_ID = 4102
        const val ACTION_PLAY_PAUSE = "com.example.dualsync.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.dualsync.ACTION_NEXT"
        const val ACTION_PREV = "com.example.dualsync.ACTION_PREV"
        const val ACTION_MUTE_SPK = "com.example.dualsync.ACTION_MUTE_SPK"
        const val ACTION_MUTE_BT = "com.example.dualsync.ACTION_MUTE_BT"
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var mediaSession: MediaSessionCompat
    private lateinit var controller: DualSyncController

    @Volatile private var cachedArtTrackId: String? = null
    @Volatile private var cachedArtBitmap: Bitmap? = null

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                // Immediately pause playback whenever wired IEMs/headphones unplug or Bluetooth disconnects
                if (controller.playbackState.value.isPlaying) {
                    controller.pausePlayback()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        controller = (application as DualSyncApp).container.controller
        createNotificationChannel()

        val ayoraController = this.controller
        mediaSession = MediaSessionCompat(this, "AyoraMediaSession").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    if (ayoraController.shouldBlockBluetoothAutoPlay()) return
                    if (!ayoraController.playbackState.value.isPlaying) ayoraController.togglePlayPause()
                }
                override fun onPause() {
                    if (ayoraController.playbackState.value.isPlaying) ayoraController.pausePlayback()
                }
                override fun onSkipToNext() { ayoraController.skipNext() }
                override fun onSkipToPrevious() { ayoraController.skipPrevious() }
                override fun onSeekTo(pos: Long) {
                    ayoraController.seekTo(pos)
                    pushPlaybackStateOnly(ayoraController.playbackState.value, ayoraController.audioConfig.value)
                }
                override fun onStop() {
                    if (ayoraController.playbackState.value.isPlaying) ayoraController.pausePlayback()
                }
            })
            isActive = true
        }

        registerReceiver(noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))

        serviceScope.launch {
            combine(controller.playbackState, controller.audioConfig) { pb, cfg -> pb to cfg }
                .collect { (pb, cfg) ->
                    updateMediaSessionAndNotification(pb, cfg)
                }
        }

        // Keep lockscreen seekbar & Bluetooth AVRCP elapsed position smoothly synced while playing
        serviceScope.launch {
            while (isActive) {
                delay(1000L)
                val pb = controller.playbackState.value
                if (pb.isPlaying) {
                    pushPlaybackStateOnly(pb, controller.audioConfig.value)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> controller.togglePlayPause()
            ACTION_NEXT -> controller.skipNext()
            ACTION_PREV -> controller.skipPrevious()
            ACTION_MUTE_SPK -> controller.toggleSpeakerMute()
            ACTION_MUTE_BT -> controller.toggleSoundbarMute()
        }
        val pb = controller.playbackState.value
        val cfg = controller.audioConfig.value
        startForeground(
            NOTIFICATION_ID,
            buildNotification(pb, cfg, cachedArtBitmap)
        )
        return START_STICKY
    }

    private fun pushPlaybackStateOnly(pb: PlaybackUiState, cfg: DualAudioConfig) {
        val stateCode = if (pb.isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
        val speed = if (pb.isPlaying) cfg.playbackSpeed.coerceIn(0.5f, 2.0f) else 0f
        val state = PlaybackStateCompat.Builder()
            .setActions(
                PlaybackStateCompat.ACTION_PLAY or
                    PlaybackStateCompat.ACTION_PAUSE or
                    PlaybackStateCompat.ACTION_PLAY_PAUSE or
                    PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                    PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                    PlaybackStateCompat.ACTION_SEEK_TO or
                    PlaybackStateCompat.ACTION_STOP
            )
            .setState(stateCode, controller.telemetry.positionMs.get(), speed)
            .build()
        mediaSession.setPlaybackState(state)
    }

    private fun updateMediaSessionAndNotification(
        pb: PlaybackUiState,
        cfg: DualAudioConfig
    ) {
        val track = pb.currentTrack
        val trackId = track?.id
        if (track != null && trackId != cachedArtTrackId) {
            cachedArtTrackId = trackId
            cachedArtBitmap = null
            serviceScope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    TrackArtworkFetcher.loadBestBitmapSync(this@DualSyncMediaService, track, targetPx = 512)
                }
                if (cachedArtTrackId == trackId && bmp != null) {
                    cachedArtBitmap = bmp
                    publishSessionMetadataAndNotify(controller.playbackState.value, controller.audioConfig.value, bmp)
                }
            }
        } else if (track == null) {
            cachedArtTrackId = null
            cachedArtBitmap = null
        }

        publishSessionMetadataAndNotify(pb, cfg, cachedArtBitmap)
    }

    private fun publishSessionMetadataAndNotify(
        pb: PlaybackUiState,
        cfg: DualAudioConfig,
        artwork: Bitmap?
    ) {
        val track = pb.currentTrack
        val metaBuilder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, track?.title ?: "Ayora")
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, track?.artist ?: "Local Hi-Res Studio")
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, track?.album ?: "")
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, track?.durationMs ?: 0L)
        if (artwork != null) {
            metaBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, artwork)
            metaBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, artwork)
        }
        mediaSession.setMetadata(metaBuilder.build())
        pushPlaybackStateOnly(pb, cfg)

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(pb, cfg, artwork))
    }

    private fun buildNotification(
        pb: PlaybackUiState,
        cfg: DualAudioConfig,
        artwork: Bitmap?
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        fun actionPi(action: String, reqCode: Int): PendingIntent =
            PendingIntent.getService(
                this,
                reqCode,
                Intent(this, DualSyncMediaService::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

        val track = pb.currentTrack
        val statusSuffix = if (cfg.dualOutputModeEnabled) " • Dual ${cfg.delayMs}ms" else ""
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(track?.title ?: "Ayora")
            .setContentText((track?.artist ?: "Ready") + statusSuffix)
            .setSubText(track?.album?.takeIf { it.isNotBlank() })
            .setContentIntent(openAppIntent)
            .setOngoing(pb.isPlaying)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, "Previous", actionPi(ACTION_PREV, 1))
            .addAction(
                if (pb.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (pb.isPlaying) "Pause" else "Play",
                actionPi(ACTION_PLAY_PAUSE, 2)
            )
            .addAction(android.R.drawable.ic_media_next, "Next", actionPi(ACTION_NEXT, 3))

        if (artwork != null) {
            builder.setLargeIcon(artwork)
        }
        if (cfg.dualOutputModeEnabled) {
            builder
                .addAction(
                    android.R.drawable.ic_lock_silent_mode_off,
                    if (cfg.speakerMuted) "Unmute Spk" else "Mute Spk",
                    actionPi(ACTION_MUTE_SPK, 4)
                )
                .addAction(
                    android.R.drawable.stat_sys_data_bluetooth,
                    if (cfg.soundbarMuted) "Unmute BT" else "Mute BT",
                    actionPi(ACTION_MUTE_BT, 5)
                )
        }

        return builder
            .setStyle(
                MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_playback),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Lock-screen artwork, seekbar, and playback controls for Ayora"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        runCatching { unregisterReceiver(noisyReceiver) }
        mediaSession.isActive = false
        mediaSession.release()
        serviceScope.cancel()
        super.onDestroy()
    }
}
