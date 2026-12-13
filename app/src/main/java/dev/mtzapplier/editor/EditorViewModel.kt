package dev.mtzapplier.editor

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.mtzapplier.NotAThemeException
import dev.mtzapplier.SavedTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Where the editor tab is. The tab keeps a back stack of these. */
sealed interface EditorRoute {
    data object Library : EditorRoute
    data object Project : EditorRoute
    data object Details : EditorRoute
    data class Section(val key: String) : EditorRoute
    data object LockScreen : EditorRoute
    data object Aod : EditorRoute
    data object ClockWidget : EditorRoute
    data object Icons : EditorRoute
    data object IconApps : EditorRoute
    data object Colors : EditorRoute
    data object Presets : EditorRoute
    data object Fonts : EditorRoute
    data object Advanced : EditorRoute
    data class Files(val dir: String) : EditorRoute
    data class TextFile(val path: String) : EditorRoute
    data object Keys : EditorRoute
    data object Catalogue : EditorRoute
    data class NinePatchFile(val path: String) : EditorRoute
    data class MamlFile(val path: String) : EditorRoute
    data object Checker : EditorRoute
    data object Previews : EditorRoute
    data object Combine : EditorRoute
    data object Convert : EditorRoute
    data class Compare(val a: String, val b: String) : EditorRoute
}

/** A one-off message, with an action to undo the step it reports. */
data class EditorMessage(val text: String, val undoable: Boolean = false)

/** A request for the activity: share a file, or apply a theme with the applier. */
sealed interface EditorEvent {
    data class Launch(val intent: Intent) : EditorEvent
    data class Apply(val file: File) : EditorEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<Application>()
    val library = ProjectLibrary(application)

    /** Edits run one at a time, in order, off the main thread. */
    private val io = Dispatchers.IO.limitedParallelism(1)

    val routes = mutableStateListOf<EditorRoute>(EditorRoute.Library)
    val route get() = routes.last()

    private val _projects = MutableStateFlow<List<ProjectSummary>>(emptyList())
    val projects: StateFlow<List<ProjectSummary>> = _projects

    private val _project = MutableStateFlow<ThemeProject?>(null)
    val project: StateFlow<ThemeProject?> = _project

    /** Goes up after every change to the open theme, so screens read it again. */
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision

    private val _busy = MutableStateFlow<String?>(null)
    /** What a long task is doing, or null. */
    val busy: StateFlow<String?> = _busy

    private val _messages = Channel<EditorMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private val _events = Channel<EditorEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** Launcher apps, loaded once. */
    private var appsCache: List<AppEntry>? = null
    suspend fun apps(): List<AppEntry> = withContext(Dispatchers.IO) { appsCache ?: InstalledApps.launcher(app).also { appsCache = it } }

    init {
        refreshProjects()
    }

    fun navigate(route: EditorRoute) { routes += route }

    fun back(): Boolean {
        if (routes.size <= 1) return false
        routes.removeAt(routes.lastIndex)
        if (routes.last() == EditorRoute.Library) {
            _project.value = null
            refreshProjects()
        }
        return true
    }

    fun refreshProjects() {
        viewModelScope.launch { _projects.value = withContext(io) { library.summaries() } }
    }

    private fun say(text: String, undoable: Boolean = false) {
        viewModelScope.launch { _messages.send(EditorMessage(text, undoable)) }
    }

    /** Runs a long task with a busy label; failures become a message. */
    private fun task(label: String, block: suspend () -> Unit) {
        if (_busy.value != null) return
        _busy.value = label
        viewModelScope.launch {
            try {
                block()
            } catch (e: ProtectedThemeException) {
                say(e.message!!)
            } catch (e: NotAThemeException) {
                say(e.message ?: "This file isn't a theme.")
            } catch (e: Exception) {
                say("Something went wrong: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _busy.value = null
            }
        }
    }

    private fun openProject(p: ThemeProject) {
        _project.value = p
        _revision.value++
        routes.clear()
        routes += EditorRoute.Library
        routes += EditorRoute.Project
    }

    fun open(id: String) {
        library.project(id)?.let { openProject(it) }
    }

    fun create(template: Template, title: String, author: String) = task("Creating…") {
        val p = withContext(io) { library.create(template, title.ifBlank { "My theme" }, author.ifBlank { "Me" }) }
        refreshProjects()
        openProject(p)
        if (template == Template.FontOnly) navigate(EditorRoute.Fonts)
    }

    /** A new font-only theme with the open theme's fonts. */
    fun createFontOnly(@Suppress("UNUSED_PARAMETER") font: File?) = task("Creating…") {
        val src = _project.value
        val p = withContext(io) {
            val designer = ThemeDescription.parse(src?.readText(ThemeDescription.FILE)).let { it["designer"] ?: it["author"] } ?: "Me"
            val np = library.create(Template.FontOnly, (src?.title ?: "My") + " font", designer)
            if (src != null && src.file("fonts").isDirectory) {
                np.edit("Copy fonts") { e -> src.files("fonts").forEach { e.copy(it, src.file(it)) } }
            }
            Previews.font(np)?.let { b -> np.edit("Make font preview") { it.write("preview/preview_fonts_0.jpg", Images.jpg(b)) } }
            np.clearHistory()
            np
        }
        refreshProjects()
        openProject(p)
        navigate(EditorRoute.Fonts)
    }

    fun import(uri: Uri) = task("Importing…") {
        val p = withContext(io) { library.import(uri) }
        refreshProjects()
        openProject(p)
        say("Imported ${p.title}.")
    }

    /** Opens the theme the applier tab holds for editing. */
    fun importApplied() = task("Importing…") {
        val file = withContext(io) { SavedTheme.file(app) } ?: run { say("Open a theme in Apply first."); return@task }
        val p = withContext(io) { library.importFile(file, file.name) }
        refreshProjects()
        openProject(p)
        say("Imported ${p.title}.")
    }

    /** Opens a theme made elsewhere in the app (icons from Convert) for editing. */
    fun importFile(file: File) = task("Importing…") {
        val p = withContext(io) { library.importFile(file, file.name) }
        refreshProjects()
        openProject(p)
        say("Imported ${p.title}.")
    }

    fun duplicate(id: String) = task("Duplicating…") {
        withContext(io) { library.project(id)?.let { library.duplicate(it) } }
        refreshProjects()
    }

    fun delete(id: String) = task("Deleting…") {
        withContext(io) { library.project(id)?.let { library.delete(it) } }
        refreshProjects()
        say("Theme deleted.")
    }

    fun share(id: String? = null) = task("Packing…") {
        val p = (id?.let { library.project(it) } ?: _project.value) ?: return@task
        val file = withContext(io) { library.pack(p) }
        _events.send(EditorEvent.Launch(library.shareIntent(file)))
    }

    fun exportTo(uri: Uri) = task("Saving…") {
        val p = _project.value ?: return@task
        withContext(io) { library.exportTo(p, uri) }
        say("Saved ${p.title}.")
    }

    /** Packs the theme and hands it to the applier, which sends it to Themes. */
    fun applyNow() = task("Packing…") {
        val p = _project.value ?: return@task
        val file = withContext(io) { library.pack(p) }
        _events.send(EditorEvent.Apply(file))
    }

    /**
     * Makes one undoable change to the open theme. [block] runs off the main thread, so it may
     * decode pictures and read apps.
     */
    fun edit(label: String, message: String? = null, block: (ThemeEdit) -> Unit) {
        val p = _project.value ?: return
        viewModelScope.launch {
            try {
                withContext(io) { p.edit(label, block) }
                _revision.value++
                say(message ?: label, undoable = true)
            } catch (e: Exception) {
                say("Couldn't ${label.replaceFirstChar { it.lowercase() }}: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /** A long task on the open theme that isn't one step (preview images, icon packs). */
    fun work(label: String, block: suspend (ThemeProject) -> String?) = task(label) {
        val p = _project.value ?: return@task
        val msg = withContext(io) { block(p) }
        _revision.value++
        refreshProjects()
        msg?.let { say(it, undoable = true) }
    }

    /** Replaces the open theme's [part] with the one in the `.mtz` at [uri]. */
    fun take(part: ThemePart, uri: Uri) = task("Opening…") {
        val name = library.displayName(uri)?.substringBeforeLast('.') ?: "That theme"
        val dir = withContext(io) { library.unpackTemp(uri) }
        take(part, dir, name)
    }

    /** Replaces the open theme's [part] with the one in the library theme [id]. */
    fun take(part: ThemePart, id: String) = task("Copying…") {
        val src = withContext(io) { library.project(id) } ?: return@task
        take(part, src.root, src.title)
    }

    private suspend fun take(part: ThemePart, otherRoot: File, name: String) {
        val p = _project.value ?: return
        val found = withContext(io) {
            ThemeParts.has(otherRoot, part).also { if (it) p.edit("Use ${part.label} from $name") { e -> ThemeParts.take(e, otherRoot, part) } }
        }
        if (!found) return say("$name has nothing for ${part.label}.")
        _revision.value++
        refreshProjects()
        say("Now using ${part.label} from $name.", undoable = true)
    }

    fun undo() {
        val p = _project.value ?: return
        viewModelScope.launch {
            val label = withContext(io) { p.undo() }
            _revision.value++
            say(if (label != null) "Undid: $label" else "Nothing to undo")
        }
    }

    fun redo() {
        val p = _project.value ?: return
        viewModelScope.launch {
            val label = withContext(io) { p.redo() }
            _revision.value++
            say(if (label != null) "Redid: $label" else "Nothing to redo")
        }
    }

    fun message(text: String) = say(text)

    /** Reads from the open theme off the main thread. */
    suspend fun <T> read(block: (ThemeProject) -> T): T? {
        val p = _project.value ?: return null
        return withContext(Dispatchers.IO) { block(p) }
    }
}
