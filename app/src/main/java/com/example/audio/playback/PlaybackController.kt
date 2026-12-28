package com.example.audio.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.util.Log
import com.example.audio.decoder.AudioDecoder
import com.example.audio.decoder.DecoderManager
import com.example.audio.decoder.MediaCodecDecoder
import com.example.audio.dsp.AudioResampler
import com.example.audio.dsp.AudioTelemetrySyncQueue
import com.example.audio.dsp.DspProcessor
import com.example.audio.dsp.FftAnalyzer
import com.example.audio.engine.AudioEngine
import com.example.audio.engine.AudioEngineManager
import com.example.audio.engine.EngineOutputConfig
import com.example.audio.engine.LibVlcEngine
import com.example.audio.engine.PlatformMediaEngine
import com.example.audio.output.OutputRouter
import com.example.audio.service.AntuPlaybackService
import com.example.core.model.AudioDecoderId
import com.example.core.model.AudioEngineId
import com.example.core.model.AudioTrackItem
import com.example.core.model.EngineRuntimeStatus
import com.example.core.model.OutputRouteType
import com.example.core.model.PlaybackState
import com.example.core.model.PlaybackTelemetry
import com.example.core.model.RepeatMode
import com.example.core.model.ResamplerMethod
import com.example.core.preferences.UserSettings
import com.example.core.repository.LibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

/**
 * Multi-engine playback controller restoring the pre-Media3 architecture:
 * - Supports AudioTrack Pro/Low-Latency, Oboe Native, AAudio Native, Android MediaPlayer, and libVLC.
 * - Direct PCM pipeline: Decoder -> Resampler -> DspProcessor -> FftAnalyzer (1024-pt / 40-band) -> Engine.
 * - Preserves Auto-Resume across transient/permanent audio focus interruptions and app backgrounding,
 *   while never auto-resuming after an explicit user pause.
 */
class PlaybackController(
    private val context: Context,
    private val repository: LibraryRepository,
    private val outputRouter: OutputRouter,
    val fftAnalyzer: FftAnalyzer = FftAnalyzer(fftSize = 1024, bandCount = 40)
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val decoderManager = DecoderManager()
    private val dspProcessor = DspProcessor()
    private val resampler = AudioResampler()
    private val telemetrySyncQueue = AudioTelemetrySyncQueue(capacity = 256, bandCount = 40, waveformSize = 128)
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _spectrum = MutableStateFlow(FloatArray(40))
    val spectrum: StateFlow<FloatArray> = _spectrum.asStateFlow()

    private val _waveform = MutableStateFlow(FloatArray(128))
    val waveform: StateFlow<FloatArray> = _waveform.asStateFlow()

    @Volatile
    private var settings = UserSettings()

    @Volatile
    private var activePcmEngine: AudioEngine? = null

    @Volatile
    private var activeDecoder: AudioDecoder? = null

    @Volatile
    private var activePlatformEngine: PlatformMediaEngine? = null

    @Volatile
    private var activeLibVlcEngine: LibVlcEngine? = null

    @Volatile
    private var activeBackendKind: BackendKind = BackendKind.NONE

    @Volatile
    private var activeEngineId: AudioEngineId? = null

    @Volatile
    private var hasAppliedInitialSettings = false

    private val backendLock = Any()
    private val settingsLock = Any()

    private val sessionId = AtomicLong(0L)
    private val pcmPlaying = AtomicBoolean(false)
    private val pausedByUser = AtomicBoolean(false)
    private val pausedByInterruption = AtomicBoolean(false)
    private val hasAudioFocus = AtomicBoolean(false)
    private val waitingForDelayedFocus = AtomicBoolean(false)
    private val isDucked = AtomicBoolean(false)
    private val pendingSeekMs = AtomicLong(-1L)
    private val pcmFramesWritten = AtomicLong(0L)
    private val pcmSeekBaseFrames = AtomicLong(0L)
    private val pcmOutputRateHz = java.util.concurrent.atomic.AtomicInteger(48000)

    @Volatile
    private var userVolume: Float = 1.0f

    private var playbackThread: Thread? = null
    private var tickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var startJob: Job? = null

    private var audioFocusRequest: AudioFocusRequest? = null

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // Notification sound / short cue: duck volume instead of stopping playback.
                Log.d(TAG, "AudioFocus: LOSS_TRANSIENT_CAN_DUCK -> ducking to 25%")
                if (_state.value.isPlaying && !isDucked.getAndSet(true)) {
                    applyEngineVolume(effectiveOutputVolume())
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                // Temporary interruption (call, voice message, short clip): pause and auto-resume on GAIN.
                Log.d(TAG, "AudioFocus: LOSS_TRANSIENT -> pausing for auto-resume")
                hasAudioFocus.set(false)
                if (_state.value.isPlaying && !pausedByUser.get()) {
                    pausedByInterruption.set(true)
                    pauseInternal(fromUser = false)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                // Another app (e.g. Instagram Reels) claimed permanent audio focus.
                // Pause cleanly and mark interrupted so we auto-resume on GAIN or when returning to Antu Music.
                Log.d(TAG, "AudioFocus: LOSS -> pausing until GAIN or foreground return")
                hasAudioFocus.set(false)
                waitingForDelayedFocus.set(false)
                clearDucking()
                if (_state.value.isPlaying && !pausedByUser.get()) {
                    pausedByInterruption.set(true)
                    pauseInternal(fromUser = false)
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                Log.d(TAG, "AudioFocus: GAIN (ducked=${isDucked.get()}, interrupted=${pausedByInterruption.get()}, delayed=${waitingForDelayedFocus.get()})")
                hasAudioFocus.set(true)
                clearDucking()
                val shouldResume = (pausedByInterruption.getAndSet(false) || waitingForDelayedFocus.getAndSet(false)) &&
                    !pausedByUser.get() &&
                    _state.value.currentTrack != null &&
                    !_state.value.isPlaying
                if (shouldResume) {
                    resumeInternal(alreadyHoldingFocus = true)
                }
            }
        }
    }

    init {
        AudioEngineManager.detectAllEngines(context)
        outputRouter.setOnDevicesChangedListener {
            scope.launch {
                val dev = outputRouter.getRawDevice(settings.preferredOutputDeviceId)
                activePcmEngine?.setPreferredDevice(dev)
                activePlatformEngine?.setPreferredDevice(dev)
                refreshBitPerfectReport()
            }
        }
        startTelemetryTicker()
    }

    fun onAppForegrounded() {
        val st = _state.value
        if (st.currentTrack == null) return
        if (st.isPlaying) {
            if (isDucked.get()) {
                clearDucking()
            }
            return
        }
        if ((pausedByInterruption.get() || waitingForDelayedFocus.get()) && !pausedByUser.get()) {
            when (requestAudioFocusResult()) {
                FocusRequestOutcome.GRANTED -> {
                    pausedByInterruption.set(false)
                    waitingForDelayedFocus.set(false)
                    clearDucking()
                    resumeInternal(alreadyHoldingFocus = true)
                }
                FocusRequestOutcome.DELAYED -> {
                    waitingForDelayedFocus.set(true)
                    _state.update { it.copy(statusMessage = "Waiting for audio focus…") }
                }
                FocusRequestOutcome.FAILED -> {
                    Log.w(TAG, "AudioFocus still denied on foreground return")
                }
            }
        }
    }

    /** Called by [AntuPlaybackService] when headphones/Bluetooth disconnect (ACTION_AUDIO_BECOMING_NOISY). */
    fun pauseFromNoisyAudio() {
        if (_state.value.isPlaying) {
            Log.d(TAG, "Audio becoming noisy -> pausing playback")
            pause()
        }
    }

    fun applySettings(newSettings: UserSettings) {
        val (hadInitial, engineOrDecoderChanged, pcmConfigChanged) = synchronized(settingsLock) {
            val prev = settings
            val initial = hasAppliedInitialSettings
            hasAppliedInitialSettings = true
            settings = newSettings
            Triple(
                initial,
                prev.preferredEngine != newSettings.preferredEngine ||
                    prev.preferredDecoder != newSettings.preferredDecoder ||
                    prev.autoDecoderFallback != newSettings.autoDecoderFallback,
                prev.bitDepthEncoding != newSettings.bitDepthEncoding ||
                    prev.resamplerMethod != newSettings.resamplerMethod ||
                    prev.targetSampleRateHz != newSettings.targetSampleRateHz ||
                    prev.dsdPlaybackMode != newSettings.dsdPlaybackMode
            )
        }

        val sr = _state.value.telemetry.internalSampleRateHz.takeIf { it > 0 } ?: outputRouter.getNativeSampleRateHz()
        dspProcessor.configure(newSettings.dsp, sr)
        if (newSettings.bitPerfectMode && userVolume < 1.0f) {
            setVolume(1.0f)
        } else {
            applyEngineVolume(effectiveOutputVolume())
        }
        refreshBitPerfectReport()

        if (!hadInitial) return

        val shouldHotSwitch = engineOrDecoderChanged || (pcmConfigChanged && activeBackendKind == BackendKind.PCM)
        if (shouldHotSwitch && _state.value.currentTrack != null && activeBackendKind != BackendKind.NONE) {
            switchActivePipeline(newSettings, engineOrDecoderChanged)
        }
    }

    private fun switchActivePipeline(newSettings: UserSettings, showSwitchLabel: Boolean) {
        val st = _state.value
        val track = st.currentTrack ?: return
        val wasPlaying = st.isPlaying
        val posMs = st.positionMs.coerceAtLeast(0L)
        val statusPrefix = if (showSwitchLabel) {
            "Switched pipeline (${newSettings.preferredEngine.shortName} · ${newSettings.preferredDecoder.shortName})"
        } else {
            "Updated output (${newSettings.bitDepthEncoding.displayName})"
        }
        Log.d(TAG, "Hot-switching active track \"${track.title}\" at ${posMs}ms (wasPlaying=$wasPlaying): $statusPrefix")
        _state.update {
            it.copy(
                isPreparing = true,
                lastError = null,
                statusMessage = statusPrefix
            )
        }
        startTrack(
            track = track,
            startPositionMs = posMs,
            autoPlay = wasPlaying,
            preserveFocus = true,
            statusPrefix = statusPrefix
        )
    }

    fun playQueue(tracks: List<AudioTrackItem>, startIndex: Int) {
        if (tracks.isEmpty()) return
        val idx = startIndex.coerceIn(0, tracks.lastIndex)
        val track = tracks[idx]
        pausedByUser.set(false)
        pausedByInterruption.set(false)
        waitingForDelayedFocus.set(false)
        isDucked.set(false)

        _state.update {
            it.copy(
                queue = tracks,
                currentIndex = idx,
                currentTrack = track,
                isPreparing = true,
                isPlaying = false,
                positionMs = 0L,
                durationMs = track.durationMs,
                lastError = null,
                statusMessage = "Loading ${track.title}…"
            )
        }
        startTrack(track)
    }

    fun playSingle(track: AudioTrackItem) {
        playQueue(listOf(track), 0)
    }

    fun clearError() {
        _state.update { it.copy(lastError = null) }
    }

    fun retryLastTrack() {
        val st = _state.value
        val track = st.currentTrack ?: return
        pausedByUser.set(false)
        pausedByInterruption.set(false)
        waitingForDelayedFocus.set(false)
        isDucked.set(false)
        _state.update { it.copy(lastError = null, isPreparing = true) }
        startTrack(track, startPositionMs = st.positionMs.coerceAtLeast(0L))
    }

    fun enqueueNext(track: AudioTrackItem) {
        _state.update { st ->
            val q = st.queue.toMutableList()
            val insertAt = (st.currentIndex + 1).coerceIn(0, q.size)
            q.add(insertAt, track)
            st.copy(queue = q, statusMessage = "Added \"${track.title}\" to Play Next")
        }
    }

    fun enqueueLater(track: AudioTrackItem) {
        _state.update { st ->
            st.copy(queue = st.queue + track, statusMessage = "Added \"${track.title}\" to queue")
        }
    }

    fun removeFromQueue(index: Int) {
        val st = _state.value
        if (index !in st.queue.indices || index == st.currentIndex) return
        _state.update { cur ->
            val q = cur.queue.toMutableList().apply { removeAt(index) }
            val newIdx = if (index < cur.currentIndex) cur.currentIndex - 1 else cur.currentIndex
            cur.copy(queue = q, currentIndex = newIdx)
        }
    }

    fun togglePlayPause() {
        val st = _state.value
        if (st.currentTrack == null) return
        if (st.isPlaying) {
            pause()
        } else {
            pausedByUser.set(false)
            pausedByInterruption.set(false)
            if (activeBackendKind == BackendKind.NONE) {
                startTrack(st.currentTrack, startPositionMs = st.positionMs.coerceAtLeast(0L))
            } else {
                resumeInternal()
            }
        }
    }

    fun pause() {
        pausedByUser.set(true)
        pausedByInterruption.set(false)
        pauseInternal(fromUser = true)
    }

    fun resume() {
        pausedByUser.set(false)
        pausedByInterruption.set(false)
        resumeInternal()
    }

    private fun pauseInternal(fromUser: Boolean) {
        pcmPlaying.set(false)
        when (activeBackendKind) {
            BackendKind.PCM -> activePcmEngine?.pause()
            BackendKind.PLATFORM -> activePlatformEngine?.pause()
            BackendKind.LIBVLC -> activeLibVlcEngine?.pause()
            BackendKind.NONE -> Unit
        }
        activeEngineId?.let { id ->
            AudioEngineManager.updateEngineStatus(
                id = id,
                status = EngineRuntimeStatus.AVAILABLE,
                detail = if (fromUser) "Paused (${id.shortName})" else "Paused — audio focus interrupted"
            )
        }
        _state.update {
            it.copy(
                isPlaying = false,
                statusMessage = if (fromUser) "Paused" else "Paused (interrupted)",
                telemetry = it.telemetry.copy(engineRuntimeStatus = EngineRuntimeStatus.AVAILABLE)
            )
        }
        AntuPlaybackService.startOrUpdate(context)
    }

    private fun resumeInternal(alreadyHoldingFocus: Boolean = false) {
        val track = _state.value.currentTrack ?: return
        if (!alreadyHoldingFocus && !hasAudioFocus.get()) {
            when (requestAudioFocusResult()) {
                FocusRequestOutcome.GRANTED -> {
                    waitingForDelayedFocus.set(false)
                }
                FocusRequestOutcome.DELAYED -> {
                    waitingForDelayedFocus.set(true)
                    pausedByInterruption.set(true)
                    _state.update { it.copy(statusMessage = "Waiting for audio focus…") }
                    return
                }
                FocusRequestOutcome.FAILED -> {
                    pausedByInterruption.set(true)
                    _state.update { it.copy(statusMessage = "Audio focus unavailable") }
                    return
                }
            }
        }
        val outVol = effectiveOutputVolume()
        applyEngineVolume(outVol)
        when (activeBackendKind) {
            BackendKind.PCM -> {
                activePcmEngine?.play()
                pcmPlaying.set(true)
            }
            BackendKind.PLATFORM -> activePlatformEngine?.resume()
            BackendKind.LIBVLC -> activeLibVlcEngine?.resume()
            BackendKind.NONE -> {
                startTrack(track, startPositionMs = _state.value.positionMs.coerceAtLeast(0L))
                return
            }
        }
        activeEngineId?.let { id ->
            AudioEngineManager.updateEngineStatus(
                id = id,
                status = EngineRuntimeStatus.ACTIVE,
                detail = "Playing via ${id.shortName}"
            )
        }
        _state.update {
            it.copy(
                isPlaying = true,
                isPreparing = false,
                lastError = null,
                statusMessage = "Playing",
                telemetry = it.telemetry.copy(engineRuntimeStatus = EngineRuntimeStatus.ACTIVE)
            )
        }
        AntuPlaybackService.startOrUpdate(context, allowStartFromBackground = true)
    }

    fun stop() {
        pausedByUser.set(true)
        pausedByInterruption.set(false)
        waitingForDelayedFocus.set(false)
        clearDucking()
        stopActiveBackends()
        abandonAudioFocus()
        fftAnalyzer.reset()
        telemetrySyncQueue.clear()
        pcmFramesWritten.set(0L)
        pcmSeekBaseFrames.set(0L)
        _spectrum.value = FloatArray(40)
        _waveform.value = FloatArray(128)
        _state.update {
            it.copy(
                isPlaying = false,
                isPreparing = false,
                positionMs = 0L,
                statusMessage = "Stopped",
                telemetry = it.telemetry.copy(
                    engineRuntimeStatus = EngineRuntimeStatus.AVAILABLE,
                    peakLeftDb = -96f,
                    peakRightDb = -96f,
                    rmsLeftDb = -96f,
                    rmsRightDb = -96f
                )
            )
        }
        AntuPlaybackService.stop(context)
    }

    fun seekTo(ms: Long) {
        val clamped = ms.coerceIn(0L, max(0L, _state.value.durationMs))
        fftAnalyzer.reset()
        telemetrySyncQueue.clear()
        when (activeBackendKind) {
            BackendKind.PCM -> {
                val targetFrame = (clamped * pcmOutputRateHz.get().coerceAtLeast(1)) / 1000L
                pcmSeekBaseFrames.set(targetFrame)
                pcmFramesWritten.set(targetFrame)
                pendingSeekMs.set(clamped)
            }
            BackendKind.PLATFORM -> activePlatformEngine?.seekTo(clamped)
            BackendKind.LIBVLC -> activeLibVlcEngine?.seekTo(clamped)
            BackendKind.NONE -> Unit
        }
        _state.update {
            it.copy(
                positionMs = clamped,
                telemetry = it.telemetry.copy(
                    peakLeftDb = -96f,
                    peakRightDb = -96f,
                    rmsLeftDb = -96f,
                    rmsRightDb = -96f
                )
            )
        }
    }

    fun skipNext() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        val nextIdx = if (st.shuffleEnabled && st.queue.size > 1) {
            ((st.currentIndex + 1 + (System.nanoTime() % (st.queue.size - 1)).toInt()) % st.queue.size)
        } else {
            (st.currentIndex + 1) % st.queue.size
        }
        playQueue(st.queue, nextIdx)
    }

    fun skipPrevious() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        if (st.positionMs > 3000L) {
            seekTo(0L)
            return
        }
        val prevIdx = if (st.currentIndex > 0) st.currentIndex - 1 else st.queue.lastIndex
        playQueue(st.queue, prevIdx)
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun cycleRepeatMode() {
        _state.update {
            val next = when (it.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            it.copy(repeatMode = next)
        }
    }

    fun setVolume(vol: Float) {
        val prev = userVolume
        val v = if (settings.bitPerfectMode) 1.0f else vol.coerceIn(0f, 1f)
        userVolume = v
        applyEngineVolume(effectiveOutputVolume())
        _state.update { it.copy(volume = v) }
        if ((prev >= 0.999f) != (v >= 0.999f)) {
            refreshBitPerfectReport()
        }
    }

    private fun effectiveOutputVolume(): Float {
        val base = if (settings.bitPerfectMode) 1.0f else userVolume.coerceIn(0f, 1f)
        return if (isDucked.get()) (base * DUCK_VOLUME_MULTIPLIER).coerceIn(0f, 1f) else base
    }

    private fun applyEngineVolume(vol: Float) {
        val clamped = vol.coerceIn(0f, 1f)
        activePcmEngine?.setVolume(clamped)
        activePlatformEngine?.setVolume(clamped)
        activeLibVlcEngine?.setVolume(clamped)
    }

    private fun clearDucking() {
        if (isDucked.getAndSet(false)) {
            applyEngineVolume(effectiveOutputVolume())
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val sp = speed.coerceIn(0.5f, 2.0f)
        activePlatformEngine?.setSpeed(sp)
        activeLibVlcEngine?.setSpeed(sp)
        _state.update { it.copy(playbackSpeed = sp) }
        refreshBitPerfectReport()
    }

    fun setSleepTimer(minutes: Int?) {
        sleepTimerJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _state.update { it.copy(sleepTimerMinutesRemaining = null) }
            return
        }
        _state.update { it.copy(sleepTimerMinutesRemaining = minutes) }
        sleepTimerJob = scope.launch {
            var remaining = minutes
            while (remaining > 0) {
                delay(60_000L)
                remaining--
                _state.update { it.copy(sleepTimerMinutesRemaining = if (remaining > 0) remaining else null) }
            }
            pause()
        }
    }

    fun updateTrackFavorite(trackId: Long, isFavorite: Boolean) {
        _state.update { st ->
            val updatedCurrent = if (st.currentTrack?.id == trackId) {
                st.currentTrack.copy(isFavorite = isFavorite)
            } else {
                st.currentTrack
            }
            val updatedQueue = if (st.queue.any { it.id == trackId }) {
                st.queue.map { if (it.id == trackId) it.copy(isFavorite = isFavorite) else it }
            } else {
                st.queue
            }
            st.copy(currentTrack = updatedCurrent, queue = updatedQueue)
        }
    }

    private fun startTrack(
        track: AudioTrackItem,
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true,
        preserveFocus: Boolean = false,
        statusPrefix: String? = null
    ) {
        stopActiveBackends()
        val mySession = sessionId.incrementAndGet()
        fftAnalyzer.reset()
        telemetrySyncQueue.clear()
        pcmFramesWritten.set(0L)
        pcmSeekBaseFrames.set(0L)
        resampler.reset()
        dspProcessor.resetState()
        pendingSeekMs.set(-1L)

        startJob = scope.launch(Dispatchers.IO) {
            if (autoPlay && !preserveFocus && !hasAudioFocus.get()) {
                when (requestAudioFocusResult()) {
                    FocusRequestOutcome.GRANTED -> {
                        waitingForDelayedFocus.set(false)
                    }
                    FocusRequestOutcome.DELAYED -> {
                        waitingForDelayedFocus.set(true)
                        pausedByInterruption.set(true)
                        _state.update {
                            it.copy(
                                isPreparing = false,
                                isPlaying = false,
                                statusMessage = "Waiting for audio focus…"
                            )
                        }
                        return@launch
                    }
                    FocusRequestOutcome.FAILED -> {
                        _state.update {
                            it.copy(
                                isPreparing = false,
                                isPlaying = false,
                                statusMessage = "Audio focus unavailable"
                            )
                        }
                        return@launch
                    }
                }
            }

            val curSettings = settings
            val vol = effectiveOutputVolume()
            val speed = _state.value.playbackSpeed
            val ext = track.fileName.substringAfterLast('.', track.container.lowercase())
            val chain = AudioEngineManager.buildFallbackChain(
                preferred = curSettings.preferredEngine,
                fileExtension = ext,
                isTestSignal = track.isTestSignal,
                speed = speed
            )
            val rawDevice = outputRouter.getRawDevice(curSettings.preferredOutputDeviceId)
            val outDev = outputRouter.resolveActiveDevice(curSettings.preferredOutputDeviceId)
            val errors = mutableListOf<String>()

            val testSignalEngineNote = if (track.isTestSignal &&
                (curSettings.preferredEngine == AudioEngineId.PLATFORM_MEDIA ||
                    curSettings.preferredEngine == AudioEngineId.LIBVLC_BACKEND)
            ) {
                "Reference signal requires direct PCM (${curSettings.preferredEngine.shortName} bypassed)"
            } else null

            for (engineId in chain) {
                if (mySession != sessionId.get()) return@launch
                try {
                    when (engineId) {
                        AudioEngineId.PLATFORM_MEDIA -> {
                            val engine = AudioEngineManager.createPlatformEngine(context)
                            engine.setCallbacks(
                                onComplete = { if (mySession == sessionId.get()) handleTrackEnded() },
                                onError = { msg -> if (mySession == sessionId.get()) handlePlaybackError(msg) }
                            )
                            engine.prepareAndPlay(
                                uriString = track.uriString,
                                preferredDevice = rawDevice,
                                volume = vol,
                                speed = speed,
                                startPositionMs = startPositionMs,
                                autoPlay = autoPlay
                            )
                            if (mySession != sessionId.get()) {
                                runCatching { engine.stop() }
                                return@launch
                            }
                            synchronized(backendLock) {
                                activePlatformEngine = engine
                                activeBackendKind = BackendKind.PLATFORM
                                activeEngineId = engineId
                            }
                            val dur = engine.getDurationMs().takeIf { it > 0L } ?: track.durationMs
                            val sr = track.sampleRateHz.takeIf { it > 0 } ?: outputRouter.getNativeSampleRateHz()
                            val nativeSr = outputRouter.getNativeSampleRateHz()
                            updateStartedState(
                                track = track,
                                durationMs = dur,
                                startPositionMs = startPositionMs,
                                engineId = engineId,
                                decoderId = AudioDecoderId.ANDROID_MEDIACODEC,
                                decoderName = "Android MediaPlayer",
                                sourceSr = sr,
                                internalSr = sr,
                                outputSr = nativeSr,
                                outputLabel = "Platform Managed",
                                bufferFrames = 0,
                                latencyMs = 0,
                                autoPlay = autoPlay,
                                isPcmBackend = false,
                                statusOverride = statusPrefix
                            )
                            if (autoPlay) {
                                repository.recordPlayback(track, engineId.shortName, "MEDIA")
                            }
                            AntuPlaybackService.startOrUpdate(context, allowStartFromBackground = autoPlay)
                            return@launch
                        }
                        AudioEngineId.LIBVLC_BACKEND -> {
                            val engine = AudioEngineManager.createLibVlcEngine(context)
                            engine.setCallbacks(
                                onComplete = { if (mySession == sessionId.get()) handleTrackEnded() },
                                onError = { msg -> if (mySession == sessionId.get()) handlePlaybackError(msg) }
                            )
                            engine.prepareAndPlay(
                                uriString = track.uriString,
                                volume = vol,
                                speed = speed,
                                startPositionMs = startPositionMs,
                                autoPlay = autoPlay
                            )
                            if (mySession != sessionId.get()) {
                                runCatching { engine.stop() }
                                return@launch
                            }
                            synchronized(backendLock) {
                                activeLibVlcEngine = engine
                                activeBackendKind = BackendKind.LIBVLC
                                activeEngineId = engineId
                            }
                            val dur = engine.getDurationMs().takeIf { it > 0L } ?: track.durationMs
                            val sr = track.sampleRateHz.takeIf { it > 0 } ?: outputRouter.getNativeSampleRateHz()
                            val nativeSr = outputRouter.getNativeSampleRateHz()
                            updateStartedState(
                                track = track,
                                durationMs = dur,
                                startPositionMs = startPositionMs,
                                engineId = engineId,
                                decoderId = AudioDecoderId.ANDROID_MEDIACODEC,
                                decoderName = "libVLC 3.6.5",
                                sourceSr = sr,
                                internalSr = sr,
                                outputSr = nativeSr,
                                outputLabel = "libVLC OpenSL",
                                bufferFrames = 0,
                                latencyMs = 0,
                                autoPlay = autoPlay,
                                isPcmBackend = false,
                                statusOverride = statusPrefix
                            )
                            if (autoPlay) {
                                repository.recordPlayback(track, engineId.shortName, "VLC")
                            }
                            AntuPlaybackService.startOrUpdate(context, allowStartFromBackground = autoPlay)
                            return@launch
                        }
                        else -> {
                            val effectiveDecoderPref = if (
                                engineId == AudioEngineId.FFMPEG_CUSTOM &&
                                curSettings.preferredDecoder == AudioDecoderId.AUTO &&
                                !track.isTestSignal
                            ) {
                                AudioDecoderId.FFMPEG_DECODER
                            } else {
                                curSettings.preferredDecoder
                            }
                            val openResult = decoderManager.openTrack(
                                context = context,
                                track = track,
                                preferred = effectiveDecoderPref,
                                allowFallback = curSettings.autoDecoderFallback
                            )
                            val dec = openResult.decoder
                            val info = openResult.formatInfo
                            val targetSr = when {
                                curSettings.bitPerfectMode || curSettings.resamplerMethod == ResamplerMethod.NONE -> info.sampleRateHz
                                curSettings.targetSampleRateHz > 0 -> curSettings.targetSampleRateHz
                                else -> info.sampleRateHz
                            }
                            val engine = AudioEngineManager.createPcmEngine(engineId)
                            val caps = engine.configureOutput(
                                EngineOutputConfig(
                                    sampleRateHz = targetSr,
                                    channels = 2,
                                    preferredBitDepth = curSettings.bitDepthEncoding,
                                    sourceBitDepth = info.bitDepth,
                                    preferredDevice = rawDevice,
                                    lowLatency = engineId == AudioEngineId.AUDIOTRACK_LOW_LATENCY ||
                                        engineId == AudioEngineId.OBOE_NATIVE ||
                                        engineId == AudioEngineId.AAUDIO_NATIVE
                                )
                            )
                            if (mySession != sessionId.get()) {
                                runCatching { dec.close() }
                                runCatching { engine.release() }
                                return@launch
                            }
                            engine.setVolume(vol)
                            if (startPositionMs > 0L) {
                                runCatching { dec.seekTo(startPositionMs) }
                            }
                            dspProcessor.configure(curSettings.dsp, caps.sampleRateHz)
                            synchronized(backendLock) {
                                activeDecoder = dec
                                activePcmEngine = engine
                                activeBackendKind = BackendKind.PCM
                                activeEngineId = caps.id
                            }
                            pcmPlaying.set(autoPlay)
                            if (autoPlay) {
                                engine.play()
                            }

                            val dur = info.durationMs.takeIf { it > 0L } ?: track.durationMs
                            val combinedStatus = listOfNotNull(
                                testSignalEngineNote,
                                openResult.fallbackNote,
                                statusPrefix
                            ).joinToString(" · ").ifBlank { null }
                            updateStartedState(
                                track = track,
                                durationMs = dur,
                                startPositionMs = startPositionMs,
                                engineId = caps.id,
                                decoderId = info.decoderId,
                                decoderName = info.implementationName,
                                sourceSr = info.sampleRateHz,
                                internalSr = targetSr,
                                outputSr = caps.sampleRateHz,
                                outputLabel = caps.actualEncodingLabel,
                                bufferFrames = caps.bufferFrames,
                                latencyMs = caps.latencyEstimateMs,
                                autoPlay = autoPlay,
                                isPcmBackend = true,
                                statusOverride = combinedStatus
                            )
                            if (autoPlay) {
                                repository.recordPlayback(track, caps.id.shortName, info.decoderId.shortName)
                            }
                            AntuPlaybackService.startOrUpdate(context, allowStartFromBackground = autoPlay)

                            launchPcmLoop(
                                mySession = mySession,
                                track = track,
                                decoder = dec,
                                engine = engine,
                                srcRate = info.sampleRateHz,
                                dstRate = caps.sampleRateHz,
                                startPositionMs = startPositionMs
                            )
                            return@launch
                        }
                    }
                } catch (t: Throwable) {
                    val msg = "${engineId.shortName}: ${t.message ?: t::class.java.simpleName}"
                    Log.w(TAG, "Engine start failed: $msg")
                    AudioEngineManager.updateEngineStatus(engineId, EngineRuntimeStatus.ERROR, msg, msg)
                    errors.add(msg)
                    synchronized(backendLock) {
                        runCatching { activeDecoder?.close() }
                        runCatching { activePcmEngine?.release() }
                        activeDecoder = null
                        activePcmEngine = null
                        activeBackendKind = BackendKind.NONE
                        activeEngineId = null
                    }
                }
            }

            if (mySession == sessionId.get()) {
                handlePlaybackError(errors.joinToString(" | ").ifBlank { "Unable to play track" })
            }
        }
    }

    private fun launchPcmLoop(
        mySession: Long,
        track: AudioTrackItem,
        decoder: AudioDecoder,
        engine: AudioEngine,
        srcRate: Int,
        dstRate: Int,
        startPositionMs: Long
    ) {
        val thread = Thread({
            val decodeBuf = FloatArray(1024 * 2)
            var framesWrittenTotal = (startPositionMs * dstRate) / 1000L
            pcmOutputRateHz.set(dstRate.coerceAtLeast(1))
            pcmSeekBaseFrames.set(framesWrittenTotal)
            pcmFramesWritten.set(framesWrittenTotal)
            telemetrySyncQueue.clear()
            var lastKnownSrcRate = srcRate
            var consecutiveWriteErrors = 0
            try {
                while (mySession == sessionId.get() && !Thread.currentThread().isInterrupted) {
                    val seekTarget = pendingSeekMs.getAndSet(-1L)
                    if (seekTarget >= 0L) {
                        runCatching { decoder.seekTo(seekTarget) }
                        engine.flush()
                        resampler.reset()
                        dspProcessor.resetState()
                        fftAnalyzer.reset()
                        telemetrySyncQueue.clear()
                        framesWrittenTotal = (seekTarget * dstRate) / 1000L
                        pcmSeekBaseFrames.set(framesWrittenTotal)
                        pcmFramesWritten.set(framesWrittenTotal)
                    }

                    if (!pcmPlaying.get()) {
                        Thread.sleep(25L)
                        continue
                    }

                    val readFrames = decoder.readFrames(decodeBuf, 1024)
                    if (readFrames < 0) {
                        if (mySession == sessionId.get()) {
                            scope.launch { handleTrackEnded() }
                        }
                        break
                    }
                    if (readFrames == 0) {
                        Thread.sleep(4L)
                        continue
                    }

                    val liveSrcRate = if (decoder is MediaCodecDecoder) {
                        decoder.currentSampleRateHz.takeIf { it >= 8000 } ?: lastKnownSrcRate
                    } else {
                        lastKnownSrcRate
                    }
                    if (liveSrcRate != lastKnownSrcRate) {
                        lastKnownSrcRate = liveSrcRate
                        resampler.reset()
                        _state.update { cur ->
                            cur.copy(
                                telemetry = cur.telemetry.copy(
                                    sourceSampleRateHz = liveSrcRate,
                                    resamplerActive = liveSrcRate != dstRate && !settings.bitPerfectMode
                                )
                            )
                        }
                    }

                    val curSettings = settings
                    val activeResampler = if (!curSettings.bitPerfectMode && liveSrcRate != dstRate) {
                        if (curSettings.resamplerMethod != ResamplerMethod.NONE) curSettings.resamplerMethod
                        else ResamplerMethod.LINEAR
                    } else {
                        ResamplerMethod.NONE
                    }

                    val (resampledBuf, outFrames) = resampler.resample(
                        input = decodeBuf,
                        inFrames = readFrames,
                        srcRate = liveSrcRate,
                        dstRate = dstRate,
                        method = activeResampler
                    )
                    if (outFrames <= 0) continue

                    val bypassDsp = curSettings.bitPerfectMode || !curSettings.dsp.hasActiveProcessing
                    val meters = dspProcessor.process(
                        stereoBuffer = resampledBuf,
                        frameCount = outFrames,
                        trackReplayGainDb = track.replayGainDb,
                        bitPerfectBypass = bypassDsp
                    )
                    fftAnalyzer.pushStereo(resampledBuf, outFrames, meters, sampleRateHz = dstRate)
                    val chunkSpectrum = fftAnalyzer.snapshotSpectrum()
                    val chunkWaveform = fftAnalyzer.snapshotWaveform()

                    val written = engine.writeStereoFloat(resampledBuf, outFrames)
                    if (written > 0) {
                        consecutiveWriteErrors = 0
                        framesWrittenTotal += written
                        pcmFramesWritten.set(framesWrittenTotal)
                        telemetrySyncQueue.push(
                            endFrame = framesWrittenTotal,
                            spectrum = chunkSpectrum,
                            waveform = chunkWaveform,
                            meters = meters
                        )
                    } else if (written < 0) {
                        consecutiveWriteErrors++
                        Log.w(TAG, "PCM write error code=$written (attempt $consecutiveWriteErrors/$MAX_PCM_WRITE_ERRORS)")
                        if (consecutiveWriteErrors >= MAX_PCM_WRITE_ERRORS) {
                            if (mySession == sessionId.get()) {
                                scope.launch { handlePlaybackError("Audio output disconnected (code=$written)") }
                            }
                            break
                        }
                        Thread.sleep(15L)
                    } else if (!pcmPlaying.get()) {
                        Thread.sleep(20L)
                    }
                }
            } catch (_: InterruptedException) {
                // Normal cancellation
            } catch (t: Throwable) {
                if (mySession == sessionId.get()) {
                    scope.launch { handlePlaybackError(t.message ?: "PCM playback error") }
                }
            }
        }, "AntuPcmEngine-$mySession").apply {
            priority = Thread.MAX_PRIORITY - 1
            isDaemon = true
        }
        playbackThread = thread
        thread.start()
    }

    private fun updateStartedState(
        track: AudioTrackItem,
        durationMs: Long,
        startPositionMs: Long,
        engineId: AudioEngineId,
        decoderId: AudioDecoderId,
        decoderName: String,
        sourceSr: Int,
        internalSr: Int,
        outputSr: Int,
        outputLabel: String,
        bufferFrames: Int,
        latencyMs: Int,
        autoPlay: Boolean = true,
        isPcmBackend: Boolean = true,
        statusOverride: String? = null
    ) {
        val outDev = outputRouter.resolveActiveDevice(settings.preferredOutputDeviceId)
        val nativeSr = outputRouter.getNativeSampleRateHz()
        val effectiveDspActive = isPcmBackend && !settings.bitPerfectMode && settings.dsp.hasActiveProcessing
        val bp = AudioEngineManager.evaluateBitPerfect(
            bitPerfectModeEnabled = settings.bitPerfectMode,
            activeEngine = engineId,
            isDsdSource = track.isDsd,
            dspProcessingActive = effectiveDspActive,
            resamplerMethod = settings.resamplerMethod,
            sourceSampleRateHz = sourceSr,
            outputSampleRateHz = outputSr,
            sourceBitDepth = track.bitDepth.takeIf { it > 0 } ?: 16,
            outputEncodingLabel = outputLabel,
            volume = _state.value.volume,
            playbackSpeed = _state.value.playbackSpeed,
            outputDevice = outDev,
            androidMixerRateHz = nativeSr
        )
        AudioEngineManager.updateEngineStatus(
            id = engineId,
            status = if (autoPlay) EngineRuntimeStatus.ACTIVE else EngineRuntimeStatus.AVAILABLE,
            detail = "${if (autoPlay) "Playing" else "Ready (paused)"} · ${outputSr}Hz · $outputLabel · ${decoderId.shortName}"
        )
        _state.update { cur ->
            cur.copy(
                currentTrack = track,
                isPlaying = autoPlay,
                isPreparing = false,
                positionMs = startPositionMs,
                durationMs = durationMs,
                lastError = null,
                statusMessage = statusOverride ?: if (autoPlay) "Playing (${engineId.shortName})" else "Ready (${engineId.shortName})",
                telemetry = PlaybackTelemetry(
                    activeEngine = engineId,
                    engineRuntimeStatus = if (autoPlay) EngineRuntimeStatus.ACTIVE else EngineRuntimeStatus.AVAILABLE,
                    activeDecoder = decoderId,
                    decoderImplementationName = decoderName,
                    sourceSampleRateHz = sourceSr,
                    sourceBitDepth = track.bitDepth.takeIf { it > 0 } ?: 16,
                    sourceChannels = track.channels.takeIf { it > 0 } ?: 2,
                    internalSampleRateHz = internalSr,
                    outputSampleRateHz = outputSr,
                    outputBitDepthLabel = outputLabel,
                    outputChannels = 2,
                    outputDeviceName = outDev?.productName ?: "System Default",
                    outputRouteType = outDev?.type ?: OutputRouteType.SPEAKER,
                    resamplerActive = isPcmBackend && sourceSr != outputSr && !settings.bitPerfectMode,
                    resamplerMethod = settings.resamplerMethod,
                    dspActive = effectiveDspActive,
                    bufferFrames = bufferFrames,
                    latencyEstimateMs = latencyMs,
                    bitPerfectReport = bp
                )
            )
        }
    }

    private fun handleTrackEnded() {
        val st = _state.value
        val curTrack = st.currentTrack
        when {
            curTrack?.isTestSignal == true || st.repeatMode == RepeatMode.ONE -> {
                curTrack?.let { startTrack(it, 0L) }
            }
            st.queue.isNotEmpty() && (st.currentIndex < st.queue.lastIndex || st.repeatMode == RepeatMode.ALL) -> {
                skipNext()
            }
            else -> {
                stop()
            }
        }
    }

    private fun handlePlaybackError(message: String) {
        pcmPlaying.set(false)
        activeEngineId?.let { id ->
            AudioEngineManager.updateEngineStatus(id, EngineRuntimeStatus.ERROR, message, message)
        }
        _state.update {
            it.copy(
                isPlaying = false,
                isPreparing = false,
                lastError = message,
                statusMessage = "Error: $message",
                telemetry = it.telemetry.copy(engineRuntimeStatus = EngineRuntimeStatus.ERROR)
            )
        }
        scope.launch(Dispatchers.IO) {
            repository.logDiagnostic("PLAYER", "ERROR", message)
        }
    }

    private fun stopActiveBackends() {
        val threadToJoin: Thread?
        val decoderToClose: AudioDecoder?
        val pcmToRelease: AudioEngine?
        val platformToStop: PlatformMediaEngine?
        val vlcToStop: LibVlcEngine?
        val prevEngineId: AudioEngineId?

        synchronized(backendLock) {
            sessionId.incrementAndGet()
            pcmPlaying.set(false)
            startJob?.cancel()
            startJob = null
            threadToJoin = playbackThread
            playbackThread = null
            decoderToClose = activeDecoder
            activeDecoder = null
            pcmToRelease = activePcmEngine
            activePcmEngine = null
            platformToStop = activePlatformEngine
            activePlatformEngine = null
            vlcToStop = activeLibVlcEngine
            activeLibVlcEngine = null
            prevEngineId = activeEngineId
            activeEngineId = null
            activeBackendKind = BackendKind.NONE
        }

        // Stop active engine first so blocking write() unblocks immediately, then join thread
        // BEFORE closing decoder / releasing native handles (prevents native SIGSEGV on hot-switch).
        runCatching { pcmToRelease?.stop() }
        threadToJoin?.interrupt()
        if (threadToJoin != null && threadToJoin !== Thread.currentThread()) {
            runCatching { threadToJoin.join(350L) }
        }
        runCatching { decoderToClose?.close() }
        runCatching { pcmToRelease?.release() }
        runCatching { platformToStop?.stop() }
        runCatching { vlcToStop?.stop() }
        prevEngineId?.let { id ->
            val currentStatus = AudioEngineManager.getStatus(id).status
            if (currentStatus == EngineRuntimeStatus.ACTIVE) {
                AudioEngineManager.updateEngineStatus(id, EngineRuntimeStatus.AVAILABLE, "${id.shortName} ready")
            }
        }
    }

    private enum class FocusRequestOutcome { GRANTED, DELAYED, FAILED }

    private fun requestAudioFocusResult(): FocusRequestOutcome {
        val am = audioManager ?: run {
            hasAudioFocus.set(true)
            return FocusRequestOutcome.GRANTED
        }
        val result = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(true)
                    .setWillPauseWhenDucked(false)
                    .setOnAudioFocusChangeListener(audioFocusListener, mainHandler)
                    .build()
                    .also { audioFocusRequest = it }
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    audioFocusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
            }
        }.getOrElse { err ->
            Log.e(TAG, "AudioFocus request threw exception", err)
            AudioManager.AUDIOFOCUS_REQUEST_FAILED
        }
        return when (result) {
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> {
                hasAudioFocus.set(true)
                waitingForDelayedFocus.set(false)
                FocusRequestOutcome.GRANTED
            }
            AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                hasAudioFocus.set(false)
                waitingForDelayedFocus.set(true)
                FocusRequestOutcome.DELAYED
            }
            else -> {
                hasAudioFocus.set(false)
                FocusRequestOutcome.FAILED
            }
        }
    }

    private fun abandonAudioFocus() {
        hasAudioFocus.set(false)
        waitingForDelayedFocus.set(false)
        clearDucking()
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { runCatching { am.abandonAudioFocusRequest(it) } }
        } else {
            @Suppress("DEPRECATION")
            runCatching { am.abandonAudioFocus(audioFocusListener) }
        }
    }

    private fun refreshBitPerfectReport() {
        val cur = _state.value
        val track = cur.currentTrack ?: return
        val outDev = outputRouter.resolveActiveDevice(settings.preferredOutputDeviceId)
        val nativeSr = outputRouter.getNativeSampleRateHz()
        val isPcm = activeBackendKind == BackendKind.PCM
        val effectiveDspActive = isPcm && !settings.bitPerfectMode && settings.dsp.hasActiveProcessing
        val bp = AudioEngineManager.evaluateBitPerfect(
            bitPerfectModeEnabled = settings.bitPerfectMode,
            activeEngine = cur.telemetry.activeEngine,
            isDsdSource = track.isDsd,
            dspProcessingActive = effectiveDspActive,
            resamplerMethod = settings.resamplerMethod,
            sourceSampleRateHz = cur.telemetry.sourceSampleRateHz,
            outputSampleRateHz = cur.telemetry.outputSampleRateHz,
            sourceBitDepth = cur.telemetry.sourceBitDepth.takeIf { it > 0 } ?: 16,
            outputEncodingLabel = cur.telemetry.outputBitDepthLabel,
            volume = cur.volume,
            playbackSpeed = cur.playbackSpeed,
            outputDevice = outDev,
            androidMixerRateHz = nativeSr
        )
        _state.update {
            it.copy(
                telemetry = it.telemetry.copy(
                    outputDeviceName = outDev?.productName ?: "System Default",
                    outputRouteType = outDev?.type ?: OutputRouteType.SPEAKER,
                    dspActive = effectiveDspActive,
                    bitPerfectReport = bp
                )
            )
        }
    }

    private fun startTelemetryTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            var decayFrames = 0
            while (isActive) {
                val st = _state.value
                if (st.isPlaying) {
                    decayFrames = 24
                    val pos: Long
                    val meters: com.example.audio.dsp.SignalMeterReading
                    when (activeBackendKind) {
                        BackendKind.PCM -> {
                            val pcmEngine = activePcmEngine
                            val queued = pcmEngine?.getQueuedFrames() ?: 0
                            val sr = pcmOutputRateHz.get().coerceAtLeast(1)
                            val written = pcmFramesWritten.get()
                            val seekBase = pcmSeekBaseFrames.get()
                            val audibleFrame = (written - queued.toLong()).coerceAtLeast(seekBase)
                            pos = (audibleFrame * 1000L) / sr
                            val synced = telemetrySyncQueue.pollAt(audibleFrame)
                            if (synced != null) {
                                meters = synced.meters
                                _spectrum.value = synced.spectrum
                                _waveform.value = synced.waveform
                            } else {
                                meters = fftAnalyzer.snapshotMeters()
                                _spectrum.value = fftAnalyzer.snapshotSpectrum()
                                _waveform.value = fftAnalyzer.snapshotWaveform()
                            }
                        }
                        BackendKind.PLATFORM -> {
                            pos = activePlatformEngine?.getCurrentPositionMs() ?: st.positionMs
                            meters = fftAnalyzer.snapshotMeters()
                            _spectrum.value = fftAnalyzer.snapshotSpectrum()
                            _waveform.value = fftAnalyzer.snapshotWaveform()
                        }
                        BackendKind.LIBVLC -> {
                            pos = activeLibVlcEngine?.getCurrentPositionMs() ?: st.positionMs
                            meters = fftAnalyzer.snapshotMeters()
                            _spectrum.value = fftAnalyzer.snapshotSpectrum()
                            _waveform.value = fftAnalyzer.snapshotWaveform()
                        }
                        else -> {
                            pos = st.positionMs
                            meters = fftAnalyzer.snapshotMeters()
                            _spectrum.value = fftAnalyzer.snapshotSpectrum()
                            _waveform.value = fftAnalyzer.snapshotWaveform()
                        }
                    }
                    val underruns = activePcmEngine?.getUnderrunCount() ?: 0
                    _state.update { cur ->
                        val dur = cur.durationMs
                        cur.copy(
                            positionMs = if (dur > 0L) pos.coerceIn(0L, dur) else pos,
                            telemetry = cur.telemetry.copy(
                                underrunCount = underruns,
                                peakLeftDb = meters.peakLeftDb,
                                peakRightDb = meters.peakRightDb,
                                rmsLeftDb = meters.rmsLeftDb,
                                rmsRightDb = meters.rmsRightDb,
                                clippedSamples = meters.clippedSamples
                            )
                        )
                    }
                    delay(16)
                } else if (decayFrames > 0) {
                    decayFrames--
                    fftAnalyzer.decay()
                    _spectrum.value = fftAnalyzer.snapshotSpectrum()
                    _waveform.value = fftAnalyzer.snapshotWaveform()
                    delay(28)
                } else {
                    delay(150)
                }
            }
        }
    }

    fun release() {
        tickerJob?.cancel()
        sleepTimerJob?.cancel()
        outputRouter.setOnDevicesChangedListener(null)
        stopActiveBackends()
        abandonAudioFocus()
        scope.cancel()
    }

    private enum class BackendKind { NONE, PCM, PLATFORM, LIBVLC }

    private companion object {
        const val TAG = "PlaybackController"
        const val DUCK_VOLUME_MULTIPLIER = 0.25f
        const val MAX_PCM_WRITE_ERRORS = 8
    }
}
