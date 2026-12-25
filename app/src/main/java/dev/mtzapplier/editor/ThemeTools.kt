package dev.mtzapplier.editor

import java.io.File
import java.util.Properties
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Width and height read from a PNG or JPEG header, without decoding the picture. */
object ImageInfo {
    /** The size of the picture in [file], from its first bytes unless a JPEG has a long header. */
    fun size(file: File): Pair<Int, Int>? {
        val head = file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            var n = 0
            while (n < buf.size) {
                val r = input.read(buf, n, buf.size - n)
                if (r < 0) break
                n += r
            }
            buf.copyOf(n)
        }
        size(head)?.let { return it }
        val isJpeg = head.size > 4 && head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte()
        return if (isJpeg && file.length() > head.size) size(file.readBytes()) else null
    }

    fun size(bytes: ByteArray): Pair<Int, Int>? {
        if (bytes.size > 24 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte()) {
            fun i(o: Int) = ((bytes[o].toInt() and 0xFF) shl 24) or ((bytes[o + 1].toInt() and 0xFF) shl 16) or
                ((bytes[o + 2].toInt() and 0xFF) shl 8) or (bytes[o + 3].toInt() and 0xFF)
            return i(16) to i(20)
        }
        if (bytes.size > 4 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) {
            var o = 2
            while (o + 9 < bytes.size) {
                if (bytes[o] != 0xFF.toByte()) { o++; continue }
                val marker = bytes[o + 1].toInt() and 0xFF
                val len = ((bytes[o + 2].toInt() and 0xFF) shl 8) or (bytes[o + 3].toInt() and 0xFF)
                if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
                    val h = ((bytes[o + 5].toInt() and 0xFF) shl 8) or (bytes[o + 6].toInt() and 0xFF)
                    val w = ((bytes[o + 7].toInt() and 0xFF) shl 8) or (bytes[o + 8].toInt() and 0xFF)
                    return w to h
                }
                o += 2 + len
            }
        }
        return null
    }

    fun isPicture(path: String) = path.substringAfterLast('.').lowercase() in setOf("png", "jpg", "jpeg", "webp")
    fun isText(path: String) = path.substringAfterLast('.').lowercase() in setOf("xml", "txt", "json", "properties", "cfg", "ini") ||
        ThemePath.name(path) == "manifest.xml"
    fun isFont(bytes: ByteArray) = bytes.size >= 4 && (
        (bytes[0].toInt() == 0 && bytes[1].toInt() == 1 && bytes[2].toInt() == 0 && bytes[3].toInt() == 0) ||
            String(bytes, 0, 4, Charsets.ISO_8859_1) in setOf("OTTO", "true", "ttcf")
        )
}

/** The system versions a theme can target: its `uiVersion` and the name of its system font. */
data class SystemVersion(val label: String, val uiVersion: String, val font: String) {
    companion object {
        val ALL = listOf(
            SystemVersion("MIUI 10", "8", "Roboto-Regular.ttf"),
            SystemVersion("MIUI 11", "10", "Roboto-Regular.ttf"),
            SystemVersion("MIUI 12", "11", "MiLanProVF.ttf"),
            SystemVersion("MIUI 12.5", "12", "MiLanProVF.ttf"),
            SystemVersion("MIUI 13", "13", "MiLanProVF.ttf"),
            SystemVersion("MIUI 14", "14", "MiLanProVF.ttf"),
            SystemVersion("HyperOS 1", "15", "MiSansVF.ttf"),
            SystemVersion("HyperOS 2", "16", "MiSansVF.ttf"),
            SystemVersion("HyperOS 3", "17", "MiSansVF.ttf"),
        )
        val DEFAULT = ALL.first { it.label == "HyperOS 2" }
        val FONT_NAMES = ALL.map { it.font }.toSet()

        fun forUiVersion(ui: String?): SystemVersion? = ALL.lastOrNull { it.uiVersion == ui?.trim() }
    }
}

/** Font weights a multi-weight font theme can hold, as `fonts/Roboto-<Weight>.ttf`. */
val FONT_WEIGHTS = listOf("Thin", "Light", "Regular", "Medium", "Bold", "Black")

object ThemeTools {
    /**
     * Converts the theme for [target]: sets its `uiVersion` and renames its main system font
     * to the name that version reads.
     */
    fun convert(edit: ThemeEdit, target: SystemVersion) {
        edit.description { this["uiVersion"] = target.uiVersion }
        val p = edit.project
        val current = SystemVersion.FONT_NAMES.firstOrNull { p.exists("fonts/$it") } ?: return
        if (current != target.font) edit.move("fonts/$current", "fonts/${target.font}")
    }

    /**
     * Copies the parts named in [parts] from the theme unpacked at [otherRoot] into this one,
     * replacing this theme's version of each part.
     */
    fun combine(edit: ThemeEdit, otherRoot: File, parts: Collection<String>) {
        for (part in parts) {
            val src = File(otherRoot, part)
            if (!src.exists()) continue
            edit.delete(part)
            if (src.isFile) edit.copy(part, src) else {
                for (f in src.walkTopDown().filter { it.isFile }) edit.copy(part + "/" + f.relativeTo(src).invariantSeparatorsPath, f)
            }
        }
        // A system font from a theme for another version must take the name this theme's system reads.
        if ("fonts" in parts) {
            val ui = ThemeDescription.parse(edit.project.readText(ThemeDescription.FILE))["uiVersion"]
            val target = SystemVersion.forUiVersion(ui) ?: return
            val current = SystemVersion.FONT_NAMES.firstOrNull { edit.project.exists("fonts/$it") } ?: return
            if (current != target.font) edit.move("fonts/$current", "fonts/${target.font}")
        }
    }

    /** Sets every theme value a palette role feeds, for light (and optionally dark) mode. */
    fun applyPalette(edit: ThemeEdit, colors: Map<Catalog.Role, Int>, dark: Boolean) {
        val byComponent = LinkedHashMap<String, MutableList<Pair<String, Int>>>()
        for ((role, color) in colors) for ((component, name) in Catalog.roleTargets[role].orEmpty()) {
            byComponent.getOrPut(component) { ArrayList() } += name to color
        }
        for ((component, values) in byComponent) edit.values(component, dark) {
            for ((name, color) in values) set("color", name, Maml.hex(color))
        }
    }
}

/** A one-tap look: colors for the palette roles, plus the label color on the home screen. */
data class Preset(val name: String, val light: Map<Catalog.Role, Int>, val dark: Map<Catalog.Role, Int>) {
    fun toProps(): Properties = Properties().apply {
        setProperty("name", name)
        for ((r, c) in light) setProperty("light.${r.name}", Maml.hex(c))
        for ((r, c) in dark) setProperty("dark.${r.name}", Maml.hex(c))
    }

    companion object {
        fun fromProps(p: Properties): Preset? {
            val name = p.getProperty("name") ?: return null
            fun roles(prefix: String) = Catalog.Role.entries.mapNotNull { r -> Maml.color(p.getProperty("$prefix.${r.name}"))?.let { r to it } }.toMap()
            return Preset(name, roles("light"), roles("dark"))
        }

        private fun c(v: Long) = v.toInt()

        val BUILT_IN = listOf(
            Preset(
                "Midnight glass",
                mapOf(Catalog.Role.Primary to c(0xFF4F7CFF), Catalog.Role.Secondary to c(0x334F7CFF), Catalog.Role.Accent to c(0xFF9FB6FF), Catalog.Role.Background to c(0xCCF2F4FA), Catalog.Role.Text to c(0xFF151A2C)),
                mapOf(Catalog.Role.Primary to c(0xFF7C9CFF), Catalog.Role.Secondary to c(0x447C9CFF), Catalog.Role.Accent to c(0xFFB9C8FF), Catalog.Role.Background to c(0xCC0B0F1E), Catalog.Role.Text to c(0xFFE6E9F5)),
            ),
            Preset(
                "Pastel",
                mapOf(Catalog.Role.Primary to c(0xFFE58FB0), Catalog.Role.Secondary to c(0xFFFBE3EC), Catalog.Role.Accent to c(0xFF8FC9E5), Catalog.Role.Background to c(0xFFFFF7F2), Catalog.Role.Text to c(0xFF4A3B40)),
                mapOf(Catalog.Role.Primary to c(0xFFF2A7C3), Catalog.Role.Secondary to c(0xFF4A2F3A), Catalog.Role.Accent to c(0xFFA7D8F2), Catalog.Role.Background to c(0xFF231C1F), Catalog.Role.Text to c(0xFFF6E8EE)),
            ),
            Preset(
                "Forest",
                mapOf(Catalog.Role.Primary to c(0xFF2E7D4F), Catalog.Role.Secondary to c(0xFFD7EBDD), Catalog.Role.Accent to c(0xFFC8A951), Catalog.Role.Background to c(0xFFF4F7F2), Catalog.Role.Text to c(0xFF17261C)),
                mapOf(Catalog.Role.Primary to c(0xFF6FCF97), Catalog.Role.Secondary to c(0xFF1E3A29), Catalog.Role.Accent to c(0xFFE2C46B), Catalog.Role.Background to c(0xFF0F1712), Catalog.Role.Text to c(0xFFE3EFE6)),
            ),
            Preset(
                "Mono",
                mapOf(Catalog.Role.Primary to c(0xFF202020), Catalog.Role.Secondary to c(0xFFE6E6E6), Catalog.Role.Accent to c(0xFF555555), Catalog.Role.Background to c(0xFFFAFAFA), Catalog.Role.Text to c(0xFF111111)),
                mapOf(Catalog.Role.Primary to c(0xFFEEEEEE), Catalog.Role.Secondary to c(0xFF2A2A2A), Catalog.Role.Accent to c(0xFFAAAAAA), Catalog.Role.Background to c(0xFF050505), Catalog.Role.Text to c(0xFFF2F2F2)),
            ),
            Preset(
                "Neon",
                mapOf(Catalog.Role.Primary to c(0xFFFF2E93), Catalog.Role.Secondary to c(0xFFFFD6EA), Catalog.Role.Accent to c(0xFF00E5FF), Catalog.Role.Background to c(0xFFFDF6FF), Catalog.Role.Text to c(0xFF1A0626)),
                mapOf(Catalog.Role.Primary to c(0xFFFF4FA7), Catalog.Role.Secondary to c(0xFF3A0F2B), Catalog.Role.Accent to c(0xFF00F0FF), Catalog.Role.Background to c(0xFF0A0012), Catalog.Role.Text to c(0xFFF8E9FF)),
            ),
        )
    }
}

/** Picks the main colors of a picture, for a palette taken from the wallpaper. */
object PaletteExtractor {
    /** Up to [count] distinct colors of [pixels] (ARGB), most common first. */
    fun extract(pixels: IntArray, count: Int = 6): List<Int> {
        val bins = HashMap<Int, IntArray>() // key -> [n, r, g, b]
        for (p in pixels) {
            if (p ushr 24 < 128) continue
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
            val bin = bins.getOrPut(key) { IntArray(4) }
            bin[0]++; bin[1] += r; bin[2] += g; bin[3] += b
        }
        val sorted = bins.values.sortedByDescending { it[0] }.map { bin ->
            val n = bin[0]
            (0xFF shl 24) or ((bin[1] / n) shl 16) or ((bin[2] / n) shl 8) or (bin[3] / n)
        }
        val out = ArrayList<Int>()
        for (c in sorted) {
            if (out.none { distance(it, c) < 60 }) out += c
            if (out.size == count) break
        }
        return out
    }

    /** Palette roles from extracted [colors]: the most colorful is primary, and so on. */
    fun roles(colors: List<Int>, dark: Boolean): Map<Catalog.Role, Int> {
        if (colors.isEmpty()) return emptyMap()
        val byChroma = colors.sortedByDescending { chroma(it) }
        val primary = byChroma[0]
        val accent = byChroma.getOrElse(1) { primary }
        val secondary = byChroma.getOrElse(2) { accent }
        val background = if (dark) 0xFF000000.toInt() or mix(primary, 0x000000, 0.86) else 0xFF000000.toInt() or mix(primary, 0xFFFFFF, 0.9)
        val text = if (dark) 0xFFF2F2F2.toInt() else 0xFF161616.toInt()
        return mapOf(
            Catalog.Role.Primary to primary, Catalog.Role.Secondary to secondary, Catalog.Role.Accent to accent,
            Catalog.Role.Background to background, Catalog.Role.Text to text,
        )
    }

    private fun ch(c: Int, s: Int) = (c shr s) and 0xFF

    fun distance(a: Int, b: Int) = abs(ch(a, 16) - ch(b, 16)) + abs(ch(a, 8) - ch(b, 8)) + abs(ch(a, 0) - ch(b, 0))

    private fun chroma(c: Int): Int {
        val r = ch(c, 16); val g = ch(c, 8); val b = ch(c, 0)
        return max(r, max(g, b)) - min(r, min(g, b))
    }

    private fun mix(c: Int, with: Int, t: Double): Int {
        fun m(s: Int) = (ch(c, s) * (1 - t) + ch(with, s) * t).toInt().coerceIn(0, 255)
        return (m(16) shl 16) or (m(8) shl 8) or m(0)
    }
}

/**
 * Nine-patch markers: the 1-pixel border of a `.9.png` says which rows and columns stretch
 * (top and left) and where content goes (bottom and right).
 */
data class NinePatchMarkers(
    val stretchX: List<IntRange>,
    val stretchY: List<IntRange>,
    val paddingX: IntRange?,
    val paddingY: IntRange?,
)

object NinePatch {
    private const val BLACK = 0xFF000000.toInt()

    private fun runs(count: Int, black: (Int) -> Boolean): List<IntRange> {
        val out = ArrayList<IntRange>()
        var start = -1
        for (i in 0..count) {
            val b = i < count && black(i)
            if (b && start < 0) start = i
            if (!b && start >= 0) { out += start until i; start = -1 }
        }
        return out
    }

    /** Reads the markers of a nine-patch [pixels] (with its border), in content coordinates. */
    fun read(pixels: IntArray, w: Int, h: Int): NinePatchMarkers {
        fun at(x: Int, y: Int) = pixels[y * w + x] == BLACK
        val cw = w - 2
        val chh = h - 2
        return NinePatchMarkers(
            stretchX = runs(cw) { at(it + 1, 0) },
            stretchY = runs(chh) { at(0, it + 1) },
            paddingX = runs(cw) { at(it + 1, h - 1) }.let { r -> if (r.isEmpty()) null else r.first().first..r.last().last },
            paddingY = runs(chh) { at(w - 1, it + 1) }.let { r -> if (r.isEmpty()) null else r.first().first..r.last().last },
        )
    }

    /** Writes [m] into the border of [pixels] (which already has the 1-pixel border). */
    fun write(pixels: IntArray, w: Int, h: Int, m: NinePatchMarkers) {
        for (x in 0 until w) { pixels[x] = 0; pixels[(h - 1) * w + x] = 0 }
        for (y in 0 until h) { pixels[y * w] = 0; pixels[y * w + w - 1] = 0 }
        for (r in m.stretchX) for (x in r) if (x + 1 in 1 until w - 1) pixels[x + 1] = BLACK
        for (r in m.stretchY) for (y in r) if (y + 1 in 1 until h - 1) pixels[(y + 1) * w] = BLACK
        m.paddingX?.let { r -> for (x in r) if (x + 1 in 1 until w - 1) pixels[(h - 1) * w + x + 1] = BLACK }
        m.paddingY?.let { r -> for (y in r) if (y + 1 in 1 until h - 1) pixels[(y + 1) * w + w - 1] = BLACK }
    }

    /** Adds a transparent 1-pixel border around a plain picture, making it a nine-patch. */
    fun addBorder(pixels: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray((w + 2) * (h + 2))
        for (y in 0 until h) System.arraycopy(pixels, y * w, out, (y + 1) * (w + 2) + 1, w)
        return out
    }
}

/** Something the theme checker found. */
data class CheckIssue(val level: Level, val title: String, val detail: String, val path: String? = null) {
    enum class Level { Error, Warning, Tip }
}

/** Checks a theme against the rules the Themes app and its store apply, before export. */
object ThemeChecker {
    private val RESOURCE_NAME = Regex("[a-z0-9_.]+")

    fun check(p: ThemeProject): List<CheckIssue> {
        val out = ArrayList<CheckIssue>()
        val e = CheckIssue.Level.Error
        val w = CheckIssue.Level.Warning
        val t = CheckIssue.Level.Tip

        val descXml = p.readText(ThemeDescription.FILE)
        if (descXml == null) {
            out += CheckIssue(e, "No description.xml", "Every theme needs one. Fill in the theme's details.", ThemeDescription.FILE)
        } else {
            Xml.problem(descXml)?.let { out += CheckIssue(e, "description.xml is broken", it, ThemeDescription.FILE) }
            val d = ThemeDescription.parse(descXml)
            if (d["title"] == null) out += CheckIssue(e, "No title", "Give the theme a title in Details.", ThemeDescription.FILE)
            if (d["designer"] == null && d["author"] == null) out += CheckIssue(w, "No designer", "Add who made the theme in Details.", ThemeDescription.FILE)
            if (d["version"] == null) out += CheckIssue(w, "No version", "Add a version, such as 1.0.", ThemeDescription.FILE)
            val ui = d["uiVersion"]
            if (ui == null) out += CheckIssue(e, "No uiVersion", "Themes refuses themes without one. Pick a system version in Details.", ThemeDescription.FILE)
            else if (ui.toIntOrNull() == null) out += CheckIssue(e, "uiVersion isn't a number", "It is \"$ui\".", ThemeDescription.FILE)
        }

        val files = p.files()
        val parts = p.parts().filter { it != ThemeDescription.FILE }
        if (parts.isEmpty()) out += CheckIssue(e, "The theme is empty", "Add a wallpaper, icons, fonts or any other part.")

        if (files.none { it.startsWith("preview/") }) {
            out += CheckIssue(w, "No preview images", "The Themes app shows these. Use Make preview images.")
        }

        val partsWithFiles = files.mapTo(HashSet()) { it.substringBefore('/') }
        for (part in parts) {
            if (part !in partsWithFiles && p.file(part).isDirectory) out += CheckIssue(w, "Empty part", "$part has no files and will be left out.", part)
        }

        var total = 0L
        for (path in files) {
            val f = p.file(path)
            total += f.length()
            val name = ThemePath.name(path)
            when {
                path.endsWith(".xml") -> {
                    val text = f.readText()
                    val problem = Xml.problem(text)
                    if (problem != null) out += CheckIssue(e, "Broken XML", "$path: $problem", path)
                    if (name == "manifest.xml" && problem == null) {
                        val root = runCatching { Xml.parse(text).tagName }.getOrNull()
                        if (root != null && root !in Maml.ROOTS) out += CheckIssue(w, "Unknown MAML root", "$path starts with <$root>.", path)
                    }
                }
                ImageInfo.isPicture(path) -> {
                    val size = ImageInfo.size(f)
                    if (size == null && !path.endsWith(".webp")) out += CheckIssue(e, "Unreadable picture", path, path)
                    if (size != null && path.startsWith(Catalog.ICON_DIR + "/") && '/' !in path.removePrefix(Catalog.ICON_DIR + "/")) {
                        val (iw, ih) = size
                        if (iw != ih) out += CheckIssue(w, "Icon isn't square", "$name is ${iw}×$ih.", path)
                        else if (iw < 136) out += CheckIssue(w, "Icon is small", "$name is ${iw}px; use 192px or more.", path)
                    }
                    if (size != null && path.startsWith("wallpaper/") && size.first < 720) {
                        out += CheckIssue(w, "Wallpaper is small", "$name is ${size.first}×${size.second}.", path)
                    }
                    if (path.contains("/res/drawable") && !name.substringBeforeLast('.').removeSuffix(".9").matches(RESOURCE_NAME)) {
                        out += CheckIssue(w, "Unusual resource name", "$name: Android resource names use lowercase letters, digits and _.", path)
                    }
                    if (name.endsWith(".9.png") && size != null) {
                        // Nine-patch borders are checked by the nine-patch editor when opened.
                        if (size.first < 3 || size.second < 3) out += CheckIssue(e, "Broken nine-patch", "$name is too small for a border.", path)
                    }
                }
                path.startsWith("fonts/") && (name.endsWith(".ttf") || name.endsWith(".otf")) -> {
                    val head = f.inputStream().use { s -> ByteArray(4).also { s.read(it) } }
                    if (!ImageInfo.isFont(head)) out += CheckIssue(e, "Not a font", "$name isn't a TrueType/OpenType file.", path)
                }
                path == "boots/bootanimation.zip" -> if (!ThemeArchive.isZip(f)) out += CheckIssue(e, "Bad boot animation", "bootanimation.zip isn't a zip.", path)
            }
            if (f.length() == 0L) out += CheckIssue(w, "Empty file", path, path)
        }

        val ui = ThemeDescription.parse(descXml)["uiVersion"]
        val version = SystemVersion.forUiVersion(ui)
        if (version != null) {
            val fonts = SystemVersion.FONT_NAMES.filter { p.exists("fonts/$it") }
            if (fonts.isNotEmpty() && version.font !in fonts) {
                out += CheckIssue(w, "Font name doesn't match the system", "${version.label} reads fonts/${version.font}. Use Convert to fix it.", "fonts")
            }
        }
        if (total > 100L * 1024 * 1024) out += CheckIssue(e, "Theme is over 100 MB", "Themes may refuse it. Make wallpapers and sounds smaller.")
        else if (total > 40L * 1024 * 1024) out += CheckIssue(w, "Theme is large", "It is ${total / (1024 * 1024)} MB.")

        if (p.exists(Catalog.ICONS) && !p.exists("${Catalog.ICON_DIR}/icon_mask.png")) {
            out += CheckIssue(t, "No icon mask", "Apps without their own icon keep their usual look. Add a mask in Icons to match them.")
        }
        if (!p.exists(Catalog.WALLPAPER)) out += CheckIssue(t, "No home wallpaper", "Most themes come with one.")
        return out.sortedBy { it.level.ordinal }
    }
}

/** Lock screen builder settings, kept in the project so the builder opens where it was left. */
fun LockscreenSpec.toProps() = Properties().apply {
    setProperty("style", style.name); setProperty("clockColor", Maml.hex(clockColor)); setProperty("clockSize", clockSize.toString())
    setProperty("clockTop", clockTop.toString()); setProperty("use24h", use24h.toString()); setProperty("showDate", showDate.toString())
    setProperty("dateFormat", dateFormat); setProperty("dateColor", Maml.hex(dateColor)); setProperty("dim", dim.toString())
    setProperty("depthLayer", depthLayer.toString()); setProperty("message", message)
    darkClockColor?.let { setProperty("darkClockColor", Maml.hex(it)) }
}

fun lockscreenSpecOf(p: Properties): LockscreenSpec {
    val d = LockscreenSpec()
    return LockscreenSpec(
        style = ClockStyle.entries.firstOrNull { it.name == p.getProperty("style") } ?: d.style,
        clockColor = Maml.color(p.getProperty("clockColor")) ?: d.clockColor,
        clockSize = p.getProperty("clockSize")?.toIntOrNull() ?: d.clockSize,
        clockTop = p.getProperty("clockTop")?.toIntOrNull() ?: d.clockTop,
        use24h = p.getProperty("use24h")?.toBooleanStrictOrNull() ?: d.use24h,
        showDate = p.getProperty("showDate")?.toBooleanStrictOrNull() ?: d.showDate,
        dateFormat = p.getProperty("dateFormat") ?: d.dateFormat,
        dateColor = Maml.color(p.getProperty("dateColor")) ?: d.dateColor,
        dim = p.getProperty("dim")?.toIntOrNull() ?: d.dim,
        depthLayer = p.getProperty("depthLayer")?.toBooleanStrictOrNull() ?: d.depthLayer,
        message = p.getProperty("message") ?: d.message,
        darkClockColor = Maml.color(p.getProperty("darkClockColor")),
    )
}
