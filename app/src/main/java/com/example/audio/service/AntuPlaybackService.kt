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
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState as PlatformPlaybackState
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.AntuAudioApplication
import com.example.MainActivity
import com.example.R
import com.example.core.model.AudioTrackItem
import com.example.core.model.PlaybackState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Standard Android foreground playback service for Antu Music (platform SDK only, no Media3):
 * - Holds a platform [MediaSession] so Android, lockscreens, and Bluetooth headsets treat Antu Music
 *   as an active music player and keep playback controls wired.
 * - Holds a [PowerManager.PARTIAL_WAKE_LOCK] strictly while audio is actively playing so playback
 *   continues smoothly with the screen off or while switching apps.
 * - Listens for [AudioManager.ACTION_AUDIO_BECOMING_NOISY] to pause automatically when headphones
 *   or Bluetooth audio disconnect.
 * - Safely updates the notification via [NotificationManager.notify] when already running to avoid
 *   Android 12+ `ForegroundServiceStartNotAllowedException` during background audio-focus transitions.
 */
class AntuPlaybackService : Service() {

    private var mediaSession: MediaSession? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var noisyReceiverRegistered = false
    private var isInForeground = false
    private var cachedArtworkPath: String? = null
    private var cachedArtworkBitmap: Bitmap? = null
    private var lastDiagStatus: String? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                (application as? AntuAudioApplication)?.playbackController?.pauseFromNoisyAudio()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isServiceRunning.set(true)
        ensureChannel()
        initMediaSession()
        initWakeLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val app = application as? AntuAudioApplication ?: return START_NOT_STICKY
        when (intent?.action) {
            ACTION_TOGGLE -> app.playbackController.togglePlayPause()
            ACTION_NEXT -> app.playbackController.skipNext()
            ACTION_PREV -> app.playbackController.skipPrevious()
            ACTION_STOP -> {
                app.playbackController.stop()
                releasePlaybackResources()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val state = app.playbackController.state.value
        val track = state.currentTrack
        if (track == null) {
            releasePlaybackResources()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        val artwork = loadArtworkBitmap(track.artworkPath)
        syncState(state, track, artwork)
        val notification = buildNotification(
            title = track.title,
            subtitle = "${track.artist} · ${track.qualityBadge}",
            isPlaying = state.isPlaying,
            artwork = artwork
        )
        promoteOrNotify(notification)
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val app = application as? AntuAudioApplication
        val isPlaying = app?.playbackController?.state?.value?.isPlaying == true
        if (!isPlaying) {
            releasePlaybackResources()
            stopForegroundCompat()
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        isServiceRunning.set(false)
        activeInstance = null
        releasePlaybackResources()
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun initMediaSession() {
        val app = application as? AntuAudioApplication ?: return
        val session = MediaSession(this, "AntuMusicSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    app.playbackController.resume()
                }

                override fun onPause() {
                    app.playbackController.pause()
                }

                override fun onSkipToNext() {
                    app.playbackController.skipNext()
                }

                override fun onSkipToPrevious() {
                    app.playbackController.skipPrevious()
                }

                override fun onStop() {
                    app.playbackController.stop()
                }

                override fun onSeekTo(pos: Long) {
                    app.playbackController.seekTo(pos)
                }
            })
            val openAppIntent = PendingIntent.getActivity(
                this@AntuPlaybackService,
                0,
                Intent(this@AntuPlaybackService, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            setSessionActivity(openAppIntent)
            isActive = true
        }
        mediaSession = session
        activeInstance = this
    }

    private fun initWakeLock() {
        val pm = getSystemService(PowerManager::class.java) ?: return
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "AntuMusic::PlaybackWakeLock"
        ).apply {
            setReferenceCounted(false)
        }
    }

    private fun updateFromState(state: PlaybackState) {
        val track = state.currentTrack
        if (track == null) {
            releasePlaybackResources()
            stopForegroundCompat()
            stopSelf()
            return
        }
        val artwork = loadArtworkBitmap(track.artworkPath)
        syncState(state, track, artwork)
        val notification = buildNotification(
            title = track.title,
            subtitle = "${track.artist} · ${track.qualityBadge}",
            isPlaying = state.isPlaying,
            artwork = artwork
        )
        val nm = getSystemService(NotificationManager::class.java)
        checkNotificationHealth(nm)
        val isActuallyPosted = nm != null && runCatching {
            nm.activeNotifications.any { it.id == NOTIFICATION_ID }
        }.getOrDefault(false)

        if (isInForeground && isActuallyPosted) {
            runCatching { nm.notify(NOTIFICATION_ID, notification) }
                .onFailure {
                    Log.w(TAG, "notify() failed: ${it.message}")
                    logNotifDiagOnce("ERROR", "notify() failed: ${it::class.java.simpleName}: ${it.message}")
                }
        } else {
            promoteOrNotify(notification)
        }
    }

    private fun syncState(state: PlaybackState, track: AudioTrackItem, artwork: Bitmap?) {
        updateWakeLock(state.isPlaying)
        updateNoisyReceiver(state.isPlaying)
        updateMediaSession(state, track, artwork)
    }

    private fun updateWakeLock(shouldHold: Boolean) {
        val wl = wakeLock ?: return
        runCatching {
            if (shouldHold) {
                if (!wl.isHeld) wl.acquire(WAKE_LOCK_TIMEOUT_MS)
            } else {
                if (wl.isHeld) wl.release()
            }
        }
    }

    private fun updateNoisyReceiver(shouldRegister: Boolean) {
        if (shouldRegister && !noisyReceiverRegistered) {
            runCatching {
                ContextCompat.registerReceiver(
                    this,
                    becomingNoisyReceiver,
                    IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                noisyReceiverRegistered = true
            }
        } else if (!shouldRegister && noisyReceiverRegistered) {
            runCatching { unregisterReceiver(becomingNoisyReceiver) }
            noisyReceiverRegistered = false
        }
    }

    private fun updateMediaSession(state: PlaybackState, track: AudioTrackItem, artwork: Bitmap?) {
        val session = mediaSession ?: return
        val subtitle = "${track.artist} · ${track.qualityBadge}"
        val metadataBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, track.id.toString())
            .putString(MediaMetadata.METADATA_KEY_TITLE, track.title)
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, track.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, track.artist)
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, subtitle)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, track.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, state.durationMs.coerceAtLeast(0L))
        if (artwork != null && !artwork.isRecycled) {
            metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
            metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ART, artwork)
        }
        runCatching {
            session.setMetadata(metadataBuilder.build())
        }.onFailure { err ->
            Log.w(TAG, "MediaSession setMetadata failed: ${err.message}")
            logNotifDiagOnce("WARN", "MediaSession metadata failed: ${err::class.java.simpleName}")
        }

        val psState = when {
            state.isPreparing -> PlatformPlaybackState.STATE_BUFFERING
            state.isPlaying -> PlatformPlaybackState.STATE_PLAYING
            state.lastError != null -> PlatformPlaybackState.STATE_ERROR
            else -> PlatformPlaybackState.STATE_PAUSED
        }
        val actions = PlatformPlaybackState.ACTION_PLAY or
            PlatformPlaybackState.ACTION_PAUSE or
            PlatformPlaybackState.ACTION_PLAY_PAUSE or
            PlatformPlaybackState.ACTION_SKIP_TO_NEXT or
            PlatformPlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlatformPlaybackState.ACTION_SEEK_TO or
            PlatformPlaybackState.ACTION_STOP
        val pbState = PlatformPlaybackState.Builder()
            .setActions(actions)
            .setState(
                psState,
                state.positionMs.coerceAtLeast(0L),
                if (state.isPlaying) state.playbackSpeed else 0f,
                SystemClock.elapsedRealtime()
            )
            .build()
        runCatching {
            session.setPlaybackState(pbState)
            session.isActive = true
        }.onFailure { err ->
            Log.w(TAG, "MediaSession setPlaybackState failed: ${err.message}")
            logNotifDiagOnce("WARN", "MediaSession state failed: ${err::class.java.simpleName}")
        }
    }

    private fun promoteOrNotify(notification: Notification) {
        val nm = getSystemService(NotificationManager::class.java)
        checkNotificationHealth(nm)
        val promoted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        }.onFailure { err ->
            val msg = "startForeground failed: ${err::class.java.simpleName}: ${err.message}"
            Log.w(TAG, msg)
            logNotifDiagOnce("ERROR", msg)
        }.getOrDefault(false)

        if (promoted) {
            isInForeground = true
            val posted = nm != null && runCatching {
                nm.activeNotifications.any { it.id == NOTIFICATION_ID }
            }.getOrDefault(true)
            if (posted) {
                logNotifDiagOnce("INFO", "Media notification active (ch=$CHANNEL_ID)")
            } else {
                runCatching { nm?.notify(NOTIFICATION_ID, notification) }
                logNotifDiagOnce("WARN", "startForeground succeeded but notification missing; re-posted via notify()")
            }
        } else {
            runCatching {
                nm?.notify(NOTIFICATION_ID, notification)
            }.onFailure { err ->
                logNotifDiagOnce("ERROR", "Fallback notify() failed: ${err::class.java.simpleName}: ${err.message}")
            }
        }
    }

    private fun checkNotificationHealth(nm: NotificationManager?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                logNotifDiagOnce("WARN", "POST_NOTIFICATIONS permission denied")
                return
            }
        }
        if (nm != null && !nm.areNotificationsEnabled()) {
            logNotifDiagOnce("WARN", "Notifications disabled in system app settings")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            val ch = nm.getNotificationChannel(CHANNEL_ID)
            if (ch != null && ch.importance == NotificationManager.IMPORTANCE_NONE) {
                logNotifDiagOnce("WARN", "Channel '$CHANNEL_ID' is blocked in system settings")
            }
        }
    }

    private fun logNotifDiagOnce(level: String, message: String) {
        val key = "$level:$message"
        if (lastDiagStatus == key) return
        lastDiagStatus = key
        val app = application as? AntuAudioApplication ?: return
        serviceScope.launch {
            runCatching { app.repository.logDiagnostic("NOTIF", level, message) }
        }
    }

    private fun releasePlaybackResources() {
        updateWakeLock(false)
        updateNoisyReceiver(false)
    }

    private fun stopForegroundCompat() {
        isInForeground = false
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            // Clean up legacy IMPORTANCE_LOW channel that OEM ROMs frequently hide from shade/status bar.
            runCatching { nm.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Antu Music Playback",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Media playback controls in notification panel and lock screen"
                    setSound(null, null)
                    enableVibration(false)
                    enableLights(false)
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(ch)
            } else if (existing.importance == NotificationManager.IMPORTANCE_NONE) {
                Log.w(TAG, "Playback notification channel is blocked (IMPORTANCE_NONE)")
                logNotifDiagOnce("WARN", "Channel '$CHANNEL_ID' is blocked in system settings")
            }
        }
    }

    private fun loadArtworkBitmap(path: String?): Bitmap? {
        if (path.isNullOrBlank()) {
            cachedArtworkPath = null
            cachedArtworkBitmap = null
            return null
        }
        if (path == cachedArtworkPath && cachedArtworkBitmap?.isRecycled == false) {
            return cachedArtworkBitmap
        }
        val decoded = runCatching {
            val isContentUri = path.startsWith("content://") || path.startsWith("file://")
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (isContentUri) {
                val uri = Uri.parse(path)
                contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
            } else {
                val file = File(path)
                if (!file.exists() || !file.canRead()) return@runCatching null
                BitmapFactory.decodeFile(path, bounds)
            }
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            if (maxDim <= 0) return@runCatching null
            var sample = 1
            while (maxDim / sample > 256) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            if (isContentUri) {
                val uri = Uri.parse(path)
                contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
            } else {
                BitmapFactory.decodeFile(path, opts)
            }
        }.getOrNull()
        cachedArtworkPath = path
        cachedArtworkBitmap = decoded
        return decoded
    }

    private fun buildNotification(
        title: String,
        subtitle: String,
        isPlaying: Boolean,
        artwork: Bitmap?
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setBadgeIconType(Notification.BADGE_ICON_NONE)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        mediaSession?.sessionToken?.let { token ->
            mediaStyle.setMediaSession(token)
        }

        val prevIcon = Icon.createWithResource(this, R.drawable.ic_notif_prev)
        val toggleIcon = Icon.createWithResource(
            this,
            if (isPlaying) R.drawable.ic_notif_pause else R.drawable.ic_notif_play
        )
        val nextIcon = Icon.createWithResource(this, R.drawable.ic_notif_next)
        val closeIcon = Icon.createWithResource(this, R.drawable.ic_notif_close)

        builder
            .setContentTitle(title)
            .setContentText(subtitle)
            .setSmallIcon(R.drawable.ic_stat_antu_music)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setShowWhen(false)
            .setAutoCancel(false)
            .setLocalOnly(true)
            .setContentIntent(openAppIntent)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setColorized(false)
            .setStyle(mediaStyle)
            .addAction(
                Notification.Action.Builder(
                    prevIcon,
                    "Previous",
                    serviceAction(ACTION_PREV, 1)
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    toggleIcon,
                    if (isPlaying) "Pause" else "Play",
                    serviceAction(ACTION_TOGGLE, 2)
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    nextIcon,
                    "Next",
                    serviceAction(ACTION_NEXT, 3)
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    closeIcon,
                    "Close",
                    serviceAction(ACTION_STOP, 4)
                ).build()
            )

        if (artwork != null && !artwork.isRecycled) {
            builder.setLargeIcon(artwork)
        }
        if (!isPlaying) {
            builder.setDeleteIntent(serviceAction(ACTION_STOP, 4))
        }

        return builder.build()
    }

    private fun serviceAction(action: String, reqCode: Int): PendingIntent {
        val intent = Intent(this, AntuPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            reqCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    companion object {
        private const val TAG = "AntuPlaybackService"
        private const val LEGACY_CHANNEL_ID = "antu_music_playback"
        const val CHANNEL_ID = "antu_music_playback_v2"
        private const val NOTIFICATION_ID = 1001
        private const val WAKE_LOCK_TIMEOUT_MS = 4 * 60 * 60 * 1000L // 4 hours safety ceiling

        const val ACTION_UPDATE = "com.example.audio.ACTION_UPDATE"
        const val ACTION_TOGGLE = "com.example.audio.ACTION_TOGGLE"
        const val ACTION_NEXT = "com.example.audio.ACTION_NEXT"
        const val ACTION_PREV = "com.example.audio.ACTION_PREV"
        const val ACTION_STOP = "com.example.audio.ACTION_STOP"

        private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        private val isServiceRunning = AtomicBoolean(false)

        @Volatile
        private var activeInstance: AntuPlaybackService? = null

        fun startOrUpdate(context: Context, allowStartFromBackground: Boolean = false) {
            val existing = activeInstance
            val app = context.applicationContext as? AntuAudioApplication
            if (isServiceRunning.get() && existing != null && app != null) {
                if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                    existing.updateFromState(app.playbackController.state.value)
                } else {
                    mainHandler.post {
                        activeInstance?.updateFromState(app.playbackController.state.value)
                    }
                }
                return
            }
            if (!allowStartFromBackground && !isServiceRunning.get()) return
            val intent = Intent(context, AntuPlaybackService::class.java).apply {
                action = ACTION_UPDATE
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.onFailure { err ->
                Log.w(TAG, "Unable to start AntuPlaybackService: ${err.message}")
            }
        }

        fun stop(context: Context) {
            activeInstance?.releasePlaybackResources()
            val intent = Intent(context, AntuPlaybackService::class.java)
            runCatching { context.stopService(intent) }
        }
    }
}
