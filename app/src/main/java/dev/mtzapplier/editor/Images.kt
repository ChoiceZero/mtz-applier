package dev.mtzapplier.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sign

/** Decoding, scaling and encoding the pictures that go into a theme. */
object Images {
    /** Decodes the picture at [uri], downsampled so its longer side is at most [maxSide]. */
    fun decode(context: Context, uri: Uri, maxSide: Int = 4096): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth, bounds.outHeight, maxSide) }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw IllegalArgumentException("This file isn't a picture.")
    }

    fun decode(bytes: ByteArray, maxSide: Int = 4096): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth, bounds.outHeight, maxSide) }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    fun decode(file: File, maxSide: Int = 4096): Bitmap? = if (file.isFile) decode(file.readBytes(), maxSide) else null

    private fun sample(w: Int, h: Int, maxSide: Int): Int {
        var s = 1
        while (max(w, h) / (s * 2) >= maxSide) s *= 2
        return s
    }

    /** Scales and center-crops [src] to exactly [w]×[h]. */
    fun cover(src: Bitmap, w: Int, h: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val scale = max(w / src.width.toFloat(), h / src.height.toFloat())
        val m = Matrix().apply {
            postScale(scale, scale)
            postTranslate((w - src.width * scale) / 2f, (h - src.height * scale) / 2f)
        }
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    /** Scales [src] to fit inside [w]×[h], centered on transparency. */
    fun fit(src: Bitmap, w: Int, h: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val scale = minOf(w / src.width.toFloat(), h / src.height.toFloat())
        val m = Matrix().apply {
            postScale(scale, scale)
            postTranslate((w - src.width * scale) / 2f, (h - src.height * scale) / 2f)
        }
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    fun png(b: Bitmap): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    fun jpg(b: Bitmap, quality: Int = 90): ByteArray {
        val opaque = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        Canvas(opaque).apply { drawColor(0xFF000000.toInt()); drawBitmap(b, 0f, 0f, null) }
        return ByteArrayOutputStream().also { opaque.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
    }

    /** Encodes for [path]: JPEG for `.jpg`, PNG otherwise. */
    fun encodeFor(path: String, b: Bitmap): ByteArray = if (path.endsWith(".jpg") || path.endsWith(".jpeg")) jpg(b) else png(b)

    /** A small fully transparent PNG, used to hide system icons. */
    fun transparent(): ByteArray = png(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))

    fun isTransparent(bytes: ByteArray?): Boolean {
        val b = bytes?.let { decode(it, 64) } ?: return false
        for (y in 0 until b.height) for (x in 0 until b.width) if (b.getPixel(x, y) ushr 24 != 0) return false
        return true
    }

    fun fromDrawable(d: Drawable, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, size, size)
        d.draw(Canvas(out))
        return out
    }

    /** A vertical gradient, for template wallpapers. */
    fun gradient(w: Int, h: Int, top: Int, bottom: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val p = Paint().apply { shader = LinearGradient(0f, 0f, w * 0.3f, h.toFloat(), top, bottom, Shader.TileMode.CLAMP) }
        Canvas(out).drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        return out
    }

    fun pixels(b: Bitmap): IntArray = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
}

/** Icon shapes, including Material's expressive ones. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
enum class IconShape(val label: String) {
    Circle("Circle"), Squircle("Squircle"), Rounded("Rounded square"), Square("Square"),
    Cookie("Cookie"), Clover("Clover"), Sunny("Sunny"), Pentagon("Pentagon"), Arch("Arch"), Ghost("Ghost");

    private fun polygon(): RoundedPolygon? = when (this) {
        Cookie -> MaterialShapes.Cookie9Sided
        Clover -> MaterialShapes.Clover4Leaf
        Sunny -> MaterialShapes.Sunny
        Pentagon -> MaterialShapes.Pentagon
        Arch -> MaterialShapes.Arch
        Ghost -> MaterialShapes.Ghostish
        else -> null
    }

    fun path(size: Float): Path {
        val r = RectF(0f, 0f, size, size)
        return when (this) {
            Circle -> Path().apply { addOval(r, Path.Direction.CW) }
            Square -> Path().apply { addRoundRect(r, size * 0.06f, size * 0.06f, Path.Direction.CW) }
            Rounded -> Path().apply { addRoundRect(r, size * 0.24f, size * 0.24f, Path.Direction.CW) }
            Squircle -> squircle(size)
            else -> polygon()!!.toPath(Path()).apply {
                // Material shapes are normalized to a 0–1 box.
                transform(Matrix().apply { setScale(size, size) })
            }
        }
    }

    private fun squircle(size: Float): Path {
        val p = Path()
        val c = size / 2f
        val n = 4.0
        for (i in 0..360) {
            val t = Math.toRadians(i.toDouble())
            val ct = kotlin.math.cos(t); val st = kotlin.math.sin(t)
            val x = c + c * sign(ct) * abs(ct).pow(2 / n)
            val y = c + c * sign(st) * abs(st).pow(2 / n)
            if (i == 0) p.moveTo(x.toFloat(), y.toFloat()) else p.lineTo(x.toFloat(), y.toFloat())
        }
        p.close()
        return p
    }
}

/** Batch effects for icons, applied in one step to every icon of a theme. */
data class IconEffect(
    val shape: IconShape? = null,
    /** How much of the icon the artwork fills, 0.5–1. */
    val scale: Float = 1f,
    /** A plate drawn behind the artwork (inside the shape); null for none. */
    val background: Int? = null,
    /** 0 is gray, 1 unchanged, 2 vivid. */
    val saturation: Float = 1f,
    /** Paints the artwork in one color, keeping its alpha. */
    val tint: Int? = null,
    val shadow: Boolean = false,
    /** A ring along the shape's edge. */
    val border: Int? = null,
)

object IconArt {
    const val SIZE = 192

    fun apply(src: Bitmap, e: IconEffect, size: Int = SIZE): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val s = size.toFloat()
        val inset = if (e.shadow) s * 0.06f else 0f
        val shapeSize = s - inset * 2
        val clip = e.shape?.path(shapeSize)?.apply { offset(inset, inset) }
        if (e.shadow && clip != null) {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55000000; maskFilter = BlurMaskFilter(s * 0.04f, BlurMaskFilter.Blur.NORMAL) }
            c.save(); c.translate(0f, s * 0.02f); c.drawPath(clip, sp); c.restore()
        }
        c.save()
        clip?.let { c.clipPath(it) }
        e.background?.let { c.drawColor(it) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (e.saturation != 1f) paint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(e.saturation) })
        if (e.tint != null) paint.colorFilter = PorterDuffColorFilter(e.tint, PorterDuff.Mode.SRC_IN)
        val art = shapeSize * e.scale.coerceIn(0.3f, 1.2f)
        val off = inset + (shapeSize - art) / 2f
        c.drawBitmap(src, null, RectF(off, off, off + art, off + art), paint)
        c.restore()
        if (e.border != null && clip != null) {
            c.drawPath(clip, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = s * 0.03f; color = e.border })
        }
        if (e.shadow && clip == null) {
            // Without a shape, the shadow follows the artwork itself.
            val shadow = src.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(6f, BlurMaskFilter.Blur.NORMAL) }, IntArray(2))
            val result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            Canvas(result).apply {
                drawBitmap(shadow, null, RectF(off, off + s * 0.02f, off + art, off + art + s * 0.02f), Paint().apply { color = 0x55000000 })
                drawBitmap(out, 0f, 0f, null)
            }
            return result
        }
        return out
    }

    /**
     * A Monet-style icon: the app's monochrome layer (Android 13+), or its artwork in one
     * color, on a plate in the palette's colors.
     */
    fun monet(icon: Drawable, background: Int, foreground: Int, shape: IconShape, size: Int = SIZE): Bitmap {
        val mono: Drawable? = if (Build.VERSION.SDK_INT >= 33 && icon is AdaptiveIconDrawable) icon.monochrome else null
        val art: Bitmap = when {
            mono != null -> {
                val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                // Adaptive layers are 108dp with the visible 72dp in the middle.
                val pad = -(size * 0.25f).toInt()
                mono.setBounds(pad, pad, size - pad, size - pad)
                mono.draw(Canvas(b))
                b
            }
            icon is AdaptiveIconDrawable && icon.foreground != null -> {
                val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val pad = -(size * 0.25f).toInt()
                icon.foreground.setBounds(pad, pad, size - pad, size - pad)
                icon.foreground.draw(Canvas(b))
                b
            }
            else -> Images.fromDrawable(icon, size)
        }
        return apply(art, IconEffect(shape = shape, background = background, tint = foreground, scale = if (mono != null) 1f else 0.7f), size)
    }

    /** A two-layer icon: [back] fills the shape and [front] sits on top. */
    fun twoLayer(back: Bitmap, front: Bitmap, shape: IconShape, size: Int = SIZE): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.save()
        c.clipPath(shape.path(size.toFloat()))
        c.drawBitmap(Images.cover(back, size, size), 0f, 0f, null)
        c.drawBitmap(Images.fit(front, size, size), 0f, 0f, null)
        c.restore()
        return out
    }

    /** The mask MIUI applies to apps without their own icon: white inside the shape. */
    fun mask(shape: IconShape, size: Int = SIZE): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(out).drawPath(shape.path(size.toFloat()), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
        return out
    }

    fun plate(shape: IconShape, color: Int, size: Int = SIZE): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(out).drawPath(shape.path(size.toFloat()), Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        return out
    }

    /** Applies a mask/background/overlay set the way the launcher does for unthemed apps. */
    fun masked(src: Bitmap, back: Bitmap?, mask: Bitmap?, upon: Bitmap?, scale: Float, size: Int = SIZE): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        back?.let { c.drawBitmap(it, null, RectF(0f, 0f, size.toFloat(), size.toFloat()), null) }
        val layer = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val lc = Canvas(layer)
        val art = size * scale
        val off = (size - art) / 2f
        lc.drawBitmap(src, null, RectF(off, off, off + art, off + art), Paint(Paint.FILTER_BITMAP_FLAG))
        mask?.let { lc.drawBitmap(it, null, RectF(0f, 0f, size.toFloat(), size.toFloat()), Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }) }
        c.drawBitmap(layer, 0f, 0f, null)
        upon?.let { c.drawBitmap(it, null, RectF(0f, 0f, size.toFloat(), size.toFloat()), null) }
        return out
    }
}
