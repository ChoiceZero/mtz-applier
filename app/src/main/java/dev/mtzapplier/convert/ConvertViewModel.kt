package dev.mtzapplier.convert

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.mtzapplier.MtzFile
import dev.mtzapplier.editor.IconPack
import dev.mtzapplier.editor.IconPacks
import dev.mtzapplier.editor.Images
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The icon pack opened for converting, as the screen shows it. */
data class ConvertSource(
    val set: IconSet,
    /** What it came as: a format, and the file name or installed app it came from. */
    val format: PackFormat,
    val origin: String,
    /** A few of its icons, for the preview. */
    val sample: List<File>,
    /** Tells apart each pack opened, so choices made for one don't carry over to the next. */
    val id: Long = System.nanoTime(),
)

/** What a long task is doing, and how far along it is (null while it can't tell). */
data class ConvertBusy(val label: String, val progress: Float? = null)

/** Where a converted pack goes. */
enum class ConvertAction { Save, Share, Apply, Edit }

/** A request for the activity. */
sealed interface ConvertEvent {
    data class Launch(val intent: Intent) : ConvertEvent
    /** Apply this theme with the Apply tab. */
    data class Apply(val file: File) : ConvertEvent
    /** Open this theme in the editor. */
    data class Edit(val file: File) : ConvertEvent
}

/** The Convert tab: opens an icon pack in one format and writes it in another. */
@OptIn(ExperimentalCoroutinesApi::class)
class ConvertViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<Application>()
    private val io = Dispatchers.IO.limitedParallelism(1)
    private val base get() = File(app.cacheDir, "convert")
    private val workDir get() = File(base, "source")
    private val outDir get() = File(base, "out")

    private val _source = MutableStateFlow<ConvertSource?>(null)
    val source: StateFlow<ConvertSource?> = _source

    private val _busy = MutableStateFlow<ConvertBusy?>(null)
    val busy: StateFlow<ConvertBusy?> = _busy

    private val _packs = MutableStateFlow<List<IconPack>>(emptyList())
    /** Icon packs installed on the phone. */
    val packs: StateFlow<List<IconPack>> = _packs

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private val _events = Channel<ConvertEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var appsCache: List<LauncherApp>? = null
    private fun apps(): List<LauncherApp> = appsCache ?: IconPackSources.launcherApps(app).also { appsCache = it }

    fun refreshPacks() {
        viewModelScope.launch { _packs.value = withContext(Dispatchers.IO) { IconPacks.installed(app) } }
    }

    private fun say(text: String) {
        viewModelScope.launch { _messages.send(text) }
    }

    private fun task(label: String, block: suspend () -> Unit) {
        if (_busy.value != null) return
        _busy.value = ConvertBusy(label)
        viewModelScope.launch {
            try {
                block()
            } catch (e: NotAnIconPackException) {
                say(e.message ?: "This isn't an icon pack.")
            } catch (e: Exception) {
                say("Something went wrong: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _busy.value = null
            }
        }
    }

    private fun progress(label: String): (Float) -> Unit {
        var last = -1
        return { f ->
            val pct = (f * 100).toInt()
            if (pct != last) {
                last = pct
                _busy.value = ConvertBusy(label, f)
            }
        }
    }

    private fun freshWork(): File = workDir.apply { deleteRecursively(); mkdirs() }

    /** Opens a `.mtz`, `.zip` or `.apk` the user picked. */
    fun openFile(uri: Uri) = task("Reading…") {
        val name = displayName(uri) ?: "Icons"
        val loaded = withContext(io) {
            _source.value = null
            val work = freshWork()
            val file = File(base, "input").apply { delete() }
            checkNotNull(app.contentResolver.openInputStream(uri)) { "couldn't open the file" }.use { src -> file.outputStream().use { src.copyTo(it) } }
            try {
                val format = IconPackFormats.detect(file)
                val set = if (format == PackFormat.Apk) {
                    IconPackSources.readApk(app, file, work, progress("Reading icons…"))
                } else {
                    IconPackFormats.read(file, work, name, apps())
                }
                ConvertSource(set, format, name, sample(set))
            } finally {
                file.delete()
            }
        }
        _source.value = loaded
    }

    /** Opens an icon pack installed on the phone. */
    fun openInstalled(pack: IconPack) = task("Reading ${pack.label}…") {
        val loaded = withContext(io) {
            _source.value = null
            val set = IconPackSources.readInstalled(app, pack.pkg, pack.label, freshWork(), progress("Reading ${pack.label}…"))
            ConvertSource(set, PackFormat.Apk, "Installed app", sample(set))
        }
        _source.value = loaded
    }

    fun clear() {
        _source.value = null
        viewModelScope.launch(io) { workDir.deleteRecursively() }
    }

    private fun sample(set: IconSet): List<File> = set.byPackage().values.mapNotNull { set.drawables[it] }.take(15)

    /** The file name a converted pack gets. */
    fun outputName(format: PackFormat, title: String): String {
        val base = MtzFile.safeFileName(title).removeSuffix(".mtz")
        val suffix = when (format) {
            PackFormat.MiuiIcons -> " icons"
            PackFormat.Adw -> " icon pack"
            PackFormat.Pictures -> " pictures"
            else -> ""
        }
        return "$base$suffix.${format.extension}"
    }

    /** Writes the opened pack as [format] and sends it where [action] says ([saveTo] for Save). */
    fun convert(format: PackFormat, title: String, options: ConvertOptions, action: ConvertAction, saveTo: Uri? = null) {
        val src = _source.value ?: return
        task("Converting…") {
            val (file, result) = withContext(io) {
                val set = src.set.copy(title = title.ifBlank { src.set.title }).narrowed(options, apps().mapTo(HashSet()) { it.pkg })
                outDir.deleteRecursively()
                outDir.mkdirs()
                val out = File(outDir, outputName(format, set.title))
                val preview = if (format == PackFormat.Mtz) IconPackSources.preview(set, options.shape)?.let { Images.jpg(it) } else null
                val result = IconPackFormats.write(
                    set, format, out,
                    IconPackSources.encoder(
                        size = options.size ?: IconPackSources.sizeFor(format),
                        shape = options.shape,
                        unshaped = listOfNotNull(set.back, set.mask, set.upon).mapNotNullTo(HashSet()) { set.drawables[it] },
                    ),
                    apps = apps(), preview = preview, progress = progress("Converting…"),
                )
                if (action == ConvertAction.Save && saveTo != null) {
                    checkNotNull(app.contentResolver.openOutputStream(saveTo, "wt")) { "couldn't write the file" }.use { o -> out.inputStream().use { it.copyTo(o) } }
                }
                out to result
            }
            val summary = summary(format, result)
            when (action) {
                ConvertAction.Save -> say("Saved ${file.name}: $summary")
                ConvertAction.Share -> _events.send(ConvertEvent.Launch(shareIntent(file)))
                ConvertAction.Apply -> _events.send(ConvertEvent.Apply(file))
                ConvertAction.Edit -> _events.send(ConvertEvent.Edit(file))
            }
            if (action != ConvertAction.Save && result.skipped > 0) say(summary)
        }
    }

    private fun summary(format: PackFormat, r: IconPackFormats.Result): String = when (format) {
        PackFormat.Adw -> buildString {
            append("${r.written} app${if (r.written == 1) "" else "s"} mapped")
            if (r.skipped > 0) append("; ${r.skipped} not on this phone kept as pictures only")
        }
        else -> buildString {
            append("${r.written} picture${if (r.written == 1) "" else "s"}")
            if (r.skipped > 0) append("; ${r.skipped} couldn't be read")
        }
    }

    private fun shareIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(app, app.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(if (file.extension == "zip") "application/zip" else "application/octet-stream")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, "Share icons")
    }

    private fun displayName(uri: Uri): String? = runCatching {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
}
