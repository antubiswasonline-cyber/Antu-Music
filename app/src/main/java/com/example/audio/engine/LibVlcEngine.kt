package com.example.audio.engine

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import com.example.core.model.AudioEngineId
import com.example.core.model.EngineRuntimeStatus
import com.example.core.model.EngineStatusSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import java.io.File
import java.util.zip.ZipFile

data class LibVlcEngineState(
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
 * Phase 5: Real optional VideoLAN libVLC (LGPL v2.1) audio playback backend wrapper.
 * Supports local paths, file:// URIs, content:// URIs (via ParcelFileDescriptor),
 * seek, pause/resume, stop, volume (0–100%), playback rate, and live event callbacks.
 */
class LibVlcEngine(private val context: Context) {

    val id: AudioEngineId = AudioEngineId.LIBVLC_BACKEND

    private val lock = Any()
    private var libVlc: LibVLC? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activePfd: ParcelFileDescriptor? = null

    private var prepared = false
    private var activeUri: String? = null
    private var activeVolume: Float = 1.0f
    private var activeSpeed: Float = 1.0f
    @Volatile
    private var pendingStartSeekMs: Long = 0L
    @Volatile
    private var sessionGeneration: Long = 0L

    private var onCompleteListener: (() -> Unit)? = null
    private var onErrorListener: ((String) -> Unit)? = null
    private var onStatusChangedListener: ((EngineRuntimeStatus, String, String?) -> Unit)? = null

    private val _engineState = MutableStateFlow(LibVlcEngineState())
    val engineState: StateFlow<LibVlcEngineState> = _engineState.asStateFlow()

    fun setCallbacks(
        onComplete: () -> Unit,
        onError: (String) -> Unit,
        onStatusChanged: ((EngineRuntimeStatus, String, String?) -> Unit)? = null
    ) {
        onCompleteListener = onComplete
        onErrorListener = onError
        onStatusChangedListener = onStatusChanged
    }

    private fun ensurePlayer(): MediaPlayer {
        val existing = mediaPlayer
        if (existing != null && libVlc != null) return existing

        val args = arrayListOf(
            "--no-video",
            "--no-sub-autodetect-file",
            "--aout=opensles",
            "--audio-time-stretch",
            "--quiet"
        )
        // Undo libvlcjni.so's std_logger_Open dup2(pipe, 1/2) hijack so harmless emulator GLES
        // shader logs and aout info prints are not emitted as E/VLC-std errors.
        val vlc = run {
            val savedForLoad = FfmpegNativeBridge.saveStdio()
            try {
                LibVLC.loadLibraries()
            } finally {
                if (savedForLoad) FfmpegNativeBridge.restoreStdio()
            }
            val savedForInit = FfmpegNativeBridge.saveStdio()
            try {
                LibVLC(context.applicationContext, args)
            } finally {
                if (savedForInit) FfmpegNativeBridge.restoreStdio()
            }
        }
        nativeLoaded = true
        cachedVersion = runCatching { LibVLC.version() }.getOrNull()
        val mp = MediaPlayer(vlc)
        mp.setEventListener { event ->
            val eventGen = sessionGeneration
            if (!prepared && event.type != MediaPlayer.Event.EncounteredError) return@setEventListener
            if (eventGen != sessionGeneration) return@setEventListener
            when (event.type) {
                MediaPlayer.Event.Playing -> {
                    val deferredSeek = pendingStartSeekMs
                    if (deferredSeek > 0L) {
                        pendingStartSeekMs = 0L
                        runCatching { mp.time = deferredSeek }
                    }
                    val dur = runCatching { mp.length.coerceAtLeast(0L) }.getOrDefault(_engineState.value.durationMs)
                    _engineState.update {
                        it.copy(
                            runtimeStatus = EngineRuntimeStatus.ACTIVE,
                            isPrepared = true,
                            isPlaying = true,
                            isPaused = false,
                            durationMs = dur,
                            lastError = null
                        )
                    }
                    onStatusChangedListener?.invoke(
                        EngineRuntimeStatus.ACTIVE,
                        "Playing via libVLC ${cachedVersion.orEmpty()}".trim(),
                        null
                    )
                }
                MediaPlayer.Event.Paused -> {
                    _engineState.update {
                        it.copy(
                            runtimeStatus = EngineRuntimeStatus.AVAILABLE,
                            isPlaying = false,
                            isPaused = true,
                            positionMs = runCatching { mp.time.coerceAtLeast(0L) }.getOrDefault(it.positionMs)
                        )
                    }
                    onStatusChangedListener?.invoke(
                        EngineRuntimeStatus.AVAILABLE,
                        "libVLC paused",
                        null
                    )
                }
                MediaPlayer.Event.Stopped -> {
                    _engineState.update {
                        it.copy(
                            runtimeStatus = EngineRuntimeStatus.AVAILABLE,
                            isPlaying = false,
                            isPaused = false
                        )
                    }
                }
                MediaPlayer.Event.TimeChanged -> {
                    val t = event.timeChanged.coerceAtLeast(0L)
                    _engineState.update { it.copy(positionMs = t) }
                }
                MediaPlayer.Event.LengthChanged -> {
                    val len = event.lengthChanged.coerceAtLeast(0L)
                    _engineState.update { it.copy(durationMs = len) }
                }
                MediaPlayer.Event.EndReached -> {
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
                        "libVLC playback completed",
                        null
                    )
                    onCompleteListener?.invoke()
                }
                MediaPlayer.Event.EncounteredError -> {
                    val msg = "libVLC playback error for ${activeUri ?: "stream"}"
                    markError(msg)
                    onErrorListener?.invoke(msg)
                }
            }
        }
        libVlc = vlc
        mediaPlayer = mp
        return mp
    }

    fun prepareAndPlay(
        uriString: String,
        volume: Float = 1.0f,
        speed: Float = 1.0f,
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true
    ): Unit = synchronized(lock) {
        sessionGeneration++
        closeActivePfd()
        activeUri = uriString
        activeVolume = volume.coerceIn(0f, 1f)
        activeSpeed = speed.coerceIn(0.5f, 2.0f)
        pendingStartSeekMs = startPositionMs.coerceAtLeast(0L)

        emitStatus(EngineRuntimeStatus.INITIALIZING, "Opening stream in libVLC…", null)

        try {
            val mp = ensurePlayer()
            val media = createMediaForUri(libVlc!!, uriString)
            media.addOption(":no-video")
            mp.media = media
            media.release()

            mp.volume = (activeVolume * 100f).toInt().coerceIn(0, 100)
            mp.rate = activeSpeed
            prepared = true
            if (autoPlay) {
                mp.play()
            }

            _engineState.update {
                it.copy(
                    runtimeStatus = if (autoPlay) EngineRuntimeStatus.ACTIVE else EngineRuntimeStatus.AVAILABLE,
                    isPrepared = true,
                    isPlaying = autoPlay,
                    isPaused = !autoPlay,
                    positionMs = startPositionMs.coerceAtLeast(0L),
                    currentUri = uriString,
                    lastError = null
                )
            }
            onStatusChangedListener?.invoke(
                if (autoPlay) EngineRuntimeStatus.ACTIVE else EngineRuntimeStatus.AVAILABLE,
                if (autoPlay) "Playing via libVLC ${cachedVersion.orEmpty()}".trim() else "libVLC prepared (paused)",
                null
            )
        } catch (t: Throwable) {
            pendingStartSeekMs = 0L
            closeActivePfd()
            prepared = false
            val msg = "libVLC failed to open: ${t.message ?: t::class.java.simpleName}"
            markError(msg)
            throw IllegalStateException(msg, t)
        }
    }

    private fun createMediaForUri(vlc: LibVLC, uriString: String): Media {
        val uri = Uri.parse(uriString)
        return when {
            uri.scheme == "file" -> {
                val path = uri.path ?: throw IllegalArgumentException("Empty file path: $uriString")
                val f = File(path)
                require(f.exists() && f.canRead()) { "Audio file missing or unreadable: $path" }
                Media(vlc, f.absolutePath)
            }
            uri.scheme.isNullOrBlank() && uriString.startsWith("/") -> {
                val f = File(uriString)
                require(f.exists() && f.canRead()) { "Audio file missing or unreadable: $uriString" }
                Media(vlc, f.absolutePath)
            }
            uri.scheme == "content" -> {
                val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    ?: throw IllegalArgumentException("Cannot open content URI: $uriString")
                activePfd = pfd
                Media(vlc, pfd.fileDescriptor)
            }
            else -> Media(vlc, uri)
        }
    }

    fun play(): Unit = synchronized(lock) {
        val mp = mediaPlayer ?: return
        if (!prepared) {
            val uri = activeUri ?: return
            prepareAndPlay(uri, activeVolume, activeSpeed, _engineState.value.positionMs)
            return
        }
        runCatching {
            mp.play()
            _engineState.update {
                it.copy(
                    runtimeStatus = EngineRuntimeStatus.ACTIVE,
                    isPlaying = true,
                    isPaused = false
                )
            }
            onStatusChangedListener?.invoke(EngineRuntimeStatus.ACTIVE, "Playing via libVLC", null)
        }.onFailure { markError(it.message ?: "libVLC play error") }
    }

    fun pause(): Unit = synchronized(lock) {
        val mp = mediaPlayer ?: return
        if (!prepared) return
        runCatching {
            mp.pause()
            _engineState.update {
                it.copy(
                    runtimeStatus = EngineRuntimeStatus.AVAILABLE,
                    isPlaying = false,
                    isPaused = true,
                    positionMs = mp.time.coerceAtLeast(0L)
                )
            }
            onStatusChangedListener?.invoke(EngineRuntimeStatus.AVAILABLE, "libVLC paused", null)
        }
    }

    fun resume() {
        play()
    }

    fun stop(): Unit = synchronized(lock) {
        sessionGeneration++
        pendingStartSeekMs = 0L
        prepared = false
        runCatching { mediaPlayer?.stop() }
        closeActivePfd()
        _engineState.update {
            it.copy(
                runtimeStatus = EngineRuntimeStatus.AVAILABLE,
                isPrepared = false,
                isPlaying = false,
                isPaused = false,
                positionMs = 0L
            )
        }
        onStatusChangedListener?.invoke(EngineRuntimeStatus.AVAILABLE, "libVLC stopped — ready", null)
    }

    fun seekTo(ms: Long): Unit = synchronized(lock) {
        val mp = mediaPlayer ?: return
        if (!prepared) return
        val dur = getDurationMs()
        val target = if (dur > 0L) ms.coerceIn(0L, dur) else ms.coerceAtLeast(0L)
        pendingStartSeekMs = 0L
        runCatching {
            mp.time = target
            _engineState.update { it.copy(positionMs = target) }
        }
    }

    fun setVolume(volume: Float) {
        activeVolume = volume.coerceIn(0f, 1f)
        runCatching { mediaPlayer?.volume = (activeVolume * 100f).toInt().coerceIn(0, 100) }
    }

    fun setSpeed(speed: Float) {
        activeSpeed = speed.coerceIn(0.5f, 2.0f)
        runCatching { mediaPlayer?.rate = activeSpeed }
    }

    fun getCurrentPositionMs(): Long =
        runCatching { if (prepared) mediaPlayer?.time?.coerceAtLeast(0L) ?: 0L else 0L }.getOrDefault(0L)

    fun getDurationMs(): Long =
        runCatching { if (prepared) mediaPlayer?.length?.coerceAtLeast(0L) ?: 0L else 0L }.getOrDefault(0L)

    fun isCurrentlyPlaying(): Boolean =
        runCatching { prepared && mediaPlayer?.isPlaying == true }.getOrDefault(false)

    fun release(): Unit = synchronized(lock) {
        sessionGeneration++
        pendingStartSeekMs = 0L
        prepared = false
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        runCatching { libVlc?.release() }
        libVlc = null
        closeActivePfd()
        _engineState.value = LibVlcEngineState(runtimeStatus = EngineRuntimeStatus.AVAILABLE)
    }

    private fun closeActivePfd() {
        runCatching { activePfd?.close() }
        activePfd = null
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
        @Volatile
        private var nativeLoaded: Boolean = false

        @Volatile
        private var cachedVersion: String? = null

        /**
         * Probes libVLC class & packaged native `.so` availability for the current device ABI
         * without eagerly loading `libvlcjni.so` at app startup (whose `JNI_OnLoad` installs
         * `std_logger_Open` redirecting process stdout/stderr to `E/VLC-std` logcat, which
         * causes harmless emulator GLES debug output to appear as VLC errors).
         */
        fun checkAvailability(context: Context): EngineStatusSnapshot {
            return try {
                Class.forName("org.videolan.libvlc.LibVLC")

                // If libVLC was already initialized in this process, report the live native version.
                if (nativeLoaded) {
                    val ver = cachedVersion ?: runCatching { LibVLC.version() }.getOrNull()?.also {
                        cachedVersion = it
                    }
                    return EngineStatusSnapshot(
                        id = AudioEngineId.LIBVLC_BACKEND,
                        status = EngineRuntimeStatus.AVAILABLE,
                        detail = "INSTALLED · libVLC ${ver ?: "3.6.5"} (LGPL v2.1) active"
                    )
                }

                val matchedAbi = findPackagedLibVlcAbi(context.applicationContext)
                if (matchedAbi != null) {
                    EngineStatusSnapshot(
                        id = AudioEngineId.LIBVLC_BACKEND,
                        status = EngineRuntimeStatus.AVAILABLE,
                        detail = "INSTALLED · libVLC 3.6.5 (LGPL v2.1) ready ($matchedAbi · lazy init)"
                    )
                } else {
                    EngineStatusSnapshot(
                        id = AudioEngineId.LIBVLC_BACKEND,
                        status = EngineRuntimeStatus.NOT_INSTALLED,
                        detail = "libvlc.so / libvlcjni.so not packaged for supported ABIs (${Build.SUPPORTED_ABIS.joinToString()})"
                    )
                }
            } catch (_: ClassNotFoundException) {
                EngineStatusSnapshot(
                    id = AudioEngineId.LIBVLC_BACKEND,
                    status = EngineRuntimeStatus.NOT_INSTALLED,
                    detail = "org.videolan.android:libvlc-all not present on classpath"
                )
            } catch (_: NoClassDefFoundError) {
                EngineStatusSnapshot(
                    id = AudioEngineId.LIBVLC_BACKEND,
                    status = EngineRuntimeStatus.NOT_INSTALLED,
                    detail = "org.videolan.android:libvlc-all not present on classpath"
                )
            } catch (t: Throwable) {
                val msg = t.message ?: t::class.java.simpleName
                EngineStatusSnapshot(
                    id = AudioEngineId.LIBVLC_BACKEND,
                    status = EngineRuntimeStatus.ERROR,
                    detail = "libVLC probe failed: $msg",
                    lastError = msg
                )
            }
        }

        private fun findPackagedLibVlcAbi(context: Context): String? {
            val appInfo = context.applicationInfo ?: return null

            // 1. Check extracted nativeLibraryDir (extractNativeLibs=true or older installs)
            val nativeDir = appInfo.nativeLibraryDir?.let { File(it) }
            if (nativeDir != null &&
                File(nativeDir, "libvlc.so").exists() &&
                File(nativeDir, "libvlcjni.so").exists()
            ) {
                return Build.SUPPORTED_ABIS.firstOrNull() ?: "native"
            }

            // 2. Check uncompressed APK / split APK zip entries (extractNativeLibs=false)
            val apkPaths = buildList {
                appInfo.sourceDir?.let { add(it) }
                appInfo.splitSourceDirs?.forEach { add(it) }
            }
            for (abi in Build.SUPPORTED_ABIS) {
                val vlcEntry = "lib/$abi/libvlc.so"
                val jniEntry = "lib/$abi/libvlcjni.so"
                for (apkPath in apkPaths) {
                    val found = runCatching {
                        ZipFile(apkPath).use { zip ->
                            zip.getEntry(vlcEntry) != null && zip.getEntry(jniEntry) != null
                        }
                    }.getOrDefault(false)
                    if (found) return abi
                }
            }
            return null
        }
    }
}
