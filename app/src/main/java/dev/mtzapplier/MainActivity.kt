package dev.mtzapplier

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import dev.mtzapplier.ui.AboutScreen
import dev.mtzapplier.ui.AppTheme
import dev.mtzapplier.ui.MainScreen

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
            AppTheme {
                var about by rememberSaveable { mutableStateOf(false) }
                BackHandler(enabled = about) { about = false }
                AnimatedContent(
                    targetState = about,
                    transitionSpec = {
                        val direction = if (targetState) 1 else -1
                        (slideInHorizontally { it / 4 * direction } + fadeIn()) togetherWith
                            (slideOutHorizontally { -it / 4 * direction } + fadeOut())
                    },
                    label = "screen",
                ) { showAbout ->
                    if (showAbout) {
                        AboutScreen(onBack = { about = false }, onOpenIntent = ::open)
                    } else {
                        MainScreen(
                            model = model,
                            // Applying turns Keep theme on too, and both need its notification shown.
                            onApply = { method ->
                                askForNotifications()
                                model.apply(method)
                            },
                            onKeeper = { on ->
                                if (on) askForNotifications()
                                model.setKeeper(on)
                            },
                            onOpenIntent = ::open,
                            onAbout = { about = true },
                        )
                    }
                }
            }
        }
    }

    /** Opens a settings page or link; a phone without an app for it just does nothing. */
    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        model.refresh()
    }

    /** Keep theme's notification is hidden on Android 13+ until the user allows notifications. */
    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
    }

    /** A theme opened with this app from a file manager, or shared to it. */
    private fun handle(intent: Intent?) {
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
        if (uri != null) model.open(uri)
    }
}
