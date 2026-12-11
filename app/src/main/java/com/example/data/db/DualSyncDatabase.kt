package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TrackEntity::class,
        LyricsEntity::class,
        ListeningSessionEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        BluetoothProfileEntity::class,
        CustomEqPresetEntity::class,
        RoomPresetEntity::class,
        LyricTranslationEntity::class,
        TrackBookmarkEntity::class,
        BlacklistEntity::class,
        LinkedTrackPairEntity::class,
        SavedQueueEntity::class,
        TrackAudioMemoryEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class DualSyncDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun listeningSessionDao(): ListeningSessionDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun bluetoothProfileDao(): BluetoothProfileDao
    abstract fun eqPresetDao(): EqPresetDao
    abstract fun roomPresetDao(): RoomPresetDao
    abstract fun lyricTranslationDao(): LyricTranslationDao
    abstract fun trackBookmarkDao(): TrackBookmarkDao
    abstract fun blacklistDao(): BlacklistDao
    abstract fun linkedTrackDao(): LinkedTrackDao
    abstract fun savedQueueDao(): SavedQueueDao
    abstract fun trackAudioMemoryDao(): TrackAudioMemoryDao

    companion object {
        // Non-destructive v1 -> v2 migration preserving 100% of existing user library, playlists, and history
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `lyric_translations` (
                        `trackId` TEXT NOT NULL,
                        `targetLang` TEXT NOT NULL,
                        `translatedLinesJson` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`trackId`, `targetLang`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `track_bookmarks` (
                        `trackId` TEXT NOT NULL,
                        `positionMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`trackId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `blacklist_entries` (
                        `entryKey` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `label` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`entryKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `linked_track_pairs` (
                        `firstTrackId` TEXT NOT NULL,
                        `secondTrackId` TEXT NOT NULL,
                        PRIMARY KEY(`firstTrackId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_queues` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `trackIdsCsv` TEXT NOT NULL,
                        `currentIndex` INTEGER NOT NULL,
                        `isLocked` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        // Non-destructive v2 -> v3 migration adding Online YouTube Music fusion, Vibe Tags & Producer Credits
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tracks` ADD COLUMN `isOnline` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `tracks` ADD COLUMN `onlineVideoId` TEXT")
                db.execSQL("ALTER TABLE `tracks` ADD COLUMN `producerCredits` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `tracks` ADD COLUMN `vibeTagsCsv` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `tracks` ADD COLUMN `isOfflineCached` INTEGER NOT NULL DEFAULT 0")
            }
        }

        // Non-destructive v3 -> v4 migration for Ayora multi-queue timestamps & per-track audio memory
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `saved_queues` ADD COLUMN `positionMs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `saved_queues` ADD COLUMN `currentTrackId` TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `track_audio_memory` (
                        `trackId` TEXT NOT NULL,
                        `skipIntroMs` INTEGER NOT NULL DEFAULT 0,
                        `endTrimMs` INTEGER NOT NULL DEFAULT 0,
                        `customSpeed` REAL NOT NULL DEFAULT 1.0,
                        `customPitchSemitones` REAL NOT NULL DEFAULT 0.0,
                        `customEqPresetId` TEXT,
                        `customMoodMode` TEXT,
                        `updatedAtMs` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`trackId`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun build(context: Context): DualSyncDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                DualSyncDatabase::class.java,
                "dualsync_studio.db"
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build()
    }
}
