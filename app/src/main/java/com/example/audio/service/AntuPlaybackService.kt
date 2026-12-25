package com.example.audio.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState as PlatformPlaybackState
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.example.AntuAudioApplication
import com.example.MainActivity
import com.example.R
import com.example.core.model.PlaybackState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/**
 * Modern, resilient foreground mediaPlayback service using Android's native
 * [Notification.MediaStyle] paired with [MediaSession].
 *
 * Key stability guarantees:
 * - Reactively observes [PlaybackController.state] so metadata, artwork, play/pause,
 *   engine badge, and seek position stay reliably synchronized.
 * - Uses a fresh silent low-importance channel and omits setColorized(true) so OEM
 *   SystemUIs (OneUI, MIUI/HyperOS, ColorOS, Vivo, Realme) never suppress the card.
 * - Safely handles rapid stop-to-play transitions via [isStopping] guarding.
 * - Loads artwork off the main thread without calling Bitmap.recycle() while SystemUI
 *   may still be drawing it.
 */
class AntuPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateCollectorJob: Job? = null
    private var artworkLoadJob: Job? = null

    private var mediaSession: MediaSession? = null
    private var notificationManager: NotificationManager? = null
    private var noisyReceiverRegistered = false
    private var isInForeground = false
    private var isStopping = false

    private var cachedArtworkPath: String? = null
    private var cachedArtworkBitmap: Bitmap? = null
    private var lastSyncedKey: SyncKey? = null
    private var lastSyncedPosMs: Long = -1L

    private data class SyncKey(
        val trackId: Long?,
        val title: String,
        val artist: String,
        val album: String,
        val artworkPath: String?,
        val isPlaying: Boolean,
        val isPreparing: Boolean,
        val durationMs: Long,
        val speed: Float,
        val badge: String,
        val pipeline: String
    )

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                val app = application as AntuAudioApplication
                if (app.playbackController.state.value.isPlaying) {
                    app.playbackController.pause()
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate() {
        super.onCreate()
        isRunning = true
        isStopping = false
        notificationManager = getSystemService(NotificationManager::class.java)
        createChannel()

        val app = application as AntuAudioApplication
        val controller = app.playbackController

        runCatching {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(becomingNoisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(becomingNoisyReceiver, filter)
            }
            noisyReceiverRegistered = true
        }

        mediaSession = runCatching {
            MediaSession(this, "AntuMusicSession").apply {
                setFlags(
                    MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or
                        MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS
                )
                setCallback(object : MediaSession.Callback() {
                    override fun onPlay() = controller.resume()
                    override fun onPause() = controller.pause()
                    override fun onSkipToNext() = controller.skipNext()
                    override fun onSkipToPrevious() = controller.skipPrevious()
                    override fun onSeekTo(pos: Long) = controller.seekTo(pos)
                    override fun onStop() = stopPlaybackAndService(stopController = true)
                })
                isActive = true
            }
        }.getOrNull()

        // Ensure foreground promotion happens promptly on initial creation
        syncNotification(controller.state.value, forceForeground = true, forceRefresh = true)

        // Continuously observe live playback state so notification never freezes or desyncs
        stateCollectorJob = serviceScope.launch {
            controller.state.collectLatest { st ->
                if (!isStopping) {
                    syncNotification(st, forceForeground = false, forceRefresh = false)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val controller = (application as AntuAudioApplication).playbackController
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> controller.togglePlayPause()
            ACTION_NEXT -> controller.skipNext()
            ACTION_PREV -> controller.skipPrevious()
            ACTION_STOP -> {
                stopPlaybackAndService(stopController = true)
                return START_NOT_STICKY
            }
            ACTION_REFRESH -> {
                createChannel()
            }
        }

        if (isStopping) return START_NOT_STICKY

        val st = controller.state.value
        val startedFromForegroundReq = intent?.getBooleanExtra(EXTRA_START_FOREGROUND, false) == true
        val hasActiveMedia = st.currentTrack != null || st.isPlaying || st.isPreparing

        if (!hasActiveMedia && intent?.action != null && intent.action != ACTION_REFRESH) {
            stopPlaybackAndService(stopController = false)
            return START_NOT_STICKY
        }

        if (!hasActiveMedia && !startedFromForegroundReq) {
            stopPlaybackAndService(stopController = false)
            return START_NOT_STICKY
        }

        // If started with startForegroundService(), Android requires calling startForeground()
        // within a few seconds even if the track hasn't finished initializing yet.
        syncNotification(
            st = st,
            forceForeground = startedFromForegroundReq || st.isPlaying || st.isPreparing,
            forceRefresh = true
        )
        return if (st.isPlaying || st.isPreparing) START_STICKY else START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val controller = (application as AntuAudioApplication).playbackController
        if (!controller.state.value.isPlaying && !controller.state.value.isPreparing) {
            stopPlaybackAndService(stopController = true)
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun stopPlaybackAndService(stopController: Boolean) {
        if (isStopping) return
        isStopping = true
        isRunning = false

        artworkLoadJob?.cancel()
        if (stopController) {
            val controller = (application as AntuAudioApplication).playbackController
            controller.stop()
        }
        mediaSession?.isActive = false
        if (isInForeground) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            isInForeground = false
        }
        runCatching { notificationManager?.cancel(NOTIF_ID) }
        stopSelf()
    }

    private fun syncNotification(st: PlaybackState, forceForeground: Boolean, forceRefresh: Boolean) {
        if (isStopping) return

        val track = st.currentTrack
        val key = SyncKey(
            trackId = track?.id,
            title = track?.title ?: getString(R.string.app_name),
            artist = track?.artist ?: getString(R.string.app_name),
            album = track?.album ?: "",
            artworkPath = track?.artworkPath,
            isPlaying = st.isPlaying,
            isPreparing = st.isPreparing,
            durationMs = st.durationMs,
            speed = if (st.isPlaying) st.playbackSpeed.coerceAtLeast(0.5f) else 0f,
            badge = track?.qualityBadge ?: "",
            pipeline = "${st.telemetry.activeEngine.shortName} · ${st.telemetry.activeDecoder.shortName}"
        )

        val posJumped = lastSyncedPosMs < 0L || abs(st.positionMs - lastSyncedPosMs) > SEEK_SYNC_THRESHOLD_MS
        if (!forceRefresh && !forceForeground && key == lastSyncedKey && !posJumped) {
            return
        }

        val trackChanged = lastSyncedKey?.artworkPath != key.artworkPath
        lastSyncedKey = key
        lastSyncedPosMs = st.positionMs

        val artPath = track?.artworkPath
        if (trackChanged) {
            artworkLoadJob?.cancel()
            if (artPath.isNullOrBlank()) {
                cachedArtworkPath = null
                cachedArtworkBitmap = null
            } else if (artPath != cachedArtworkPath) {
                cachedArtworkPath = null
                cachedArtworkBitmap = null
                artworkLoadJob = serviceScope.launch {
                    val bmp = withContext(Dispatchers.IO) { decodeArtworkThumbnail(artPath) }
                    if (!isStopping && lastSyncedKey?.artworkPath == artPath) {
                        cachedArtworkPath = artPath
                        cachedArtworkBitmap = bmp
                        publishSessionAndNotification(st, bmp, forceForeground = false)
                    }
                }
            }
        }

        val activeArtwork = if (artPath != null && artPath == cachedArtworkPath) cachedArtworkBitmap else null
        publishSessionAndNotification(st, activeArtwork, forceForeground)
    }

    private fun publishSessionAndNotification(
        st: PlaybackState,
        artworkBitmap: Bitmap?,
        forceForeground: Boolean
    ) {
        if (isStopping) return

        val track = st.currentTrack
        val title = track?.title ?: getString(R.string.app_name)
        val artist = track?.artist ?: getString(R.string.app_name)
        val album = track?.album ?: ""
        val subLine = if (track != null && track.qualityBadge.isNotBlank()) {
            "$artist · ${track.qualityBadge}"
        } else if (track != null) {
            artist
        } else {
            getString(R.string.brand_tagline)
        }
        val pipelineInfo = "${st.telemetry.activeEngine.shortName} · ${st.telemetry.activeDecoder.shortName}"

        val session = mediaSession
        if (session != null) {
            runCatching {
                session.isActive = track != null || st.isPlaying || st.isPreparing
                val metaBuilder = MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                    .putString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST, artist)
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, album)
                    .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, title)
                    .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, subLine)
                    .putString(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION, pipelineInfo)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, st.durationMs.coerceAtLeast(0L))
                if (artworkBitmap != null && !artworkBitmap.isRecycled) {
                    metaBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artworkBitmap)
                    metaBuilder.putBitmap(MediaMetadata.METADATA_KEY_ART, artworkBitmap)
                    metaBuilder.putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, artworkBitmap)
                }
                session.setMetadata(metaBuilder.build())
            }

            runCatching {
                val pbState = when {
                    st.isPreparing -> PlatformPlaybackState.STATE_BUFFERING
                    st.isPlaying -> PlatformPlaybackState.STATE_PLAYING
                    track != null -> PlatformPlaybackState.STATE_PAUSED
                    else -> PlatformPlaybackState.STATE_STOPPED
                }
                session.setPlaybackState(
                    PlatformPlaybackState.Builder()
                        .setActions(
                            PlatformPlaybackState.ACTION_PLAY or
                                PlatformPlaybackState.ACTION_PAUSE or
                                PlatformPlaybackState.ACTION_PLAY_PAUSE or
                                PlatformPlaybackState.ACTION_STOP or
                                PlatformPlaybackState.ACTION_SKIP_TO_NEXT or
                                PlatformPlaybackState.ACTION_SKIP_TO_PREVIOUS or
                                PlatformPlaybackState.ACTION_SEEK_TO
                        )
                        .setState(
                            pbState,
                            st.positionMs.coerceAtLeast(0L),
                            if (st.isPlaying) st.playbackSpeed.coerceAtLeast(0.5f) else 0f,
                            SystemClock.elapsedRealtime()
                        )
                        .build()
                )
            }
        }

        val notification = buildMediaNotification(
            st = st,
            title = title,
            subtitle = subLine,
            pipelineInfo = pipelineInfo,
            artworkBitmap = artworkBitmap,
            session = session
        )

        val shouldBeForeground = forceForeground || st.isPlaying || st.isPreparing
        if (shouldBeForeground) {
            val promoted = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                } else {
                    startForeground(NOTIF_ID, notification)
                }
                true
            }.getOrDefault(false)
            isInForeground = promoted
            // Also post via NotificationManager so updates and initial card rendering
            // take effect immediately across all Android versions and OEM skins.
            runCatching { notificationManager?.notify(NOTIF_ID, notification) }
        } else if (track != null) {
            if (isInForeground) {
                runCatching { stopForeground(STOP_FOREGROUND_DETACH) }
                isInForeground = false
            }
            runCatching { notificationManager?.notify(NOTIF_ID, notification) }
        } else {
            if (isInForeground) {
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                isInForeground = false
            }
            runCatching { notificationManager?.cancel(NOTIF_ID) }
        }
    }

    @Suppress("DEPRECATION")
    private fun buildMediaNotification(
        st: PlaybackState,
        title: String,
        subtitle: String,
        pipelineInfo: String,
        artworkBitmap: Bitmap?,
        session: MediaSession?
    ): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val prevAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_notif_prev),
            "Previous",
            actionIntent(ACTION_PREV, 1)
        ).build()

        val playPauseAction = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (st.isPlaying) R.drawable.ic_notif_pause else R.drawable.ic_notif_play
            ),
            if (st.isPlaying) "Pause" else "Play",
            actionIntent(ACTION_PLAY_PAUSE, 2)
        ).build()

        val nextAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_notif_next),
            "Next",
            actionIntent(ACTION_NEXT, 3)
        ).build()

        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_notif_close),
            "Close",
            actionIntent(ACTION_STOP, 4)
        ).build()

        val mediaStyle = Notification.MediaStyle().apply {
            session?.let { setMediaSession(it.sessionToken) }
            setShowActionsInCompactView(0, 1, 2)
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }

        builder
            .setSmallIcon(R.drawable.ic_antu_monochrome_glyph)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setSubText(pipelineInfo)
            .setContentIntent(openApp)
            .setDeleteIntent(actionIntent(ACTION_STOP, 5))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(st.isPlaying || st.isPreparing)
            .setColor(0xFF353535.toInt())
            .setStyle(mediaStyle)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }

        if (artworkBitmap != null && !artworkBitmap.isRecycled) {
            builder.setLargeIcon(artworkBitmap)
        }

        return builder.build()
    }

    private fun decodeArtworkThumbnail(path: String): Bitmap? = runCatching {
        val file = File(path)
        if (!file.exists() || !file.isFile) return@runCatching null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        if (maxDim <= 0) return@runCatching null
        var sampleSize = 1
        while (maxDim / (sampleSize * 2) >= ARTWORK_MAX_PX) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeFile(path, opts)
    }.getOrNull()

    private fun actionIntent(action: String, reqCode: Int): PendingIntent =
        PendingIntent.getService(
            this,
            reqCode,
            Intent(this, AntuPlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            notificationManager?.createNotificationChannel(ch)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isRunning = false
        isStopping = true
        isInForeground = false
        stateCollectorJob?.cancel()
        artworkLoadJob?.cancel()
        serviceScope.cancel()
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(becomingNoisyReceiver) }
            noisyReceiverRegistered = false
        }
        // Do NOT recycle cachedArtworkBitmap — let GC reclaim it safely after SystemUI finishes drawing
        cachedArtworkBitmap = null
        cachedArtworkPath = null
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "antu_music_playback_v2"
        const val NOTIF_ID = 1001
        private const val ARTWORK_MAX_PX = 512
        private const val SEEK_SYNC_THRESHOLD_MS = 1500L

        const val EXTRA_START_FOREGROUND = "extra_start_foreground"
        const val ACTION_PLAY_PAUSE = "com.example.antu.PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.antu.NEXT"
        const val ACTION_PREV = "com.example.antu.PREV"
        const val ACTION_STOP = "com.example.antu.STOP"
        const val ACTION_REFRESH = "com.example.antu.REFRESH"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun ensureStartedOrRefreshed(context: Context, startForeground: Boolean = true) {
            val intent = Intent(context, AntuPlaybackService::class.java).apply {
                action = ACTION_REFRESH
                putExtra(EXTRA_START_FOREGROUND, startForeground)
            }
            runCatching {
                if (startForeground) {
                    ContextCompat.startForegroundService(context, intent)
                } else if (isRunning) {
                    context.startService(intent)
                }
            }.onFailure {
                // Fallback if startForegroundService throws in restricted background state
                runCatching {
                    if (isRunning) context.startService(intent)
                }
            }
        }
    }
}
