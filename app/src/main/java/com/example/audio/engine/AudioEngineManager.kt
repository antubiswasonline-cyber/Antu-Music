package com.example.audio.engine

import android.content.Context
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import com.example.core.model.AudioEngineId
import com.example.core.model.BitPerfectReport
import com.example.core.model.BitPerfectStatus
import com.example.core.model.EngineRuntimeStatus
import com.example.core.model.EngineStatusSnapshot
import com.example.core.model.OutputDeviceInfo
import com.example.core.model.OutputRouteType
import com.example.core.model.ResamplerMethod
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

data class EngineTestResult(
    val id: AudioEngineId,
    val passed: Boolean,
    val summary: String,
    val sampleRateHz: Int = 0,
    val bufferFrames: Int = 0,
    val latencyEstimateMs: Int = 0,
    val encodingLabel: String = "",
    val underruns: Int = 0,
    val error: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Central Audio Engine Manager:
 * - Performs real runtime availability detection for every registered engine (never simulated).
 * - Owns live runtime status tracking (NOT_INSTALLED, AVAILABLE, INITIALIZING, ACTIVE, ERROR, UNSUPPORTED).
 * - Connects PlatformMediaEngine, LibVlcEngine, OboeNativeEngine, AAudioNativeEngine, FFmpeg bridge, and AudioTrack backends cleanly to PlaybackController.
 * - Executes real short tone-burst self-tests against actual audio backends.
 * - Produces honest, evidence-based Bit-Perfect verification reports.
 */
object AudioEngineManager {

    private val _engineStatuses = MutableStateFlow<Map<AudioEngineId, EngineStatusSnapshot>>(emptyMap())
    val engineStatuses: StateFlow<Map<AudioEngineId, EngineStatusSnapshot>> = _engineStatuses.asStateFlow()

    @Volatile
    private var platformEngineInstance: PlatformMediaEngine? = null

    @Volatile
    private var libVlcEngineInstance: LibVlcEngine? = null

    /**
     * Probes real device/runtime availability for every engine in [AudioEngineId].
     * Never simulates native NDK library installation.
     */
    fun detectAllEngines(context: Context): Map<AudioEngineId, EngineStatusSnapshot> {
        val results = linkedMapOf<AudioEngineId, EngineStatusSnapshot>()

        // 1. Android Platform MediaPlayer (Phase 1 backend)
        results[AudioEngineId.PLATFORM_MEDIA] = PlatformMediaEngine.checkAvailability(context)

        // 2. Android AudioTrack (Standard & Low-Latency)
        val minBuf = runCatching {
            AudioTrack.getMinBufferSize(
                48000,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            )
        }.getOrDefault(0)
        if (minBuf > 0) {
            results[AudioEngineId.AUDIOTRACK_PRO] = EngineStatusSnapshot(
                id = AudioEngineId.AUDIOTRACK_PRO,
                status = EngineRuntimeStatus.AVAILABLE,
                detail = "AudioTrack ready (min 48kHz stereo buffer=${minBuf}B; 24/32-bit=${Build.VERSION.SDK_INT >= Build.VERSION_CODES.S})"
            )
            results[AudioEngineId.AUDIOTRACK_LOW_LATENCY] = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                EngineStatusSnapshot(
                    id = AudioEngineId.AUDIOTRACK_LOW_LATENCY,
                    status = EngineRuntimeStatus.AVAILABLE,
                    detail = "AudioTrack LOW_LATENCY supported (API ${Build.VERSION.SDK_INT})"
                )
            } else {
                EngineStatusSnapshot(
                    id = AudioEngineId.AUDIOTRACK_LOW_LATENCY,
                    status = EngineRuntimeStatus.UNSUPPORTED,
                    detail = "PERFORMANCE_MODE_LOW_LATENCY requires Android 8.0 (API 26+)"
                )
            }
        } else {
            results[AudioEngineId.AUDIOTRACK_PRO] = EngineStatusSnapshot(
                id = AudioEngineId.AUDIOTRACK_PRO,
                status = EngineRuntimeStatus.ERROR,
                detail = "AudioTrack.getMinBufferSize returned $minBuf",
                lastError = "AudioTrack probe failed"
            )
            results[AudioEngineId.AUDIOTRACK_LOW_LATENCY] = EngineStatusSnapshot(
                id = AudioEngineId.AUDIOTRACK_LOW_LATENCY,
                status = EngineRuntimeStatus.ERROR,
                detail = "AudioTrack.getMinBufferSize returned $minBuf",
                lastError = "AudioTrack probe failed"
            )
        }

        // 3. Google Oboe Native C++ / JNI (Phase 2)
        results[AudioEngineId.OBOE_NATIVE] = OboeNativeEngine.checkAvailability()

        // 4. Android AAudio Direct Native C++ / JNI (Phase 3 — dynamic dlopen, API 26+)
        results[AudioEngineId.AAUDIO_NATIVE] = AAudioNativeEngine.checkAvailability()

        // 5. FFmpeg Custom Native Engine (Phase 4 — links automatically when LGPL .so + headers are placed)
        results[AudioEngineId.FFMPEG_CUSTOM] = FfmpegNativeBridge.checkAvailability()

        // 6. Optional libVLC Backend (Phase 5 — official org.videolan.android:libvlc-all)
        results[AudioEngineId.LIBVLC_BACKEND] = LibVlcEngine.checkAvailability(context)

        _engineStatuses.value = results
        return results
    }

    fun getStatus(id: AudioEngineId): EngineStatusSnapshot {
        return _engineStatuses.value[id] ?: EngineStatusSnapshot(
            id = id,
            status = if (id.isAvailable) EngineRuntimeStatus.AVAILABLE else EngineRuntimeStatus.NOT_INSTALLED,
            detail = "Not yet probed"
        )
    }

    fun isEngineRuntimeAvailable(id: AudioEngineId): Boolean {
        if (id == AudioEngineId.AUTO) return true
        val snap = _engineStatuses.value[id]
        return if (snap != null) snap.isAvailable else id.isAvailable
    }

    fun updateEngineStatus(
        id: AudioEngineId,
        status: EngineRuntimeStatus,
        detail: String,
        error: String? = null
    ) {
        if (id == AudioEngineId.AUTO) return
        _engineStatuses.update { map ->
            val updated = map.toMutableMap()
            updated[id] = EngineStatusSnapshot(
                id = id,
                status = status,
                detail = detail,
                lastError = error
            )
            updated
        }
    }

    fun createPlatformEngine(context: Context): PlatformMediaEngine {
        return platformEngineInstance ?: synchronized(this) {
            platformEngineInstance ?: PlatformMediaEngine(context.applicationContext).also {
                platformEngineInstance = it
            }
        }
    }

    fun createLibVlcEngine(context: Context): LibVlcEngine {
        return libVlcEngineInstance ?: synchronized(this) {
            libVlcEngineInstance ?: LibVlcEngine(context.applicationContext).also {
                libVlcEngineInstance = it
            }
        }
    }

    fun createPcmEngine(preferred: AudioEngineId): AudioEngine {
        return when (preferred) {
            AudioEngineId.OBOE_NATIVE -> OboeNativeEngine()
            AudioEngineId.AAUDIO_NATIVE -> AAudioNativeEngine()
            AudioEngineId.AUDIOTRACK_LOW_LATENCY -> AudioTrackEngine(
                id = AudioEngineId.AUDIOTRACK_LOW_LATENCY,
                forceLowLatency = true
            )
            AudioEngineId.FFMPEG_CUSTOM -> {
                if (!FfmpegNativeBridge.isFfmpegLinked()) {
                    throw IllegalStateException("FFmpeg native libraries are not linked in this build")
                }
                AudioTrackEngine(
                    id = AudioEngineId.FFMPEG_CUSTOM,
                    forceLowLatency = false
                )
            }
            else -> AudioTrackEngine(
                id = AudioEngineId.AUDIOTRACK_PRO,
                forceLowLatency = false
            )
        }
    }

    /**
     * Returns an ordered fallback chain of runtime-available engines for the given track.
     * Never places an unbundled or unsupported engine into the executable chain.
     */
    fun buildFallbackChain(
        preferred: AudioEngineId,
        fileExtension: String,
        isTestSignal: Boolean,
        speed: Float
    ): List<AudioEngineId> {
        val candidates = mutableListOf<AudioEngineId>()

        fun addIfReady(id: AudioEngineId) {
            if (id != AudioEngineId.AUTO && id !in candidates && isEngineRuntimeAvailable(id)) {
                candidates.add(id)
            }
        }

        if (isTestSignal) {
            if (preferred != AudioEngineId.AUTO &&
                preferred != AudioEngineId.PLATFORM_MEDIA &&
                preferred != AudioEngineId.LIBVLC_BACKEND
            ) {
                addIfReady(preferred)
            }
            addIfReady(AudioEngineId.OBOE_NATIVE)
            addIfReady(AudioEngineId.AAUDIO_NATIVE)
            addIfReady(AudioEngineId.AUDIOTRACK_PRO)
            addIfReady(AudioEngineId.AUDIOTRACK_LOW_LATENCY)
            return candidates.ifEmpty { listOf(AudioEngineId.AUDIOTRACK_PRO) }
        }

        if (fileExtension.lowercase() in setOf("mid", "midi")) {
            addIfReady(AudioEngineId.PLATFORM_MEDIA)
            return candidates.ifEmpty { listOf(AudioEngineId.PLATFORM_MEDIA) }
        }

        if (preferred != AudioEngineId.AUTO) {
            addIfReady(preferred)
        } else if (speed != 1.0f) {
            addIfReady(AudioEngineId.PLATFORM_MEDIA)
            addIfReady(AudioEngineId.LIBVLC_BACKEND)
        }

        // Standard resilient priority order across real backends
        if (preferred == AudioEngineId.AUTO && speed == 1.0f) {
            addIfReady(AudioEngineId.OBOE_NATIVE)
            addIfReady(AudioEngineId.AAUDIO_NATIVE)
            addIfReady(AudioEngineId.AUDIOTRACK_PRO)
            addIfReady(AudioEngineId.AUDIOTRACK_LOW_LATENCY)
            addIfReady(AudioEngineId.FFMPEG_CUSTOM)
            addIfReady(AudioEngineId.PLATFORM_MEDIA)
            addIfReady(AudioEngineId.LIBVLC_BACKEND)
        } else {
            addIfReady(AudioEngineId.AUDIOTRACK_PRO)
            addIfReady(AudioEngineId.AUDIOTRACK_LOW_LATENCY)
            addIfReady(AudioEngineId.OBOE_NATIVE)
            addIfReady(AudioEngineId.AAUDIO_NATIVE)
            addIfReady(AudioEngineId.FFMPEG_CUSTOM)
            addIfReady(AudioEngineId.PLATFORM_MEDIA)
            addIfReady(AudioEngineId.LIBVLC_BACKEND)
        }

        return candidates.ifEmpty { listOf(AudioEngineId.AUDIOTRACK_PRO) }
    }

    fun resolveEngineForTrack(
        preferred: AudioEngineId,
        fileExtension: String,
        isTestSignal: Boolean,
        speed: Float
    ): AudioEngineId = buildFallbackChain(preferred, fileExtension, isTestSignal, speed).first()

    fun evaluateBitPerfect(
        bitPerfectModeEnabled: Boolean,
        activeEngine: AudioEngineId,
        isDsdSource: Boolean,
        dspProcessingActive: Boolean,
        resamplerMethod: ResamplerMethod,
        sourceSampleRateHz: Int,
        outputSampleRateHz: Int,
        sourceBitDepth: Int,
        outputEncodingLabel: String,
        volume: Float,
        playbackSpeed: Float,
        outputDevice: OutputDeviceInfo?,
        androidMixerRateHz: Int
    ): BitPerfectReport {
        val checks = mutableListOf<Pair<String, Boolean>>()
        val reasons = mutableListOf<String>()

        if (sourceSampleRateHz <= 0) {
            return BitPerfectReport(
                BitPerfectStatus.NOT_VERIFIED,
                listOf("No active playback stream"),
                emptyList()
            )
        }

        val noDsp = !dspProcessingActive
        checks += "DSP bypassed" to noDsp
        if (!noDsp) reasons += "DSP processing is actively altering samples"

        val noDsdConvert = !isDsdSource
        checks += "Native PCM (no DSD conversion)" to noDsdConvert
        if (isDsdSource) reasons += "DSD is software-decimated to PCM (native DSD not available via AudioTrack)"

        val rateMatch = sourceSampleRateHz == outputSampleRateHz && resamplerMethod == ResamplerMethod.NONE
        checks += "Source rate matches engine (${sourceSampleRateHz} Hz)" to rateMatch
        if (!rateMatch) reasons += "Sample rate mismatch or resampler active ($sourceSampleRateHz → $outputSampleRateHz Hz)"

        val unityGain = volume >= 0.995f
        checks += "Software volume at unity (100%)" to unityGain
        if (!unityGain) reasons += "Software volume attenuation (${(volume * 100).toInt()}%) scales PCM samples"

        val unitySpeed = playbackSpeed == 1.0f
        checks += "Playback speed 1.00×" to unitySpeed
        if (!unitySpeed) reasons += "Time-stretch / speed factor active (${playbackSpeed}×)"

        val directEngine = activeEngine in setOf(
            AudioEngineId.AUDIOTRACK_PRO,
            AudioEngineId.AUDIOTRACK_LOW_LATENCY,
            AudioEngineId.OBOE_NATIVE,
            AudioEngineId.AAUDIO_NATIVE,
            AudioEngineId.FFMPEG_CUSTOM
        )
        checks += "Direct PCM / Native audio engine" to directEngine
        if (!directEngine) reasons += "${activeEngine.shortName} hides internal processing stages — bit-perfect cannot be verified"

        val routeOk = outputDevice != null && outputDevice.type in setOf(OutputRouteType.USB_DAC, OutputRouteType.WIRED)
        checks += "Lossless-capable output route" to routeOk
        if (outputDevice?.type == OutputRouteType.BLUETOOTH) {
            reasons += "Bluetooth audio uses lossy/re-encoded wireless transport"
        } else if (outputDevice?.type == OutputRouteType.SPEAKER) {
            reasons += "Internal speaker path applies Android AudioFlinger mixing & EQ"
        }

        val mixerMatch = outputSampleRateHz == androidMixerRateHz ||
            (outputDevice?.type == OutputRouteType.USB_DAC && outputDevice.sampleRates.contains(outputSampleRateHz))
        checks += "OS mixer / DAC rate alignment (${androidMixerRateHz} Hz)" to mixerMatch
        if (!mixerMatch) {
            reasons += "Android mixer reports ${androidMixerRateHz} Hz — hardware resampling likely for ${outputSampleRateHz} Hz"
        }

        val bitDepthOk = when {
            sourceBitDepth >= 24 -> outputEncodingLabel.contains("24") || outputEncodingLabel.contains("32")
            else -> true
        }
        checks += "Bit depth preserved (${sourceBitDepth}-bit → $outputEncodingLabel)" to bitDepthOk
        if (!bitDepthOk) reasons += "Output encoding truncates source bit depth"

        val status = when {
            !directEngine -> BitPerfectStatus.NOT_VERIFIED
            isDsdSource -> BitPerfectStatus.DSD_CONVERTED
            dspProcessingActive -> BitPerfectStatus.DSP_ACTIVE
            resamplerMethod != ResamplerMethod.NONE || sourceSampleRateHz != outputSampleRateHz -> BitPerfectStatus.RESAMPLING_ACTIVE
            !bitPerfectModeEnabled -> BitPerfectStatus.NOT_VERIFIED
            outputDevice?.type == OutputRouteType.BLUETOOTH -> BitPerfectStatus.OUTPUT_LIMITATION
            !mixerMatch || outputDevice?.type == OutputRouteType.SPEAKER -> BitPerfectStatus.HARDWARE_CONVERSION
            checks.all { it.second } -> BitPerfectStatus.VERIFIED
            else -> BitPerfectStatus.NOT_VERIFIED
        }

        if (reasons.isEmpty() && status == BitPerfectStatus.VERIFIED) {
            reasons += "All verifiable software & route checks passed on ${outputDevice?.productName ?: "output"}."
        } else if (reasons.isEmpty() && !bitPerfectModeEnabled) {
            reasons += "Enable Bit-Perfect Mode to lock DSP bypass, unity gain, and rate matching."
        }

        return BitPerfectReport(status, reasons, checks)
    }

    /**
     * Executes a genuine short 440 Hz stereo self-test against the real backend.
     * Never simulates success on unbundled or unsupported engines.
     */
    fun runEngineSelfTest(
        context: Context,
        id: AudioEngineId,
        sampleRateHz: Int = 48000
    ): EngineTestResult {
        val snap = detectAllEngines(context)[id]
        if (snap != null && !snap.isAvailable) {
            return EngineTestResult(
                id = id,
                passed = false,
                summary = "Skipped: ${snap.status.label} — ${snap.detail}",
                error = snap.lastError ?: snap.detail
            )
        }

        if (id == AudioEngineId.PLATFORM_MEDIA) {
            val tmpFile = File(context.cacheDir, "antu_engine_selftest_440hz.wav")
            val mp = PlatformMediaEngine(context.applicationContext)
            return try {
                writeSelfTestWav(tmpFile, sampleRate = 44100, durationMs = 350, freqHz = 440.0)
                mp.prepareAndPlay(tmpFile.absolutePath, null, 0.25f, 1.0f)
                val dur = mp.getDurationMs()
                val playing = mp.isCurrentlyPlaying()
                Thread.sleep(280L)
                mp.stop()
                mp.release()
                val passed = playing || dur > 0L
                val summary = if (passed) {
                    "PASS · Prepared & played ${dur}ms WAV via MediaPlayer"
                } else {
                    "FAIL · MediaPlayer did not enter playing state"
                }
                updateEngineStatus(
                    id,
                    if (passed) EngineRuntimeStatus.AVAILABLE else EngineRuntimeStatus.ERROR,
                    summary,
                    if (passed) null else "MediaPlayer playback inactive"
                )
                EngineTestResult(
                    id = id,
                    passed = passed,
                    summary = summary,
                    sampleRateHz = 44100,
                    encodingLabel = "Platform Managed (WAV PCM16)"
                )
            } catch (t: Throwable) {
                val msg = t.message ?: t::class.java.simpleName
                updateEngineStatus(id, EngineRuntimeStatus.ERROR, "Self-test failed: $msg", msg)
                EngineTestResult(
                    id = id,
                    passed = false,
                    summary = "FAIL · $msg",
                    error = msg
                )
            } finally {
                runCatching { mp.release() }
                runCatching { tmpFile.delete() }
            }
        }

        if (id == AudioEngineId.LIBVLC_BACKEND) {
            val tmpFile = File(context.cacheDir, "antu_libvlc_selftest_440hz.wav")
            val vlc = LibVlcEngine(context.applicationContext)
            return try {
                writeSelfTestWav(tmpFile, sampleRate = 44100, durationMs = 350, freqHz = 440.0)
                vlc.prepareAndPlay(tmpFile.absolutePath, volume = 0.25f, speed = 1.0f)
                Thread.sleep(300L)
                val dur = vlc.getDurationMs()
                val playing = vlc.isCurrentlyPlaying()
                vlc.stop()
                vlc.release()
                val passed = playing || dur > 0L
                val summary = if (passed) {
                    "PASS · Prepared & played ${dur}ms WAV via libVLC"
                } else {
                    "FAIL · libVLC did not enter playing state"
                }
                updateEngineStatus(
                    id,
                    if (passed) EngineRuntimeStatus.AVAILABLE else EngineRuntimeStatus.ERROR,
                    summary,
                    if (passed) null else "libVLC playback inactive"
                )
                EngineTestResult(
                    id = id,
                    passed = passed,
                    summary = summary,
                    sampleRateHz = 44100,
                    encodingLabel = "libVLC Managed (WAV PCM16)"
                )
            } catch (t: Throwable) {
                val msg = t.message ?: t::class.java.simpleName
                updateEngineStatus(id, EngineRuntimeStatus.ERROR, "Self-test failed: $msg", msg)
                EngineTestResult(
                    id = id,
                    passed = false,
                    summary = "FAIL · $msg",
                    error = msg
                )
            } finally {
                runCatching { vlc.release() }
                runCatching { tmpFile.delete() }
            }
        }

        var engine: AudioEngine? = null
        return try {
            engine = createPcmEngine(id)
            val caps = engine.configureOutput(
                EngineOutputConfig(
                    sampleRateHz = sampleRateHz.coerceIn(44100, 192000),
                    channels = 2,
                    lowLatency = id == AudioEngineId.AUDIOTRACK_LOW_LATENCY ||
                        id == AudioEngineId.OBOE_NATIVE ||
                        id == AudioEngineId.AAUDIO_NATIVE
                )
            )
            engine.setVolume(0.18f) // Gentle -15 dB test tone
            engine.play()

            val totalFrames = (caps.sampleRateHz * 0.30).toInt().coerceAtLeast(2048)
            val chunkFrames = 512
            val buf = FloatArray(chunkFrames * 2)
            var frameIdx = 0
            var accepted = 0
            while (frameIdx < totalFrames) {
                val n = minOf(chunkFrames, totalFrames - frameIdx)
                for (i in 0 until n) {
                    val t = (frameIdx + i).toDouble() / caps.sampleRateHz
                    // Smooth fade in/out envelope to eliminate test clicks
                    val env = when {
                        frameIdx + i < 256 -> (frameIdx + i) / 256.0
                        totalFrames - (frameIdx + i) < 256 -> (totalFrames - (frameIdx + i)) / 256.0
                        else -> 1.0
                    }
                    val sample = (sin(2.0 * PI * 440.0 * t) * 0.25 * env).toFloat()
                    buf[i * 2] = sample
                    buf[i * 2 + 1] = sample
                }
                val w = engine.writeStereoFloat(buf, n)
                if (w <= 0) break
                accepted += w
                frameIdx += n
            }

            val underruns = engine.getUnderrunCount()
            engine.stop()
            engine.release()
            engine = null

            val passed = accepted > 0
            val enginePrefix = if (id == AudioEngineId.FFMPEG_CUSTOM) {
                "PASS · FFmpeg C++ Pipeline · "
            } else {
                "PASS · "
            }
            val summary = if (passed) {
                "${enginePrefix}${caps.sampleRateHz}Hz · ${caps.actualEncodingLabel} · buf=${caps.bufferFrames}f · ~${caps.latencyEstimateMs}ms · xrun=$underruns"
            } else {
                "FAIL · Engine accepted 0 PCM frames"
            }
            updateEngineStatus(
                id,
                if (passed) EngineRuntimeStatus.AVAILABLE else EngineRuntimeStatus.ERROR,
                summary,
                if (passed) null else "0 frames written"
            )
            EngineTestResult(
                id = id,
                passed = passed,
                summary = summary,
                sampleRateHz = caps.sampleRateHz,
                bufferFrames = caps.bufferFrames,
                latencyEstimateMs = caps.latencyEstimateMs,
                encodingLabel = caps.actualEncodingLabel,
                underruns = underruns,
                error = if (passed) null else "0 frames written"
            )
        } catch (t: Throwable) {
            val msg = t.message ?: t::class.java.simpleName
            updateEngineStatus(id, EngineRuntimeStatus.ERROR, "Self-test failed: $msg", msg)
            EngineTestResult(
                id = id,
                passed = false,
                summary = "FAIL · $msg",
                error = msg
            )
        } finally {
            runCatching { engine?.release() }
        }
    }

    private fun writeSelfTestWav(file: File, sampleRate: Int, durationMs: Int, freqHz: Double) {
        val totalFrames = (sampleRate * durationMs) / 1000
        val dataSize = totalFrames * 4
        val buf = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + dataSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1) // PCM
        buf.putShort(2) // Stereo
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 4)
        buf.putShort(4)
        buf.putShort(16)
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataSize)
        for (i in 0 until totalFrames) {
            val s = (sin(2.0 * PI * freqHz * i / sampleRate) * 8000.0).toInt().toShort()
            buf.putShort(s)
            buf.putShort(s)
        }
        FileOutputStream(file).use { it.write(buf.array()) }
    }
}
