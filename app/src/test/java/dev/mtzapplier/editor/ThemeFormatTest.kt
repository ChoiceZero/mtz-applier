package dev.mtzapplier.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class ThemeFormatTest {
    @Test
    fun themeValuesRoundTripKeepingOtherAttributes() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <MIUI_Theme_Values>
                <color name="a">#FF000000</color>
                <dimen name="b" package="miui">12dp</dimen>
                <!-- a comment -->
                <bool name="c">true</bool>
            </MIUI_Theme_Values>
        """.trimIndent()
        val v = ThemeValues.parse(xml)
        assertEquals("#FF000000", v["color", "a"])
        assertEquals("12dp", v["dimen", "b"])
        v.set("color", "a", "#FFFFFFFF")
        v.set("string", "d", "x < y & z")
        val again = ThemeValues.parse(v.toXml())
        assertEquals("#FFFFFFFF", again["color", "a"])
        assertEquals("x < y & z", again["string", "d"])
        assertEquals(mapOf("package" to "miui"), again.items.first { it.name == "b" }.attrs)
        assertEquals(0, ThemeValues.parse("<broken").items.size)
    }

    @Test
    fun descriptionKeepsUnknownFieldsAndFindsTranslations() {
        val d = ThemeDescription.parse(
            "<MIUI-Theme><title>Sun</title><title_es_ES>Sol</title_es_ES><description_es_ES>Cálido</description_es_ES><extra>keep</extra></MIUI-Theme>",
        )
        assertEquals(mapOf("es_ES" to ("Sol" to "Cálido")), d.translations())
        d["designer"] = "Ana"
        d["title_es_ES"] = null
        val again = ThemeDescription.parse(d.toXml())
        assertEquals("keep", again["extra"])
        assertEquals("Ana", again["designer"])
        assertNull(again["title_es_ES"])
    }

    @Test
    fun evaluatesMamlExpressions() {
        val vars = mapOf("screen_width" to 1080.0, "screen_height" to 2400.0)
        assertEquals(540.0, Maml.eval("#screen_width/2", vars)!!, 0.0)
        assertEquals(-2400.0, Maml.eval("0-#screen_height", vars)!!, 0.0)
        assertEquals(384.0, Maml.eval("#screen_height*0.16", vars)!!, 0.001)
        assertEquals(30.0, Maml.eval("max(10, 20) + ifelse(gt(#screen_width, 100), 10, 0)", vars)!!, 0.0)
        assertEquals(7.0, Maml.eval("(1 + 2) * 2 + 1", vars)!!, 0.0)
        assertEquals(0.0, Maml.eval("#unknown", vars)!!, 0.0)
        assertNull(Maml.eval("hello world", vars))
        assertEquals(0xFF112233.toInt(), Maml.color("#112233"))
        assertEquals(0x80112233.toInt(), Maml.color("#80112233"))
    }

    @Test
    fun generatedMamlParsesWithTheExpectedElements() {
        val spec = LockscreenSpec(style = ClockStyle.Stacked, dim = 40, depthLayer = true, message = "Hi <3", darkClockColor = 0xFF00FF00.toInt())
        val root = Maml.parse(spec.toManifest())
        assertEquals("Lockscreen", root.tag)
        assertEquals(listOf("Wallpaper", "Rectangle", "DateTime", "DateTime", "DateTime", "Text", "Image", "Unlocker"), root.children.map { it.tag })
        assertEquals("Hi <3", root.children.first { it.tag == "Text" }.attrs["text"])
        assertTrue(Maml.parse(spec.toManifest(dark = true)).children.any { it.attrs["color"] == "#FF00FF00" })
        assertEquals("Aod", Maml.parse(AodSpec(image = true).toManifest()).tag)
        assertEquals("Widget", Maml.parse(ClockWidgetSpec().toManifest()).tag)
        assertEquals("Icon", Maml.parse(FancyIcons.calendar(0xFFFFFFFF.toInt(), 0xFF000000.toInt())).tag)
        // Settings survive a round trip through the project.
        assertEquals(spec, lockscreenSpecOf(spec.toProps()))
    }

    @Test
    fun readsPictureSizesFromHeaders() {
        val png = ByteArray(32).apply {
            this[0] = 0x89.toByte(); this[1] = 'P'.code.toByte()
            this[19] = 192.toByte(); this[23] = 100
        }
        assertEquals(192 to 100, ImageInfo.size(png))
        val jpeg = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xE0.toByte(), 0, 4, 0, 0,
            0xFF.toByte(), 0xC0.toByte(), 0, 11, 8, 0x09, 0x60, 0x04, 0x38, 3, 0, 0, 0, 0,
        )
        assertEquals(1080 to 2400, ImageInfo.size(jpeg))
        assertNull(ImageInfo.size(byteArrayOf(1, 2, 3)))

        // From a file, only its start is read, unless a JPEG's size comes after a long header.
        val file = Files.createTempFile("pic", ".bin").toFile().apply { deleteOnExit() }
        fun sizeOf(bytes: ByteArray) = ImageInfo.size(file.apply { writeBytes(bytes) })
        assertEquals(192 to 100, sizeOf(png + ByteArray(50_000)))
        assertEquals(1080 to 2400, sizeOf(jpeg))
        val header = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0x75, 0x30) + ByteArray(29_998)
        assertEquals(1080 to 2400, sizeOf(jpeg.copyOf(2) + header + jpeg.drop(2)))
        assertNull(sizeOf(jpeg.copyOf(2) + ByteArray(40_000)))
        assertNull(sizeOf(ByteArray(0)))
    }

    @Test
    fun ninePatchMarkersRoundTrip() {
        val w = 10; val h = 8
        val pixels = NinePatch.addBorder(IntArray(8 * 6) { 0xFFFF0000.toInt() }, 8, 6)
        val m = NinePatchMarkers(listOf(2..4), listOf(1..1, 3..4), 1..6, 0..5)
        NinePatch.write(pixels, w, h, m)
        assertEquals(m, NinePatch.read(pixels, w, h))
        assertEquals(0xFFFF0000.toInt(), pixels[1 * w + 1])
    }

    @Test
    fun paletteFindsTheMainColors() {
        val pixels = IntArray(1000) { if (it < 700) 0xFF1E88E5.toInt() else 0xFFFFC107.toInt() }
        val colors = PaletteExtractor.extract(pixels)
        assertEquals(2, colors.size)
        assertTrue(PaletteExtractor.distance(colors[0], 0xFF1E88E5.toInt()) < 30)
        val roles = PaletteExtractor.roles(colors, dark = true)
        assertNotNull(roles[Catalog.Role.Background])
    }

    @Test
    fun checkerReportsMissingDetailsAndBrokenFiles() {
        val p = ThemeProject(Files.createTempDirectory("chk").toFile())
        p.edit("Setup") {
            it.writeText("description.xml", "<MIUI-Theme><title>T</title></MIUI-Theme>")
            it.writeText("com.android.systemui/theme_values.xml", "<MIUI_Theme_Values><color name=\"a\">#fff</MIUI_Theme_Values>")
            it.writeText("fonts/MiLanProVF.ttf", "nope")
        }
        val titles = ThemeChecker.check(p).map { it.title }
        assertTrue(titles.toString(), "No uiVersion" in titles)
        assertTrue("Broken XML" in titles)
        assertTrue("Not a font" in titles)
        assertTrue("No preview images" in titles)

        p.edit("Fix") {
            it.description { this["uiVersion"] = "16"; this["designer"] = "Me"; this["version"] = "1" }
            it.delete("com.android.systemui")
            // A real TrueType file starts with 00 01 00 00; the checker must accept it.
            it.write("fonts/MiLanProVF.ttf", byteArrayOf(0, 1, 0, 0, 0, 0x15, 1, 0))
            it.writeText("preview/preview_icons_0.jpg", "")
        }
        val errors = ThemeChecker.check(p).filter { it.level == CheckIssue.Level.Error }.map { it.title }
        assertTrue(errors.toString(), errors.none { it == "No uiVersion" || it == "Broken XML" || it == "Not a font" })
    }

    @Test
    fun catalogueListsEveryEditorKey() {
        val names = Catalog.entries.map { it.name }
        assertTrue("status_bar_textColor" in names)
        assertTrue("icon_title_text" in names)
        assertTrue(Catalog.entries.all { it.label.isNotBlank() })
    }
}
