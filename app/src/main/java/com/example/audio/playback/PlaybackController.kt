package com.example.audio.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Process
import com.example.audio.decoder.AudioDecoder
import com.example.audio.decoder.DecoderManager
import com.example.audio.decoder.MediaCodecDecoder
import com.example.audio.dsp.AudioResampler
import com.example.audio.dsp.DspProcessor
import com.example.audio.dsp.FftAnalyzer
import com.example.audio.engine.AAudioNativeEngine
import com.example.audio.engine.AudioEngine
import com.example.audio.engine.AudioEngineManager
import com.example.audio.engine.EngineOutputConfig
import com.example.audio.engine.LibVlcEngine
import com.example.audio.engine.OboeNativeEngine
import com.example.audio.engine.PlatformMediaEngine
import com.example.audio.output.OutputRouter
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
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

/**
 * Deterministic, generation-guarded multi-engine audio playback pipeline:
 * Source -> DecoderManager -> Stateful Resampler -> Thread-Safe DspProcessor -> FftAnalyzer -> AudioEngine -> OutputRouter.
 *
 * All lifecycle transitions (prepare / switch / stop / fallback) are serialized off the Main thread
 * and guarded by a monotonic [playbackGeneration] token so rapid skips or late callbacks cannot race.
 */
class PlaybackController(
    private val context: Context,
    private val repository: LibraryRepository,
    private val outputRouter: OutputRouter
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pipelineDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val decoderManager = DecoderManager()
    private val dspProcessor = DspProcessor()
    private val resampler = AudioResampler()
    val fftAnalyzer = FftAnalyzer(fftSize = 1024, bandCount = 40)

    /** Monotonic session token incremented on every track change, stop, or release. */
    private val playbackGeneration = AtomicLong(0L)

    private val platformEngine: PlatformMediaEngine = AudioEngineManager.createPlatformEngine(context).apply {
        setCallbacks(
            onComplete = {
                val gen = playbackGeneration.get()
                scope.launch { onTrackFinished(gen) }
            },
            onError = { msg ->
                val gen = playbackGeneration.get()
                scope.launch { handlePlaybackError(msg, gen) }
            },
            onStatusChanged = { status, detail, error ->
                AudioEngineManager.updateEngineStatus(AudioEngineId.PLATFORM_MEDIA, status, detail, error)
                if (usingPlatformEngine) {
                    _state.update { st ->
                        st.copy(telemetry = st.telemetry.copy(engineRuntimeStatus = status))
                    }
                }
            }
        )
    }

    private val libVlcEngine: LibVlcEngine = AudioEngineManager.createLibVlcEngine(context).apply {
        setCallbacks(
            onComplete = {
                val gen = playbackGeneration.get()
                scope.launch { onTrackFinished(gen) }
            },
            onError = { msg ->
                val gen = playbackGeneration.get()
                scope.launch { handlePlaybackError(msg, gen) }
            },
            onStatusChanged = { status, detail, error ->
                AudioEngineManager.updateEngineStatus(AudioEngineId.LIBVLC_BACKEND, status, detail, error)
                if (usingLibVlcEngine) {
                    _state.update { st ->
                        st.copy(telemetry = st.telemetry.copy(engineRuntimeStatus = status))
                    }
                }
            }
        )
    }

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _spectrum = MutableStateFlow(FloatArray(40))
    val spectrum: StateFlow<FloatArray> = _spectrum.asStateFlow()

    private val _waveform = MutableStateFlow(FloatArray(128))
    val waveform: StateFlow<FloatArray> = _waveform.asStateFlow()

    @Volatile
    private var settings = UserSettings()

    @Volatile
    private var activeThread: Thread? = null

    @Volatile
    private var activeStopSignal: AtomicBoolean? = null
    private val pausedFlag = AtomicBoolean(false)
    private val seekTargetMs = AtomicLong(-1L)

    @Volatile
    private var currentPcmEngine: AudioEngine? = null

    @Volatile
    private var usingPlatformEngine = false

    @Volatile
    private var usingLibVlcEngine = false

    @Volatile
    private var resumeOnFocusGain = false

    @Volatile
    private var interruptedBySystem = false

    @Volatile
    private var pausedByUser = false

    @Volatile
    private var isDucked = false

    @Volatile
    private var hasAudioFocus = false

    private var focusRequest: AudioFocusRequest? = null
    private var meterTickerJob: Job? = null
    private var sleepTimerJob: Job? = null

    @Volatile
    private var onPlaybackStateChanged: ((PlaybackState) -> Unit)? = null

    fun setServiceCallback(callback: (PlaybackState) -> Unit) {
        onPlaybackStateChanged = callback
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                val shouldAutoResume = (_state.value.isPlaying || _state.value.isPreparing || resumeOnFocusGain) && !pausedByUser
                resumeOnFocusGain = shouldAutoResume
                interruptedBySystem = shouldAutoResume
                hasAudioFocus = false
                isDucked = false
                if (_state.value.isPlaying || _state.value.isPreparing) pause(abandonFocus = false)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                val shouldAutoResume = (_state.value.isPlaying || _state.value.isPreparing || resumeOnFocusGain) && !pausedByUser
                resumeOnFocusGain = shouldAutoResume
                interruptedBySystem = shouldAutoResume
                hasAudioFocus = false
                isDucked = false
                if (_state.value.isPlaying || _state.value.isPreparing) pause(abandonFocus = false)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                isDucked = true
                applyOutputVolume(_state.value.volume * 0.25f)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                if (isDucked) {
                    isDucked = false
                    applyOutputVolume(_state.value.volume)
                }
                if (resumeOnFocusGain && !pausedByUser && !_state.value.isPlaying) {
                    resumeOnFocusGain = false
                    interruptedBySystem = false
                    resume()
                }
            }
        }
    }

    init {
        AudioEngineManager.detectAllEngines(context)
        outputRouter.setOnDevicesChangedListener {
            scope.launch {
                val raw = outputRouter.getRawDevice(settings.preferredOutputDeviceId)
                currentPcmEngine?.setPreferredDevice(raw)
                platformEngine.setPreferredDevice(raw)
                refreshBitPerfectReport()
            }
        }
        startTelemetryTicker()
    }

    fun applySettings(newSettings: UserSettings) {
        val old = settings
        settings = newSettings
        dspProcessor.configure(newSettings.dsp, max(8000, _state.value.telemetry.internalSampleRateHz))

        if (newSettings.bitPerfectMode && _state.value.volume < 1.0f) {
            setVolume(1.0f)
        }

        if (old.preferredOutputDeviceId != newSettings.preferredOutputDeviceId) {
            val raw = outputRouter.getRawDevice(newSettings.preferredOutputDeviceId)
            currentPcmEngine?.setPreferredDevice(raw)
            platformEngine.setPreferredDevice(raw)
            refreshBitPerfectReport()
        }

        // Hot-switch engine/resampler/bit-depth asynchronously off the Main thread
        val engineChanged = old.preferredEngine != newSettings.preferredEngine ||
            old.bitDepthEncoding != newSettings.bitDepthEncoding ||
            old.resamplerMethod != newSettings.resamplerMethod ||
            old.targetSampleRateHz != newSettings.targetSampleRateHz ||
            old.preferredDecoder != newSettings.preferredDecoder

        val st = _state.value
        if (engineChanged && st.currentTrack != null && st.isPlaying) {
            schedulePlayTrack(st.currentTrack, st.positionMs)
        } else {
            refreshBitPerfectReport()
        }
    }

    fun playQueue(tracks: List<AudioTrackItem>, startIndex: Int) {
        if (tracks.isEmpty()) return
        val idx = startIndex.coerceIn(0, tracks.lastIndex)
        val track = tracks[idx]
        _state.update {
            it.copy(
                queue = tracks,
                currentIndex = idx,
                currentTrack = track,
                isPreparing = true,
                isPlaying = false,
                positionMs = 0L,
                durationMs = track.durationMs,
                lastError = null
            )
        }
        schedulePlayTrack(track, 0L)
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
        _state.update { it.copy(lastError = null) }
        schedulePlayTrack(track, st.positionMs)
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
            val q = st.queue + track
            st.copy(queue = q, statusMessage = "Added \"${track.title}\" to queue")
        }
    }

    fun removeFromQueue(index: Int) {
        _state.update { st ->
            if (index !in st.queue.indices || index == st.currentIndex) return@update st
            val q = st.queue.toMutableList().apply { removeAt(index) }
            val newIdx = if (index < st.currentIndex) st.currentIndex - 1 else st.currentIndex
            st.copy(queue = q, currentIndex = newIdx)
        }
    }

    fun togglePlayPause() {
        val st = _state.value
        if (st.currentTrack == null) return
        if (st.isPlaying) {
            pausedByUser = true
            resumeOnFocusGain = false
            interruptedBySystem = false
            pause(abandonFocus = false)
        } else {
            resume()
        }
    }

    fun pause() {
        pausedByUser = true
        resumeOnFocusGain = false
        interruptedBySystem = false
        pause(abandonFocus = false)
    }

    private fun pause(abandonFocus: Boolean) {
        pausedFlag.set(true)
        when {
            usingPlatformEngine -> platformEngine.pause()
            usingLibVlcEngine -> libVlcEngine.pause()
            else -> currentPcmEngine?.pause()
        }
        if (abandonFocus) abandonAudioFocus()
        _state.update { it.copy(isPlaying = false, isPreparing = false, statusMessage = "Paused") }
        notifyService()
    }

    fun onAppResumed() {
        if (!interruptedBySystem || pausedByUser) return
        val st = _state.value
        if (st.isPlaying || st.isPreparing || st.currentTrack == null) return
        // Silently skip if another app/call still holds audio focus; keep flag set for next focus gain / return
        if (!requestAudioFocus()) return
        interruptedBySystem = false
        resumeOnFocusGain = false
        resumeWithFocusAlreadyHeld(st)
    }

    fun resume() {
        val st = _state.value
        if (st.currentTrack == null) return
        pausedByUser = false
        if (!requestAudioFocus()) {
            handlePlaybackError("Audio focus unavailable", playbackGeneration.get())
            return
        }
        resumeOnFocusGain = false
        interruptedBySystem = false
        resumeWithFocusAlreadyHeld(st)
    }

    private fun resumeWithFocusAlreadyHeld(st: PlaybackState) {
        val track = st.currentTrack ?: return
        if (activeThread == null && !usingPlatformEngine && !usingLibVlcEngine) {
            schedulePlayTrack(track, st.positionMs)
            return
        }
        pausedFlag.set(false)
        when {
            usingPlatformEngine -> {
                platformEngine.resume()
                AudioEngineManager.updateEngineStatus(AudioEngineId.PLATFORM_MEDIA, EngineRuntimeStatus.ACTIVE, "Playing via Android MediaPlayer")
            }
            usingLibVlcEngine -> {
                libVlcEngine.resume()
                AudioEngineManager.updateEngineStatus(AudioEngineId.LIBVLC_BACKEND, EngineRuntimeStatus.ACTIVE, "Playing via libVLC")
            }
            else -> {
                currentPcmEngine?.let { eng ->
                    eng.play()
                    AudioEngineManager.updateEngineStatus(eng.id, EngineRuntimeStatus.ACTIVE, "Playing PCM stream")
                }
            }
        }
        _state.update {
            it.copy(
                isPlaying = true,
                lastError = null,
                statusMessage = "Playing",
                telemetry = it.telemetry.copy(engineRuntimeStatus = EngineRuntimeStatus.ACTIVE)
            )
        }
        notifyService()
    }

    fun stop() {
        val gen = playbackGeneration.incrementAndGet()
        pausedByUser = true
        resumeOnFocusGain = false
        interruptedBySystem = false
        isDucked = false
        val prevEngine = _state.value.telemetry.activeEngine
        fftAnalyzer.reset()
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
        abandonAudioFocus()
        notifyService()

        scope.launch(pipelineDispatcher) {
            if (playbackGeneration.get() != gen) return@launch
            stopActivePipelinesLocked()
            AudioEngineManager.updateEngineStatus(prevEngine, EngineRuntimeStatus.AVAILABLE, "Stopped — ready")
            AudioEngineManager.updateEngineStatus(AudioEngineId.PLATFORM_MEDIA, EngineRuntimeStatus.AVAILABLE, "Stopped — ready")
            AudioEngineManager.updateEngineStatus(AudioEngineId.LIBVLC_BACKEND, EngineRuntimeStatus.AVAILABLE, "Stopped — ready")
        }
    }

    fun seekTo(ms: Long) {
        val clamped = ms.coerceIn(0L, max(0L, _state.value.durationMs))
        when {
            usingPlatformEngine -> platformEngine.seekTo(clamped)
            usingLibVlcEngine -> libVlcEngine.seekTo(clamped)
            else -> seekTargetMs.set(clamped)
        }
        fftAnalyzer.reset()
        _spectrum.value = FloatArray(40)
        _waveform.value = FloatArray(128)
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
        notifyService()
    }

    fun skipNext() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        val nextIdx = if (st.shuffleEnabled && st.queue.size > 1) {
            st.queue.indices.filter { it != st.currentIndex }.random()
        } else {
            (st.currentIndex + 1) % st.queue.size
        }
        val track = st.queue[nextIdx]
        _state.update {
            it.copy(
                currentIndex = nextIdx,
                currentTrack = track,
                isPreparing = true,
                positionMs = 0L,
                durationMs = track.durationMs,
                lastError = null
            )
        }
        schedulePlayTrack(track, 0L)
    }

    fun skipPrevious() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        if (st.positionMs > 3000L) {
            seekTo(0L)
            return
        }
        val prevIdx = if (st.currentIndex - 1 < 0) st.queue.lastIndex else st.currentIndex - 1
        val track = st.queue[prevIdx]
        _state.update {
            it.copy(
                currentIndex = prevIdx,
                currentTrack = track,
                isPreparing = true,
                positionMs = 0L,
                durationMs = track.durationMs,
                lastError = null
            )
        }
        schedulePlayTrack(track, 0L)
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
        val prev = _state.value.volume
        val v = if (settings.bitPerfectMode) 1.0f else vol.coerceIn(0f, 1f)
        val effective = if (isDucked) v * 0.25f else v
        applyOutputVolume(effective)
        _state.update { it.copy(volume = v) }
        // Only recompute bit-perfect audit when crossing the unity-gain boundary (keeps slider scrubbing jank-free)
        if ((prev >= 0.999f) != (v >= 0.999f)) {
            refreshBitPerfectReport()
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

    private fun applyOutputVolume(vol: Float) {
        val safeVol = vol.coerceIn(0f, 1f)
        currentPcmEngine?.setVolume(safeVol)
        platformEngine.setVolume(safeVol)
        libVlcEngine.setVolume(safeVol)
    }

    fun setPlaybackSpeed(speed: Float) {
        val sp = speed.coerceIn(0.5f, 2.0f)
        _state.update { it.copy(playbackSpeed = sp) }
        when {
            usingPlatformEngine -> platformEngine.setSpeed(sp)
            usingLibVlcEngine -> libVlcEngine.setSpeed(sp)
        }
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
            pause(abandonFocus = true)
        }
    }

    fun triggerEngineResync() {
        val st = _state.value
        val tr = st.currentTrack ?: return
        schedulePlayTrack(tr, st.positionMs)
    }

    /**
     * Immediately bumps [playbackGeneration] to cancel stale callbacks/threads and dispatches
     * teardown + start onto the single-threaded [pipelineDispatcher] off the Main thread.
     */
    private fun schedulePlayTrack(track: AudioTrackItem, startPositionMs: Long) {
        val gen = playbackGeneration.incrementAndGet()
        pausedByUser = false
        resumeOnFocusGain = false
        interruptedBySystem = false
        // Signal any running PCM thread to abort immediately before the queued switch runs
        activeStopSignal?.set(true)
        scope.launch(pipelineDispatcher) {
            if (playbackGeneration.get() != gen) return@launch
            playTrackLocked(gen, track, startPositionMs.coerceAtLeast(0L))
        }
    }

    private fun playTrackLocked(gen: Long, track: AudioTrackItem, startPositionMs: Long) {
        stopActivePipelinesLocked()
        if (playbackGeneration.get() != gen) return

        if (!requestAudioFocus()) {
            handlePlaybackError("Audio focus unavailable", gen)
            return
        }

        val currentSettings = settings
        val ext = track.fileName.substringAfterLast('.', "")
        val chain = AudioEngineManager.buildFallbackChain(
            preferred = currentSettings.preferredEngine,
            fileExtension = ext,
            isTestSignal = track.isTestSignal,
            speed = _state.value.playbackSpeed
        )
        launchEngineFromChain(
            gen = gen,
            track = track,
            startPositionMs = startPositionMs,
            chain = chain,
            currentSettings = currentSettings,
            fallbackReason = null
        )
    }

    private fun launchEngineFromChain(
        gen: Long,
        track: AudioTrackItem,
        startPositionMs: Long,
        chain: List<AudioEngineId>,
        currentSettings: UserSettings,
        fallbackReason: String?
    ) {
        if (playbackGeneration.get() != gen) return

        val resolvedEngineId = chain.firstOrNull() ?: run {
            handlePlaybackError(fallbackReason ?: "No compatible audio engine available", gen)
            return
        }
        val remaining = chain.drop(1)

        AudioEngineManager.updateEngineStatus(
            resolvedEngineId,
            EngineRuntimeStatus.INITIALIZING,
            "Initializing ${resolvedEngineId.displayName}…"
        )

        _state.update {
            it.copy(
                currentTrack = track,
                isPreparing = true,
                isPlaying = false,
                positionMs = startPositionMs,
                durationMs = track.durationMs,
                lastError = null,
                statusMessage = if (fallbackReason != null) {
                    "Fallback → ${resolvedEngineId.shortName}…"
                } else {
                    "Initializing ${resolvedEngineId.shortName}…"
                },
                telemetry = it.telemetry.copy(
                    activeEngine = resolvedEngineId,
                    engineRuntimeStatus = EngineRuntimeStatus.INITIALIZING
                )
            )
        }
        notifyService()

        when (resolvedEngineId) {
            AudioEngineId.PLATFORM_MEDIA -> startPlatformPipeline(gen, track, startPositionMs, currentSettings, remaining, fallbackReason)
            AudioEngineId.LIBVLC_BACKEND -> startLibVlcPipeline(gen, track, startPositionMs, currentSettings, remaining, fallbackReason)
            else -> startPcmPipeline(gen, track, startPositionMs, resolvedEngineId, currentSettings, remaining, fallbackReason)
        }
    }

    private fun startPlatformPipeline(
        gen: Long,
        track: AudioTrackItem,
        startPosMs: Long,
        s: UserSettings,
        remainingFallbacks: List<AudioEngineId>,
        fallbackReason: String?
    ) {
        if (playbackGeneration.get() != gen) return
        runCatching {
            usingPlatformEngine = true
            usingLibVlcEngine = false
            val rawDev = outputRouter.getRawDevice(s.preferredOutputDeviceId)
            val vol = if (isDucked) _state.value.volume * 0.25f else _state.value.volume
            platformEngine.prepareAndPlay(
                uriString = track.uriString,
                preferredDevice = rawDev,
                volume = vol,
                speed = _state.value.playbackSpeed
            )
            if (playbackGeneration.get() != gen) {
                platformEngine.stop()
                return
            }
            if (startPosMs > 0L) platformEngine.seekTo(startPosMs)
            val outDev = outputRouter.resolveActiveDevice(s.preferredOutputDeviceId)
            val dur = platformEngine.getDurationMs().takeIf { it > 0L } ?: track.durationMs
            val bp = AudioEngineManager.evaluateBitPerfect(
                bitPerfectModeEnabled = s.bitPerfectMode,
                activeEngine = AudioEngineId.PLATFORM_MEDIA,
                isDsdSource = track.isDsd,
                dspProcessingActive = false,
                resamplerMethod = ResamplerMethod.NONE,
                sourceSampleRateHz = track.sampleRateHz,
                outputSampleRateHz = outputRouter.getNativeSampleRateHz(),
                sourceBitDepth = track.bitDepth,
                outputEncodingLabel = "Platform Managed",
                volume = _state.value.volume,
                playbackSpeed = _state.value.playbackSpeed,
                outputDevice = outDev,
                androidMixerRateHz = outputRouter.getNativeSampleRateHz()
            )
            AudioEngineManager.updateEngineStatus(
                AudioEngineId.PLATFORM_MEDIA,
                EngineRuntimeStatus.ACTIVE,
                "Playing ${track.fileName.ifBlank { track.title }}"
            )
            _state.update {
                it.copy(
                    isPreparing = false,
                    isPlaying = true,
                    durationMs = dur,
                    lastError = null,
                    statusMessage = if (fallbackReason != null) {
                        "Playing (Platform MediaPlayer · fallback)"
                    } else {
                        "Playing (Platform MediaPlayer)"
                    },
                    telemetry = PlaybackTelemetry(
                        activeEngine = AudioEngineId.PLATFORM_MEDIA,
                        engineRuntimeStatus = EngineRuntimeStatus.ACTIVE,
                        activeDecoder = AudioDecoderId.ANDROID_MEDIACODEC,
                        decoderImplementationName = "Android MediaPlayer",
                        sourceSampleRateHz = track.sampleRateHz,
                        sourceBitDepth = track.bitDepth,
                        sourceChannels = track.channels,
                        internalSampleRateHz = track.sampleRateHz,
                        outputSampleRateHz = outputRouter.getNativeSampleRateHz(),
                        outputBitDepthLabel = "Platform Managed",
                        outputChannels = track.channels,
                        outputDeviceName = outDev?.productName ?: "System Default",
                        outputRouteType = outDev?.type ?: OutputRouteType.SPEAKER,
                        dsdOutputModeLabel = "—",
                        resamplerActive = false,
                        dspActive = false,
                        bitPerfectReport = bp
                    )
                )
            }
            scope.launch {
                repository.recordPlayback(track, AudioEngineId.PLATFORM_MEDIA.shortName, "MEDIA")
                repository.logDiagnostic("ENGINE", "INFO", "Started PlatformMediaEngine for ${track.title}")
            }
            notifyService()
        }.onFailure { e ->
            if (playbackGeneration.get() != gen) return
            usingPlatformEngine = false
            val msg = e.message ?: "Failed to play with Platform MediaPlayer"
            AudioEngineManager.updateEngineStatus(AudioEngineId.PLATFORM_MEDIA, EngineRuntimeStatus.ERROR, msg, msg)
            if (s.autoDecoderFallback && remainingFallbacks.isNotEmpty()) {
                scope.launch {
                    repository.logDiagnostic(
                        "FALLBACK",
                        "WARN",
                        "MEDIA failed ($msg); falling back to ${remainingFallbacks.first().shortName}"
                    )
                }
                launchEngineFromChain(gen, track, startPosMs, remainingFallbacks, s, msg)
            } else {
                handlePlaybackError(msg, gen)
            }
        }
    }

    private fun startLibVlcPipeline(
        gen: Long,
        track: AudioTrackItem,
        startPosMs: Long,
        s: UserSettings,
        remainingFallbacks: List<AudioEngineId>,
        fallbackReason: String?
    ) {
        if (playbackGeneration.get() != gen) return
        runCatching {
            usingPlatformEngine = false
            usingLibVlcEngine = true
            val vol = if (isDucked) _state.value.volume * 0.25f else _state.value.volume
            libVlcEngine.prepareAndPlay(
                uriString = track.uriString,
                volume = vol,
                speed = _state.value.playbackSpeed,
                startPositionMs = startPosMs
            )
            if (playbackGeneration.get() != gen) {
                libVlcEngine.stop()
                return
            }
            val outDev = outputRouter.resolveActiveDevice(s.preferredOutputDeviceId)
            val dur = libVlcEngine.getDurationMs().takeIf { it > 0L } ?: track.durationMs
            val bp = AudioEngineManager.evaluateBitPerfect(
                bitPerfectModeEnabled = s.bitPerfectMode,
                activeEngine = AudioEngineId.LIBVLC_BACKEND,
                isDsdSource = track.isDsd,
                dspProcessingActive = false,
                resamplerMethod = ResamplerMethod.NONE,
                sourceSampleRateHz = track.sampleRateHz,
                outputSampleRateHz = outputRouter.getNativeSampleRateHz(),
                sourceBitDepth = track.bitDepth,
                outputEncodingLabel = "libVLC Managed",
                volume = _state.value.volume,
                playbackSpeed = _state.value.playbackSpeed,
                outputDevice = outDev,
                androidMixerRateHz = outputRouter.getNativeSampleRateHz()
            )
            AudioEngineManager.updateEngineStatus(
                AudioEngineId.LIBVLC_BACKEND,
                EngineRuntimeStatus.ACTIVE,
                "Playing ${track.fileName.ifBlank { track.title }} via libVLC"
            )
            _state.update {
                it.copy(
                    isPreparing = false,
                    isPlaying = true,
                    durationMs = dur,
                    lastError = null,
                    statusMessage = if (fallbackReason != null) {
                        "Playing (libVLC · fallback)"
                    } else {
                        "Playing (libVLC)"
                    },
                    telemetry = PlaybackTelemetry(
                        activeEngine = AudioEngineId.LIBVLC_BACKEND,
                        engineRuntimeStatus = EngineRuntimeStatus.ACTIVE,
                        activeDecoder = AudioDecoderId.AUTO,
                        decoderImplementationName = "VideoLAN libVLC (LGPL v2.1)",
                        sourceSampleRateHz = track.sampleRateHz,
                        sourceBitDepth = track.bitDepth,
                        sourceChannels = track.channels,
                        internalSampleRateHz = track.sampleRateHz,
                        outputSampleRateHz = outputRouter.getNativeSampleRateHz(),
                        outputBitDepthLabel = "libVLC Managed",
                        outputChannels = track.channels,
                        outputDeviceName = outDev?.productName ?: "System Default",
                        outputRouteType = outDev?.type ?: OutputRouteType.SPEAKER,
                        dsdOutputModeLabel = "—",
                        resamplerActive = false,
                        dspActive = false,
                        bitPerfectReport = bp
                    )
                )
            }
            scope.launch {
                repository.recordPlayback(track, AudioEngineId.LIBVLC_BACKEND.shortName, "VLC")
                repository.logDiagnostic("ENGINE", "INFO", "Started LibVlcEngine for ${track.title}")
            }
            notifyService()
        }.onFailure { e ->
            if (playbackGeneration.get() != gen) return
            usingLibVlcEngine = false
            val msg = e.message ?: "Failed to play with libVLC"
            AudioEngineManager.updateEngineStatus(AudioEngineId.LIBVLC_BACKEND, EngineRuntimeStatus.ERROR, msg, msg)
            if (s.autoDecoderFallback && remainingFallbacks.isNotEmpty()) {
                scope.launch {
                    repository.logDiagnostic(
                        "FALLBACK",
                        "WARN",
                        "VLC failed ($msg); falling back to ${remainingFallbacks.first().shortName}"
                    )
                }
                launchEngineFromChain(gen, track, startPosMs, remainingFallbacks, s, msg)
            } else {
                handlePlaybackError(msg, gen)
            }
        }
    }

    private fun startPcmPipeline(
        gen: Long,
        track: AudioTrackItem,
        startPosMs: Long,
        engineId: AudioEngineId,
        s: UserSettings,
        remainingFallbacks: List<AudioEngineId>,
        fallbackReason: String?
    ) {
        usingPlatformEngine = false
        usingLibVlcEngine = false
        val localStop = AtomicBoolean(false)
        activeStopSignal = localStop
        pausedFlag.set(false)
        // Clear pending seek so we never double-seek right after initial decoder.seekTo(startPosMs)
        seekTargetMs.set(-1L)

        val thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            var decoder: AudioDecoder? = null
            var engine: AudioEngine? = null
            var lastKnownPosMs = startPosMs

            fun isCancelled(): Boolean = localStop.get() || playbackGeneration.get() != gen

            try {
                if (isCancelled()) return@Thread

                val effectivePreferredDecoder = if (
                    engineId == AudioEngineId.FFMPEG_CUSTOM &&
                    s.preferredDecoder == AudioDecoderId.AUTO
                ) {
                    AudioDecoderId.FFMPEG_DECODER
                } else {
                    s.preferredDecoder
                }
                val opened = decoderManager.openTrack(
                    context = context,
                    track = track,
                    preferred = effectivePreferredDecoder,
                    allowFallback = s.autoDecoderFallback
                )
                decoder = opened.decoder
                val info = opened.formatInfo
                if (isCancelled()) return@Thread

                opened.fallbackNote?.let { note ->
                    scope.launch { repository.logDiagnostic("DECODER", "WARN", note) }
                }

                var sourceRateHz = info.sampleRateHz.coerceIn(8000, 384000)
                val requestedRate = when {
                    s.bitPerfectMode -> sourceRateHz
                    s.resamplerMethod != ResamplerMethod.NONE && s.targetSampleRateHz > 0 -> s.targetSampleRateHz
                    else -> sourceRateHz
                }.coerceIn(8000, 384000)

                engine = AudioEngineManager.createPcmEngine(engineId)
                if (isCancelled()) return@Thread
                currentPcmEngine = engine

                val rawDev = outputRouter.getRawDevice(s.preferredOutputDeviceId)
                val caps = engine.configureOutput(
                    EngineOutputConfig(
                        sampleRateHz = requestedRate,
                        channels = 2,
                        preferredBitDepth = s.bitDepthEncoding,
                        sourceBitDepth = info.bitDepth,
                        preferredDevice = rawDev,
                        lowLatency = engineId == AudioEngineId.AUDIOTRACK_LOW_LATENCY
                    )
                )
                if (isCancelled()) return@Thread

                // Always drive DSP, Resampler, and playback clock at the ACTUAL negotiated HAL rate
                // so a fallback (e.g., 96kHz -> 48kHz) never plays at wrong pitch or speed.
                val outputRateHz = caps.sampleRateHz.coerceIn(8000, 384000)
                var effectiveResampler = when {
                    sourceRateHz == outputRateHz -> ResamplerMethod.NONE
                    s.resamplerMethod != ResamplerMethod.NONE -> s.resamplerMethod
                    else -> ResamplerMethod.CUBIC_HERMITE
                }

                val targetVol = if (s.bitPerfectMode) 1.0f else _state.value.volume
                engine.setVolume(if (isDucked) targetVol * 0.25f else targetVol)
                dspProcessor.configure(s.dsp, outputRateHz)
                dspProcessor.resetState()
                resampler.reset()
                fftAnalyzer.reset()

                if (startPosMs > 0L) {
                    decoder.seekTo(startPosMs)
                }
                if (isCancelled()) return@Thread
                engine.play()

                val outDev = outputRouter.resolveActiveDevice(s.preferredOutputDeviceId)
                val mixerRate = outputRouter.getNativeSampleRateHz()
                val bpReport = AudioEngineManager.evaluateBitPerfect(
                    bitPerfectModeEnabled = s.bitPerfectMode,
                    activeEngine = engineId,
                    isDsdSource = info.isDsd,
                    dspProcessingActive = !s.bitPerfectMode && s.dsp.hasActiveProcessing,
                    resamplerMethod = effectiveResampler,
                    sourceSampleRateHz = sourceRateHz,
                    outputSampleRateHz = outputRateHz,
                    sourceBitDepth = info.bitDepth,
                    outputEncodingLabel = caps.actualEncodingLabel,
                    volume = _state.value.volume,
                    playbackSpeed = _state.value.playbackSpeed,
                    outputDevice = outDev,
                    androidMixerRateHz = mixerRate
                )

                val activeDetail = when (engine) {
                    is OboeNativeEngine -> engine.getBackendDetail()
                    is AAudioNativeEngine -> engine.getBackendDetail()
                    else -> "${engineId.shortName} · ${caps.actualEncodingLabel} · ${outputRateHz}Hz"
                }
                AudioEngineManager.updateEngineStatus(engineId, EngineRuntimeStatus.ACTIVE, activeDetail)

                if (isCancelled()) return@Thread
                _state.update {
                    it.copy(
                        isPreparing = false,
                        isPlaying = true,
                        durationMs = info.durationMs,
                        lastError = null,
                        statusMessage = if (fallbackReason != null) {
                            "Playing · ${engineId.shortName} (fallback) + ${info.decoderId.shortName}"
                        } else {
                            "Playing · ${engineId.shortName} + ${info.decoderId.shortName}"
                        },
                        telemetry = PlaybackTelemetry(
                            activeEngine = engineId,
                            engineRuntimeStatus = EngineRuntimeStatus.ACTIVE,
                            activeDecoder = info.decoderId,
                            decoderImplementationName = info.implementationName,
                            sourceSampleRateHz = sourceRateHz,
                            sourceBitDepth = info.bitDepth,
                            sourceChannels = info.channels,
                            internalSampleRateHz = outputRateHz,
                            outputSampleRateHz = outputRateHz,
                            outputBitDepthLabel = caps.actualEncodingLabel,
                            outputChannels = 2,
                            outputDeviceName = outDev?.productName ?: "System Default",
                            outputRouteType = outDev?.type ?: OutputRouteType.SPEAKER,
                            dsdOutputModeLabel = info.dsdOutputModeLabel,
                            resamplerActive = effectiveResampler != ResamplerMethod.NONE,
                            resamplerMethod = effectiveResampler,
                            dspActive = !s.bitPerfectMode && s.dsp.hasActiveProcessing,
                            bufferFrames = caps.bufferFrames,
                            bufferFillPercent = 100,
                            latencyEstimateMs = caps.latencyEstimateMs,
                            bitPerfectReport = bpReport
                        )
                    )
                }

                scope.launch {
                    repository.recordPlayback(track, engineId.shortName, info.decoderId.shortName)
                    val resampleTag = if (sourceRateHz != outputRateHz) " → ${outputRateHz}Hz (${effectiveResampler.qualityTag})" else ""
                    repository.logDiagnostic(
                        "PIPELINE",
                        "INFO",
                        "${track.title}: ${info.codec} ${sourceRateHz}Hz/${info.bitDepth}b → ${info.decoderId.shortName} → ${engineId.shortName} (${caps.actualEncodingLabel})$resampleTag"
                    )
                }
                notifyService()

                val chunkFrames = if (engineId == AudioEngineId.AUDIOTRACK_LOW_LATENCY) 512 else 1024
                val readBuf = FloatArray(chunkFrames * 2)
                var playedFrames = (startPosMs * outputRateHz) / 1000L
                var lastUiUpdate = 0L
                var consecutiveWriteErrors = 0

                while (!isCancelled()) {
                    val seekReq = seekTargetMs.getAndSet(-1L)
                    if (seekReq >= 0L) {
                        decoder.seekTo(seekReq)
                        resampler.reset()
                        fftAnalyzer.reset()
                        engine.flush()
                        playedFrames = (seekReq * outputRateHz) / 1000L
                        lastKnownPosMs = seekReq
                        consecutiveWriteErrors = 0
                    }

                    if (pausedFlag.get()) {
                        Thread.sleep(24)
                        consecutiveWriteErrors = 0
                        continue
                    }

                    val framesRead = decoder.readFrames(readBuf, chunkFrames)
                    if (framesRead < 0) {
                        if (!isCancelled()) {
                            scope.launch { onTrackFinished(gen) }
                        }
                        break
                    }
                    if (framesRead == 0) {
                        Thread.sleep(5)
                        continue
                    }

                    // Detect mid-stream MediaCodec INFO_OUTPUT_FORMAT_CHANGED sample rate updates
                    if (decoder is MediaCodecDecoder) {
                        val liveSrcRate = decoder.currentSampleRateHz
                        if (liveSrcRate in 8000..384000 && liveSrcRate != sourceRateHz) {
                            sourceRateHz = liveSrcRate
                            effectiveResampler = when {
                                sourceRateHz == outputRateHz -> ResamplerMethod.NONE
                                settings.resamplerMethod != ResamplerMethod.NONE -> settings.resamplerMethod
                                else -> ResamplerMethod.CUBIC_HERMITE
                            }
                            resampler.reset()
                            _state.update { st ->
                                st.copy(
                                    telemetry = st.telemetry.copy(
                                        sourceSampleRateHz = sourceRateHz,
                                        resamplerActive = effectiveResampler != ResamplerMethod.NONE,
                                        resamplerMethod = effectiveResampler
                                    )
                                )
                            }
                        }
                    }

                    val liveSettings = settings
                    val (pcmBuf, pcmFrames) = if (effectiveResampler != ResamplerMethod.NONE) {
                        resampler.resample(readBuf, framesRead, sourceRateHz, outputRateHz, effectiveResampler)
                    } else {
                        readBuf to framesRead
                    }
                    if (pcmFrames <= 0) continue

                    val meters = dspProcessor.process(
                        stereoBuffer = pcmBuf,
                        frameCount = pcmFrames,
                        trackReplayGainDb = track.replayGainDb,
                        bitPerfectBypass = liveSettings.bitPerfectMode
                    )

                    fftAnalyzer.pushStereo(pcmBuf, pcmFrames, meters)
                    val written = engine.writeStereoFloat(pcmBuf, pcmFrames)
                    if (written < 0) {
                        if (!isCancelled()) {
                            throw IllegalStateException("${engineId.shortName} write error ($written) — output disconnected")
                        }
                        break
                    }
                    if (written == 0 && !pausedFlag.get() && !isCancelled()) {
                        consecutiveWriteErrors++
                        if (consecutiveWriteErrors >= 5) {
                            throw IllegalStateException("${engineId.shortName} output stream disconnected or stalled")
                        }
                        Thread.sleep(10)
                        continue
                    }
                    consecutiveWriteErrors = 0
                    playedFrames += written

                    val now = System.currentTimeMillis()
                    if (now - lastUiUpdate > 100L) {
                        lastUiUpdate = now
                        val posMs = (playedFrames * 1000L) / outputRateHz
                        lastKnownPosMs = posMs
                        val underruns = engine.getUnderrunCount()
                        _state.update { st ->
                            val clampedPos = if (st.durationMs > 0L) posMs.coerceIn(0L, st.durationMs) else posMs.coerceAtLeast(0L)
                            st.copy(
                                positionMs = clampedPos,
                                telemetry = st.telemetry.copy(
                                    underrunCount = underruns,
                                    dspActive = !liveSettings.bitPerfectMode && liveSettings.dsp.hasActiveProcessing
                                )
                            )
                        }
                    }
                }
            } catch (_: InterruptedException) {
                // Clean cancellation during track switch / stop
            } catch (t: Throwable) {
                if (!isCancelled()) {
                    val msg = t.message ?: "Playback pipeline error"
                    AudioEngineManager.updateEngineStatus(engineId, EngineRuntimeStatus.ERROR, msg, msg)
                    val canFallback = s.autoDecoderFallback && remainingFallbacks.isNotEmpty()
                    if (canFallback) {
                        val nextEngine = remainingFallbacks.first()
                        val resumeAt = lastKnownPosMs
                        scope.launch(pipelineDispatcher) {
                            if (playbackGeneration.get() != gen) return@launch
                            repository.logDiagnostic(
                                "FALLBACK",
                                "WARN",
                                "${engineId.shortName} failed ($msg); falling back to ${nextEngine.shortName}"
                            )
                            launchEngineFromChain(gen, track, resumeAt, remainingFallbacks, s, msg)
                        }
                    } else {
                        handlePlaybackError(msg, gen)
                    }
                }
            } finally {
                // Pipeline thread owns cleanup of its own decoder and engine — prevents use-after-free
                if (currentPcmEngine === engine) currentPcmEngine = null
                runCatching { decoder?.close() }
                runCatching { engine?.release() }
                if (activeThread === Thread.currentThread()) activeThread = null
                if (activeStopSignal === localStop) activeStopSignal = null
            }
        }, "AntuAudio-Pipeline")
        activeThread = thread
        thread.start()
    }

    private fun onTrackFinished(gen: Long) {
        if (playbackGeneration.get() != gen) return
        val st = _state.value
        when {
            st.repeatMode == RepeatMode.ONE && st.currentTrack != null -> {
                schedulePlayTrack(st.currentTrack, 0L)
            }
            st.currentTrack?.isTestSignal == true -> {
                schedulePlayTrack(st.currentTrack, 0L)
            }
            st.queue.size > 1 && (st.currentIndex < st.queue.lastIndex || st.repeatMode == RepeatMode.ALL || st.shuffleEnabled) -> {
                skipNext()
            }
            else -> {
                stop()
            }
        }
    }

    private fun handlePlaybackError(message: String, gen: Long) {
        if (playbackGeneration.get() != gen) return
        scope.launch {
            repository.logDiagnostic("ERROR", "ERROR", message)
        }
        _state.update {
            it.copy(
                isPlaying = false,
                isPreparing = false,
                lastError = message,
                statusMessage = "Error: $message"
            )
        }
        notifyService()
    }

    /**
     * Stops active pipelines without unsafely releasing the PCM AudioEngine from underneath
     * a still-running pipeline thread (the thread releases its own resources in `finally`).
     * Must be invoked on [pipelineDispatcher].
     */
    private fun stopActivePipelinesLocked() {
        activeStopSignal?.set(true)
        pausedFlag.set(false)
        runCatching { currentPcmEngine?.stop() }
        val t = activeThread
        if (t != null && t !== Thread.currentThread()) {
            t.interrupt()
            runCatching { t.join(500) }
        }
        // Only fall back to direct cleanup if no pipeline thread is left running
        if (t == null || !t.isAlive) {
            activeThread = null
            activeStopSignal = null
            runCatching { currentPcmEngine?.release() }
            currentPcmEngine = null
        }
        runCatching { platformEngine.stop() }
        runCatching { libVlcEngine.stop() }
        usingPlatformEngine = false
        usingLibVlcEngine = false
    }

    private fun refreshBitPerfectReport() {
        val st = _state.value
        val tel = st.telemetry
        if (tel.sourceSampleRateHz <= 0) return
        val outDev = outputRouter.resolveActiveDevice(settings.preferredOutputDeviceId)
        val bp = AudioEngineManager.evaluateBitPerfect(
            bitPerfectModeEnabled = settings.bitPerfectMode,
            activeEngine = tel.activeEngine,
            isDsdSource = st.currentTrack?.isDsd == true,
            dspProcessingActive = !settings.bitPerfectMode && settings.dsp.hasActiveProcessing,
            resamplerMethod = tel.resamplerMethod,
            sourceSampleRateHz = tel.sourceSampleRateHz,
            outputSampleRateHz = tel.outputSampleRateHz,
            sourceBitDepth = tel.sourceBitDepth,
            outputEncodingLabel = tel.outputBitDepthLabel,
            volume = st.volume,
            playbackSpeed = st.playbackSpeed,
            outputDevice = outDev,
            androidMixerRateHz = outputRouter.getNativeSampleRateHz()
        )
        _state.update {
            it.copy(
                telemetry = it.telemetry.copy(
                    outputDeviceName = outDev?.productName ?: "System Default",
                    outputRouteType = outDev?.type ?: OutputRouteType.SPEAKER,
                    dspActive = !settings.bitPerfectMode && settings.dsp.hasActiveProcessing,
                    bitPerfectReport = bp
                )
            )
        }
    }

    /**
     * Audio-synced telemetry ticker: publishes spectrum, waveform, and stereo dB meters together
     * from the exact same latency-compensated frame at ~60 Hz during active playback, and backs
     * off to a low-power 150 ms sleep when paused/stopped.
     */
    private fun startTelemetryTicker() {
        meterTickerJob?.cancel()
        meterTickerJob = scope.launch {
            var decayFrames = 0
            while (true) {
                val st = _state.value
                if (st.isPlaying) {
                    decayFrames = 24
                    when {
                        usingPlatformEngine -> {
                            val pos = platformEngine.getCurrentPositionMs()
                            val clamped = if (st.durationMs > 0L) pos.coerceIn(0L, st.durationMs) else pos
                            fftAnalyzer.decay()
                            _spectrum.value = fftAnalyzer.snapshotSpectrum()
                            _waveform.value = fftAnalyzer.snapshotWaveform()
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
                        usingLibVlcEngine -> {
                            val pos = libVlcEngine.getCurrentPositionMs()
                            val dur = libVlcEngine.getDurationMs()
                            fftAnalyzer.decay()
                            _spectrum.value = fftAnalyzer.snapshotSpectrum()
                            _waveform.value = fftAnalyzer.snapshotWaveform()
                            _state.update { cur ->
                                val effectiveDur = if (dur > 0L) dur else cur.durationMs
                                val clamped = if (effectiveDur > 0L) pos.coerceIn(0L, effectiveDur) else pos
                                cur.copy(
                                    positionMs = clamped,
                                    durationMs = effectiveDur,
                                    telemetry = cur.telemetry.copy(
                                        peakLeftDb = -96f,
                                        peakRightDb = -96f,
                                        rmsLeftDb = -96f,
                                        rmsRightDb = -96f
                                    )
                                )
                            }
                        }
                        else -> {
                            val m = fftAnalyzer.snapshotMeters()
                            _spectrum.value = fftAnalyzer.snapshotSpectrum()
                            _waveform.value = fftAnalyzer.snapshotWaveform()
                            _state.update { cur ->
                                cur.copy(
                                    telemetry = cur.telemetry.copy(
                                        peakLeftDb = m.peakLeftDb,
                                        peakRightDb = m.peakRightDb,
                                        rmsLeftDb = m.rmsLeftDb,
                                        rmsRightDb = m.rmsRightDb,
                                        clippedSamples = m.clippedSamples
                                    )
                                )
                            }
                        }
                    }
                    delay(24)
                } else if (decayFrames > 0) {
                    decayFrames--
                    fftAnalyzer.decay()
                    _spectrum.value = fftAnalyzer.snapshotSpectrum()
                    _waveform.value = fftAnalyzer.snapshotWaveform()
                    _state.update { cur ->
                        val tel = cur.telemetry
                        val nextPl = if (tel.peakLeftDb <= -95f) -96f else (tel.peakLeftDb - 4.5f).coerceAtLeast(-96f)
                        val nextPr = if (tel.peakRightDb <= -95f) -96f else (tel.peakRightDb - 4.5f).coerceAtLeast(-96f)
                        val nextRl = if (tel.rmsLeftDb <= -95f) -96f else (tel.rmsLeftDb - 4.5f).coerceAtLeast(-96f)
                        val nextRr = if (tel.rmsRightDb <= -95f) -96f else (tel.rmsRightDb - 4.5f).coerceAtLeast(-96f)
                        if (nextPl == tel.peakLeftDb && nextPr == tel.peakRightDb &&
                            nextRl == tel.rmsLeftDb && nextRr == tel.rmsRightDb
                        ) {
                            cur
                        } else {
                            cur.copy(
                                telemetry = tel.copy(
                                    peakLeftDb = nextPl,
                                    peakRightDb = nextPr,
                                    rmsLeftDb = nextRl,
                                    rmsRightDb = nextRr
                                )
                            )
                        }
                    }
                    delay(28)
                } else {
                    delay(150)
                }
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return true
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
                .also { focusRequest = it }
            am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
        hasAudioFocus = granted
        return granted
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (!hasAudioFocus) return
        hasAudioFocus = false
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(focusListener)
            }
        }
    }

    private fun notifyService() {
        onPlaybackStateChanged?.invoke(_state.value)
    }

    fun release() {
        playbackGeneration.incrementAndGet()
        outputRouter.setOnDevicesChangedListener(null)
        meterTickerJob?.cancel()
        sleepTimerJob?.cancel()
        abandonAudioFocus()
        activeStopSignal?.set(true)
        pausedFlag.set(false)
        runCatching { currentPcmEngine?.stop() }
        val t = activeThread
        if (t != null && t !== Thread.currentThread()) {
            t.interrupt()
            runCatching { t.join(500) }
        }
        if (t == null || !t.isAlive) {
            runCatching { currentPcmEngine?.release() }
            currentPcmEngine = null
        }
        runCatching { platformEngine.release() }
        runCatching { libVlcEngine.release() }
        scope.cancel()
    }
}
