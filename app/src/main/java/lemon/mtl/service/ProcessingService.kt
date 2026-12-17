package lemon.mtl.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import lemon.mtl.MainActivity
import lemon.mtl.ai.PipelineLog
import lemon.mtl.R
import lemon.mtl.domain.plainCopy

/**
 * Keeps a pipeline run or an export alive while the app is in the background.
 *
 * A foreground service is what stops Android's low-memory killer from taking
 * the process during a two-minute OCR pass, and the partial wake lock keeps the
 * CPU up when the screen turns off. The service is started when work begins,
 * updated from the view model's progress callbacks, and stopped when the work
 * ends - it never lingers on its own.
 *
 * `stopWithTask=false` in the manifest keeps a run alive when the app goes Home;
 * swiping the task away calls `onTaskRemoved`, which keeps the service while a
 * run is still executing and stops it otherwise. Closing a project does not
 * cancel a run: only Stop does.
 */
class ProcessingService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    /**
     * Keeps Wi-Fi out of power save while the screen is off. Translation is a
     * network stage, and a screen-off phone otherwise lets the radio nap
     * between packets; a chapter of one page per request felt it.
     */
    private var wifiLock: WifiManager.WifiLock? = null
    /** The service has called startForeground and has not stopped yet. */
    private var foreground = false

    private var title = "Lemon MTL"
    private var text = ""
    private var progress = -1
    private var pausable = false
    private var paused = false
    private var stoppable = true

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopEverything()
                return START_NOT_STICKY
            }

            ACTION_UPDATE -> {
                // A progress callback can arrive after the work ended, and the
                // service may already be gone. Calling startForeground again
                // from here resurrected it, which is how a finished run's
                // "Detecting ... (7/7)" stayed in the shade for ever.
                if (!foreground) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                readContent(intent)
                startForeground(NOTIFICATION_ID, buildNotification())
            }

            ACTION_SET_PAUSED -> {
                if (!foreground) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                paused = intent.getBooleanExtra(EXTRA_PAUSED, paused)
                startForeground(NOTIFICATION_ID, buildNotification())
            }

            ACTION_NOTIFICATION_PAUSE -> {
                ProcessingControls.pause()
                if (foreground) startForeground(NOTIFICATION_ID, buildNotification())
            }

            ACTION_NOTIFICATION_RESUME -> {
                ProcessingControls.resume()
                if (foreground) startForeground(NOTIFICATION_ID, buildNotification())
            }

            ACTION_NOTIFICATION_STOP -> {
                if (!ProcessingControls.stop()) stopEverything()
            }

            else -> {
                // Every entry point (start or update) must reach startForeground
                // within five seconds of startForegroundService.
                if (intent != null) readContent(intent)
                pausable = intent?.getBooleanExtra(EXTRA_PAUSABLE, false) == true
                paused = intent?.getBooleanExtra(EXTRA_PAUSED, false) == true
                stoppable = intent?.getBooleanExtra(EXTRA_STOPPABLE, true) == true
                startForeground(NOTIFICATION_ID, buildNotification())
                foreground = true
                alive = true
                acquireWakeLock()
                acquireWifiLock()
            }
        }
        return START_NOT_STICKY
    }

    private fun readContent(intent: Intent) {
        intent.getStringExtra(EXTRA_TITLE)?.let { title = it }
        intent.getStringExtra(EXTRA_TEXT)?.let { text = it }
        if (intent.hasExtra(EXTRA_PROGRESS)) {
            progress = intent.getIntExtra(EXTRA_PROGRESS, -1)
        }
    }

    private fun buildNotification(): Notification {
        ensureChannel()
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        fun action(code: Int, action: String, icon: Int, label: String): Notification.Action {
            val intent = Intent(this, ProcessingService::class.java).setAction(action)
            val pending = PendingIntent.getService(
                this,
                code,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return Notification.Action.Builder(icon, label, pending).build()
        }
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_lemon)
            .setContentTitle(plainCopy(title))
            .setContentText(plainCopy(text))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .apply {
                if (progress in 0..100) setProgress(100, progress, false)
                if (pausable) {
                    if (paused) {
                        addAction(
                            action(
                                2,
                                ACTION_NOTIFICATION_RESUME,
                                android.R.drawable.ic_media_play,
                                "Resume",
                            ),
                        )
                    } else {
                        addAction(
                            action(
                                1,
                                ACTION_NOTIFICATION_PAUSE,
                                android.R.drawable.ic_media_pause,
                                "Pause",
                            ),
                        )
                    }
                }
                if (stoppable) {
                    addAction(
                        action(
                            3,
                            ACTION_NOTIFICATION_STOP,
                            android.R.drawable.ic_menu_close_clear_cancel,
                            "Stop",
                        ),
                    )
                }
                // Without this the system may hold a foreground-service
                // notification back for several seconds; the user pressed Run
                // and saw nothing until the first page had already started.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                }
            }
            .build()
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(this, manager)
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val power = getSystemService(PowerManager::class.java) ?: return
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LemonMTL:processing").apply {
            setReferenceCounted(false)
            acquire(WAKE_LOCK_TIMEOUT_MS)
        }
    }

    @Suppress("DEPRECATION")
    private fun acquireWifiLock() {
        if (wifiLock?.isHeld == true) return
        val wifi = applicationContext.getSystemService(WifiManager::class.java) ?: return
        // HIGH_PERF is deprecated but is the mode that keeps the radio at full
        // power; LOW_LATENCY is for audio, not throughput. It is a no-op on
        // mobile data.
        wifiLock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "LemonMTL:wifi").apply {
            setReferenceCounted(false)
            runCatching { acquire() }
                .onFailure { PipelineLog.line("wifi lock failed: ${it.message}") }
        }
    }

    private fun stopEverything() {
        foreground = false
        alive = false
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        wifiLock?.let { if (it.isHeld) it.release() }
        wifiLock = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        foreground = false
        alive = false
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        wifiLock?.let { if (it.isHeld) it.release() }
        wifiLock = null
        super.onDestroy()
    }

    /**
     * The task was swiped from Recents. A run left behind used to stop here
     * because it lived in the view model, which dies with the task; that run
     * now lives on BackgroundRuns, so the service stays up and the run finishes (its
     * notification is the only UI). A paused run has nothing executing, so the
     * old behaviour - stop the service and let the next launch offer Resume -
     * is still right for it.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (lemon.mtl.vm.BackgroundRuns.executing) {
            lemon.mtl.vm.BackgroundRuns.markDetached()
        } else {
            stopEverything()
        }
        super.onTaskRemoved(rootIntent)
    }

    companion object {
        private const val CHANNEL_ID = "processing"
        private const val NOTIFICATION_ID = 41
        private const val FINISHED_ID = 42
        private const val WAKE_LOCK_TIMEOUT_MS = 6 * 60 * 60 * 1000L

        /**
         * The service is up. A progress update checks this before sending, so a
         * late callback after a stop neither restarts the service nor reposts
         * the ongoing notification.
         */
        @Volatile
        private var alive = false

        private const val ACTION_START = "lemon.mtl.action.PROCESSING_START"
        private const val ACTION_UPDATE = "lemon.mtl.action.PROCESSING_UPDATE"
        private const val ACTION_STOP = "lemon.mtl.action.PROCESSING_STOP"
        private const val ACTION_SET_PAUSED = "lemon.mtl.action.PROCESSING_SET_PAUSED"
        private const val ACTION_NOTIFICATION_PAUSE = "lemon.mtl.action.PROCESSING_NOTIFICATION_PAUSE"
        private const val ACTION_NOTIFICATION_RESUME = "lemon.mtl.action.PROCESSING_NOTIFICATION_RESUME"
        private const val ACTION_NOTIFICATION_STOP = "lemon.mtl.action.PROCESSING_NOTIFICATION_STOP"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_PROGRESS = "progress"
        private const val EXTRA_PAUSABLE = "pausable"
        private const val EXTRA_PAUSED = "paused"
        private const val EXTRA_STOPPABLE = "stoppable"

        private fun ensureChannel(context: Context, manager: NotificationManager) {
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(CHANNEL_ID, "Processing", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows progress for runs and exports."
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }

        /**
         * A silent notice for a run that ended while the app was in the
         * background - finished or failed. The channel is low-importance, so
         * this makes no sound: a finished run has already played the completion
         * chime, and a failed one stays quiet on purpose.
         */
        fun notice(context: Context, text: String) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            ensureChannel(context, manager)
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_lemon)
                .setContentTitle("Lemon MTL")
                .setContentText(plainCopy(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build()
            runCatching { manager.notify(FINISHED_ID, notification) }
                .onFailure { PipelineLog.line("finished notification failed: ${it.message}") }
        }

        fun start(
            context: Context,
            title: String,
            text: String,
            pausable: Boolean = false,
            stoppable: Boolean = true,
        ) {
            alive = true
            val intent = Intent(context, ProcessingService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_TEXT, text)
                .putExtra(EXTRA_PROGRESS, 0)
                .putExtra(EXTRA_PAUSABLE, pausable)
                .putExtra(EXTRA_PAUSED, false)
                .putExtra(EXTRA_STOPPABLE, stoppable)
            // A start from the background is refused on Android 12+; that must
            // not crash a run the user started.
            runCatching { context.startForegroundService(intent) }.onFailure {
                alive = false
                PipelineLog.line("processing service start failed: ${it.message}")
            }
        }

        fun update(context: Context, title: String, text: String, progress: Int) {
            if (!alive) return
            val intent = Intent(context, ProcessingService::class.java)
                .setAction(ACTION_UPDATE)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_TEXT, text)
                .putExtra(EXTRA_PROGRESS, progress.coerceIn(0, 100))
            // Allowed while our own foreground service runs; if it has already
            // gone away the update is simply not needed.
            runCatching { context.startService(intent) }
        }

        /** Reflects a run paused or resumed in the notification's action button. */
        fun setPaused(context: Context, paused: Boolean) {
            if (!alive) return
            val intent = Intent(context, ProcessingService::class.java)
                .setAction(ACTION_SET_PAUSED)
                .putExtra(EXTRA_PAUSED, paused)
            runCatching { context.startService(intent) }
        }

        /** Stops the service and removes its notification. */
        fun stop(context: Context) {
            alive = false
            val intent = Intent(context, ProcessingService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
            runCatching { context.stopService(Intent(context, ProcessingService::class.java)) }
        }
    }
}
