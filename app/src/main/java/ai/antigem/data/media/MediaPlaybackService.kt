package ai.antigem.data.media

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat

/**
 * Lightweight mediaPlayback foreground service that keeps browser and YouTube WebView audio alive
 * when My Coder is minimized or the screen is turned off/locked.
 *
 * Holds a partial WakeLock & WifiLock only while media is playing (or briefly during track transitions
 * / notification resume), and releases them while paused to avoid draining battery while keeping the
 * WebView process alive so tapping Play from the notification always resumes instantly.
 */
class MediaPlaybackService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var isForeground = false
    private var pendingWakeRelease: Runnable? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Always satisfy Android's foreground service contract first before checking stop/inactive state.
        val notification = intent?.let {
            IntentCompat.getParcelableExtra(it, EXTRA_NOTIFICATION, Notification::class.java)
        } ?: YouTubeMediaSessionManager.buildCurrentNotification(this)

        if (!isForeground) {
            val entered = notification != null && runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        YouTubeMediaSessionManager.NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(YouTubeMediaSessionManager.NOTIFICATION_ID, notification)
                }
            }.onFailure {
                Log.w(TAG, "Could not start media foreground service: ${it.message}")
            }.isSuccess

            if (!entered) {
                stopSelf(startId)
                return START_NOT_STICKY
            }
            isForeground = true
        } else if (notification != null) {
            runCatching {
                getSystemService(NotificationManager::class.java)
                    ?.notify(YouTubeMediaSessionManager.NOTIFICATION_ID, notification)
            }
        }

        instance = this

        if (intent?.action == ACTION_STOP || !YouTubeMediaSessionManager.hasActiveSession()) {
            stopAndCleanup()
            return START_NOT_STICKY
        }

        val keepAwake = intent?.getBooleanExtra(EXTRA_KEEP_AWAKE, YouTubeMediaSessionManager.isCurrentlyPlaying())
            ?: YouTubeMediaSessionManager.isCurrentlyPlaying()
        val graceMs = intent?.getLongExtra(EXTRA_GRACE_MS, 0L) ?: 0L
        syncLocks(keepAwake, graceMs)

        return START_NOT_STICKY
    }

    private fun syncLocks(keepAwake: Boolean, graceMs: Long = 0L) {
        pendingWakeRelease?.let { mainHandler.removeCallbacks(it) }
        pendingWakeRelease = null

        if (keepAwake) {
            acquireLocks()
        } else if (graceMs > 0L) {
            // Keep locks briefly while YouTube transitions to the next video (autoplay/playlist) or resumes.
            acquireLocks()
            val r = Runnable {
                pendingWakeRelease = null
                if (!YouTubeMediaSessionManager.isCurrentlyPlaying()) {
                    releaseLocks()
                }
            }
            pendingWakeRelease = r
            mainHandler.postDelayed(r, graceMs)
        } else {
            releaseLocks()
        }
    }

    private fun acquireLocks() {
        if (wakeLock?.isHeld != true) {
            runCatching {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return@runCatching
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "antigem:browser-media").apply {
                    setReferenceCounted(false)
                    acquire(4 * 60 * 60 * 1000L) // 4-hour safety cap; refreshed on playback updates
                }
            }.onFailure { Log.w(TAG, "Failed to acquire media WakeLock: ${it.message}") }
        }
        if (wifiLock?.isHeld != true) {
            runCatching {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return@runCatching
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "antigem:browser-media-wifi").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.onFailure { Log.w(TAG, "Failed to acquire media WifiLock: ${it.message}") }
        }
    }

    private fun releaseLocks() {
        runCatching {
            wakeLock?.let { if (it.isHeld) it.release() }
            wakeLock = null
        }
        runCatching {
            wifiLock?.let { if (it.isHeld) it.release() }
            wifiLock = null
        }
    }

    private fun stopAndCleanup() {
        pendingWakeRelease?.let { mainHandler.removeCallbacks(it) }
        pendingWakeRelease = null
        releaseLocks()
        if (instance === this) instance = null
        if (isForeground) {
            isForeground = false
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
            }
        }
        stopSelf()
    }

    override fun onDestroy() {
        pendingWakeRelease?.let { mainHandler.removeCallbacks(it) }
        pendingWakeRelease = null
        releaseLocks()
        if (instance === this) instance = null
        isForeground = false
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MediaPlaybackService"
        private const val EXTRA_NOTIFICATION = "notification"
        private const val EXTRA_KEEP_AWAKE = "keep_awake"
        private const val EXTRA_GRACE_MS = "grace_ms"
        private const val ACTION_STOP = "ai.antigem.media.ACTION_STOP"

        @Volatile
        private var instance: MediaPlaybackService? = null

        fun startOrUpdate(
            context: Context,
            notification: Notification,
            keepAwake: Boolean,
            graceMs: Long = 0L
        ) {
            val running = instance
            if (running != null && running.isForeground) {
                running.mainHandler.post {
                    running.syncLocks(keepAwake, graceMs)
                }
                runCatching {
                    context.applicationContext
                        .getSystemService(NotificationManager::class.java)
                        ?.notify(YouTubeMediaSessionManager.NOTIFICATION_ID, notification)
                }
                return
            }

            val appCtx = context.applicationContext
            val intent = Intent(appCtx, MediaPlaybackService::class.java).apply {
                putExtra(EXTRA_NOTIFICATION, notification)
                putExtra(EXTRA_KEEP_AWAKE, keepAwake)
                putExtra(EXTRA_GRACE_MS, graceMs)
            }

            val started = runCatching {
                try {
                    appCtx.startService(intent)
                } catch (_: IllegalStateException) {
                    ContextCompat.startForegroundService(appCtx, intent)
                }
            }.onFailure {
                Log.w(TAG, "Falling back to direct notification: ${it.message}")
            }.isSuccess

            if (!started) {
                runCatching {
                    appCtx.getSystemService(NotificationManager::class.java)
                        ?.notify(YouTubeMediaSessionManager.NOTIFICATION_ID, notification)
                }
            }
        }

        /** Briefly wakes CPU while processing a Play/Next/Previous action from the notification while screen is off. */
        fun pulseWakeLock(context: Context, durationMs: Long = 15_000L) {
            val running = instance
            if (running != null) {
                running.mainHandler.post {
                    running.syncLocks(keepAwake = false, graceMs = durationMs)
                }
                return
            }
            runCatching {
                val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return@runCatching
                pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "antigem:browser-media-pulse").apply {
                    setReferenceCounted(false)
                    acquire(durationMs)
                }
            }
        }

        fun stop(context: Context) {
            val running = instance
            if (running != null) {
                running.mainHandler.post { running.stopAndCleanup() }
            }
            runCatching {
                context.applicationContext
                    .getSystemService(NotificationManager::class.java)
                    ?.cancel(YouTubeMediaSessionManager.NOTIFICATION_ID)
            }
        }
    }
}
