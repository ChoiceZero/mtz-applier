package dev.mtzapplier.convert

import dev.mtzapplier.editor.SystemVersion
import dev.mtzapplier.editor.ThemeArchive
import dev.mtzapplier.editor.ThemeDescription
import dev.mtzapplier.editor.ThemePath
import dev.mtzapplier.editor.Xml
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.stream.IntStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** An app an icon is for: a package, and the launcher activity when it's known. */
data class IconTarget(val pkg: String, val activity: String? = null) {
    val component get() = activity?.let { "$pkg/$it" }
}

/** A home screen app on this phone, to name the activities a launcher icon pack needs. */
data class LauncherApp(val pkg: String, val activity: String, val label: String)

/**
 * An icon pack in a neutral form, between converting from one format and to another: its
 * pictures (by drawable name, as files in a folder), which app each is for, and the look of
 * apps it has no icon for.
 */
data class IconSet(
    val title: String,
    /** Pictures by drawable name. */
    val drawables: Map<String, File>,
    /** Which drawable each app gets, in the pack's order. */
    val icons: List<Pair<IconTarget, String>>,
    /** Drawable names of the plate behind, the mask over and the overlay on apps without an icon. */
    val back: String? = null,
    val mask: String? = null,
    val upon: String? = null,
    /** How large an unthemed app's own icon sits on the plate. */
    val scale: Float = 1f,
) {
    /** The first drawable for each package. */
    fun byPackage(): Map<String, String> = LinkedHashMap<String, String>().also { m -> icons.forEach { (t, d) -> m.putIfAbsent(t.pkg, d) } }

    val hasFallback get() = back != null || mask != null || upon != null
}

/** The shape every app icon is cut to when converting; the plate, mask and overlay keep theirs. */
enum class IconShape(val label: String) {
    Keep("As they are"),
    Circle("Circle"),
    Squircle("Squircle"),
    Rounded("Rounded square"),
}

/** Choices for one conversion, beside the format. */
data class ConvertOptions(
    /** Side of each picture in pixels; null for the format's usual size. */
    val size: Int? = null,
    val shape: IconShape = IconShape.Keep,
    /** Leave out icons for apps that aren't on this phone. */
    val onlyInstalled: Boolean = false,
    /** Keep the plate, mask and overlay given to apps the pack has no icon for. */
    val keepFallback: Boolean = true,
) {
    companion object {
        /** The sizes offered besides the format's usual one. */
        val SIZES = listOf(144, 192, 256, 432)
    }
}

/**
 * This set narrowed by [options]: icons for apps not in [installed] dropped when asked, the
 * look for other apps dropped when asked, and only the pictures still used kept.
 */
fun IconSet.narrowed(options: ConvertOptions, installed: Set<String>): IconSet {
    val kept = if (options.onlyInstalled) icons.filter { it.first.pkg in installed } else icons
    if (kept.isEmpty() && icons.isNotEmpty()) throw NotAnIconPackException("None of this pack's apps are on this phone.")
    val back = back.takeIf { options.keepFallback }
    val mask = mask.takeIf { options.keepFallback }
    val upon = upon.takeIf { options.keepFallback }
    val used = kept.mapTo(HashSet()) { it.second }.apply { listOfNotNull(back, mask, upon).forEach { add(it) } }
    return copy(drawables = drawables.filterKeys { it in used }, icons = kept, back = back, mask = mask, upon = upon)
}

/** The formats an icon pack can come in or go out as. */
enum class PackFormat(val label: String, val description: String, val extension: String) {
    Mtz("HyperOS / MIUI theme", "A .mtz with only icons, for the Themes app or Apply", "mtz"),
    MiuiIcons("MIUI icons part", "The theme's icons zip, to drop into another theme", "zip"),
    Adw("Launcher icon pack source", "appfilter.xml, drawable.xml and pictures, for Nova, Lawnchair and pack templates", "zip"),
    Pictures("Pictures zip", "One PNG per app, named by package", "zip"),
    Apk("Icon pack app", "An ADW / Nova icon pack .apk", "apk"),
}

class NotAnIconPackException(message: String) : IOException(message)

/**
 * Reading and writing icon packs as files: `.mtz` themes and their `icons` part, launcher
 * icon pack sources (`appfilter.xml`), and zips of pictures. Installed packs and `.apk` files
 * need Android's resources and are read by [IconPackSources].
 */
object IconPackFormats {
    /** MIUI's icon folder inside the `icons` part, and its density folders best first. */
    private val DENSITIES = listOf("xxxhdpi", "xxhdpi", "xhdpi", "hdpi", "mdpi", "nodpi")
    private const val ICON_PREFIX = "res/drawable-"
    private const val MAX_ENTRIES = 50_000
    private const val MAX_BYTES = 1L shl 30

    const val BACK = "icon_background"
    const val MASK = "icon_mask"
    const val UPON = "icon_border"

    private val PICTURE = Regex("(?i).+\\.(png|webp|jpe?g)$")

    /** What kind of icon pack [file] is. */
    fun detect(file: File): PackFormat {
        val names = try {
            ZipFile(file).use { z -> z.entries().asSequence().take(MAX_ENTRIES).map { it.name.replace('\\', '/') }.toList() }
        } catch (e: ZipException) {
            throw NotAnIconPackException("This file isn't an icon pack (it isn't a zip).")
        }
        return when {
            "AndroidManifest.xml" in names && ("resources.arsc" in names || "classes.dex" in names) -> PackFormat.Apk
            "description.xml" in names || "icons" in names -> PackFormat.Mtz
            names.any { it.substringAfterLast('/') == "appfilter.xml" } -> PackFormat.Adw
            names.any { it.startsWith(ICON_PREFIX) && PICTURE.matches(it) } -> PackFormat.MiuiIcons
            names.any { PICTURE.matches(it) } -> PackFormat.Pictures
            else -> throw NotAnIconPackException("This zip has no icons in it.")
        }
    }

    /**
     * Reads the icon pack [file] (anything but an `.apk`) into [work], an empty folder that
     * holds its pictures. [apps] names the activities of icons named by activity.
     */
    fun read(file: File, work: File, name: String, apps: List<LauncherApp> = emptyList()): IconSet {
        work.mkdirs()
        val title = name.substringBeforeLast('.').ifBlank { "Icons" }
        return when (detect(file)) {
            PackFormat.Mtz -> readMtz(file, work, title, apps)
            PackFormat.MiuiIcons -> ZipFile(file).use { readMiuiIcons(it, work, title, apps) }
            PackFormat.Adw -> readAdw(file, work, title)
            PackFormat.Pictures -> readPictures(file, work, title, apps)
            PackFormat.Apk -> throw NotAnIconPackException("Open icon pack apps through Android.")
        }
    }

    private fun readMtz(file: File, work: File, fallbackTitle: String, apps: List<LauncherApp>): IconSet {
        ZipFile(file).use { z ->
            val title = z.getEntry(ThemeDescription.FILE)?.let { e -> z.getInputStream(e).use { ThemeDescription.parse(it.readBytes().toString(Charsets.UTF_8))["title"] } }
                ?: fallbackTitle
            val icons = z.getEntry("icons")
            // Some themes keep the icons as a plain folder rather than a nested zip.
            if (icons == null || icons.isDirectory) {
                val set = readMiuiIcons(z, work, title, apps, prefix = "icons/")
                if (set.drawables.isEmpty()) throw NotAnIconPackException("This theme has no icons.")
                return set
            }
            val nested = File(work, ".icons.zip")
            try {
                z.getInputStream(icons).use { input -> nested.outputStream().use { copyBounded(input, it, MAX_BYTES) } }
                return try {
                    ZipFile(nested).use { readMiuiIcons(it, work, title, apps) }
                } catch (e: ZipException) {
                    throw NotAnIconPackException("This theme's icons are damaged.")
                }
            } finally {
                nested.delete()
            }
        }
    }

    /** MIUI icons: `res/drawable-xxhdpi/<package or activity>.png`, best density first. */
    private fun readMiuiIcons(z: ZipFile, work: File, title: String, apps: List<LauncherApp>, prefix: String = ""): IconSet {
        val best = HashMap<String, Pair<Int, ZipEntry>>()
        for (entry in z.entries()) {
            if (entry.isDirectory) continue
            val raw = entry.name.replace('\\', '/')
            if (!raw.startsWith(prefix)) continue
            val name = raw.removePrefix(prefix)
            if (!name.startsWith(ICON_PREFIX) || !PICTURE.matches(name)) continue
            val parts = name.split('/')
            if (parts.size != 3) continue // fancy_icons/ and layer icons are animated parts, not icons.
            val density = parts[1].removePrefix("drawable-").substringBefore('-')
            val rank = DENSITIES.indexOf(density).let { if (it < 0) DENSITIES.size else it }
            val key = parts[2].substringBeforeLast('.')
            if (key.isEmpty()) continue
            val prev = best[key]
            if (prev == null || rank < prev.first) best[key] = rank to entry
        }
        val byActivity = apps.associateBy { it.activity }
        val drawables = LinkedHashMap<String, File>()
        val icons = ArrayList<Pair<IconTarget, String>>()
        var back: String? = null
        var mask: String? = null
        var upon: String? = null
        for (key in best.keys.sorted()) {
            // Folder, pattern and other theme parts aren't app icons.
            if (key.startsWith("icon_") && key != BACK && key != MASK && key != UPON) continue
            val entry = best.getValue(key).second
            val drawable = drawableName(key, drawables.keys)
            val out = File(work, drawable + "." + entry.name.substringAfterLast('.').lowercase())
            z.getInputStream(entry).use { input -> out.outputStream().use { copyBounded(input, it, MAX_BYTES) } }
            when {
                key == BACK -> back = drawable
                key == MASK -> mask = drawable
                key == UPON -> upon = drawable
                else -> {
                    val app = byActivity[key]
                    icons += (if (app != null) IconTarget(app.pkg, app.activity) else IconTarget(key)) to drawable
                }
            }
            drawables[drawable] = out
        }
        return IconSet(title, drawables, icons, back, mask, upon)
    }

    /** A launcher icon pack source: `appfilter.xml` and the pictures it names, anywhere in the zip. */
    private fun readAdw(file: File, work: File, title: String): IconSet {
        ZipFile(file).use { z ->
            val entries = z.entries().toList().filter { !it.isDirectory }
            // Prefer the plain-text copy (assets/ or the top), not an APK's compiled res/xml one.
            val filterEntry = entries.filter { it.name.substringAfterLast('/') == "appfilter.xml" }
                .sortedBy { if (it.name.startsWith("res/xml")) 1 else 0 }
                .firstOrNull { e -> z.getInputStream(e).use { isTextXml(it) } }
                ?: throw NotAnIconPackException("This icon pack's appfilter.xml isn't readable.")
            val filter = parseAppFilter(z.getInputStream(filterEntry).use { it.readBytes().toString(Charsets.UTF_8) })
            // Pictures by drawable name; the largest of several densities wins.
            val pictures = HashMap<String, ZipEntry>()
            for (e in entries) {
                if (!PICTURE.matches(e.name)) continue
                val key = e.name.substringAfterLast('/').substringBeforeLast('.').removeSuffix(".9")
                val prev = pictures[key]
                if (prev == null || e.size > prev.size) pictures[key] = e
            }
            val wanted = LinkedHashSet<String>()
            filter.icons.forEach { wanted += it.second }
            listOfNotNull(filter.back, filter.mask, filter.upon).forEach { wanted += it }
            val drawables = LinkedHashMap<String, File>()
            val taken = HashSet<String>()
            for (name in wanted) {
                val e = pictures[name] ?: continue
                val fileName = drawableName(name, taken).also { taken += it }
                val out = File(work, fileName + "." + e.name.substringAfterLast('.').lowercase())
                z.getInputStream(e).use { input -> out.outputStream().use { copyBounded(input, it, MAX_BYTES) } }
                drawables[name] = out
            }
            return IconSet(
                title = title,
                drawables = drawables,
                icons = filter.icons.filter { it.second in drawables },
                back = filter.back?.takeIf { it in drawables },
                mask = filter.mask?.takeIf { it in drawables },
                upon = filter.upon?.takeIf { it in drawables },
                scale = filter.scale,
            )
        }
    }

    /**
     * Pictures named by package (`com.android.chrome.png`), by component
     * (`com.android.chrome__com.google.android.apps.chrome.Main.png`) or by app name.
     */
    private fun readPictures(file: File, work: File, title: String, apps: List<LauncherApp>): IconSet {
        val drawables = LinkedHashMap<String, File>()
        val icons = ArrayList<Pair<IconTarget, String>>()
        var back: String? = null
        var mask: String? = null
        var upon: String? = null
        ZipFile(file).use { z ->
            val entries = z.entries().toList()
            if (entries.size > MAX_ENTRIES) throw NotAnIconPackException("This zip has too many files.")
            for (e in entries.sortedBy { it.name }) {
                val path = runCatching { ThemePath.clean(e.name) }.getOrNull() ?: continue
                if (e.isDirectory || path.startsWith("__MACOSX") || !PICTURE.matches(path)) continue
                val base = path.substringAfterLast('/').substringBeforeLast('.')
                val fallback = base in FALLBACK_NAMES
                val target = if (fallback) null else targetFor(base, apps) ?: continue
                val drawable = drawableName(base, drawables.keys)
                when (base) {
                    BACK, "iconback" -> back = drawable
                    MASK, "iconmask" -> mask = drawable
                    UPON, "iconupon" -> upon = drawable
                }
                val out = File(work, drawable + "." + path.substringAfterLast('.').lowercase())
                z.getInputStream(e).use { input -> out.outputStream().use { copyBounded(input, it, MAX_BYTES) } }
                drawables[drawable] = out
                if (target != null) icons += target to drawable
            }
        }
        if (drawables.isEmpty()) throw NotAnIconPackException("None of the pictures in this zip are named after an app.")
        return IconSet(title, drawables, icons, back, mask, upon)
    }

    /** What a picture's file name says it's for, or null if it names nothing. */
    internal fun targetFor(base: String, apps: List<LauncherApp>): IconTarget? {
        val component = base.removePrefix("ComponentInfo{").removeSuffix("}")
        for (sep in listOf("/", "__")) {
            if (sep in component) {
                val pkg = component.substringBefore(sep)
                val cls = component.substringAfter(sep).let { if (it.startsWith(".")) pkg + it else it }
                if (isPackage(pkg) && isPackage(cls)) return IconTarget(pkg, cls)
            }
        }
        apps.firstOrNull { it.activity == base }?.let { return IconTarget(it.pkg, it.activity) }
        if (isPackage(base)) return IconTarget(base)
        val label = base.replace('_', ' ')
        return apps.firstOrNull { it.label.equals(label, ignoreCase = true) || it.label.equals(base, ignoreCase = true) }?.let { IconTarget(it.pkg) }
    }

    private val FALLBACK_NAMES = setOf(BACK, MASK, UPON, "iconback", "iconmask", "iconupon")

    /** A plain-text XML file, not Android's compiled binary XML. */
    private fun isTextXml(input: InputStream): Boolean {
        val head = ByteArray(64)
        val n = input.read(head).coerceAtLeast(0)
        return String(head, 0, n, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t').startsWith("<")
    }

    private val PACKAGE = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_$]+)+")

    private fun isPackage(s: String) = '.' in s && s.matches(PACKAGE)

    /** What an `appfilter.xml` maps. */
    data class AppFilter(
        val icons: List<Pair<IconTarget, String>>,
        val back: String?,
        val mask: String?,
        val upon: String?,
        val scale: Float,
    )

    /** Parses an ADW / Nova `appfilter.xml`. */
    fun parseAppFilter(xml: String): AppFilter {
        val root = runCatching { Xml.parse(xml) }.getOrElse { throw NotAnIconPackException("This icon pack's appfilter.xml is broken.") }
        val icons = ArrayList<Pair<IconTarget, String>>()
        val seen = HashSet<String>()
        var back: String? = null
        var mask: String? = null
        var upon: String? = null
        var scale = 1f
        for (e in Xml.children(root)) {
            val a = Xml.attrs(e)
            fun img() = a["img1"] ?: a["img"]
            when (e.tagName) {
                "item" -> {
                    val drawable = a["drawable"]?.takeIf { it.isNotBlank() } ?: continue
                    val target = componentTarget(a["component"] ?: continue) ?: continue
                    if (seen.add(target.component ?: target.pkg)) icons += target to drawable
                }
                "iconback" -> back = back ?: img()
                "iconmask" -> mask = mask ?: img()
                "iconupon" -> upon = upon ?: img()
                "scale" -> scale = a["factor"]?.toFloatOrNull() ?: 1f
            }
        }
        return AppFilter(icons, back, mask, upon, scale)
    }

    /** `ComponentInfo{com.app/com.app.Main}` (or `.Main`) as a target; launcher actions like `:BROWSER` are skipped. */
    fun componentTarget(component: String): IconTarget? {
        val inner = component.trim().removePrefix("ComponentInfo{").removeSuffix("}")
        if ('/' !in inner) return null
        val pkg = inner.substringBefore('/').trim()
        val cls = inner.substringAfter('/').trim().let { if (it.startsWith(".")) pkg + it else it }
        if (pkg.isEmpty() || cls.isEmpty()) return null
        return IconTarget(pkg, cls)
    }

    private val NOT_IN_NAMES = Regex("[^a-z0-9_]")
    private val UNDERSCORES = Regex("_+")

    /** A valid Android resource name for [raw], not among [taken]. */
    fun drawableName(raw: String, taken: Set<String> = emptySet()): String {
        var base = raw.lowercase().replace(NOT_IN_NAMES, "_").trim('_').replace(UNDERSCORES, "_")
        if (base.isEmpty() || !base[0].isLetter()) base = "ic_$base".trimEnd('_')
        var name = base
        var i = 2
        while (name in taken) name = base + "_" + i++
        return name
    }

    // ----- Writing -----

    /**
     * Runs [make] for every item on all processor cores, and [use] with each result on this thread,
     * in the order of [items]. Works through a few items at a time, so few pictures are in memory at once.
     */
    fun <T, R> inParallel(items: List<T>, make: (T) -> R, progress: (Float) -> Unit, use: (T, R) -> Unit) {
        var done = 0
        for (some in items.chunked(4 * Runtime.getRuntime().availableProcessors())) {
            val made = arrayOfNulls<Any?>(some.size)
            IntStream.range(0, some.size).parallel().forEach { made[it] = make(some[it]) }
            some.forEachIndexed { i, item ->
                @Suppress("UNCHECKED_CAST")
                use(item, made[i] as R)
                progress(++done / items.size.toFloat())
            }
        }
    }

    /**
     * Turns a picture into what the output stores. On a phone this decodes, scales and
     * re-encodes as PNG; null skips the picture (a vector drawable, a broken file).
     * Called from several threads at once.
     */
    fun interface Encoder {
        fun png(file: File): ByteArray?
    }

    /** Copies PNGs as they are (tests, and pictures already the right size). */
    val COPY_PNG = Encoder { f -> f.takeIf { it.extension.equals("png", true) }?.readBytes() }

    /** What a conversion wrote. */
    data class Result(val written: Int, val skipped: Int)

    fun write(
        set: IconSet,
        format: PackFormat,
        out: File,
        encoder: Encoder,
        apps: List<LauncherApp> = emptyList(),
        author: String = "MTZ Applier",
        /** A JPEG of the icons, for a theme's preview in the Themes app. */
        preview: ByteArray? = null,
        progress: (Float) -> Unit = {},
    ): Result = when (format) {
        PackFormat.Mtz -> writeMtz(set, out, encoder, author, preview, progress)
        PackFormat.MiuiIcons -> writeMiuiIcons(set, out, encoder, progress)
        PackFormat.Adw -> writeAdw(set, out, encoder, apps, progress)
        PackFormat.Pictures -> writePictures(set, out, encoder, progress)
        PackFormat.Apk -> throw UnsupportedOperationException("Building an icon pack app isn't supported.")
    }

    /** The files of MIUI's `icons` part: `res/drawable-xxhdpi/<package>.png` and the unthemed look. */
    private fun miuiIconFiles(set: IconSet): List<Pair<String, String>> {
        val files = ArrayList<Pair<String, String>>()
        set.back?.let { files += "$BACK.png" to it }
        set.mask?.let { files += "$MASK.png" to it }
        set.upon?.let { files += "$UPON.png" to it }
        for ((pkg, drawable) in set.byPackage()) files += "$pkg.png" to drawable
        return files
    }

    private fun writeMiuiIconsInto(set: IconSet, dir: File, encoder: Encoder, progress: (Float) -> Unit): Result {
        val files = miuiIconFiles(set)
        val folder = File(dir, "res/drawable-xxhdpi").apply { mkdirs() }
        var written = 0
        inParallel(files, { (_, drawable) -> set.drawables[drawable]?.let { encoder.png(it) } }, progress) { (name, _), png ->
            if (png != null) {
                File(folder, name).writeBytes(png)
                written++
            }
        }
        return Result(written, files.size - written)
    }

    private fun writeMtz(set: IconSet, out: File, encoder: Encoder, author: String, preview: ByteArray?, progress: (Float) -> Unit): Result {
        val root = File(out.parentFile, ".mtz-" + System.nanoTime()).apply { mkdirs() }
        try {
            val result = writeMiuiIconsInto(set, File(root, "icons"), encoder, progress)
            if (result.written == 0) throw NotAnIconPackException("None of the icons could be converted.")
            val desc = ThemeDescription.new(set.title, author, SystemVersion.DEFAULT.uiVersion)
            desc["description"] = "Icons converted with MTZ Applier"
            File(root, ThemeDescription.FILE).writeText(desc.toXml())
            if (preview != null) File(root, "preview/preview_icons_0.jpg").apply { parentFile?.mkdirs() }.writeBytes(preview)
            ThemeArchive.pack(root, out)
            return result
        } finally {
            root.deleteRecursively()
        }
    }

    private fun writeMiuiIcons(set: IconSet, out: File, encoder: Encoder, progress: (Float) -> Unit): Result {
        val root = File(out.parentFile, ".icons-" + System.nanoTime()).apply { mkdirs() }
        try {
            val result = writeMiuiIconsInto(set, root, encoder, progress)
            if (result.written == 0) throw NotAnIconPackException("None of the icons could be converted.")
            zipFolder(root, out)
            return result
        } finally {
            root.deleteRecursively()
        }
    }

    /**
     * A launcher icon pack source, laid out like an icon pack project's `app/src/main`:
     * `assets/appfilter.xml`, `res/xml/appfilter.xml`, `res/xml/drawable.xml` and
     * `res/drawable-nodpi/<drawable>.png`. Icons known only by package get the launcher
     * activity of the app on this phone; those without one are left out of the filter.
     */
    private fun writeAdw(set: IconSet, out: File, encoder: Encoder, apps: List<LauncherApp>, progress: (Float) -> Unit): Result {
        val activities = apps.groupBy({ it.pkg }, { it.activity })
        val names = HashMap<String, String>()
        val taken = HashSet<String>()
        fun nameOf(d: String) = names.getOrPut(d) { drawableName(d, taken).also { taken += it } }
        val pictures = LinkedHashMap<String, ByteArray>()
        val used = LinkedHashSet<String>().apply {
            set.icons.forEach { add(it.second) }
            listOfNotNull(set.back, set.mask, set.upon).forEach { add(it) }
        }
        inParallel(used.toList(), { d -> set.drawables[d]?.let { encoder.png(it) } }, progress) { d, png ->
            if (png != null) pictures[nameOf(d)] = png
        }
        if (pictures.isEmpty()) throw NotAnIconPackException("None of the icons could be converted.")
        val filter = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n")
        fun fallback(tag: String, d: String?) {
            val n = d?.let { names[it] }?.takeIf { it in pictures } ?: return
            filter.append("    <").append(tag).append(" img1=\"").append(n).append("\" />\n")
        }
        fallback("iconback", set.back)
        fallback("iconmask", set.mask)
        fallback("iconupon", set.upon)
        if (set.hasFallback) filter.append("    <scale factor=\"").append(set.scale).append("\" />\n")
        var mapped = 0
        val unmapped = HashSet<String>()
        for ((target, d) in set.icons) {
            val n = names[d]?.takeIf { it in pictures } ?: continue
            val components = target.activity?.let { listOf(it) } ?: activities[target.pkg].orEmpty()
            if (components.isEmpty()) unmapped += target.pkg
            for (cls in components) {
                filter.append("    <item component=\"ComponentInfo{").append(Xml.escapeAttr(target.pkg)).append('/').append(Xml.escapeAttr(cls))
                    .append("}\" drawable=\"").append(n).append("\" />\n")
                mapped++
            }
        }
        filter.append("</resources>\n")
        val drawableXml = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <version>1</version>\n    <category title=\"All\" />\n")
        val fallbacks = listOfNotNull(set.back, set.mask, set.upon).mapNotNull { names[it] }.toSet()
        for (n in pictures.keys.sorted()) if (n !in fallbacks) drawableXml.append("    <item drawable=\"").append(n).append("\" />\n")
        drawableXml.append("</resources>\n")
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name).apply { time = 0 })
                zip.write(bytes)
                zip.closeEntry()
            }
            val filterBytes = filter.toString().toByteArray()
            put("assets/appfilter.xml", filterBytes)
            put("res/xml/appfilter.xml", filterBytes)
            put("assets/drawable.xml", drawableXml.toString().toByteArray())
            put("res/xml/drawable.xml", drawableXml.toString().toByteArray())
            for ((n, png) in pictures) put("res/drawable-nodpi/$n.png", png)
        }
        return Result(mapped, unmapped.size)
    }

    /** One PNG per package, plus the unthemed look under MIUI's names (the editor reads these back). */
    private fun writePictures(set: IconSet, out: File, encoder: Encoder, progress: (Float) -> Unit): Result {
        val files = miuiIconFiles(set)
        var written = 0
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            inParallel(files, { (_, d) -> set.drawables[d]?.let { encoder.png(it) } }, progress) { (name, _), png ->
                if (png != null) {
                    zip.putNextEntry(ZipEntry(name).apply { time = 0 })
                    zip.write(png)
                    zip.closeEntry()
                    written++
                }
            }
        }
        if (written == 0) throw NotAnIconPackException("None of the icons could be converted.")
        return Result(written, files.size - written)
    }

    private fun zipFolder(dir: File, out: File) {
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            for (f in dir.walkTopDown().filter { it.isFile }.sortedBy { it.path }) {
                zip.putNextEntry(ZipEntry(f.relativeTo(dir).invariantSeparatorsPath).apply { time = 0 })
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    private fun copyBounded(input: InputStream, out: java.io.OutputStream, limit: Long): Long {
        val buf = ByteArray(16 * 1024)
        var n = 0L
        while (true) {
            val r = input.read(buf)
            if (r < 0) break
            n += r
            if (n > limit) throw NotAnIconPackException("This icon pack is too large.")
            out.write(buf, 0, r)
        }
        return n
    }
}
