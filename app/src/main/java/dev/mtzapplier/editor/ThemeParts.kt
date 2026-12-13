package dev.mtzapplier.editor

import java.io.File

/**
 * The part of a theme one editor screen changes (the status bar, the icons, the fonts…), so it
 * can be taken from another theme: [ThemeParts.take] replaces this theme's version of it with the
 * other theme's.
 *
 * A path in [roots] or [files] that ends in `*` matches every name that starts with the rest.
 */
data class ThemePart(
    /** What the part is called inside a sentence: "the status bar", "the icons". */
    val label: String,
    /** Top-level parts taken whole: `icons`, `com.android.systemui`, `clock_*`. */
    val roots: List<String> = emptyList(),
    /** Single files: `wallpaper/default_wallpaper.jpg`, `com.android.systemui/res/drawable-xxhdpi/gxzw_*`. */
    val files: List<String> = emptyList(),
    /** Theme values, taken for light and dark mode. */
    val values: List<ValueRef> = emptyList(),
    /** The details in description.xml, except the title. */
    val details: Boolean = false,
) {
    /** One value in a component's theme_values.xml. */
    data class ValueRef(val component: String, val type: String, val name: String)
}

object ThemeParts {
    val details = ThemePart("the details", details = true)
    val lockScreen = ThemePart("the lock screen", roots = listOf("lockscreen", "lockstyle"))
    val aod = ThemePart("the always-on display", roots = listOf("com.miui.aod"))
    val icons = ThemePart("the icons", roots = listOf(Catalog.ICONS))
    val clockWidgets = ThemePart("the clock widgets", roots = listOf("clock_*"))
    val fonts = ThemePart("the fonts", roots = listOf("fonts"))
    val previews = ThemePart("the preview images", roots = listOf("preview"))
    val colors = ThemePart(
        "the colors",
        values = Catalog.roleTargets.values.flatten().distinct().map { (c, n) -> ThemePart.ValueRef(c, "color", n) },
    )

    /** The part a [Section] screen changes: its whole apps where it has them, else its fields. */
    fun of(section: Section): ThemePart {
        val fields = section.groups.flatMap { it.fields }
        val fromFields = ThemePart(
            label = "the ${section.title.lowercase()}",
            files = fields.flatMap { f ->
                when (f) {
                    is Field.Image -> listOf(f.path)
                    is Field.File -> listOf(f.path)
                    is Field.Hide -> listOf(f.path)
                    is Field.Sound -> listOf("${f.path}.*")
                    else -> emptyList()
                }
            },
            values = fields.mapNotNull { f ->
                when (f) {
                    is Field.Color -> ThemePart.ValueRef(f.component, "color", f.name)
                    is Field.Dimen -> ThemePart.ValueRef(f.component, "dimen", f.name)
                    is Field.Bool -> ThemePart.ValueRef(f.component, "bool", f.name)
                    else -> null
                }
            },
        )
        return when (section.key) {
            "wallpaper" -> ThemePart("the wallpapers", roots = listOf("wallpaper"))
            "statusbar" -> ThemePart("the status bar & panels", roots = listOf(Catalog.SYSTEMUI))
            "launcher" -> ThemePart("the launcher", roots = listOf(Catalog.HOME))
            "sounds" -> ThemePart("the sounds & boot animation", roots = listOf("ringtones", "audio", "boots"))
            "fingerprint" -> fromFields.copy(files = fromFields.files + "${Catalog.SYSTEMUI}/$DRAWABLES/gxzw_*")
            "apps" -> fromFields.copy(roots = listOf(Catalog.CONTACTS, Catalog.MMS, Catalog.INCALL))
            "hide" -> fromFields.copy(label = "the hidden system UI")
            else -> fromFields
        }
    }

    /** Whether the theme unpacked at [root] has anything of [part]. */
    fun has(root: File, part: ThemePart): Boolean =
        part.roots.any { matches(root, it).isNotEmpty() } ||
            part.files.any { matches(root, it).isNotEmpty() } ||
            part.values.any { v -> listOf(false, true).any { dark -> valuesOf(root, v.component, dark)[v.type, v.name] != null } } ||
            (part.details && ThemeDescription.parse(readText(root, ThemeDescription.FILE)).fields.any { !isTitle(it.first) })

    /**
     * Replaces this theme's [part] with the one in the theme unpacked at [otherRoot]: what the
     * other theme has is copied, what it doesn't have is removed here too.
     */
    fun take(edit: ThemeEdit, otherRoot: File, part: ThemePart) {
        val here = edit.project.root
        val roots = part.roots.flatMap { (matches(here, it) + matches(otherRoot, it)) }.distinct()
        for (r in roots) edit.delete(r)
        ThemeTools.combine(edit, otherRoot, roots.filter { File(otherRoot, it).exists() })

        for (pattern in part.files) {
            for (path in matches(here, pattern)) edit.delete(path)
            for (path in matches(otherRoot, pattern)) {
                val f = File(otherRoot, path)
                if (f.isFile) edit.copy(path, f)
            }
        }

        for ((component, refs) in part.values.groupBy { it.component }) for (dark in listOf(false, true)) {
            val theirs = valuesOf(otherRoot, component, dark)
            edit.values(component, dark) {
                for (v in refs) {
                    items.removeAll { it.type == v.type && it.name == v.name }
                    theirs.items.firstOrNull { it.type == v.type && it.name == v.name }?.let { items += it }
                }
            }
        }

        if (part.details) {
            val theirs = ThemeDescription.parse(readText(otherRoot, ThemeDescription.FILE))
            edit.description {
                val titles = fields.filter { isTitle(it.first) }
                fields.clear()
                fields += titles + theirs.fields.filter { !isTitle(it.first) }
            }
        }
    }

    private fun isTitle(tag: String) = tag == "title" || tag.startsWith("title_")

    private fun readText(root: File, path: String): String? = File(root, path).takeIf { it.isFile }?.readText()

    private fun valuesOf(root: File, component: String, dark: Boolean) = ThemeValues.parse(readText(root, ThemeValues.path(component, dark)))

    /** The paths under [root] that [pattern] names: itself if it exists, or every match of a trailing `*`. */
    private fun matches(root: File, pattern: String): List<String> {
        if (!pattern.endsWith("*")) return listOf(pattern).filter { File(root, it).exists() }
        val dir = ThemePath.parent(pattern)
        val prefix = ThemePath.name(pattern).removeSuffix("*")
        val folder = if (dir.isEmpty()) root else File(root, dir)
        return folder.listFiles()?.map { it.name }?.filter { it.startsWith(prefix) && !it.startsWith(".") }?.sorted()
            ?.map { if (dir.isEmpty()) it else "$dir/$it" }.orEmpty()
    }
}
