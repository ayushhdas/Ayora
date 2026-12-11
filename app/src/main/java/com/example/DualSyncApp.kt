package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.audio.AudioTelemetryBus
import com.example.audio.AutoEqRepository
import com.example.audio.DualOutputAudioEngine
import com.example.data.db.DualSyncDatabase
import com.example.data.library.AudioTagWriter
import com.example.data.library.BackupRestoreManager
import com.example.data.library.LibraryScanner
import com.example.data.library.TrackArtworkFetcher
import com.example.data.network.MetadataEnrichmentService
import com.example.data.prefs.UserPreferencesRepository
import com.example.lab.PhoneRemoteServer
import com.example.lab.WledYeelightUdpController
import com.example.service.DualSyncController

class AppContainer(application: Application) {
    val database: DualSyncDatabase = DualSyncDatabase.build(application)
    val prefs: UserPreferencesRepository = UserPreferencesRepository(application)
    val enrichmentService: MetadataEnrichmentService = MetadataEnrichmentService()
    val audioTagWriter: AudioTagWriter = AudioTagWriter(application)
    val autoEqRepository: AutoEqRepository = AutoEqRepository()
    val libraryScanner: LibraryScanner = LibraryScanner(application, database)
    val backupManager: BackupRestoreManager = BackupRestoreManager(application, database)
    val telemetryBus: AudioTelemetryBus = AudioTelemetryBus()
    val audioEngine: DualOutputAudioEngine = DualOutputAudioEngine(application, telemetryBus)
    val controller: DualSyncController = DualSyncController(
        context = application,
        db = database,
        prefs = prefs,
        audioEngine = audioEngine,
        enrichment = enrichmentService
    )
    val phoneRemoteServer: PhoneRemoteServer = PhoneRemoteServer(application, controller, database)
    val wledController: WledYeelightUdpController = WledYeelightUdpController(telemetryBus)
}

class DualSyncApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    /**
     * Bounded memory + disk Coil ImageLoader engineered for smooth 144 Hz scrolling across large local libraries,
     * with per-track embedded + folder cover.jpg/folder.jpg + verified artwork loading.
     */
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(TrackArtworkFetcher.Factory(this@DualSyncApp))
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.18)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("ayora_cover_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .crossfade(false)
            .allowHardware(true)
            .build()
    }
}
