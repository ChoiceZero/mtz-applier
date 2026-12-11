package dev.mtzapplier

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipFile

/** What a theme's `description.xml` says about it, and which parts of the system it themes. */
data class MtzInfo(
    val title: String?,
    val designer: String?,
    val author: String?,
    val version: String?,
    val uiVersion: String?,
    /** Top-level entries of the theme (`icons`, `lockscreen`, `com.android.systemui`…). */
    val parts: List<String>,
)

/** The file isn't a HyperOS/MIUI theme: not a zip, or a zip without `description.xml`. */
class NotAThemeException(message: String) : IOException(message)

/**
 * Reads HyperOS/MIUI theme files (`.mtz`). A theme is a zip with `description.xml` at the root
 * and one entry per themed part: `icons`, `wallpaper`, `lockscreen`, or an app's package name.
 * Most parts are nested zips; only their names are read here.
 */
object MtzFile {
    private const val DESCRIPTION = "description.xml"
    private const val MAX_DESCRIPTION_BYTES = 256 * 1024

    /** Reads [file] through the zip's central directory, which streaming readers can't always parse. */
    fun read(file: File): MtzInfo {
        val parts = LinkedHashSet<String>()
        var description: String? = null
        try {
            ZipFile(file).use { zip ->
                for (entry in zip.entries()) {
                    val name = entry.name.trimStart('/')
                    if (name == DESCRIPTION) {
                        description = zip.getInputStream(entry).use { it.readBounded(MAX_DESCRIPTION_BYTES) }.toString(Charsets.UTF_8)
                    }
                    val top = name.substringBefore('/')
                    if (top.isNotEmpty() && top != DESCRIPTION && top != "preview") parts += top
                }
            }
        } catch (e: ZipException) {
            throw NotAThemeException("This file isn't a theme (it isn't a zip).")
        }
        val xml = description ?: throw NotAThemeException("This zip isn't a theme: it has no description.xml.")
        return MtzInfo(
            title = tag(xml, "title"),
            designer = tag(xml, "designer"),
            author = tag(xml, "author"),
            version = tag(xml, "version"),
            uiVersion = tag(xml, "uiVersion"),
            parts = parts.toList(),
        )
    }

    /** A readable name for a theme part; unknown parts keep their entry name. */
    fun partLabel(part: String): String = when (part) {
        "icons" -> "Icons"
        "wallpaper" -> "Wallpaper"
        "lockscreen" -> "Lock screen"
        "lockstyle" -> "Lock screen style"
        "fonts" -> "Fonts"
        "boots" -> "Boot animation"
        "ringtones", "audio" -> "Sounds"
        "framework-res", "framework-miui-res", "miui" -> "System"
        "com.android.systemui" -> "Status bar"
        "com.miui.home" -> "Launcher"
        "com.android.contacts" -> "Phone & Contacts"
        "com.android.mms" -> "Messages"
        "com.android.settings" -> "Settings"
        "com.miui.notes" -> "Notes"
        else -> part
    }

    /**
     * A file name that is safe to save the theme under: the picked file's own name without
     * folders or unusual characters, always ending in `.mtz`.
     */
    fun safeFileName(displayName: String?): String {
        val base = displayName.orEmpty()
            .substringAfterLast('/')
            .replace(Regex("(?i)\\.mtz$"), "")
            .replace(Regex("[^\\p{L}\\p{N} ._()-]"), "_")
            .trim(' ', '.')
            .take(100)
        return (base.ifEmpty { "theme" }) + ".mtz"
    }

    private fun tag(xml: String, name: String): String? {
        val match = Regex("<$name(?:\\s[^>]*)?>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL).find(xml) ?: return null
        val raw = match.groupValues[1].trim()
        val text = Regex("^<!\\[CDATA\\[(.*)]]>$", RegexOption.DOT_MATCHES_ALL).find(raw)?.groupValues?.get(1)
            ?: raw.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&amp;", "&")
        return text.trim().ifEmpty { null }
    }

    private fun InputStream.readBounded(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > limit) throw NotAThemeException("This theme's description.xml is too large.")
        }
        return out.toByteArray()
    }
}
