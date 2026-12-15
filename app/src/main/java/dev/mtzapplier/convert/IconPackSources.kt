package dev.mtzapplier.convert

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import dev.mtzapplier.editor.IconArt
import dev.mtzapplier.editor.IconPackFilter
import dev.mtzapplier.editor.IconPacks
import dev.mtzapplier.editor.Images
import java.io.File

/** Icon packs that need Android to read: installed ADW / Nova packs and `.apk` files of them. */
object IconPackSources {
    /** Pictures read from a pack's resources are drawn this large, enough for every output. */
    const val READ_SIZE = 256

    /** Every launcher activity on the phone (not one per app), to name an icon pack's components. */
    fun launcherApps(context: Context): List<LauncherApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { LauncherApp(it.activityInfo.packageName, it.activityInfo.name, it.loadLabel(pm).toString()) }
            .distinctBy { it.pkg + "/" + it.activity }
    }

    /** The installed icon pack [pkg]. */
    fun readInstalled(context: Context, pkg: String, label: String, work: File, progress: (Float) -> Unit): IconSet {
        val res = context.packageManager.getResourcesForApplication(pkg)
        return readResources(res, pkg, label, work, progress)
    }

    /** An icon pack `.apk` that isn't installed: Android can read its resources from the file. */
    fun readApk(context: Context, apk: File, work: File, progress: (Float) -> Unit): IconSet {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(apk.path, 0)?.applicationInfo
            ?: throw NotAnIconPackException("This app file is damaged or isn't an app.")
        info.sourceDir = apk.path
        info.publicSourceDir = apk.path
        val res = pm.getResourcesForApplication(info)
        val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrNull()?.takeIf { it.isNotBlank() } ?: info.packageName
        return readResources(res, info.packageName, label, work, progress)
    }

    private fun readResources(res: Resources, pkg: String, label: String, work: File, progress: (Float) -> Unit): IconSet {
        val filter: IconPackFilter = IconPacks.filter(res, pkg)
        if (filter.icons.isEmpty()) throw NotAnIconPackException("$label isn't an icon pack: it has no appfilter.xml.")
        work.mkdirs()
        val icons = filter.icons.mapNotNull { (component, drawable) ->
            IconPackFormats.componentTarget(component)?.let { it to drawable }
        }
        val wanted = (icons.map { it.second } + listOfNotNull(filter.back, filter.mask, filter.upon)).distinct()
        val drawables = LinkedHashMap<String, File>()
        wanted.forEachIndexed { i, name ->
            val d = IconPacks.drawable(res, pkg, name)
            if (d != null) {
                val png = runCatching { Images.png(Images.fromDrawable(d, READ_SIZE)) }.getOrNull()
                if (png != null) {
                    val out = File(work, IconPackFormats.drawableName(name, drawables.values.map { it.nameWithoutExtension }) + ".png")
                    out.writeBytes(png)
                    drawables[name] = out
                }
            }
            progress((i + 1f) / wanted.size)
        }
        if (drawables.isEmpty()) throw NotAnIconPackException("None of $label's icons could be read.")
        return IconSet(
            title = label,
            drawables = drawables,
            icons = icons.filter { it.second in drawables },
            back = filter.back?.takeIf { it in drawables },
            mask = filter.mask?.takeIf { it in drawables },
            upon = filter.upon?.takeIf { it in drawables },
            scale = filter.scale,
        )
    }

    /**
     * Decodes any picture, fits it in [size], cuts it to [shape] (except the files in [unshaped],
     * the plate, mask and overlay) and encodes it as PNG; vector files are skipped.
     */
    fun encoder(size: Int, shape: IconShape = IconShape.Keep, unshaped: Set<File> = emptySet()): IconPackFormats.Encoder = IconPackFormats.Encoder { file ->
        val b = Images.decode(file, maxOf(size * 2, 512)) ?: return@Encoder null
        val fitted = if (b.width == size && b.height == size) b else Images.fit(b, size, size)
        Images.png(if (shape == IconShape.Keep || file in unshaped) fitted else cut(fitted, shape))
    }

    /** [src] with everything outside [shape] made transparent. */
    fun cut(src: Bitmap, shape: IconShape): Bitmap {
        val w = src.width.toFloat()
        val h = src.height.toFloat()
        val path = Path()
        when (shape) {
            IconShape.Keep -> return src
            IconShape.Circle -> path.addOval(RectF(0f, 0f, w, h), Path.Direction.CW)
            IconShape.Rounded -> path.addRoundRect(RectF(0f, 0f, w, h), w * 0.22f, h * 0.22f, Path.Direction.CW)
            IconShape.Squircle -> {
                // A superellipse, |x|^4 + |y|^4 = 1: the soft square of many launchers.
                val steps = 180
                for (i in 0..steps) {
                    val t = 2 * Math.PI * i / steps
                    val c = Math.cos(t)
                    val s = Math.sin(t)
                    val x = (w / 2 + w / 2 * Math.signum(c) * Math.sqrt(Math.abs(c))).toFloat()
                    val y = (h / 2 + h / 2 * Math.signum(s) * Math.sqrt(Math.abs(s))).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
        }
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawPath(path, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        paint.isFilterBitmap = true
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    /** The size each output stores icons at: MIUI's for themes, larger for launcher packs. */
    fun sizeFor(format: PackFormat): Int = when (format) {
        PackFormat.Mtz, PackFormat.MiuiIcons -> IconArt.SIZE
        else -> READ_SIZE
    }

    /** A grid of the first icons on a soft background: the theme's icon preview for the Themes app. */
    fun preview(set: IconSet, shape: IconShape = IconShape.Keep, width: Int = 1080, height: Int = 1920): Bitmap? {
        val files = set.byPackage().values.mapNotNull { set.drawables[it] }.take(24)
        if (files.isEmpty()) return null
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(0xEE, 0xF0, 0xF8))
        val cols = 4
        val cell = width / cols
        val icon = (cell * 0.66f).toInt()
        val top = (height - cell * 6) / 2
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        files.forEachIndexed { i, f ->
            val b = Images.decode(f, icon * 2) ?: return@forEachIndexed
            val x = (i % cols) * cell + (cell - icon) / 2
            val y = top + (i / cols) * cell + (cell - icon) / 2
            canvas.drawBitmap(cut(Images.fit(b, icon, icon), shape), x.toFloat(), y.toFloat(), paint)
        }
        return out
    }
}
