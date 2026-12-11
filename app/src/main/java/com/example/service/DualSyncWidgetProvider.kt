package com.example.service

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.widget.RemoteViews
import com.example.DualSyncApp
import com.example.MainActivity
import com.example.R
import com.example.data.library.TrackArtworkFetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * "Dark Defocus" Home-Screen AppWidget with softly blurred album artwork glass backdrop,
 * crisp foreground cover art, playback controls, and 1-tap Heart/Favorite toggle.
 */
class DualSyncWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_PLAY_PAUSE = "com.example.dualsync.ACTION_WIDGET_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.dualsync.ACTION_WIDGET_NEXT"
        const val ACTION_PREV = "com.example.dualsync.ACTION_WIDGET_PREV"
        const val ACTION_TOGGLE_FAVORITE = "com.example.dualsync.ACTION_WIDGET_TOGGLE_FAV"

        fun requestUpdate(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val ids = appWidgetManager.getAppWidgetIds(
                ComponentName(context, DualSyncWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return
            val intent = Intent(context, DualSyncWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }
            context.sendBroadcast(intent)
        }

        /**
         * Fast, allocation-safe dark defocus blur for RemoteViews backdrop without RenderScript.
         */
        private fun createDarkDefocusBackdrop(src: Bitmap): Bitmap {
            val tiny = Bitmap.createScaledBitmap(src, 24, 14, true)
            val soft = Bitmap.createScaledBitmap(tiny, 160, 88, true)
            if (tiny != src) tiny.recycle()
            val out = Bitmap.createBitmap(soft.width, soft.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawBitmap(soft, null, Rect(0, 0, out.width, out.height), Paint(Paint.FILTER_BITMAP_FLAG))
            soft.recycle()
            return out
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val app = context.applicationContext as? DualSyncApp ?: return
        val controller = app.container.controller
        when (intent.action) {
            ACTION_PLAY_PAUSE -> controller.togglePlayPause()
            ACTION_NEXT -> controller.skipNext()
            ACTION_PREV -> controller.skipPrevious()
            ACTION_TOGGLE_FAVORITE -> controller.toggleFavoriteCurrent()
        }
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, DualSyncWidgetProvider::class.java))
        if (ids.isNotEmpty()) {
            onUpdate(context, mgr, ids)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val app = context.applicationContext as? DualSyncApp
        val pb = app?.container?.controller?.playbackState?.value
        val cfg = app?.container?.controller?.audioConfig?.value
        val curTrack = pb?.currentTrack

        // Render fast immediate text + controls update first
        updateWidgets(context, appWidgetManager, appWidgetIds, pb, cfg, null, null)

        // Load real per-track artwork + Dark Defocus blurred backdrop off main thread
        if (curTrack != null) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val cover = TrackArtworkFetcher.loadBestBitmapSync(context, curTrack, targetPx = 220)
                    val blurred = cover?.let { createDarkDefocusBackdrop(it) }
                    updateWidgets(context, appWidgetManager, appWidgetIds, pb, cfg, cover, blurred)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    private fun updateWidgets(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
        pb: PlaybackUiState?,
        cfg: com.example.audio.DualAudioConfig?,
        coverThumb: Bitmap?,
        blurredBackdrop: Bitmap?
    ) {
        val isFav = pb?.currentTrack?.isFavorite == true
        for (widgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_dualsync)
            views.setTextViewText(R.id.widget_title, pb?.currentTrack?.title ?: "Ayora")
            val sub = if (pb?.currentTrack != null) {
                if (cfg?.dualOutputModeEnabled == true) {
                    "${pb.currentTrack.artist} • Dual ${cfg.delayMs} ms"
                } else {
                    "${pb.currentTrack.artist} • ${pb.currentTrack.formatBadge}"
                }
            } else {
                "32-Bit Local Hi-Res Audio"
            }
            views.setTextViewText(R.id.widget_subtitle, sub)
            views.setImageViewResource(
                R.id.widget_btn_play,
                if (pb?.isPlaying == true) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )
            views.setImageViewResource(
                R.id.widget_btn_fav,
                if (isFav) android.R.drawable.btn_star_big_on else android.R.drawable.btn_star_big_off
            )
            if (coverThumb != null) {
                views.setImageViewBitmap(R.id.widget_cover_thumb, coverThumb)
            } else {
                views.setImageViewResource(R.id.widget_cover_thumb, R.drawable.img_album_placeholder_1796929653250)
            }
            if (blurredBackdrop != null) {
                views.setImageViewBitmap(R.id.widget_bg_blur, blurredBackdrop)
            }

            val launchIntent = PendingIntent.getActivity(
                context,
                10,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_root, launchIntent)
            views.setOnClickPendingIntent(R.id.widget_btn_prev, broadcastPi(context, ACTION_PREV, 11))
            views.setOnClickPendingIntent(R.id.widget_btn_play, broadcastPi(context, ACTION_PLAY_PAUSE, 12))
            views.setOnClickPendingIntent(R.id.widget_btn_next, broadcastPi(context, ACTION_NEXT, 13))
            views.setOnClickPendingIntent(R.id.widget_btn_fav, broadcastPi(context, ACTION_TOGGLE_FAVORITE, 14))

            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    private fun broadcastPi(context: Context, action: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            code,
            Intent(context, DualSyncWidgetProvider::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
