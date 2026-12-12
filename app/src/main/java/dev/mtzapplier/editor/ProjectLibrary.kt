package dev.mtzapplier.editor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

/** How a new theme starts. */
enum class Template(val label: String, val description: String) {
    Light("Light", "Bright wallpaper, dark text, light panels"),
    Dark("Dark", "Deep wallpaper, light text, dark panels"),
    Blank("Blank", "Only the details; add the parts you want"),
    FontOnly("Font only", "A theme that changes just the system font"),
}

/** A theme in the library, as the list shows it. */
data class ProjectSummary(
    val id: String,
    val title: String,
    val designer: String?,
    val updated: Long,
    val parts: List<String>,
    val size: Long,
    /** A picture for the card: the home preview or the wallpaper. */
    val thumbnail: File?,
)

/** The editor's theme library: every theme being edited, kept in app storage. */
class ProjectLibrary(private val context: Context) {
    private val base = File(context.filesDir, "editor/projects").apply { mkdirs() }
    private val shareDir get() = File(context.cacheDir, "share").apply { mkdirs() }

    fun project(id: String): ThemeProject? = File(base, id).takeIf { File(it, "theme").isDirectory }?.let { ThemeProject(it) }

    fun all(): List<ThemeProject> = base.listFiles()?.filter { File(it, "theme").isDirectory }?.map { ThemeProject(it) }.orEmpty()

    fun summary(p: ThemeProject): ProjectSummary {
        val d = ThemeDescription.parse(p.readText(ThemeDescription.FILE))
        val thumb = listOf("preview/preview_launcher_0.jpg", Catalog.WALLPAPER, "preview/preview_fonts_0.jpg")
            .map { p.file(it) }.firstOrNull { it.isFile }
        return ProjectSummary(
            id = p.id,
            title = p.title,
            designer = d["designer"] ?: d["author"],
            updated = p.props().getProperty("updated")?.toLongOrNull() ?: p.dir.lastModified(),
            parts = p.parts().filter { it != ThemeDescription.FILE && !it.startsWith(".") },
            size = p.size(),
            thumbnail = thumb,
        )
    }

    fun summaries(): List<ProjectSummary> = all().map { summary(it) }.sortedByDescending { it.updated }

    private fun newProject(name: String): ThemeProject {
        val p = ThemeProject(File(base, UUID.randomUUID().toString()))
        p.root.mkdirs()
        p.setProps {
            setProperty("name", name)
            setProperty("created", System.currentTimeMillis().toString())
            setProperty("updated", System.currentTimeMillis().toString())
        }
        return p
    }

    /** Starts a theme from [template]. Its starting state is kept for before/after views. */
    fun create(template: Template, title: String, author: String): ThemeProject {
        val p = newProject(title)
        val ui = SystemVersion.DEFAULT.uiVersion
        p.edit("Start from ${template.label}") { e ->
            e.writeText(ThemeDescription.FILE, ThemeDescription.new(title, author, ui).toXml())
            when (template) {
                Template.Light -> starter(e, dark = false)
                Template.Dark -> starter(e, dark = true)
                Template.Blank, Template.FontOnly -> Unit
            }
        }
        p.clearHistory()
        saveOriginal(p)
        return p
    }

    private fun starter(e: ThemeEdit, dark: Boolean) {
        val (top, bottom) = if (dark) 0xFF141A33.toInt() to 0xFF3B1E4A.toInt() else 0xFFFFE3C7.toInt() to 0xFFB9D7FF.toInt()
        e.write(Catalog.WALLPAPER, Images.jpg(Images.gradient(Previews.W, Previews.H, top, bottom)))
        e.write(Catalog.LOCK_WALLPAPER, Images.jpg(Images.gradient(Previews.W, Previews.H, bottom, top)))
        val preset = Preset.BUILT_IN.first()
        ThemeTools.applyPalette(e, preset.light, dark = false)
        ThemeTools.applyPalette(e, preset.dark, dark = true)
        val text = if (dark) "#FFFFFFFF" else "#FF1B1B1F"
        e.values(Catalog.SYSTEMUI) { set("color", "status_bar_textColor_darkmode", "#FFFFFFFF"); set("color", "status_bar_textColor", "#FF1B1B1F") }
        e.values(Catalog.HOME) { set("color", "icon_title_text", text) }
        e.values(Catalog.MIUI) { set("color", "window_background_light", if (dark) "#FF121218" else "#FFF8F6FB") }
        e.write("${Catalog.ICON_DIR}/icon_mask.png", Images.png(IconArt.mask(IconShape.Squircle)))
        e.writeText(LockscreenSpec.MANIFEST, LockscreenSpec().toManifest())
    }

    /** Imports the theme at [uri] (a `.mtz`, or a `.zip`/`.bak` backup of one). */
    fun import(uri: Uri): ThemeProject {
        val tmp = File(context.cacheDir, "import-${System.nanoTime()}.mtz")
        try {
            val input = checkNotNull(context.contentResolver.openInputStream(uri)) { "couldn't open the file" }
            input.use { src -> tmp.outputStream().use { src.copyTo(it) } }
            return importFile(tmp, displayName(uri))
        } finally {
            tmp.delete()
        }
    }

    fun importFile(file: File, name: String?): ThemeProject {
        val p = newProject(name?.substringBeforeLast('.') ?: "Imported theme")
        try {
            val expanded = ThemeArchive.expand(file, p.root)
            p.setProps { setProperty("folders", expanded.folders.joinToString(",")) }
            p.metaDir.mkdirs()
            file.copyTo(File(p.metaDir, "original.mtz"), overwrite = true)
        } catch (e: Exception) {
            p.dir.deleteRecursively()
            throw e
        }
        return p
    }

    private fun saveOriginal(p: ThemeProject) {
        p.metaDir.mkdirs()
        ThemeArchive.pack(p.root, File(p.metaDir, "original.mtz"), p.plainFolders())
    }

    /** The theme as it was imported or created, unpacked into the cache (for before/after). */
    fun original(p: ThemeProject): ThemeProject? {
        val src = File(p.metaDir, "original.mtz").takeIf { it.isFile } ?: return null
        val dir = File(context.cacheDir, "original/${p.id}")
        val marker = File(dir, ".stamp")
        if (!marker.isFile || marker.readText() != src.lastModified().toString()) {
            dir.deleteRecursively()
            runCatching { ThemeArchive.expand(src, File(dir, "theme"), requireDescription = false) }.getOrElse { return null }
            marker.writeText(src.lastModified().toString())
        }
        return ThemeProject(dir)
    }

    fun duplicate(p: ThemeProject): ThemeProject {
        val copy = newProject(p.title + " copy")
        p.root.copyRecursively(copy.root, overwrite = true)
        p.metaDir.takeIf { it.isDirectory }?.copyRecursively(copy.metaDir, overwrite = true)
        copy.setProps { setProperty("folders", p.props().getProperty("folders").orEmpty()) }
        copy.edit("Rename copy") { it.description { this["title"] = p.title + " (copy)" } }
        copy.clearHistory()
        return copy
    }

    fun delete(p: ThemeProject) {
        p.dir.deleteRecursively()
        File(context.cacheDir, "original/${p.id}").deleteRecursively()
    }

    /** Packs [p] into a `.mtz` in the cache and returns it. */
    fun pack(p: ThemeProject): File {
        val name = dev.mtzapplier.MtzFile.safeFileName(p.title)
        shareDir.listFiles()?.forEach { it.delete() }
        val out = File(shareDir, name)
        ThemeArchive.pack(p.root, out, p.plainFolders())
        return out
    }

    fun exportTo(p: ThemeProject, uri: Uri) {
        val packed = pack(p)
        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "couldn't write the file" }.use { out ->
            packed.inputStream().use { it.copyTo(out) }
        }
    }

    fun shareIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("application/octet-stream")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, "Share theme")
    }

    fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }
    }.getOrNull()

    /** Unpacks another theme (a file the user picked) for combining. */
    fun unpackTemp(uri: Uri): File {
        val tmp = File(context.cacheDir, "combine.mtz")
        val dir = File(context.cacheDir, "combine").apply { deleteRecursively() }
        checkNotNull(context.contentResolver.openInputStream(uri)) { "couldn't open the file" }.use { src -> tmp.outputStream().use { src.copyTo(it) } }
        try {
            ThemeArchive.expand(tmp, dir)
        } finally {
            tmp.delete()
        }
        return dir
    }
}
