package com.example.audio.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Process
import com.example.audio.decoder.AudioDecoder
import com.example.audio.decoder.DecoderManager
import com.example.audio.dsp.AudioResampler
import com.example.audio.dsp.DspProcessor
import com.example.audio.dsp.FftAnalyzer
import com.example.audio.engine.AudioEngine
import com.example.audio.engine.AudioEngineManager
import com.example.audio.engine.EngineOutputConfig
import com.example.audio.engine.LibVlcEngine
import com.example.audio.engine.PlatformMediaEngine
import com.example.audio.output.OutputRouter
import com.example.core.model.AudioEngineId
import com.example.core.model.AudioTrackItem
import com.example.core.model.EngineRuntimeStatus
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
 * Central multi-threaded audio playback pipeline:
 * Source -> DecoderManager -> Resampler -> DspProcessor -> FftAnalyzer -> AudioEngine -> OutputRouter.
 */
class PlaybackController(
    private val context: Context,
    private val repository: LibraryRepository,
    private val outputRouter: OutputRouter
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val decoderManager = DecoderManager()
    private val dspProcessor = DspProcessor()
    private val resampler = AudioResampler()
    val fftAnalyzer = FftAnalyzer(fftSize = 1024, bandCount = 40)

    private val platformEngine: PlatformMediaEngine = AudioEngineManager.createPlatformEngine(context).apply {
        setCallbacks(
            onComplete = { scope.launch { onTrackFinished() } },
            onError = { msg -> scope.launch { handlePlaybackError(msg) } },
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
            onComplete = { scope.launch { onTrackFinished() } },
            onError = { msg -> scope.launch { handlePlaybackError(msg) } },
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

    private var activeThread: Thread? = null
    private val stopRequested = AtomicBoolean(false)
    private val pausedFlag = AtomicBoolean(false)
    private val seekTargetMs = AtomicLong(-1L)

    @Volatile
    private var currentPcmEngine: AudioEngine? = null

    @Volatile
    private var usingPlatformEngine = false

    @Volatile
    private var usingLibVlcEngine = false

    private var focusRequest: AudioFocusRequest? = null
    private var meterTickerJob: Job? = null
    private var sleepTimerJob: Job? = null

    private var onPlaybackStateChanged: ((PlaybackState) -> Unit)? = null

    fun setServiceCallback(callback: (PlaybackState) -> Unit) {
        onPlaybackStateChanged = callback
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                currentPcmEngine?.setVolume(_state.value.volume * 0.25f)
                platformEngine.setVolume(_state.value.volume * 0.25f)
                libVlcEngine.setVolume(_state.value.volume * 0.25f)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                currentPcmEngine?.setVolume(_state.value.volume)
                platformEngine.setVolume(_state.value.volume)
                libVlcEngine.setVolume(_state.value.volume)
            }
        }
    }

    init {
        AudioEngineManager.detectAllEngines(context)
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

        // Hot-switch engine/resampler/bit-depth if user changed them during playback
        val engineChanged = old.preferredEngine != newSettings.preferredEngine ||
            old.bitDepthEncoding != newSettings.bitDepthEncoding ||
            old.resamplerMethod != newSettings.resamplerMethod ||
            old.targetSampleRateHz != newSettings.targetSampleRateHz ||
            old.preferredDecoder != newSettings.preferredDecoder

        if (engineChanged && _state.value.currentTrack != null && _state.value.isPlaying) {
            val track = _state.value.currentTrack!!
            val pos = _state.value.positionMs
            playTrackInternal(track, pos)
        } else {
            refreshBitPerfectReport()
        }
    }

    fun playQueue(tracks: List<AudioTrackItem>, startIndex: Int) {
        if (tracks.isEmpty()) return
        val idx = startIndex.coerceIn(0, tracks.lastIndex)
        _state.update { it.copy(queue = tracks, currentIndex = idx, lastError = null) }
        playTrackInternal(tracks[idx], 0L)
    }

    fun playSingle(track: AudioTrackItem) {
        playQueue(listOf(track), 0)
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
        if (st.isPlaying) pause() else resume()
    }

    fun pause() {
        pausedFlag.set(true)
        when {
            usingPlatformEngine -> platformEngine.pause()
            usingLibVlcEngine -> libVlcEngine.pause()
            else -> currentPcmEngine?.pause()
        }
        _state.update { it.copy(isPlaying = false, statusMessage = "Paused") }
        notifyService()
    }

    fun resume() {
        val st = _state.value
        if (st.currentTrack == null) return
        if (!requestAudioFocus()) return
        if (activeThread == null && !usingPlatformEngine && !usingLibVlcEngine) {
            playTrackInternal(st.currentTrack, st.positionMs)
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
                statusMessage = "Playing",
                telemetry = it.telemetry.copy(engineRuntimeStatus = EngineRuntimeStatus.ACTIVE)
            )
        }
        notifyService()
    }

    fun stop() {
        val prevEngine = _state.value.telemetry.activeEngine
        when {
            usingPlatformEngine -> {
                platformEngine.stop()
                AudioEngineManager.updateEngineStatus(AudioEngineId.PLATFORM_MEDIA, EngineRuntimeStatus.AVAILABLE, "Stopped — ready")
            }
            usingLibVlcEngine -> {
                libVlcEngine.stop()
                AudioEngineManager.updateEngineStatus(AudioEngineId.LIBVLC_BACKEND, EngineRuntimeStatus.AVAILABLE, "Stopped — ready")
            }
            else -> {
                stopPipeline()
                AudioEngineManager.updateEngineStatus(prevEngine, EngineRuntimeStatus.AVAILABLE, "Stopped — ready")
            }
        }
        _state.update {
            it.copy(
                isPlaying = false,
                isPreparing = false,
                positionMs = 0L,
                statusMessage = "Stopped",
                telemetry = it.telemetry.copy(engineRuntimeStatus = EngineRuntimeStatus.AVAILABLE)
            )
        }
        notifyService()
    }

    fun seekTo(ms: Long) {
        val clamped = ms.coerceIn(0L, max(0L, _state.value.durationMs))
        when {
            usingPlatformEngine -> platformEngine.seekTo(clamped)
            usingLibVlcEngine -> libVlcEngine.seekTo(clamped)
            else -> seekTargetMs.set(clamped)
        }
        _state.update { it.copy(positionMs = clamped) }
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
        _state.update { it.copy(currentIndex = nextIdx) }
        playTrackInternal(st.queue[nextIdx], 0L)
    }

    fun skipPrevious() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        if (st.positionMs > 3000L) {
            seekTo(0L)
            return
        }
        val prevIdx = if (st.currentIndex - 1 < 0) st.queue.lastIndex else st.currentIndex - 1
        _state.update { it.copy(currentIndex = prevIdx) }
        playTrackInternal(st.queue[prevIdx], 0L)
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
        val v = if (settings.bitPerfectMode) 1.0f else vol.coerceIn(0f, 1f)
        currentPcmEngine?.setVolume(v)
        platformEngine.setVolume(v)
        libVlcEngine.setVolume(v)
        _state.update { it.copy(volume = v) }
        refreshBitPerfectReport()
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
            pause()
        }
    }

    fun triggerEngineResync() {
        val st = _state.value
        val tr = st.currentTrack ?: return
        playTrackInternal(tr, st.positionMs)
    }

    private fun playTrackInternal(track: AudioTrackItem, startPositionMs: Long) {
        stopPipeline()
        if (!requestAudioFocus()) {
            handlePlaybackError("Audio focus unavailable")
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
            track = track,
            startPositionMs = startPositionMs,
            chain = chain,
            currentSettings = currentSettings,
            fallbackReason = null
        )
    }

    private fun launchEngineFromChain(
        track: AudioTrackItem,
        startPositionMs: Long,
        chain: List<AudioEngineId>,
        currentSettings: UserSettings,
        fallbackReason: String?
    ) {
        val resolvedEngineId = chain.firstOrNull() ?: run {
            handlePlaybackError(fallbackReason ?: "No compatible audio engine available")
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
            AudioEngineId.PLATFORM_MEDIA -> startPlatformPipeline(track, startPositionMs, currentSettings, remaining, fallbackReason)
            AudioEngineId.LIBVLC_BACKEND -> startLibVlcPipeline(track, startPositionMs, currentSettings, remaining, fallbackReason)
            else -> startPcmPipeline(track, startPositionMs, resolvedEngineId, currentSettings, remaining, fallbackReason)
        }
    }

    private fun startPlatformPipeline(
        track: AudioTrackItem,
        startPosMs: Long,
        s: UserSettings,
        remainingFallbacks: List<AudioEngineId>,
        fallbackReason: String?
    ) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                usingPlatformEngine = true
                usingLibVlcEngine = false
                val rawDev = outputRouter.getRawDevice(s.preferredOutputDeviceId)
                platformEngine.prepareAndPlay(
                    uriString = track.uriString,
                    preferredDevice = rawDev,
                    volume = _state.value.volume,
                    speed = _state.value.playbackSpeed
                )
                if (startPosMs > 0) platformEngine.seekTo(startPosMs)
                val outDev = outputRouter.resolveActiveDevice(s.preferredOutputDeviceId)
                val dur = platformEngine.getDurationMs().takeIf { it > 0 } ?: track.durationMs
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
                        statusMessage = if (fallbackReason != null) {
                            "Playing (Platform MediaPlayer · fallback)"
                        } else {
                            "Playing (Platform MediaPlayer)"
                        },
                        telemetry = PlaybackTelemetry(
                            activeEngine = AudioEngineId.PLATFORM_MEDIA,
                            engineRuntimeStatus = EngineRuntimeStatus.ACTIVE,
                            activeDecoder = com.example.core.model.AudioDecoderId.ANDROID_MEDIACODEC,
                            decoderImplementationName = "Android MediaPlayer",
                            sourceSampleRateHz = track.sampleRateHz,
                            sourceBitDepth = track.bitDepth,
                            sourceChannels = track.channels,
                            internalSampleRateHz = track.sampleRateHz,
                            outputSampleRateHz = outputRouter.getNativeSampleRateHz(),
                            outputBitDepthLabel = "Platform Managed",
                            outputChannels = track.channels,
                            outputDeviceName = outDev?.productName ?: "System Default",
                            outputRouteType = outDev?.type ?: com.example.core.model.OutputRouteType.SPEAKER,
                            dsdOutputModeLabel = "—",
                            resamplerActive = false,
                            dspActive = false,
                            bitPerfectReport = bp
                        )
                    )
                }
                repository.recordPlayback(track, AudioEngineId.PLATFORM_MEDIA.shortName, "MEDIA")
                repository.logDiagnostic("ENGINE", "INFO", "Started PlatformMediaEngine for ${track.title}")
                notifyService()
            }.onFailure { e ->
                val msg = e.message ?: "Failed to play with Platform MediaPlayer"
                AudioEngineManager.updateEngineStatus(
                    AudioEngineId.PLATFORM_MEDIA,
                    EngineRuntimeStatus.ERROR,
                    msg,
                    msg
                )
                if (s.autoDecoderFallback && remainingFallbacks.isNotEmpty()) {
                    scope.launch {
                        repository.logDiagnostic(
                            "FALLBACK",
                            "WARN",
                            "MEDIA failed ($msg); falling back to ${remainingFallbacks.first().shortName}"
                        )
                    }
                    launchEngineFromChain(track, startPosMs, remainingFallbacks, s, msg)
                } else {
                    handlePlaybackError(msg)
                }
            }
        }
    }

    private fun startLibVlcPipeline(
        track: AudioTrackItem,
        startPosMs: Long,
        s: UserSettings,
        remainingFallbacks: List<AudioEngineId>,
        fallbackReason: String?
    ) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                usingPlatformEngine = false
                usingLibVlcEngine = true
                libVlcEngine.prepareAndPlay(
                    uriString = track.uriString,
                    volume = _state.value.volume,
                    speed = _state.value.playbackSpeed,
                    startPositionMs = startPosMs
                )
                val outDev = outputRouter.resolveActiveDevice(s.preferredOutputDeviceId)
                val dur = libVlcEngine.getDurationMs().takeIf { it > 0 } ?: track.durationMs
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
                        statusMessage = if (fallbackReason != null) {
                            "Playing (libVLC · fallback)"
                        } else {
                            "Playing (libVLC)"
                        },
                        telemetry = PlaybackTelemetry(
                            activeEngine = AudioEngineId.LIBVLC_BACKEND,
                            engineRuntimeStatus = EngineRuntimeStatus.ACTIVE,
                            activeDecoder = com.example.core.model.AudioDecoderId.AUTO,
                            decoderImplementationName = "VideoLAN libVLC (LGPL v2.1)",
                            sourceSampleRateHz = track.sampleRateHz,
                            sourceBitDepth = track.bitDepth,
                            sourceChannels = track.channels,
                            internalSampleRateHz = track.sampleRateHz,
                            outputSampleRateHz = outputRouter.getNativeSampleRateHz(),
                            outputBitDepthLabel = "libVLC Managed",
                            outputChannels = track.channels,
                            outputDeviceName = outDev?.productName ?: "System Default",
                            outputRouteType = outDev?.type ?: com.example.core.model.OutputRouteType.SPEAKER,
                            dsdOutputModeLabel = "—",
                            resamplerActive = false,
                            dspActive = false,
                            bitPerfectReport = bp
                        )
                    )
                }
                repository.recordPlayback(track, AudioEngineId.LIBVLC_BACKEND.shortName, "VLC")
                repository.logDiagnostic("ENGINE", "INFO", "Started LibVlcEngine for ${track.title}")
                notifyService()
            }.onFailure { e ->
                usingLibVlcEngine = false
                val msg = e.message ?: "Failed to play with libVLC"
                AudioEngineManager.updateEngineStatus(
                    AudioEngineId.LIBVLC_BACKEND,
                    EngineRuntimeStatus.ERROR,
                    msg,
                    msg
                )
                if (s.autoDecoderFallback && remainingFallbacks.isNotEmpty()) {
                    scope.launch {
                        repository.logDiagnostic(
                            "FALLBACK",
                            "WARN",
                            "VLC failed ($msg); falling back to ${remainingFallbacks.first().shortName}"
                        )
                    }
                    launchEngineFromChain(track, startPosMs, remainingFallbacks, s, msg)
                } else {
                    handlePlaybackError(msg)
                }
            }
        }
    }

    private fun startPcmPipeline(
        track: AudioTrackItem,
        startPosMs: Long,
        engineId: AudioEngineId,
        s: UserSettings,
        remainingFallbacks: List<AudioEngineId>,
        fallbackReason: String?
    ) {
        usingPlatformEngine = false
        usingLibVlcEngine = false
        stopRequested.set(false)
        pausedFlag.set(false)
        seekTargetMs.set(if (startPosMs > 0) startPosMs else -1L)

        val thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            var decoder: AudioDecoder? = null
            var engine: AudioEngine? = null
            try {
                val effectivePreferredDecoder = if (
                    engineId == AudioEngineId.FFMPEG_CUSTOM &&
                    s.preferredDecoder == com.example.core.model.AudioDecoderId.AUTO
                ) {
                    com.example.core.model.AudioDecoderId.FFMPEG_DECODER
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
                opened.fallbackNote?.let { note ->
                    scope.launch { repository.logDiagnostic("DECODER", "WARN", note) }
                }

                val targetRate = when {
                    s.bitPerfectMode -> info.sampleRateHz
                    s.resamplerMethod != ResamplerMethod.NONE && s.targetSampleRateHz > 0 -> s.targetSampleRateHz
                    else -> info.sampleRateHz
                }.coerceIn(8000, 384000)

                val effectiveResampler = if (s.bitPerfectMode || targetRate == info.sampleRateHz) {
                    ResamplerMethod.NONE
                } else {
                    s.resamplerMethod
                }

                engine = AudioEngineManager.createPcmEngine(engineId)
                currentPcmEngine = engine
                val rawDev = outputRouter.getRawDevice(s.preferredOutputDeviceId)
                val caps = engine.configureOutput(
                    EngineOutputConfig(
                        sampleRateHz = targetRate,
                        channels = 2,
                        preferredBitDepth = s.bitDepthEncoding,
                        sourceBitDepth = info.bitDepth,
                        preferredDevice = rawDev,
                        lowLatency = engineId == AudioEngineId.AUDIOTRACK_LOW_LATENCY
                    )
                )
                engine.setVolume(if (s.bitPerfectMode) 1.0f else _state.value.volume)
                dspProcessor.configure(s.dsp, targetRate)
                dspProcessor.resetState()

                if (startPosMs > 0L) {
                    decoder.seekTo(startPosMs)
                }
                engine.play()

                val outDev = outputRouter.resolveActiveDevice(s.preferredOutputDeviceId)
                val mixerRate = outputRouter.getNativeSampleRateHz()
                val bpReport = AudioEngineManager.evaluateBitPerfect(
                    bitPerfectModeEnabled = s.bitPerfectMode,
                    activeEngine = engineId,
                    isDsdSource = info.isDsd,
                    dspProcessingActive = !s.bitPerfectMode && s.dsp.hasActiveProcessing,
                    resamplerMethod = effectiveResampler,
                    sourceSampleRateHz = info.sampleRateHz,
                    outputSampleRateHz = caps.sampleRateHz,
                    sourceBitDepth = info.bitDepth,
                    outputEncodingLabel = caps.actualEncodingLabel,
                    volume = _state.value.volume,
                    playbackSpeed = _state.value.playbackSpeed,
                    outputDevice = outDev,
                    androidMixerRateHz = mixerRate
                )

                val activeDetail = when (engine) {
                    is com.example.audio.engine.OboeNativeEngine -> engine.getBackendDetail()
                    is com.example.audio.engine.AAudioNativeEngine -> engine.getBackendDetail()
                    else -> "${engineId.shortName} · ${caps.actualEncodingLabel} · ${caps.sampleRateHz}Hz"
                }
                AudioEngineManager.updateEngineStatus(
                    engineId,
                    EngineRuntimeStatus.ACTIVE,
                    activeDetail
                )

                _state.update {
                    it.copy(
                        isPreparing = false,
                        isPlaying = true,
                        durationMs = info.durationMs,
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
                            sourceSampleRateHz = info.sampleRateHz,
                            sourceBitDepth = info.bitDepth,
                            sourceChannels = info.channels,
                            internalSampleRateHz = targetRate,
                            outputSampleRateHz = caps.sampleRateHz,
                            outputBitDepthLabel = caps.actualEncodingLabel,
                            outputChannels = 2,
                            outputDeviceName = outDev?.productName ?: "System Default",
                            outputRouteType = outDev?.type ?: com.example.core.model.OutputRouteType.SPEAKER,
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
                    repository.logDiagnostic(
                        "PIPELINE",
                        "INFO",
                        "${track.title}: ${info.codec} ${info.sampleRateHz}Hz/${info.bitDepth}b → ${info.decoderId.shortName} → ${engineId.shortName} (${caps.actualEncodingLabel})"
                    )
                }
                notifyService()

                val chunkFrames = if (engineId == AudioEngineId.AUDIOTRACK_LOW_LATENCY) 512 else 1024
                val readBuf = FloatArray(chunkFrames * 2)
                var playedFrames = (startPosMs * targetRate) / 1000L
                var lastUiUpdate = 0L
                var consecutiveZeroWrites = 0

                while (!stopRequested.get()) {
                    val seekReq = seekTargetMs.getAndSet(-1L)
                    if (seekReq >= 0L) {
                        decoder.seekTo(seekReq)
                        engine.flush()
                        playedFrames = (seekReq * targetRate) / 1000L
                        consecutiveZeroWrites = 0
                    }

                    if (pausedFlag.get()) {
                        fftAnalyzer.decay()
                        Thread.sleep(24)
                        consecutiveZeroWrites = 0
                        continue
                    }

                    val framesRead = decoder.readFrames(readBuf, chunkFrames)
                    if (framesRead < 0) {
                        if (!stopRequested.get()) {
                            scope.launch { onTrackFinished() }
                        }
                        break
                    }
                    if (framesRead == 0) {
                        Thread.sleep(5)
                        continue
                    }

                    val liveSettings = settings
                    val (pcmBuf, pcmFrames) = if (effectiveResampler != ResamplerMethod.NONE) {
                        resampler.resample(readBuf, framesRead, info.sampleRateHz, targetRate, effectiveResampler)
                    } else {
                        readBuf to framesRead
                    }

                    val meters = dspProcessor.process(
                        stereoBuffer = pcmBuf,
                        frameCount = pcmFrames,
                        trackReplayGainDb = track.replayGainDb,
                        bitPerfectBypass = liveSettings.bitPerfectMode
                    )

                    fftAnalyzer.pushStereo(pcmBuf, pcmFrames)
                    val written = engine.writeStereoFloat(pcmBuf, pcmFrames)
                    if (written <= 0 && !pausedFlag.get() && !stopRequested.get()) {
                        consecutiveZeroWrites++
                        if (consecutiveZeroWrites >= 5) {
                            throw IllegalStateException("${engineId.shortName} output stream disconnected or stalled")
                        }
                        Thread.sleep(10)
                        continue
                    }
                    consecutiveZeroWrites = 0
                    playedFrames += written

                    val now = System.currentTimeMillis()
                    if (now - lastUiUpdate > 120L) {
                        lastUiUpdate = now
                        val posMs = (playedFrames * 1000L) / targetRate
                        val underruns = engine.getUnderrunCount()
                        _state.update { st ->
                            st.copy(
                                positionMs = posMs.coerceAtMost(max(posMs, st.durationMs)),
                                telemetry = st.telemetry.copy(
                                    underrunCount = underruns,
                                    dspActive = !liveSettings.bitPerfectMode && liveSettings.dsp.hasActiveProcessing,
                                    peakLeftDb = meters.peakLeftDb,
                                    peakRightDb = meters.peakRightDb,
                                    rmsLeftDb = meters.rmsLeftDb,
                                    rmsRightDb = meters.rmsRightDb,
                                    clippedSamples = meters.clippedSamples
                                )
                            )
                        }
                    }
                }
            } catch (t: Throwable) {
                if (!stopRequested.get()) {
                    val msg = t.message ?: "Playback pipeline error"
                    AudioEngineManager.updateEngineStatus(engineId, EngineRuntimeStatus.ERROR, msg, msg)
                    val canFallback = s.autoDecoderFallback && remainingFallbacks.isNotEmpty()
                    if (canFallback) {
                        val nextEngine = remainingFallbacks.first()
                        scope.launch {
                            repository.logDiagnostic(
                                "FALLBACK",
                                "WARN",
                                "${engineId.shortName} failed ($msg); falling back to ${nextEngine.shortName}"
                            )
                            launchEngineFromChain(track, startPosMs, remainingFallbacks, s, msg)
                        }
                    } else {
                        handlePlaybackError(msg)
                    }
                }
            } finally {
                runCatching { decoder?.close() }
                runCatching { engine?.release() }
                if (currentPcmEngine === engine) currentPcmEngine = null
            }
        }, "AntuAudio-Pipeline")
        activeThread = thread
        thread.start()
    }

    private fun onTrackFinished() {
        val st = _state.value
        when {
            st.repeatMode == RepeatMode.ONE && st.currentTrack != null -> {
                playTrackInternal(st.currentTrack, 0L)
            }
            st.currentTrack?.isTestSignal == true -> {
                playTrackInternal(st.currentTrack, 0L)
            }
            st.queue.size > 1 && (st.currentIndex < st.queue.lastIndex || st.repeatMode == RepeatMode.ALL || st.shuffleEnabled) -> {
                skipNext()
            }
            else -> {
                stop()
            }
        }
    }

    private fun handlePlaybackError(message: String) {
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

    private fun stopPipeline() {
        stopRequested.set(true)
        pausedFlag.set(false)
        currentPcmEngine?.stop()
        activeThread?.let { t ->
            t.interrupt()
            runCatching { t.join(450) }
        }
        activeThread = null
        currentPcmEngine?.release()
        currentPcmEngine = null
        platformEngine.release()
        libVlcEngine.release()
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
                    outputRouteType = outDev?.type ?: com.example.core.model.OutputRouteType.SPEAKER,
                    dspActive = !settings.bitPerfectMode && settings.dsp.hasActiveProcessing,
                    bitPerfectReport = bp
                )
            )
        }
    }

    private fun startTelemetryTicker() {
        meterTickerJob?.cancel()
        meterTickerJob = scope.launch {
            while (true) {
                delay(24)
                val st = _state.value
                if (st.isPlaying && !usingPlatformEngine && !usingLibVlcEngine) {
                    _spectrum.value = fftAnalyzer.snapshotSpectrum()
                    _waveform.value = fftAnalyzer.snapshotWaveform()
                } else if (st.isPlaying && usingPlatformEngine) {
                    val pos = platformEngine.getCurrentPositionMs()
                    _state.update { it.copy(positionMs = pos) }
                    fftAnalyzer.decay()
                    _spectrum.value = fftAnalyzer.snapshotSpectrum()
                    _waveform.value = fftAnalyzer.snapshotWaveform()
                } else if (st.isPlaying && usingLibVlcEngine) {
                    val pos = libVlcEngine.getCurrentPositionMs()
                    val dur = libVlcEngine.getDurationMs()
                    _state.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = if (dur > 0L) dur else it.durationMs
                        )
                    }
                    fftAnalyzer.decay()
                    _spectrum.value = fftAnalyzer.snapshotSpectrum()
                    _waveform.value = fftAnalyzer.snapshotWaveform()
                } else {
                    fftAnalyzer.decay()
                    _spectrum.value = fftAnalyzer.snapshotSpectrum()
                    _waveform.value = fftAnalyzer.snapshotWaveform()
                }
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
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
    }

    private fun notifyService() {
        onPlaybackStateChanged?.invoke(_state.value)
    }

    fun release() {
        stopPipeline()
        meterTickerJob?.cancel()
        sleepTimerJob?.cancel()
    }
}
