package dev.mtzapplier.editor

import dev.mtzapplier.NotAThemeException
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** The theme was bought from the Themes store: it carries rights files and can't be edited. */
class ProtectedThemeException : IOException("This theme was bought from the Themes store and is protected, so it can't be edited.")

/**
 * Unpacks a `.mtz` (or a `.zip`/`.bak` backup of one) into a [ThemeProject] folder and packs it
 * back. Inside a `.mtz`, most parts are zips themselves (`icons`, `lockscreen`,
 * `com.android.systemui`…); a few are plain folders ([FOLDERS]).
 */
object ThemeArchive {
    /** Parts stored as plain folders in a `.mtz`; every other folder is packed as a nested zip. */
    val FOLDERS = setOf("wallpaper", "preview", "fonts", "ringtones", "boots", "audio")

    private const val MAX_TOTAL_BYTES = 1L shl 30
    private const val MAX_ENTRIES = 50_000

    /** What [expand] found. */
    data class Expanded(
        /** Top-level folders that were plain folders (not nested zips) in the file. */
        val folders: Set<String>,
        val hasDescription: Boolean,
    )

    fun isZip(file: File): Boolean = file.isFile && file.length() >= 4 && file.inputStream().use { input ->
        val b = ByteArray(4)
        input.read(b) == 4 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte() && b[2].toInt() == 3 && b[3].toInt() == 4
    }

    /**
     * Unpacks [zip] into [into] (which should be empty). Throws [NotAThemeException] if it isn't
     * a zip, and [ProtectedThemeException] if it's a theme bought from the store.
     */
    fun expand(zip: File, into: File, requireDescription: Boolean = true): Expanded {
        val folders = LinkedHashSet<String>()
        var hasDescription = false
        var total = 0L
        val nested = ArrayList<Pair<String, File>>()
        into.mkdirs()
        try {
            ZipFile(zip).use { z ->
                val entries = z.entries().toList()
                if (entries.size > MAX_ENTRIES) throw NotAThemeException("This file has too many entries to be a theme.")
                if (entries.any { isRightsEntry(it.name) }) throw ProtectedThemeException()
                for (entry in entries) {
                    val name = safeName(entry.name) ?: continue
                    if (entry.isDirectory) {
                        if ('/' !in name) folders += name
                        continue
                    }
                    if (name == ThemeDescription.FILE) hasDescription = true
                    val target = File(into, name)
                    if ('/' in name) {
                        folders += name.substringBefore('/')
                    }
                    if (target.isDirectory) continue
                    target.parentFile?.mkdirs()
                    z.getInputStream(entry).use { input ->
                        target.outputStream().use { out -> total += copyBounded(input, out, MAX_TOTAL_BYTES - total) }
                    }
                    if ('/' !in name && name != ThemeDescription.FILE && isZip(target)) nested += name to target
                }
            }
        } catch (e: ZipException) {
            throw NotAThemeException("This file isn't a theme (it isn't a zip).")
        }
        if (requireDescription && !hasDescription) throw NotAThemeException("This zip isn't a theme: it has no description.xml.")
        // Nested zips (`icons`, `lockscreen`, apps' parts) become folders of the same name.
        for ((name, file) in nested) {
            val tmp = File(into, ".$name.zip")
            file.renameTo(tmp)
            val dir = File(into, name)
            try {
                expandFlat(tmp, dir)
                tmp.delete()
            } catch (e: ProtectedThemeException) {
                throw e
            } catch (e: IOException) {
                // Not a readable zip after all: keep it as the file it was.
                dir.deleteRecursively()
                tmp.renameTo(file)
            }
        }
        return Expanded(folders - nested.map { it.first }.toSet(), hasDescription)
    }

    /** Unpacks a nested component zip as is. */
    private fun expandFlat(zip: File, into: File) {
        into.mkdirs()
        var total = 0L
        ZipFile(zip).use { z ->
            for (entry in z.entries()) {
                if (isRightsEntry(entry.name)) throw ProtectedThemeException()
                val name = safeName(entry.name) ?: continue
                val target = File(into, name)
                if (entry.isDirectory) {
                    target.mkdirs()
                    continue
                }
                target.parentFile?.mkdirs()
                z.getInputStream(entry).use { input ->
                    target.outputStream().use { out -> total += copyBounded(input, out, MAX_TOTAL_BYTES - total) }
                }
            }
        }
    }

    /**
     * Packs the theme folder [root] into the `.mtz` [out]: `description.xml` first, the [plain]
     * folders as folders, every other folder as a nested zip.
     */
    fun pack(root: File, out: File, plain: Set<String> = FOLDERS) {
        out.parentFile?.mkdirs()
        val children = root.listFiles()?.filter { !it.name.startsWith(".") }?.sortedWith(
            compareBy<File> { it.name != ThemeDescription.FILE }.thenBy { it.name },
        ).orEmpty()
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            for (child in children) {
                when {
                    child.isFile -> addFile(zip, child.name, child)
                    child.name in plain -> for (f in filesOf(child)) addFile(zip, child.name + "/" + f.relativeTo(child).invariantSeparatorsPath, f)
                    filesOf(child).isEmpty() -> Unit
                    else -> {
                        val tmp = File.createTempFile("part", ".zip", out.parentFile)
                        try {
                            ZipOutputStream(tmp.outputStream().buffered()).use { inner ->
                                for (f in filesOf(child)) addFile(inner, f.relativeTo(child).invariantSeparatorsPath, f)
                            }
                            addFile(zip, child.name, tmp)
                        } finally {
                            tmp.delete()
                        }
                    }
                }
            }
        }
    }

    private fun filesOf(dir: File) = dir.walkTopDown().filter { it.isFile }.sortedBy { it.path }.toList()

    private fun addFile(zip: ZipOutputStream, name: String, file: File) {
        zip.putNextEntry(ZipEntry(name).apply { time = 0 })
        file.inputStream().use { it.copyTo(zip) }
        zip.closeEntry()
    }

    /** Store themes carry rights (`.mrm`) files; those can't be edited. */
    private fun isRightsEntry(name: String): Boolean {
        val n = name.lowercase()
        return n.endsWith(".mrm") || n.endsWith(".mrc") || n.startsWith("rights/") || n.contains("/rights/")
    }

    private fun safeName(name: String): String? = runCatching { ThemePath.clean(name) }.getOrNull()
        ?.takeIf { !it.startsWith("__MACOSX") }

    private fun copyBounded(input: java.io.InputStream, out: java.io.OutputStream, limit: Long): Long {
        val buf = ByteArray(16 * 1024)
        var n = 0L
        while (true) {
            val r = input.read(buf)
            if (r < 0) break
            n += r
            if (n > limit) throw NotAThemeException("This theme is too large to edit.")
            out.write(buf, 0, r)
        }
        return n
    }
}
