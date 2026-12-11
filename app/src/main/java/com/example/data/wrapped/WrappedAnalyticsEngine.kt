package com.example.data.wrapped

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.cleaner.MetadataCleaner
import com.example.data.db.ListeningSessionEntity
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.concurrent.TimeUnit

enum class WrappedTimeRange(val label: String) {
    TODAY("Today"),
    THIS_WEEK("This Week"),
    THIS_MONTH("This Month"),
    THIS_YEAR("This Year"),
    ALL_TIME("All-Time")
}

data class RankedItem(
    val name: String,
    val subtitle: String,
    val playCount: Int,
    val totalMinutes: Int,
    val trackId: String? = null
)

data class WrappedReport(
    val range: WrappedTimeRange,
    val totalMinutes: Int,
    val totalSessions: Int,
    val dailyStreakDays: Int,
    val topSongs: List<RankedItem>,
    val topArtists: List<RankedItem>,
    val topAlbums: List<RankedItem>,
    val topGenres: List<RankedItem>,
    val mostReplayedTrack: RankedItem?,
    val peakTimeTitle: String,
    val peakHourLabel: String,
    val listeningDnaTitle: String,
    val listeningDnaDescription: String
)

/**
 * Pure deterministic offline Wrapped listening stats engine + 1080x1920 Shareable PNG card exporter.
 */
object WrappedAnalyticsEngine {

    fun rangeStartTimestamp(range: WrappedTimeRange, nowMs: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        return when (range) {
            WrappedTimeRange.TODAY -> {
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis
            }
            WrappedTimeRange.THIS_WEEK -> nowMs - TimeUnit.DAYS.toMillis(7)
            WrappedTimeRange.THIS_MONTH -> nowMs - TimeUnit.DAYS.toMillis(30)
            WrappedTimeRange.THIS_YEAR -> nowMs - TimeUnit.DAYS.toMillis(365)
            WrappedTimeRange.ALL_TIME -> 0L
        }
    }

    fun computeReport(
        sessions: List<ListeningSessionEntity>,
        range: WrappedTimeRange,
        nowMs: Long = System.currentTimeMillis()
    ): WrappedReport {
        val since = rangeStartTimestamp(range, nowMs)
        val filtered = sessions.filter { it.startedAtMs >= since && it.durationListenedMs > 0L }

        val totalMs = filtered.sumOf { it.durationListenedMs }
        val totalMin = (totalMs / 60_000L).toInt()

        val topSongs = filtered
            .groupBy { it.trackId }
            .map { (tid, list) ->
                val sample = list.first()
                RankedItem(
                    name = sample.trackTitle,
                    subtitle = sample.trackArtist,
                    playCount = list.size,
                    totalMinutes = (list.sumOf { it.durationListenedMs } / 60_000L).toInt().coerceAtLeast(1),
                    trackId = tid
                )
            }
            .sortedWith(compareByDescending<RankedItem> { it.playCount }.thenByDescending { it.totalMinutes })
            .take(5)

        val artistAccumulator = mutableMapOf<String, MutableList<ListeningSessionEntity>>()
        filtered.forEach { s ->
            MetadataCleaner.splitCollaborators(s.trackArtist).forEach { artist ->
                artistAccumulator.getOrPut(artist) { mutableListOf() }.add(s)
            }
        }
        val topArtists = artistAccumulator
            .map { (name, list) ->
                RankedItem(
                    name = name,
                    subtitle = "${list.map { it.trackId }.distinct().size} tracks",
                    playCount = list.size,
                    totalMinutes = (list.sumOf { it.durationListenedMs } / 60_000L).toInt().coerceAtLeast(1),
                    trackId = list.firstOrNull()?.trackId
                )
            }
            .sortedWith(compareByDescending<RankedItem> { it.totalMinutes }.thenByDescending { it.playCount })
            .take(5)

        val topAlbums = filtered
            .groupBy { it.trackAlbum.ifBlank { "Singles" } }
            .map { (album, list) ->
                RankedItem(
                    name = album,
                    subtitle = list.first().trackArtist,
                    playCount = list.size,
                    totalMinutes = (list.sumOf { it.durationListenedMs } / 60_000L).toInt().coerceAtLeast(1),
                    trackId = list.firstOrNull()?.trackId
                )
            }
            .sortedByDescending { it.totalMinutes }
            .take(9)

        val topGenres = filtered
            .groupBy { it.trackGenre.ifBlank { "Studio Mix" } }
            .map { (genre, list) ->
                RankedItem(
                    name = genre,
                    subtitle = "${list.size} sessions",
                    playCount = list.size,
                    totalMinutes = (list.sumOf { it.durationListenedMs } / 60_000L).toInt().coerceAtLeast(1)
                )
            }
            .sortedByDescending { it.totalMinutes }
            .take(5)

        val streak = computeDailyStreak(sessions, nowMs)

        // Peak listening hour bucket
        val hourCounts = IntArray(24)
        val cal = Calendar.getInstance()
        filtered.forEach { s ->
            cal.timeInMillis = s.startedAtMs
            hourCounts[cal.get(Calendar.HOUR_OF_DAY)]++
        }
        val peakHour = hourCounts.indices.maxByOrNull { hourCounts[it] } ?: 21
        val peakTitle = when (peakHour) {
            in 0..4, in 22..23 -> "Night Owl"
            in 5..10 -> "Morning Pulse"
            in 11..16 -> "Afternoon Flow"
            else -> "Evening Audiophile"
        }
        val peakHourLabel = String.format("%02d:00 – %02d:00", peakHour, (peakHour + 1) % 24)

        val completionRate = if (filtered.isEmpty()) 0f else filtered.count { it.completed }.toFloat() / filtered.size
        val uniqueRatio = if (filtered.isEmpty()) 0f else filtered.map { it.trackId }.distinct().size.toFloat() / filtered.size
        val (dnaTitle, dnaDesc) = when {
            filtered.isEmpty() -> "Acoustic Pioneer" to "Start playing local tracks or Studio Calibration sessions to unlock your personal Listening DNA."
            completionRate > 0.78f && uniqueRatio < 0.45f -> "Deep-Dive Devotee" to "You savor full albums end-to-end and lock into your favorite sonic signatures on repeat."
            uniqueRatio >= 0.75f -> "Soundstage Explorer" to "Wide sonic curiosity—you constantly jump across artists, albums, and acoustic textures."
            peakTitle == "Night Owl" -> "Midnight Sound Architect" to "Your sharpest listening happens after dark, balancing nearfield clarity with warm low-end depth."
            else -> "Precision Audiophile" to "Balanced discovery and repeat mastery—curated sessions tuned for dual-output spatial impact."
        }

        return WrappedReport(
            range = range,
            totalMinutes = totalMin,
            totalSessions = filtered.size,
            dailyStreakDays = streak,
            topSongs = topSongs,
            topArtists = topArtists,
            topAlbums = topAlbums,
            topGenres = topGenres,
            mostReplayedTrack = topSongs.firstOrNull(),
            peakTimeTitle = peakTitle,
            peakHourLabel = peakHourLabel,
            listeningDnaTitle = dnaTitle,
            listeningDnaDescription = dnaDesc
        )
    }

    fun computeDailyStreak(sessions: List<ListeningSessionEntity>, nowMs: Long = System.currentTimeMillis()): Int {
        if (sessions.isEmpty()) return 0
        val dayMillis = TimeUnit.DAYS.toMillis(1)
        val activeDays = sessions.map { it.startedAtMs / dayMillis }.toSet()
        var cursorDay = nowMs / dayMillis
        if (cursorDay !in activeDays) {
            cursorDay -= 1
            if (cursorDay !in activeDays) return 0
        }
        var streak = 0
        while (cursorDay in activeDays) {
            streak++
            cursorDay--
        }
        return streak
    }

    /**
     * Renders a crisp 1080x1920 Material 3 dark studio Wrapped summary PNG and returns a shareable FileProvider URI.
     */
    fun exportShareablePng(context: Context, report: WrappedReport): Uri {
        val width = 1080
        val height = 1920
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Rich dark studio gradient background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(Color.parseColor("#121316"), Color.parseColor("#16232B"), Color.parseColor("#1C1712")),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Decorative acoustic rings
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            color = Color.argb(45, 92, 225, 230)
        }
        for (r in 1..4) {
            canvas.drawCircle(width * 0.85f, 260f, r * 110f, ringPaint)
        }

        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5CE1E6")
            textSize = 40f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F4F6FA")
            textSize = 96f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C2CAD6")
            textSize = 42f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFB547")
            textSize = 48f
            typeface = Typeface.MONOSPACE
        }

        canvas.drawText("AYORA WRAPPED • ${report.range.label.uppercase()}", 80f, 160f, accentPaint)
        canvas.drawText("${report.totalMinutes} min", 80f, 290f, titlePaint)
        canvas.drawText("${report.totalSessions} sessions  •  ${report.dailyStreakDays}-day streak", 80f, 365f, bodyPaint)

        // Card helper
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 27, 29, 34)
        }

        // Top Songs Card
        canvas.drawRoundRect(RectF(72f, 440f, width - 72f, 1080f), 42f, 42f, cardPaint)
        canvas.drawText("TOP TRACKS", 116f, 520f, accentPaint)
        var y = 605f
        val songsToDraw = report.topSongs.ifEmpty { listOf(RankedItem("Start listening to populate", "Ayora Studio", 0, 0)) }
        songsToDraw.take(5).forEachIndexed { i, item ->
            canvas.drawText("${i + 1}. ${item.name.take(28)}", 116f, y, bodyPaint.apply { color = Color.WHITE })
            canvas.drawText("${item.playCount}x", width - 220f, y, monoPaint)
            y += 90f
        }

        // Listening DNA & Peak Time Card
        canvas.drawRoundRect(RectF(72f, 1130f, width - 72f, 1670f), 42f, 42f, cardPaint)
        canvas.drawText("LISTENING DNA", 116f, 1210f, accentPaint)
        canvas.drawText(report.listeningDnaTitle, 116f, 1300f, titlePaint.apply { textSize = 68f })
        canvas.drawText("Peak Vibe: ${report.peakTimeTitle} (${report.peakHourLabel})", 116f, 1390f, monoPaint.apply { textSize = 36f })
        val topArtistText = report.topArtists.firstOrNull()?.let { "Top Artist: ${it.name}" } ?: "Hi-Res 32-Bit Audio Rig"
        canvas.drawText(topArtistText, 116f, 1480f, bodyPaint.apply { color = Color.parseColor("#C2CAD6") })
        val topGenreText = report.topGenres.firstOrNull()?.let { "Signature Genre: ${it.name}" } ?: "Acoustic Studio"
        canvas.drawText(topGenreText, 116f, 1560f, bodyPaint)

        canvas.drawText("Engineered in 32-bit Float Hi-Res PCM • Ayora", 80f, 1810f, bodyPaint.apply { textSize = 32f })

        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "ayora_wrapped_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
        }
        bitmap.recycle()

        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
}
