package dev.mtzapplier.editor

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/** A MAML element: lock screens, clock widgets and dynamic icons are written in it. */
data class MamlNode(val tag: String, val attrs: Map<String, String>, val children: List<MamlNode>, val text: String = "")

/**
 * MAML (MIUI's markup for lock screens, widgets and dynamic icons): parsing, the numeric
 * expressions its attributes use (`#screen_width/2`), and the documents this app generates.
 */
object Maml {
    fun parse(xml: String): MamlNode = node(Xml.parse(xml))

    private fun node(e: org.w3c.dom.Element): MamlNode {
        val children = Xml.children(e)
        return MamlNode(e.tagName, Xml.attrs(e), children.map { node(it) }, if (children.isEmpty()) e.textContent.trim() else "")
    }

    /** Roots MIUI accepts for a MAML document. */
    val ROOTS = setOf("Lockscreen", "Widget", "Icon", "Aod", "MiAod", "Clock")

    /**
     * Evaluates a MAML expression: numbers, `#variables`, `+ - * / %`, parentheses and the
     * functions min, max, abs, int, round, sqrt, sin, cos, eq, ne, gt, ge, lt, le, not and
     * ifelse. Unknown variables are 0; text that isn't an expression gives null.
     */
    fun eval(expr: String?, vars: Map<String, Double>): Double? {
        if (expr.isNullOrBlank()) return null
        return runCatching { Parser(expr, vars).run() }.getOrNull()
    }

    private class Parser(private val s: String, private val vars: Map<String, Double>) {
        private var i = 0

        fun run(): Double {
            val v = sum()
            skip()
            require(i == s.length) { "trailing text" }
            return v
        }

        private fun skip() { while (i < s.length && s[i].isWhitespace()) i++ }
        private fun peek(): Char? { skip(); return s.getOrNull(i) }

        private fun sum(): Double {
            var v = product()
            while (true) {
                when (peek()) {
                    '+' -> { i++; v += product() }
                    '-' -> { i++; v -= product() }
                    else -> return v
                }
            }
        }

        private fun product(): Double {
            var v = unary()
            while (true) {
                when (peek()) {
                    '*' -> { i++; v *= unary() }
                    '/' -> { i++; val d = unary(); v = if (d == 0.0) 0.0 else v / d }
                    '%' -> { i++; val d = unary(); v = if (d == 0.0) 0.0 else v % d }
                    else -> return v
                }
            }
        }

        private fun unary(): Double = when (peek()) {
            '-' -> { i++; -unary() }
            '+' -> { i++; unary() }
            else -> atom()
        }

        private fun atom(): Double {
            val c = peek() ?: error("unexpected end")
            if (c == '(') {
                i++
                val v = sum()
                require(peek() == ')'); i++
                return v
            }
            if (c == '#' || c == '@') {
                i++
                val name = ident()
                return vars[name] ?: 0.0
            }
            if (c.isDigit() || c == '.') {
                val start = i
                while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                return s.substring(start, i).toDouble()
            }
            if (c.isLetter()) {
                val name = ident()
                require(peek() == '('); i++
                val args = ArrayList<Double>()
                if (peek() != ')') {
                    args += sum()
                    while (peek() == ',') { i++; args += sum() }
                }
                require(peek() == ')'); i++
                return call(name, args)
            }
            error("unexpected '$c'")
        }

        private fun ident(): String {
            val start = i
            while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '_' || s[i] == '.')) i++
            require(i > start) { "expected a name" }
            return s.substring(start, i)
        }

        private fun bool(b: Boolean) = if (b) 1.0 else 0.0

        private fun call(name: String, a: List<Double>): Double = when (name) {
            "min" -> a.min()
            "max" -> a.max()
            "abs" -> abs(a[0])
            "int" -> a[0].toLong().toDouble()
            "round" -> a[0].roundToLong().toDouble()
            "sqrt" -> sqrt(a[0])
            "sin" -> sin(a[0])
            "cos" -> cos(a[0])
            "eq" -> bool(a[0] == a[1])
            "ne" -> bool(a[0] != a[1])
            "gt" -> bool(a[0] > a[1])
            "ge" -> bool(a[0] >= a[1])
            "lt" -> bool(a[0] < a[1])
            "le" -> bool(a[0] <= a[1])
            "not" -> bool(a[0] == 0.0)
            "ifelse" -> if (a[0] != 0.0) a[1] else a[2]
            else -> error("unknown function $name")
        }
    }

    /** `#AARRGGBB` or `#RRGGBB` as an ARGB int, or null. */
    fun color(value: String?): Int? {
        val v = value?.trim()?.removePrefix("#") ?: return null
        return when (v.length) {
            6 -> v.toLongOrNull(16)?.let { (0xFF000000 or it).toInt() }
            8 -> v.toLongOrNull(16)?.toInt()
            else -> null
        }
    }

    fun hex(argb: Int): String = "#%08X".format(argb)
}

/** How the clock sits on a generated lock screen. */
enum class ClockStyle(val label: String) {
    Center("Centered"),
    Left("Left aligned"),
    Stacked("Hours over minutes"),
    Small("Small, at the top"),
}

/**
 * The lock screen builder's settings. [toManifest] writes the MAML lock screen: the wallpaper,
 * an optional dim, the clock and date, an optional depth layer (`depth.png`, drawn over the
 * clock so the subject stands in front of it) and a swipe-up unlocker.
 */
data class LockscreenSpec(
    val style: ClockStyle = ClockStyle.Center,
    val clockColor: Int = 0xFFFFFFFF.toInt(),
    val clockSize: Int = 220,
    /** Clock position from the top, in percent of the screen height. */
    val clockTop: Int = 16,
    val use24h: Boolean = true,
    val showDate: Boolean = true,
    val dateFormat: String = "EEEE, MMMM d",
    val dateColor: Int = 0xE6FFFFFF.toInt(),
    /** Darkens the wallpaper, 0–80 %. */
    val dim: Int = 0,
    val depthLayer: Boolean = false,
    val message: String = "",
    /** Colors for dark mode; null keeps the light ones. */
    val darkClockColor: Int? = null,
) {
    fun toManifest(dark: Boolean = false): String {
        val clock = if (dark) darkClockColor ?: clockColor else clockColor
        val hour = if (use24h) "HH" else "h"
        val (x, align) = when (style) {
            ClockStyle.Left -> "96" to "left"
            else -> "#screen_width/2" to "center"
        }
        val top = "#screen_height*${clockTop / 100.0}"
        val size = if (style == ClockStyle.Small) clockSize.coerceAtMost(120) else clockSize
        val b = StringBuilder()
        b.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        b.append("<Lockscreen version=\"1\" frameRate=\"30\" screenWidth=\"1080\" displayDesktop=\"false\">\n")
        b.append("    <Wallpaper/>\n")
        if (dim > 0) {
            val a = (dim.coerceIn(0, 80) * 255 / 100)
            b.append("    <Rectangle x=\"0\" y=\"0\" w=\"#screen_width\" h=\"#screen_height\" fillColor=\"${Maml.hex(a shl 24)}\"/>\n")
        }
        if (style == ClockStyle.Stacked) {
            b.append("    <DateTime x=\"$x\" y=\"$top\" align=\"$align\" size=\"$size\" color=\"${Maml.hex(clock)}\" bold=\"true\" format=\"$hour\"/>\n")
            b.append("    <DateTime x=\"$x\" y=\"$top+${(size * 0.95).toInt()}\" align=\"$align\" size=\"$size\" color=\"${Maml.hex(clock)}\" format=\"mm\"/>\n")
        } else {
            b.append("    <DateTime x=\"$x\" y=\"$top\" align=\"$align\" size=\"$size\" color=\"${Maml.hex(clock)}\" format=\"$hour:mm\"/>\n")
        }
        val below = if (style == ClockStyle.Stacked) (size * 2.1).toInt() else (size * 1.2).toInt()
        if (showDate) {
            b.append("    <DateTime x=\"$x\" y=\"$top+$below\" align=\"$align\" size=\"44\" color=\"${Maml.hex(dateColor)}\" format=\"${Xml.escapeAttr(dateFormat)}\"/>\n")
        }
        if (message.isNotBlank()) {
            b.append("    <Text x=\"#screen_width/2\" y=\"#screen_height-360\" align=\"center\" size=\"36\" color=\"${Maml.hex(dateColor)}\" text=\"${Xml.escapeAttr(message)}\"/>\n")
        }
        if (depthLayer) b.append("    <Image src=\"$DEPTH\" x=\"0\" y=\"0\" w=\"#screen_width\" h=\"#screen_height\"/>\n")
        b.append(UNLOCKER)
        b.append("</Lockscreen>\n")
        return b.toString()
    }

    companion object {
        /** Where the lock screen lives in a theme, and where its dark version goes. */
        const val MANIFEST = "lockscreen/advance/manifest.xml"
        const val DARK_MANIFEST = "lockscreen/nightmode/advance/manifest.xml"
        const val DEPTH = "depth.png"
        const val DEPTH_PATH = "lockscreen/advance/depth.png"

        private const val UNLOCKER = """    <Unlocker name="unlocker" bounceInitSpeed="2000" bounceAcceleration="3000">
        <StartPoint x="0" y="0" w="#screen_width" h="#screen_height"/>
        <EndPoint x="0" y="0-#screen_height" w="#screen_width" h="#screen_height">
            <Path x="0" y="0" tolerance="2000">
                <Position x="0" y="0"/>
                <Position x="0" y="0-#screen_height"/>
            </Path>
        </EndPoint>
    </Unlocker>
"""
    }
}

/** The always-on display builder: a clock and date on black, with an optional picture. */
data class AodSpec(
    val clockColor: Int = 0xFFFFFFFF.toInt(),
    val clockSize: Int = 160,
    val use24h: Boolean = true,
    val showDate: Boolean = true,
    val image: Boolean = false,
) {
    fun toManifest(): String = buildString {
        val hour = if (use24h) "HH" else "h"
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        append("<Aod version=\"1\" frameRate=\"1\" screenWidth=\"1080\">\n")
        append("    <Rectangle x=\"0\" y=\"0\" w=\"#screen_width\" h=\"#screen_height\" fillColor=\"#FF000000\"/>\n")
        if (image) append("    <Image src=\"$IMAGE\" x=\"#screen_width/2-270\" y=\"#screen_height*0.45\" w=\"540\" h=\"540\"/>\n")
        append("    <DateTime x=\"#screen_width/2\" y=\"#screen_height*0.2\" align=\"center\" size=\"$clockSize\" color=\"${Maml.hex(clockColor)}\" format=\"$hour:mm\"/>\n")
        if (showDate) append("    <DateTime x=\"#screen_width/2\" y=\"#screen_height*0.2+${(clockSize * 1.2).toInt()}\" align=\"center\" size=\"40\" color=\"${Maml.hex(clockColor)}\" format=\"EEE, MMM d\"/>\n")
        append("</Aod>\n")
    }

    companion object {
        const val MANIFEST = "com.miui.aod/advance/manifest.xml"
        const val IMAGE = "aod_image.png"
        const val IMAGE_PATH = "com.miui.aod/advance/aod_image.png"
    }
}

/** A launcher clock widget (`clock_2x4`, `clock_2x2`) in MAML. */
data class ClockWidgetSpec(
    val size: String = "2x4",
    val color: Int = 0xFFFFFFFF.toInt(),
    val use24h: Boolean = true,
    val showDate: Boolean = true,
    val background: Int = 0x00000000,
) {
    val component get() = "clock_$size"
    val manifestPath get() = "$component/manifest.xml"

    fun toManifest(): String = buildString {
        val wide = size == "2x4"
        val w = if (wide) 1000 else 480
        val h = 480
        val hour = if (use24h) "HH" else "h"
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        append("<Widget version=\"1\" frameRate=\"0\" screenWidth=\"1080\" width=\"$w\" height=\"$h\">\n")
        if (background ushr 24 != 0) append("    <Rectangle x=\"0\" y=\"0\" w=\"$w\" h=\"$h\" cornerRadius=\"56,56\" fillColor=\"${Maml.hex(background)}\"/>\n")
        append("    <DateTime x=\"${w / 2}\" y=\"${if (showDate) 80 else 130}\" align=\"center\" size=\"${if (wide) 200 else 150}\" color=\"${Maml.hex(color)}\" format=\"$hour:mm\"/>\n")
        if (showDate) append("    <DateTime x=\"${w / 2}\" y=\"340\" align=\"center\" size=\"44\" color=\"${Maml.hex(color)}\" format=\"EEEE, MMM d\"/>\n")
        append("</Widget>\n")
    }
}

/** Dynamic icons: a calendar that shows today's date and a clock that shows the time. */
object FancyIcons {
    const val CALENDAR = "com.android.calendar"
    const val CLOCK = "com.android.deskclock"

    fun path(pkg: String) = "icons/fancy_icons/$pkg/manifest.xml"

    fun calendar(background: Int, foreground: Int): String = icon(background) {
        append("    <DateTime x=\"96\" y=\"30\" align=\"center\" size=\"34\" color=\"${Maml.hex(foreground)}\" format=\"EEE\"/>\n")
        append("    <DateTime x=\"96\" y=\"66\" align=\"center\" size=\"86\" bold=\"true\" color=\"${Maml.hex(foreground)}\" format=\"d\"/>\n")
    }

    fun clock(background: Int, foreground: Int): String = icon(background) {
        append("    <DateTime x=\"96\" y=\"58\" align=\"center\" size=\"64\" bold=\"true\" color=\"${Maml.hex(foreground)}\" format=\"HH:mm\"/>\n")
    }

    private fun icon(background: Int, body: StringBuilder.() -> Unit) = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        append("<Icon version=\"1\" frameRate=\"1\" width=\"192\" height=\"192\">\n")
        append("    <Rectangle x=\"0\" y=\"0\" w=\"192\" h=\"192\" cornerRadius=\"48,48\" fillColor=\"${Maml.hex(background)}\"/>\n")
        body()
        append("</Icon>\n")
    }
}
