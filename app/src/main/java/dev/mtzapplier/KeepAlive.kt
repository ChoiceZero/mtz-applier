package dev.mtzapplier

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/** HyperOS settings that keep the keeper service from being killed. */
object KeepAlive {
    private const val SECURITY_CENTER = "com.miui.securitycenter"
    private const val AUTOSTART_ACTIVITY = "com.miui.permcenter.autostart.AutoStartManagementActivity"

    fun ignoresBatteryOptimizations(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /** Asks to leave battery optimization (one system dialog). */
    @SuppressLint("BatteryLife") // Sideloaded; keeping a foreground service alive is the point.
    fun batteryIntent(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))

    /** HyperOS's Autostart list, or the app's own settings page where it is missing. */
    fun autostartIntent(context: Context): Intent {
        val autostart = Intent().setClassName(SECURITY_CENTER, AUTOSTART_ACTIVITY)
        // PackageManager.resolveActivity, not Intent.resolveActivity: the latter returns an
        // explicit component without checking that it exists.
        return if (context.packageManager.resolveActivity(autostart, 0) != null) {
            autostart
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        }
    }
}
