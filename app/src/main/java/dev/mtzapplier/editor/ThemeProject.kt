package dev.mtzapplier.editor

import java.io.File
import java.util.Properties

/** A path inside a theme, such as `icons/res/drawable-xxhdpi/com.android.chrome.png`. */
object ThemePath {
    /** Normalizes [path] and refuses anything that could leave the theme folder. */
    fun clean(path: String): String {
        val p = path.replace('\\', '/').trim('/')
        require(p.isNotEmpty()) { "empty path" }
        require(p.split('/').none { it.isEmpty() || it == "." || it == ".." }) { "bad path: $path" }
        return p
    }

    fun parent(path: String): String = path.substringBeforeLast('/', "")
    fun name(path: String): String = path.substringAfterLast('/')
}

/**
 * A theme being edited: the `.mtz` unpacked into a folder, with nested component zips
 * (`icons`, `lockscreen`, `com.android.systemui`…) unpacked into subfolders, so every editor just
 * reads and writes files. [ThemeArchive.pack] zips it back into a `.mtz`.
 *
 * ```
 * <dir>/theme/     the theme's files
 * <dir>/meta/      editor data that isn't part of the theme (original copy, builder settings)
 * <dir>/history/   undo and redo steps
 * <dir>/project.properties
 * ```
 *
 * Every change goes through [edit], which backs up what it touches, so it can be undone.
 */
class ThemeProject(val dir: File) {
    val id: String get() = dir.name
    val root = File(dir, "theme")
    val metaDir = File(dir, "meta")
    private val historyDir = File(dir, "history")
    private val propsFile = File(dir, "project.properties")

    fun file(path: String) = File(root, ThemePath.clean(path))
    fun exists(path: String) = file(path).exists()
    fun read(path: String): ByteArray? = file(path).takeIf { it.isFile }?.readBytes()
    fun readText(path: String): String? = read(path)?.toString(Charsets.UTF_8)

    /** Every file in the theme (or under [prefix]), as sorted relative paths. */
    fun files(prefix: String = ""): List<String> {
        val start = if (prefix.isEmpty()) root else file(prefix)
        if (!start.exists()) return emptyList()
        return start.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath }.sorted().toList()
    }

    /** The top-level parts of the theme: folders and files directly under the root. */
    fun parts(): List<String> = root.listFiles()?.map { it.name }?.sorted().orEmpty()

    fun size(): Long = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    // ---- project properties -------------------------------------------------------------

    fun props(): Properties = Properties().apply { if (propsFile.isFile) propsFile.inputStream().use { load(it) } }

    fun setProps(block: Properties.() -> Unit) {
        val p = props().apply(block)
        dir.mkdirs()
        propsFile.outputStream().use { p.store(it, null) }
    }

    /** The theme's title from description.xml, falling back to the name it was created with. */
    val title: String
        get() = ThemeDescription.parse(readText(ThemeDescription.FILE))["title"] ?: props().getProperty("name") ?: "Untitled theme"

    /** Top-level folders that are plain folders in the `.mtz`, not nested zips. */
    fun plainFolders(): Set<String> =
        ThemeArchive.FOLDERS + props().getProperty("folders").orEmpty().split(',').filter { it.isNotBlank() }

    /** Editor data kept beside the theme (lock screen builder settings, presets…). */
    fun metaProps(name: String): Properties = Properties().apply {
        val f = File(metaDir, "$name.properties")
        if (f.isFile) f.inputStream().use { load(it) }
    }

    fun setMetaProps(name: String, p: Properties) {
        metaDir.mkdirs()
        File(metaDir, "$name.properties").outputStream().use { p.store(it, null) }
    }

    // ---- editing and history ------------------------------------------------------------

    /**
     * Runs [block] as one undoable step called [label]. If it throws, everything it changed is
     * put back and the exception is rethrown. A step that changes nothing isn't recorded.
     */
    @Synchronized
    fun <T> edit(label: String, block: (ThemeEdit) -> T): T {
        val state = history()
        val seq = state.next
        val stepDir = File(historyDir, seq.toString())
        stepDir.deleteRecursively()
        val edit = ThemeEdit(this, File(stepDir, "before"))
        val result = try {
            block(edit)
        } catch (e: Throwable) {
            restore(edit.touched, File(stepDir, "before"))
            stepDir.deleteRecursively()
            throw e
        }
        if (edit.touched.isEmpty()) {
            stepDir.deleteRecursively()
            return result
        }
        writeStep(stepDir, label, edit.touched.toList())
        state.redo.forEach { File(historyDir, it.toString()).deleteRecursively() }
        val undo = (state.undo + seq).toMutableList()
        while (undo.size > MAX_STEPS) File(historyDir, undo.removeAt(0).toString()).deleteRecursively()
        saveHistory(History(undo, emptyList(), seq + 1))
        setProps { setProperty("updated", System.currentTimeMillis().toString()) }
        return result
    }

    val undoLabel: String? get() = history().undo.lastOrNull()?.let { stepLabel(it) }
    val redoLabel: String? get() = history().redo.lastOrNull()?.let { stepLabel(it) }

    /** Undoes the last step; returns its label, or null if there was nothing to undo. */
    @Synchronized
    fun undo(): String? {
        val state = history()
        val seq = state.undo.lastOrNull() ?: return null
        val stepDir = File(historyDir, seq.toString())
        val paths = stepPaths(stepDir)
        val after = File(stepDir, "after").apply { deleteRecursively() }
        for (path in paths) {
            val f = file(path)
            if (f.isFile) f.copyTo(File(after, path), overwrite = true)
        }
        restore(paths, File(stepDir, "before"))
        saveHistory(History(state.undo.dropLast(1), state.redo + seq, state.next))
        setProps { setProperty("updated", System.currentTimeMillis().toString()) }
        return stepLabel(seq)
    }

    /** Redoes the last undone step; returns its label, or null if there was nothing to redo. */
    @Synchronized
    fun redo(): String? {
        val state = history()
        val seq = state.redo.lastOrNull() ?: return null
        val stepDir = File(historyDir, seq.toString())
        restore(stepPaths(stepDir), File(stepDir, "after"))
        saveHistory(History(state.undo + seq, state.redo.dropLast(1), state.next))
        setProps { setProperty("updated", System.currentTimeMillis().toString()) }
        return stepLabel(seq)
    }

    /** Forgets every undo step (after replacing the whole theme, for example). */
    @Synchronized
    fun clearHistory() {
        historyDir.deleteRecursively()
    }

    private fun restore(paths: Collection<String>, from: File) {
        for (path in paths) {
            val saved = File(from, path)
            val target = file(path)
            if (saved.isFile) {
                target.parentFile?.mkdirs()
                saved.copyTo(target, overwrite = true)
            } else {
                target.delete()
                pruneEmptyParents(target)
            }
        }
    }

    internal fun pruneEmptyParents(file: File) {
        var parent = file.parentFile
        while (parent != null && parent != root && parent.isDirectory && parent.list()?.isEmpty() == true) {
            parent.delete()
            parent = parent.parentFile
        }
    }

    private data class History(val undo: List<Int>, val redo: List<Int>, val next: Int)

    private fun history(): History {
        val f = File(historyDir, "state.properties")
        if (!f.isFile) return History(emptyList(), emptyList(), 1)
        val p = Properties().apply { f.inputStream().use { load(it) } }
        fun ints(key: String) = p.getProperty(key).orEmpty().split(',').mapNotNull { it.toIntOrNull() }
        return History(ints("undo"), ints("redo"), p.getProperty("next")?.toIntOrNull() ?: 1)
    }

    private fun saveHistory(h: History) {
        historyDir.mkdirs()
        val p = Properties()
        p.setProperty("undo", h.undo.joinToString(","))
        p.setProperty("redo", h.redo.joinToString(","))
        p.setProperty("next", h.next.toString())
        File(historyDir, "state.properties").outputStream().use { p.store(it, null) }
    }

    private fun writeStep(stepDir: File, label: String, paths: List<String>) {
        stepDir.mkdirs()
        val p = Properties()
        p.setProperty("label", label)
        p.setProperty("count", paths.size.toString())
        paths.forEachIndexed { i, path -> p.setProperty("path.$i", path) }
        File(stepDir, "step.properties").outputStream().use { p.store(it, null) }
    }

    private fun stepProps(stepDir: File) = Properties().apply {
        val f = File(stepDir, "step.properties")
        if (f.isFile) f.inputStream().use { load(it) }
    }

    private fun stepPaths(stepDir: File): List<String> {
        val p = stepProps(stepDir)
        val count = p.getProperty("count")?.toIntOrNull() ?: 0
        return (0 until count).mapNotNull { p.getProperty("path.$it") }
    }

    private fun stepLabel(seq: Int): String? = stepProps(File(historyDir, seq.toString())).getProperty("label")

    companion object {
        const val MAX_STEPS = 40
    }
}

/** The changes of one [ThemeProject.edit] step. Each file is backed up the first time it's touched. */
class ThemeEdit internal constructor(val project: ThemeProject, private val backup: File) {
    internal val touched = LinkedHashSet<String>()

    private fun touch(path: String): File {
        val clean = ThemePath.clean(path)
        val f = project.file(clean)
        if (touched.add(clean) && f.isFile) f.copyTo(File(backup, clean), overwrite = true)
        return f
    }

    fun write(path: String, bytes: ByteArray) {
        val f = touch(path)
        f.parentFile?.mkdirs()
        f.writeBytes(bytes)
    }

    fun writeText(path: String, text: String) = write(path, text.toByteArray(Charsets.UTF_8))

    fun copy(path: String, from: File) {
        val f = touch(path)
        f.parentFile?.mkdirs()
        from.copyTo(f, overwrite = true)
    }

    /** Deletes a file, or a folder with everything in it. */
    fun delete(path: String) {
        val f = project.file(path)
        if (f.isDirectory) {
            f.walkTopDown().filter { it.isFile }.toList().forEach { touch(it.relativeTo(project.root).invariantSeparatorsPath) }
            f.deleteRecursively()
        } else if (f.exists()) {
            touch(path)
            f.delete()
        }
        project.pruneEmptyParents(f)
    }

    /** Moves a file or folder to [to], replacing what's there. */
    fun move(from: String, to: String) {
        val src = project.file(from)
        if (src.isDirectory) {
            for (f in src.walkTopDown().filter { it.isFile }.toList()) {
                val rel = f.relativeTo(src).invariantSeparatorsPath
                copy("$to/$rel", f)
            }
        } else if (src.isFile) {
            copy(to, src)
        }
        if (ThemePath.clean(from) != ThemePath.clean(to)) delete(from)
    }

    /** Reads, changes and writes back a component's theme values. */
    fun values(component: String, dark: Boolean = false, change: ThemeValues.() -> Unit) {
        val path = ThemeValues.path(component, dark)
        val values = ThemeValues.parse(project.readText(path))
        values.change()
        if (values.items.isEmpty()) delete(path) else writeText(path, values.toXml())
    }

    fun description(change: ThemeDescription.() -> Unit) {
        val d = ThemeDescription.parse(project.readText(ThemeDescription.FILE))
        d.change()
        writeText(ThemeDescription.FILE, d.toXml())
    }
}
