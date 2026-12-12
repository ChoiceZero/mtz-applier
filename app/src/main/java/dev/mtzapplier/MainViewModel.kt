package dev.mtzapplier

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<Application>()

    private val _theme = MutableStateFlow<LoadedTheme?>(null)
    /** The theme the user opened last, or null before the first one. */
    val theme: StateFlow<LoadedTheme?> = _theme

    private val _themes = MutableStateFlow(ThemesApp.state(application))
    val themes: StateFlow<ThemesState> = _themes

    private val _batteryOk = MutableStateFlow(KeepAlive.ignoresBatteryOptimizations(application))
    val batteryOk: StateFlow<Boolean> = _batteryOk

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    val keeperRunning: StateFlow<Boolean> = ThemeKeeper.running
    val keeperLastBlocked: StateFlow<Long?> = ThemeKeeper.lastBlocked

    private val _messages = Channel<String>(Channel.BUFFERED)
    /** One-off messages for the snackbar. */
    val messages = _messages.receiveAsFlow()

    init {
        ThemeKeeper.loadLastBlocked(application)
        viewModelScope.launch { _theme.value = withContext(Dispatchers.IO) { SavedTheme.load(app) } }
    }

    /** Takes the theme at [uri] (picked, shared or opened with this app) as the one to apply. */
    fun open(uri: Uri) = work {
        val loaded = try {
            withContext(Dispatchers.IO) { SavedTheme.import(app, uri) }
        } catch (e: NotAThemeException) {
            _messages.send(e.message ?: "This file isn't a theme.")
            return@work
        }
        _theme.value = loaded
        _messages.send("Opened ${loaded.info.title ?: loaded.file.name}. Tap Apply.")
    }

    /** Opens the theme at [uri] and sends it to Themes right away (the editor's Apply). */
    fun openAndApply(uri: Uri) = work {
        val loaded = try {
            withContext(Dispatchers.IO) { SavedTheme.import(app, uri) }
        } catch (e: NotAThemeException) {
            _messages.send(e.message ?: "This file isn't a theme.")
            return@work
        }
        _theme.value = loaded
        val handoff = withContext(Dispatchers.IO) { SavedTheme.apply(app) } ?: return@work
        _messages.send(handoff.message(reapplied = false))
        refresh()
    }

    fun apply(method: ApplyMethod) = work {
        val handoff = withContext(Dispatchers.IO) { SavedTheme.apply(app, method) }
        if (handoff == null) {
            _messages.send("Open a theme first.")
            return@work
        }
        _messages.send(handoff.message(reapplied = false))
        refresh()
    }

    fun setKeeper(on: Boolean) {
        if (on) ThemeKeeper.start(app) else ThemeKeeper.stop(app)
    }

    /**
     * Re-reads what may have changed while the app was in the background, and restarts Keep
     * theme if it is on (also showing its notification, if notifications were just allowed).
     */
    fun refresh() {
        ThemeKeeper.restore(app)
        _themes.value = ThemesApp.state(app)
        _batteryOk.value = KeepAlive.ignoresBatteryOptimizations(app)
        _theme.value = _theme.value?.copy(sentAt = SavedTheme.sentAt(app))
    }

    private fun work(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                _messages.send("Something went wrong: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _busy.value = false
            }
        }
    }
}
