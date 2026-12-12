package dev.mtzapplier.editor

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.util.zip.ZipInputStream

/** Building a theme's icon set: icon packs, pictures, batch effects, Monet and dynamic icons. */
object IconTools {
    fun path(pkg: String) = "${Catalog.ICON_DIR}/$pkg.png"

    /** Icons in the theme, by package name. */
    fun themed(p: ThemeProject): List<String> = p.file(Catalog.ICON_DIR).listFiles()
        ?.filter { it.isFile && it.extension == "png" && !it.name.startsWith("icon_") }
        ?.map { it.nameWithoutExtension }?.sorted().orEmpty()

    /**
     * Fills the theme's icons from an installed icon pack: every home screen app it has an
     * icon for, and the pack's background, mask and overlay for the apps it hasn't.
     */
    fun applyPack(context: Context, p: ThemeProject, pack: IconPack, apps: List<AppEntry>): Int {
        val filter = IconPacks.filter(context, pack.pkg)
        var n = 0
        p.edit("Icons from ${pack.label}") { e ->
            for (app in apps) {
                val name = filter.drawableFor(app) ?: continue
                val d = IconPacks.drawable(context, pack.pkg, name) ?: continue
                e.write(path(app.pkg), Images.png(Images.fromDrawable(d, IconArt.SIZE)))
                n++
            }
            fun fallback(name: String?, file: String) {
                val d = name?.let { IconPacks.drawable(context, pack.pkg, it) } ?: return
                e.write("${Catalog.ICON_DIR}/$file", Images.png(Images.fromDrawable(d, IconArt.SIZE)))
            }
            fallback(filter.back, "icon_background.png")
            fallback(filter.mask, "icon_mask.png")
            fallback(filter.upon, "icon_border.png")
        }
        return n
    }

    private fun keyFor(name: String, apps: List<AppEntry>): String? {
        val base = name.substringAfterLast('/').substringBeforeLast('.').removeSuffix(".9")
        if (base.startsWith("icon_")) return base
        if ('.' in base && base.matches(Regex("[A-Za-z0-9_.]+"))) return base
        return apps.firstOrNull { it.label.equals(base, ignoreCase = true) || it.label.replace(" ", "_").equals(base, ignoreCase = true) }?.pkg
    }

    private fun writeIcon(e: ThemeEdit, key: String, bytes: ByteArray): Boolean {
        val b = Images.decode(bytes, 1024) ?: return false
        e.write("${Catalog.ICON_DIR}/$key.png", Images.png(Images.fit(b, IconArt.SIZE, IconArt.SIZE)))
        return true
    }

    /** Icons from a zip of pictures named by package (`com.android.chrome.png`) or app name. */
    fun importZip(context: Context, p: ThemeProject, uri: Uri, apps: List<AppEntry>): Int {
        var n = 0
        p.edit("Icons from a zip") { e ->
            ZipInputStream(checkNotNull(context.contentResolver.openInputStream(uri)) { "couldn't open the file" }).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory || !ImageInfo.isPicture(entry.name)) continue
                    val key = keyFor(entry.name, apps) ?: continue
                    if (writeIcon(e, key, zip.readBytes())) n++
                }
            }
        }
        return n
    }

    /** Icons from a folder of pictures the user picked. */
    fun importFolder(context: Context, p: ThemeProject, tree: Uri, apps: List<AppEntry>): Int {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val docs = ArrayList<Pair<String, Uri>>()
        context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            while (c.moveToNext()) docs += c.getString(1) to DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
        }
        var n = 0
        p.edit("Icons from a folder") { e ->
            for ((name, uri) in docs) {
                if (!ImageInfo.isPicture(name)) continue
                val key = keyFor(name, apps) ?: continue
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: continue
                if (writeIcon(e, key, bytes)) n++
            }
        }
        return n
    }

    /** Applies [effect] to every icon in the theme. */
    fun batch(p: ThemeProject, effect: IconEffect): Int {
        val list = themed(p)
        p.edit("Icon effects") { e ->
            for (pkg in list) {
                val src = Images.decode(p.file(path(pkg)), 512) ?: continue
                e.write(path(pkg), Images.png(IconArt.apply(src, effect)))
            }
        }
        return list.size
    }

    /** Monet-style icons for every home screen app. */
    fun monet(context: Context, p: ThemeProject, apps: List<AppEntry>, background: Int, foreground: Int, shape: IconShape): Int {
        var n = 0
        p.edit("Monet icons") { e ->
            for (app in apps) {
                val icon = InstalledApps.icon(context, app.pkg) ?: continue
                e.write(path(app.pkg), Images.png(IconArt.monet(icon, background, foreground, shape)))
                n++
            }
            e.write("${Catalog.ICON_DIR}/icon_mask.png", Images.png(IconArt.mask(shape)))
            e.write("${Catalog.ICON_DIR}/icon_background.png", Images.png(IconArt.plate(shape, background)))
        }
        return n
    }

    /** Every home screen app's own icon, reshaped by [effect]: a full set from the system icons. */
    fun fromSystem(context: Context, p: ThemeProject, apps: List<AppEntry>, effect: IconEffect): Int {
        var n = 0
        p.edit("Icons from the system") { e ->
            for (app in apps) {
                val icon = InstalledApps.icon(context, app.pkg) ?: continue
                e.write(path(app.pkg), Images.png(IconArt.apply(Images.fromDrawable(icon, IconArt.SIZE), effect)))
                n++
            }
        }
        return n
    }

    /** The look of apps without their own icon: a mask in [shape], a plate and an overlay. */
    fun unthemed(e: ThemeEdit, shape: IconShape?, plate: Int?, border: Int?) {
        val dir = Catalog.ICON_DIR
        if (shape != null) e.write("$dir/icon_mask.png", Images.png(IconArt.mask(shape))) else e.delete("$dir/icon_mask.png")
        if (plate != null && shape != null) e.write("$dir/icon_background.png", Images.png(IconArt.plate(shape, plate))) else e.delete("$dir/icon_background.png")
        if (border != null && shape != null) {
            val ring = IconArt.apply(android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888), IconEffect(shape = shape, border = border))
            e.write("$dir/icon_border.png", Images.png(ring))
        } else {
            e.delete("$dir/icon_border.png")
        }
    }

    fun dynamic(e: ThemeEdit, calendar: Boolean, clock: Boolean, background: Int, foreground: Int) {
        if (calendar) e.writeText(FancyIcons.path(FancyIcons.CALENDAR), FancyIcons.calendar(background, foreground)) else e.delete(ThemePath.parent(FancyIcons.path(FancyIcons.CALENDAR)))
        if (clock) e.writeText(FancyIcons.path(FancyIcons.CLOCK), FancyIcons.clock(background, foreground)) else e.delete(ThemePath.parent(FancyIcons.path(FancyIcons.CLOCK)))
    }

    /** Where a two-layer icon keeps its layers, beside the flat icon. */
    fun layerPath(pkg: String, layer: String) = "${Catalog.ICON_DIR}/layer_animating_icons/$pkg/$layer.png"
}
