package dev.mtzapplier.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Draws a MAML document (lock screen, AOD, widget, dynamic icon) on a canvas, for the MAML
 * editor's live preview and the lock screen preview. It covers the elements this app generates
 * and the common ones (Image, Text, DateTime, Rectangle, Circle, Group, Wallpaper); others are
 * skipped.
 */
class MamlRenderer(
    private val images: (String) -> Bitmap?,
    private val wallpaper: Bitmap?,
    private val typeface: Typeface? = null,
    private val now: Date = Date(),
) {
    fun render(root: MamlNode, canvas: Canvas, width: Int, height: Int) {
        val design = root.attrs["screenWidth"]?.toFloatOrNull() ?: 1080f
        val scale = width / design
        val vars = mapOf(
            "screen_width" to design.toDouble(),
            "screen_height" to (height / scale).toDouble(),
            "hour24" to SimpleDateFormat("H", Locale.US).format(now).toDouble(),
            "minute" to SimpleDateFormat("m", Locale.US).format(now).toDouble(),
        )
        canvas.save()
        canvas.scale(scale, scale)
        for (child in root.children) draw(child, canvas, vars, (height / scale))
        canvas.restore()
    }

    private fun num(n: MamlNode, key: String, vars: Map<String, Double>, default: Float = 0f): Float =
        Maml.eval(n.attrs[key], vars)?.toFloat() ?: default

    private fun draw(n: MamlNode, c: Canvas, vars: Map<String, Double>, screenH: Float) {
        n.attrs["visibility"]?.let { v -> if ((Maml.eval(v, vars) ?: 1.0) == 0.0) return }
        val alpha = (num(n, "alpha", vars, 255f)).toInt().coerceIn(0, 255)
        when (n.tag) {
            "Wallpaper" -> wallpaper?.let { w ->
                val sw = vars["screen_width"]!!.toFloat()
                c.drawBitmap(Images.cover(w, (sw).toInt().coerceAtLeast(1), screenH.toInt().coerceAtLeast(1)), 0f, 0f, null)
            }
            "Image" -> {
                val src = n.attrs["src"] ?: return
                val bmp = images(src) ?: return
                val x = num(n, "x", vars); val y = num(n, "y", vars)
                val w = num(n, "w", vars, bmp.width.toFloat()); val h = num(n, "h", vars, bmp.height.toFloat())
                val left = when (n.attrs["align"]) { "center" -> x - w / 2; "right" -> x - w; else -> x }
                c.drawBitmap(bmp, null, RectF(left, y, left + w, y + h), Paint(Paint.FILTER_BITMAP_FLAG).apply { this.alpha = alpha })
            }
            "Rectangle" -> {
                val x = num(n, "x", vars); val y = num(n, "y", vars)
                val w = num(n, "w", vars); val h = num(n, "h", vars)
                val radius = n.attrs["cornerRadius"]?.split(',')?.firstOrNull()?.let { Maml.eval(it, vars)?.toFloat() } ?: 0f
                Maml.color(n.attrs["fillColor"])?.let { col ->
                    c.drawRoundRect(RectF(x, y, x + w, y + h), radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; this.alpha = this.alpha * alpha / 255 })
                }
                Maml.color(n.attrs["strokeColor"])?.let { col ->
                    c.drawRoundRect(RectF(x, y, x + w, y + h), radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = col; style = Paint.Style.STROKE; strokeWidth = num(n, "weight", vars, 2f)
                    })
                }
            }
            "Circle" -> {
                val col = Maml.color(n.attrs["fillColor"]) ?: return
                c.drawCircle(num(n, "x", vars), num(n, "y", vars), num(n, "r", vars), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col })
            }
            "Text", "DateTime" -> {
                val text = if (n.tag == "DateTime") {
                    runCatching { SimpleDateFormat(n.attrs["format"] ?: "HH:mm", Locale.getDefault()).format(now) }.getOrDefault("")
                } else {
                    n.attrs["text"] ?: n.attrs["format"]?.replace("%s", "")?.replace("%d", "") ?: n.text
                }
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = num(n, "size", vars, 28f)
                    color = Maml.color(n.attrs["color"]) ?: 0xFFFFFFFF.toInt()
                    this.alpha = this.alpha * alpha / 255
                    val base = typeface ?: Typeface.DEFAULT
                    typeface = if (n.attrs["bold"] == "true") Typeface.create(base, Typeface.BOLD) else base
                    textAlign = when (n.attrs["align"]) { "center" -> Paint.Align.CENTER; "right" -> Paint.Align.RIGHT; else -> Paint.Align.LEFT }
                }
                c.drawText(text, num(n, "x", vars), num(n, "y", vars) - p.fontMetrics.ascent, p)
            }
            "Group", "ElementGroup" -> {
                c.save()
                c.translate(num(n, "x", vars), num(n, "y", vars))
                for (child in n.children) draw(child, c, vars, screenH)
                c.restore()
            }
        }
    }
}

/**
 * Renders the preview pictures of a theme: the home screen, the lock screen, the icons and the
 * font. The project screen shows them, and Make preview images saves them as the theme's store
 * previews.
 */
object Previews {
    const val W = 1080
    const val H = 2400

    data class Look(
        val wallpaper: Bitmap?,
        val lockWallpaper: Bitmap?,
        val typeface: Typeface?,
        val statusColor: Int,
        val labelColor: Int,
        val background: Int,
    )

    private fun look(p: ThemeProject, maxSide: Int): Look {
        val wallpaper = Images.decode(p.file(Catalog.WALLPAPER), maxSide)
        val lock = Images.decode(p.file(Catalog.LOCK_WALLPAPER), maxSide) ?: wallpaper
        val font = fontFile(p)?.let { runCatching { Typeface.createFromFile(it) }.getOrNull() }
        val sysui = ThemeValues.parse(p.readText(ThemeValues.path(Catalog.SYSTEMUI)))
        val home = ThemeValues.parse(p.readText(ThemeValues.path(Catalog.HOME)))
        val miui = ThemeValues.parse(p.readText(ThemeValues.path(Catalog.MIUI)))
        // The status bar draws dark icons over light wallpapers and light ones over dark.
        val lightTop = wallpaper?.let { luminanceOfTop(it) > 0.6 } ?: false
        return Look(
            wallpaper, lock, font,
            statusColor = if (lightTop) Maml.color(sysui["color", "status_bar_textColor"]) ?: 0xFF1B1B1F.toInt()
            else Maml.color(sysui["color", "status_bar_textColor_darkmode"]) ?: 0xFFFFFFFF.toInt(),
            labelColor = Maml.color(home["color", "icon_title_text"]) ?: 0xFFFFFFFF.toInt(),
            background = Maml.color(miui["color", "window_background_light"]) ?: 0xFF1B1B1F.toInt(),
        )
    }

    private fun luminanceOfTop(b: Bitmap): Double {
        var sum = 0.0
        var n = 0
        val rows = (b.height / 12).coerceAtLeast(1)
        for (y in 0 until rows step 4) for (x in 0 until b.width step 8) {
            val c = b.getPixel(x, y)
            sum += (0.2126 * ((c shr 16) and 0xFF) + 0.7152 * ((c shr 8) and 0xFF) + 0.0722 * (c and 0xFF)) / 255.0
            n++
        }
        return if (n == 0) 0.0 else sum / n
    }

    fun fontFile(p: ThemeProject): File? =
        (SystemVersion.FONT_NAMES.map { "fonts/$it" } + FONT_WEIGHTS.map { "fonts/Roboto-$it.ttf" })
            .map { p.file(it) }.firstOrNull { it.isFile }

    /** The icon the theme gives [app], or null. */
    fun themeIcon(p: ThemeProject, pkg: String, size: Int = IconArt.SIZE): Bitmap? =
        Images.decode(p.file("${Catalog.ICON_DIR}/$pkg.png"), size)

    /** The icon [app] shows with this theme: its own, or the system icon under the theme's mask. */
    fun iconFor(context: Context, p: ThemeProject, pkg: String, size: Int = IconArt.SIZE): Bitmap? {
        themeIcon(p, pkg, size)?.let { return it }
        val system = InstalledApps.icon(context, pkg)?.let { Images.fromDrawable(it, size) } ?: return null
        val mask = Images.decode(p.file("${Catalog.ICON_DIR}/icon_mask.png"), size)
        val back = Images.decode(p.file("${Catalog.ICON_DIR}/icon_background.png"), size)
        val upon = Images.decode(p.file("${Catalog.ICON_DIR}/icon_border.png"), size)
        return if (mask == null && back == null && upon == null) system else IconArt.masked(system, back, mask, upon, if (back != null) 0.72f else 1f, size)
    }

    private fun drawWallpaper(c: Canvas, w: Int, h: Int, wallpaper: Bitmap?, fallback: Int) {
        if (wallpaper != null) c.drawBitmap(Images.cover(wallpaper, w, h), 0f, 0f, null) else c.drawColor(fallback)
    }

    private fun statusBar(c: Canvas, w: Int, color: Int, tf: Typeface?) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; textSize = 40f; typeface = tf ?: Typeface.DEFAULT_BOLD }
        c.drawText(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()), 64f, 92f, p)
        val r = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        c.drawRoundRect(RectF(w - 140f, 62f, w - 72f, 94f), 8f, 8f, r)
        c.drawCircle(w - 190f, 78f, 14f, r)
        c.drawCircle(w - 236f, 78f, 14f, r)
    }

    fun home(context: Context, p: ThemeProject, apps: List<AppEntry>, w: Int = W, h: Int = H): Bitmap {
        val look = look(p, maxOf(w, h))
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val k = w / W.toFloat()
        c.scale(k, k)
        drawWallpaper(c, W, H, look.wallpaper, 0xFF3A3F58.toInt())
        statusBar(c, W, look.statusColor, look.typeface)
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = look.labelColor; textSize = 34f; textAlign = Paint.Align.CENTER; typeface = look.typeface
            setShadowLayer(4f, 0f, 2f, 0x66000000)
        }
        val cols = 4
        val cell = W / cols.toFloat()
        val icon = 168f
        apps.take(20).forEachIndexed { i, app ->
            val col = i % cols
            val row = i / cols
            val x = col * cell + (cell - icon) / 2
            val y = 260f + row * 300f
            iconFor(context, p, app.pkg)?.let { c.drawBitmap(it, null, RectF(x, y, x + icon, y + icon), Paint(Paint.FILTER_BITMAP_FLAG)) }
            c.drawText(app.label.take(11), col * cell + cell / 2, y + icon + 52f, label)
        }
        return out
    }

    fun lock(p: ThemeProject, w: Int = W, h: Int = H): Bitmap {
        val look = look(p, maxOf(w, h))
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val manifest = p.readText(LockscreenSpec.MANIFEST)
        val root = manifest?.let { runCatching { Maml.parse(it) }.getOrNull() }
        if (root != null) {
            drawWallpaper(c, w, h, look.lockWallpaper, 0xFF202330.toInt())
            val dir = ThemePath.parent(LockscreenSpec.MANIFEST)
            MamlRenderer({ src -> Images.decode(p.file("$dir/$src"), 2048) }, look.lockWallpaper, look.typeface).render(root, c, w, h)
        } else {
            val k = w / W.toFloat()
            c.scale(k, k)
            drawWallpaper(c, W, H, look.lockWallpaper, 0xFF202330.toInt())
            statusBar(c, W, look.statusColor, look.typeface)
            val clock = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 220f; textAlign = Paint.Align.CENTER; typeface = look.typeface }
            c.drawText(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()), W / 2f, 560f, clock)
            clock.textSize = 44f
            c.drawText(SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date()), W / 2f, 650f, clock)
        }
        return out
    }

    fun icons(context: Context, p: ThemeProject, apps: List<AppEntry>, w: Int = W, h: Int = H): Bitmap {
        val look = look(p, 1024)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val k = w / W.toFloat()
        c.scale(k, k)
        c.drawColor(look.background)
        val withIcons = apps.sortedByDescending { p.exists("${Catalog.ICON_DIR}/${it.pkg}.png") }
        val cols = 4
        val cell = W / cols.toFloat()
        withIcons.take(28).forEachIndexed { i, app ->
            val x = (i % cols) * cell + (cell - 180f) / 2
            val y = 160f + (i / cols) * 300f
            iconFor(context, p, app.pkg)?.let { c.drawBitmap(it, null, RectF(x, y, x + 180f, y + 180f), Paint(Paint.FILTER_BITMAP_FLAG)) }
        }
        return out
    }

    fun font(p: ThemeProject, w: Int = W, h: Int = H): Bitmap? {
        val tf = fontFile(p)?.let { runCatching { Typeface.createFromFile(it) }.getOrNull() } ?: return null
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val k = w / W.toFloat()
        c.scale(k, k)
        c.drawColor(0xFFF7F3EE.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1C1B1F.toInt(); typeface = tf }
        var y = 360f
        for ((size, text) in listOf(200f to "Aa", 96f to "Hello", 64f to "ABCDEFGHIJKLM", 64f to "NOPQRSTUVWXYZ", 64f to "abcdefghijklm", 64f to "nopqrstuvwxyz", 64f to "0123456789", 48f to "The quick brown fox", 48f to "jumps over the lazy dog")) {
            paint.textSize = size
            c.drawText(text, 80f, y, paint)
            y += size * 1.5f
        }
        return out
    }

    /** Saves the store previews into `preview/`, in one undoable step. */
    fun save(context: Context, p: ThemeProject, apps: List<AppEntry>) {
        val home = home(context, p, apps)
        val lock = lock(p)
        val icons = if (p.exists(Catalog.ICONS)) icons(context, p, apps) else null
        val font = font(p)
        p.edit("Make preview images") { e ->
            e.write("preview/preview_launcher_0.jpg", Images.jpg(home))
            e.write("preview/preview_lockscreen_0.jpg", Images.jpg(lock))
            if (icons != null) e.write("preview/preview_icons_0.jpg", Images.jpg(icons))
            if (font != null) e.write("preview/preview_fonts_0.jpg", Images.jpg(font))
        }
    }
}
