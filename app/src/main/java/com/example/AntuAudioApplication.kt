package com.example

import android.app.Application
import com.example.audio.output.OutputRouter
import com.example.audio.output.UsbDacManager
import com.example.audio.playback.PlaybackController
import com.example.core.database.AntuAudioDatabase
import com.example.core.preferences.AudioPreferences
import com.example.core.repository.LibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class AntuAudioApplication : Application() {

    lateinit var database: AntuAudioDatabase
        private set
    lateinit var repository: LibraryRepository
        private set
    lateinit var preferences: AudioPreferences
        private set
    lateinit var outputRouter: OutputRouter
        private set
    lateinit var usbDacManager: UsbDacManager
        private set
    lateinit var playbackController: PlaybackController
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        database = AntuAudioDatabase.getInstance(this)
        repository = LibraryRepository(database)
        preferences = AudioPreferences(this)
        outputRouter = OutputRouter(this)
        usbDacManager = UsbDacManager(this)
        playbackController = PlaybackController(
            context = this,
            repository = repository,
            outputRouter = outputRouter
        )

        appScope.launch {
            repository.ensureSeeded()
            repository.logDiagnostic(
                "SYSTEM",
                "INFO",
                "Antu Music initialized (Android API ${android.os.Build.VERSION.SDK_INT})"
            )
        }
        appScope.launch {
            preferences.settingsFlow.collectLatest { settings ->
                playbackController.applySettings(settings)
            }
        }
    }
}
