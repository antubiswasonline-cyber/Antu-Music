package com.example.audio.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import com.example.core.model.AudioEngineId
import com.example.core.model.EngineRuntimeStatus
import com.example.core.model.EngineStatusSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.FileInputStream

data class PlatformEngineState(
    val runtimeStatus: EngineRuntimeStatus = EngineRuntimeStatus.AVAILABLE,
    val isPrepared: Boolean = false,
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val currentUri: String? = null,
    val lastError: String? = null
)

/**
 * Phase 1: Real Android MediaPlayer playback backend with complete lifecycle management
 * (prepare, play, pause, resume, stop, seekTo, release), real local file & content URI support,
 * state tracking, and real runtime availability detection.
 *
 * Note: MediaPlayer delegates decoding and audio mixing to the Android media framework, so
 * bit-perfect output cannot be verified on this backend.
 */
class PlatformMediaEngine(
    private val context: Context,
    private val playerFactory: () -> MediaPlayer = { MediaPlayer() }
) {
    val id: AudioEngineId = AudioEngineId.PLATFORM_MEDIA

    private val lock = Any()
    private var player: MediaPlayer? = null
    private var prepared = false
    private var isPaused = false
    private var activeUri: String? = null
    private var activeVolume: Float = 1.0f
    private var activeSpeed: Float = 1.0f
    private var activeDevice: AudioDeviceInfo? = null
    @Volatile
    private var playerGeneration: Long = 0L

    private var onCompleteListener: (() -> Unit)? = null
    private var onErrorListener: ((String) -> Unit)? = null
    private var onStatusChangedListener: ((EngineRuntimeStatus, String, String?) -> Unit)? = null

    private val _engineState = MutableStateFlow(PlatformEngineState())
    val engineState: StateFlow<PlatformEngineState> = _engineState.asStateFlow()

    fun setCallbacks(
        onComplete: () -> Unit,
        onError: (String) -> Unit,
        onStatusChanged: ((EngineRuntimeStatus, String, String?) -> Unit)? = null
    ) {
        onCompleteListener = onComplete
        onErrorListener = onError
        onStatusChangedListener = onStatusChanged
    }

    /**
     * Prepares a local file path, `file://` URI, or `content://` URI synchronously.
     * Throws on invalid/missing media or MediaPlayer preparation failure, setting status to ERROR.
     */
    fun prepare(
        uriString: String,
        preferredDevice: AudioDeviceInfo? = null,
        volume: Float = 1.0f,
        speed: Float = 1.0f
    ) = synchronized(lock) {
        releaseInternal(resetStatus = false)
        val gen = ++playerGeneration
        activeUri = uriString
        activeDevice = preferredDevice
        activeVolume = volume.coerceIn(0f, 1f)
        activeSpeed = speed.coerceIn(0.5f, 2.0f)

        emitStatus(
            status = EngineRuntimeStatus.INITIALIZING,
            detail = "Preparing local stream with Android MediaPlayer",
            error = null
        )

        val mp = try {
            playerFactory()
        } catch (t: Throwable) {
            val msg = "MediaPlayer instantiation failed: ${t.message ?: t::class.java.simpleName}"
            markError(msg)
            throw IllegalStateException(msg, t)
        }

        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )

            setDataSourceCompat(mp, uriString)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && preferredDevice != null) {
                runCatching { mp.setPreferredDevice(preferredDevice) }
            }
            mp.setVolume(activeVolume, activeVolume)
            mp.setOnCompletionListener {
                if (gen != playerGeneration) return@setOnCompletionListener
                isPaused = false
                _engineState.update {
                    it.copy(
                        runtimeStatus = EngineRuntimeStatus.AVAILABLE,
                        isPlaying = false,
                        isPaused = false,
                        positionMs = it.durationMs
                    )
                }
                onStatusChangedListener?.invoke(
                    EngineRuntimeStatus.AVAILABLE,
                    "Playback completed",
                    null
                )
                onCompleteListener?.invoke()
            }
            mp.setOnErrorListener { _, what, extra ->
                if (gen != playerGeneration) return@setOnErrorListener true
                val msg = describeMediaError(what, extra)
                markError(msg)
                onErrorListener?.invoke(msg)
                true
            }

            mp.prepare()
            player = mp
            prepared = true
            isPaused = false

            val dur = runCatching { mp.duration.toLong().coerceAtLeast(0L) }.getOrDefault(0L)
            _engineState.value = PlatformEngineState(
                runtimeStatus = EngineRuntimeStatus.AVAILABLE,
                isPrepared = true,
                isPlaying = false,
                isPaused = false,
                positionMs = 0L,
                durationMs = dur,
                currentUri = uriString,
                lastError = null
            )
            onStatusChangedListener?.invoke(
                EngineRuntimeStatus.AVAILABLE,
                "Prepared (${dur} ms)",
                null
            )
        } catch (t: Throwable) {
            runCatching { mp.release() }
            player = null
            prepared = false
            val msg = "MediaPlayer prepare failed: ${t.message ?: t::class.java.simpleName}"
            markError(msg)
            throw IllegalStateException(msg, t)
        }
    }

    fun prepareAndPlay(
        uriString: String,
        preferredDevice: AudioDeviceInfo?,
        volume: Float,
        speed: Float,
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true
    ) {
        prepare(uriString, preferredDevice, volume, speed)
        if (startPositionMs > 0L) {
            seekTo(startPositionMs)
        }
        if (autoPlay) {
            if (activeSpeed != 1.0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                runCatching {
                    player?.playbackParams = PlaybackParams().setSpeed(activeSpeed)
                }
            }
            play()
        } else {
            synchronized(lock) {
                isPaused = true
                _engineState.update {
                    it.copy(
                        runtimeStatus = EngineRuntimeStatus.AVAILABLE,
                        isPlaying = false,
                        isPaused = true,
                        positionMs = startPositionMs.coerceAtLeast(0L)
                    )
                }
            }
        }
    }

    fun play(): Unit = synchronized(lock) {
        val mp = player
        if (!prepared || mp == null) {
            val uri = activeUri ?: return
            prepareAndPlay(uri, activeDevice, activeVolume, activeSpeed)
            return
        }
        runCatching {
            mp.start()
            isPaused = false
            val pos = runCatching { mp.currentPosition.toLong().coerceAtLeast(0L) }.getOrDefault(0L)
            val dur = runCatching { mp.duration.toLong().coerceAtLeast(0L) }.getOrDefault(_engineState.value.durationMs)
            _engineState.update {
                it.copy(
                    runtimeStatus = EngineRuntimeStatus.ACTIVE,
                    isPrepared = true,
                    isPlaying = true,
                    isPaused = false,
                    positionMs = pos,
                    durationMs = dur,
                    lastError = null
                )
            }
            onStatusChangedListener?.invoke(
                EngineRuntimeStatus.ACTIVE,
                "Playing via Android MediaPlayer",
                null
            )
        }.onFailure { t ->
            val msg = "MediaPlayer start failed: ${t.message ?: t::class.java.simpleName}"
            markError(msg)
            onErrorListener?.invoke(msg)
        }
    }

    fun pause(): Unit = synchronized(lock) {
        val mp = player ?: return
        if (!prepared) return
        runCatching {
            if (mp.isPlaying) {
                mp.pause()
            }
            isPaused = true
            val pos = runCatching { mp.currentPosition.toLong().coerceAtLeast(0L) }.getOrDefault(_engineState.value.positionMs)
            _engineState.update {
                it.copy(
                    runtimeStatus = EngineRuntimeStatus.AVAILABLE,
                    isPlaying = false,
                    isPaused = true,
                    positionMs = pos
                )
            }
            onStatusChangedListener?.invoke(
                EngineRuntimeStatus.AVAILABLE,
                "Paused at ${pos} ms",
                null
            )
        }.onFailure { t ->
            val msg = "MediaPlayer pause failed: ${t.message ?: t::class.java.simpleName}"
            markError(msg)
            onErrorListener?.invoke(msg)
        }
    }

    fun resume(): Unit = synchronized(lock) {
        if (!prepared || player == null) return
        play()
    }

    fun stop(): Unit = synchronized(lock) {
        playerGeneration++
        val mp = player
        if (mp != null && prepared) {
            runCatching {
                if (mp.isPlaying) mp.pause()
                mp.seekTo(0)
                mp.stop()
            }
        }
        prepared = false
        isPaused = false
        _engineState.update {
            it.copy(
                runtimeStatus = EngineRuntimeStatus.AVAILABLE,
                isPrepared = false,
                isPlaying = false,
                isPaused = false,
                positionMs = 0L
            )
        }
        onStatusChangedListener?.invoke(
            EngineRuntimeStatus.AVAILABLE,
            "Stopped — ready",
            null
        )
    }

    fun seekTo(ms: Long): Unit = synchronized(lock) {
        val mp = player ?: return
        if (!prepared) return
        val dur = getDurationMs()
        val target = if (dur > 0L) ms.coerceIn(0L, dur) else ms.coerceAtLeast(0L)
        runCatching {
            mp.seekTo(target.toInt())
            _engineState.update { it.copy(positionMs = target) }
        }.onFailure { t ->
            val msg = "MediaPlayer seek failed: ${t.message ?: t::class.java.simpleName}"
            markError(msg)
            onErrorListener?.invoke(msg)
        }
    }

    fun setVolume(volume: Float) {
        activeVolume = volume.coerceIn(0f, 1f)
        runCatching { player?.setVolume(activeVolume, activeVolume) }
    }

    fun setSpeed(speed: Float) {
        activeSpeed = speed.coerceIn(0.5f, 2.0f)
        synchronized(lock) {
            val mp = player ?: return
            if (prepared && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && runCatching { mp.isPlaying }.getOrDefault(false)) {
                runCatching {
                    mp.playbackParams = PlaybackParams().setSpeed(activeSpeed)
                }
            }
        }
    }

    fun setPreferredDevice(device: AudioDeviceInfo?) {
        activeDevice = device
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { player?.setPreferredDevice(device) }
        }
    }

    fun getCurrentPositionMs(): Long =
        runCatching { if (prepared) player?.currentPosition?.toLong()?.coerceAtLeast(0L) ?: 0L else 0L }
            .getOrDefault(0L)

    fun getDurationMs(): Long =
        runCatching { if (prepared) player?.duration?.toLong()?.coerceAtLeast(0L) ?: 0L else 0L }
            .getOrDefault(0L)

    fun isCurrentlyPlaying(): Boolean =
        runCatching { prepared && player?.isPlaying == true }.getOrDefault(false)

    fun release() = synchronized(lock) {
        releaseInternal(resetStatus = true)
    }

    private fun releaseInternal(resetStatus: Boolean) {
        playerGeneration++
        prepared = false
        isPaused = false
        runCatching {
            player?.reset()
            player?.release()
        }
        player = null
        if (resetStatus) {
            _engineState.value = PlatformEngineState(
                runtimeStatus = EngineRuntimeStatus.AVAILABLE,
                isPrepared = false,
                isPlaying = false,
                isPaused = false,
                positionMs = 0L,
                durationMs = 0L,
                currentUri = null,
                lastError = null
            )
            onStatusChangedListener?.invoke(
                EngineRuntimeStatus.AVAILABLE,
                "Released — ready",
                null
            )
        }
    }

    private fun setDataSourceCompat(mp: MediaPlayer, uriString: String) {
        val uri = Uri.parse(uriString)
        when {
            uri.scheme == "file" -> {
                val path = uri.path ?: throw IllegalArgumentException("Empty file path in URI: $uriString")
                val file = File(path)
                if (!file.exists() || !file.canRead()) {
                    throw IllegalArgumentException("Local audio file not found or unreadable: $path")
                }
                FileInputStream(file).use { fis ->
                    mp.setDataSource(fis.fd)
                }
            }
            uri.scheme.isNullOrBlank() && uriString.startsWith("/") -> {
                val file = File(uriString)
                if (!file.exists() || !file.canRead()) {
                    throw IllegalArgumentException("Local audio file not found or unreadable: $uriString")
                }
                FileInputStream(file).use { fis ->
                    mp.setDataSource(fis.fd)
                }
            }
            else -> {
                mp.setDataSource(context, uri)
            }
        }
    }

    private fun emitStatus(status: EngineRuntimeStatus, detail: String, error: String?) {
        _engineState.update {
            it.copy(
                runtimeStatus = status,
                isPlaying = status == EngineRuntimeStatus.ACTIVE,
                lastError = error
            )
        }
        onStatusChangedListener?.invoke(status, detail, error)
    }

    private fun markError(message: String) {
        _engineState.update {
            it.copy(
                runtimeStatus = EngineRuntimeStatus.ERROR,
                isPrepared = false,
                isPlaying = false,
                isPaused = false,
                lastError = message
            )
        }
        onStatusChangedListener?.invoke(EngineRuntimeStatus.ERROR, message, message)
    }

    companion object {
        fun checkAvailability(
            context: Context,
            playerFactory: () -> MediaPlayer = { MediaPlayer() }
        ): EngineStatusSnapshot {
            val audioManager = context.getSystemService(AudioManager::class.java)
            if (audioManager == null) {
                return EngineStatusSnapshot(
                    id = AudioEngineId.PLATFORM_MEDIA,
                    status = EngineRuntimeStatus.UNSUPPORTED,
                    detail = "AudioManager system service unavailable",
                    lastError = "No AudioManager"
                )
            }
            return try {
                val probe = playerFactory()
                probe.release()
                EngineStatusSnapshot(
                    id = AudioEngineId.PLATFORM_MEDIA,
                    status = EngineRuntimeStatus.AVAILABLE,
                    detail = "Android MediaPlayer ready (API ${Build.VERSION.SDK_INT}; playback speed=${Build.VERSION.SDK_INT >= Build.VERSION_CODES.M})"
                )
            } catch (t: Throwable) {
                val msg = t.message ?: t::class.java.simpleName
                EngineStatusSnapshot(
                    id = AudioEngineId.PLATFORM_MEDIA,
                    status = EngineRuntimeStatus.ERROR,
                    detail = "MediaPlayer probe failed",
                    lastError = msg
                )
            }
        }

        private fun describeMediaError(what: Int, extra: Int): String {
            val whatStr = when (what) {
                MediaPlayer.MEDIA_ERROR_SERVER_DIED -> "MEDIA_ERROR_SERVER_DIED"
                MediaPlayer.MEDIA_ERROR_UNKNOWN -> "MEDIA_ERROR_UNKNOWN"
                else -> "code=$what"
            }
            val extraStr = when (extra) {
                MediaPlayer.MEDIA_ERROR_IO -> "MEDIA_ERROR_IO"
                MediaPlayer.MEDIA_ERROR_MALFORMED -> "MEDIA_ERROR_MALFORMED"
                MediaPlayer.MEDIA_ERROR_UNSUPPORTED -> "MEDIA_ERROR_UNSUPPORTED"
                MediaPlayer.MEDIA_ERROR_TIMED_OUT -> "MEDIA_ERROR_TIMED_OUT"
                else -> "extra=$extra"
            }
            return "Android MediaPlayer error ($whatStr / $extraStr)"
        }
    }
}
