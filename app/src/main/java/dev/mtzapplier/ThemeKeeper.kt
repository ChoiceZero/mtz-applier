package dev.mtzapplier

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
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.DateFormat
import java.util.Date

/**
 * Keeps a theme applied through the Themes app's trial entry point. HyperOS treats such a theme
 * as a trial: when the trial runs out, the Themes app sends the ordered broadcast
 * [ACTION_CHECK_TIME_UP] and its own receiver switches back to the default theme. While
 * [ThemeKeeperService] runs, it takes that broadcast first (highest priority) and aborts it, the
 * same way MTZ Tester's "Keep This Theme" service does.
 *
 * The service is a foreground service with an ongoing notification, so the user can always see
 * that it is active, and HyperOS is less likely to kill it.
 */
object ThemeKeeper {
    const val ACTION_CHECK_TIME_UP = "miui.intent.action.CHECK_TIME_UP"
    private const val TAG = "ThemeKeeper"
    private const val PREFS = "theme_keeper"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LAST_BLOCKED = "last_blocked"

    private val _running = MutableStateFlow(false)
    /** Whether the service is up in this process. */
    val running: StateFlow<Boolean> = _running

    private val _lastBlocked = MutableStateFlow<Long?>(null)
    /** When a revert was last blocked, or null if none was yet. */
    val lastBlocked: StateFlow<Long?> = _lastBlocked

    /** Only the trial-over broadcast is stopped, and only when it can be (ordered). */
    fun shouldAbort(action: String?, ordered: Boolean): Boolean = ordered && action == ACTION_CHECK_TIME_UP

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** On from the first theme applied until the user turns it off. Survives reboots and updates. */
    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun loadLastBlocked(context: Context) {
        _lastBlocked.value = prefs(context).getLong(KEY_LAST_BLOCKED, 0L).takeIf { it > 0 }
    }

    fun start(context: Context) {
        prefs(context).edit().putBoolean(KEY_ENABLED, true).apply()
        startService(context)
    }

    fun stop(context: Context) {
        prefs(context).edit().putBoolean(KEY_ENABLED, false).apply()
        context.stopService(Intent(context, ThemeKeeperService::class.java))
    }

    /** Starts the service if the user left it on, after a reboot, an update or an app start. */
    fun restore(context: Context) {
        if (isEnabled(context)) startService(context)
    }

    private fun startService(context: Context) {
        try {
            ContextCompat.startForegroundService(context, Intent(context, ThemeKeeperService::class.java))
        } catch (e: IllegalStateException) {
            // Android 12+ refuses foreground services started from the background in some cases
            // (ForegroundServiceStartNotAllowedException); the app starts it again on next open.
            Log.w(TAG, "couldn't start the keeper service", e)
        }
    }

    internal fun onRunning(running: Boolean) {
        _running.value = running
    }

    internal fun onBlocked(context: Context) {
        val now = System.currentTimeMillis()
        prefs(context).edit().putLong(KEY_LAST_BLOCKED, now).apply()
        _lastBlocked.value = now
        Log.i(TAG, "blocked a theme revert")
    }
}

class ThemeKeeperService : Service() {
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!ThemeKeeper.shouldAbort(intent.action, isOrderedBroadcast)) return
            abortBroadcast()
            ThemeKeeper.onBlocked(context)
            notificationManager().notify(NOTIFICATION_ID, notification())
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ThemeKeeper.loadLastBlocked(this)
        createChannel()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), type)
        } catch (e: RuntimeException) {
            // A sticky restart while the app is in the background may not go foreground on
            // Android 12+. Give up quietly; opening the app or the next boot starts it again.
            Log.w("ThemeKeeper", "couldn't go foreground", e)
            stopSelf()
            return
        }
        val filter = IntentFilter(ThemeKeeper.ACTION_CHECK_TIME_UP).apply { priority = IntentFilter.SYSTEM_HIGH_PRIORITY }
        // The broadcast comes from the Themes app, so the receiver has to be exported.
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        registered = true
        ThemeKeeper.onRunning(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ThemeKeeper.stop(this)
            return START_NOT_STICKY
        }
        // Shows the notification again in case it was posted before notifications were allowed,
        // which Android hides for good.
        if (registered) notificationManager().notify(NOTIFICATION_ID, notification())
        // If HyperOS kills the process anyway, Android brings the service back when it can.
        return START_STICKY
    }

    override fun onDestroy() {
        if (registered) unregisterReceiver(receiver)
        ThemeKeeper.onRunning(false)
        super.onDestroy()
    }

    private fun notificationManager() = getSystemService(NotificationManager::class.java)

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Keep theme", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Shows while MTZ Applier keeps your theme from switching back to the default."
            setShowBadge(false)
        }
        notificationManager().createNotificationChannel(channel)
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, ThemeKeeperService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val reapply = PendingIntent.getActivity(
            this, 2,
            Intent(this, ReapplyActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val blocked = ThemeKeeper.lastBlocked.value
        val text = if (blocked == null) {
            "Keeping your theme from switching back to the default."
        } else {
            "Keeping your theme. It last stopped a switch back to the default at " +
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(blocked)) + "."
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Theme kept")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .addAction(0, "Reapply", reapply)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "keep_theme"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "dev.mtzapplier.action.STOP_KEEPING_THEME"
    }
}

/** Brings the keeper back after a reboot or an update of the app. */
class ThemeKeeperRestarter : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> ThemeKeeper.restore(context)
        }
    }
}
