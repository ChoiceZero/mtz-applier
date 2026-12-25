package dev.mtzapplier.convert

import dev.mtzapplier.MtzFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class IconPackFormatsTest {
    private fun tempDir(): File = Files.createTempDirectory("packs").toFile().apply { deleteOnExit() }

    private fun zipBytes(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, data) in entries) {
                z.putNextEntry(ZipEntry(name)); z.write(data); z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun file(name: String, vararg entries: Pair<String, ByteArray>): File =
        File(tempDir(), name).apply { writeBytes(zipBytes(*entries)) }

    private fun entries(f: File): Map<String, ByteArray> = ZipFile(f).use { z ->
        z.entries().toList().associate { it.name to z.getInputStream(it).readBytes() }
    }

    private val chrome = LauncherApp("com.android.chrome", "com.google.android.apps.chrome.Main", "Chrome")
    private val camera = LauncherApp("com.android.camera", "com.android.camera.Camera", "Camera")

    private fun themeWithIcons(): File {
        val icons = zipBytes(
            "res/drawable-xhdpi/com.android.chrome.png" to byteArrayOf(1),
            "res/drawable-xxhdpi/com.android.chrome.png" to byteArrayOf(2),
            "res/drawable-xxhdpi/com.android.camera.Camera.png" to byteArrayOf(3),
            "res/drawable-xxhdpi/org.example.notes.png" to byteArrayOf(4),
            "res/drawable-xxhdpi/icon_mask.png" to byteArrayOf(5),
            "res/drawable-xxhdpi/icon_folder_light.png" to byteArrayOf(6),
            "fancy_icons/com.android.deskclock/manifest.xml" to "<Icon/>".toByteArray(),
        )
        return file(
            "Sunset.mtz",
            "description.xml" to "<MIUI-Theme><title>Sunset</title></MIUI-Theme>".toByteArray(),
            "icons" to icons,
            "wallpaper/default_wallpaper.jpg" to byteArrayOf(9),
        )
    }

    @Test
    fun readsATheme_sIconsAtTheBestDensity() {
        val set = IconPackFormats.read(themeWithIcons(), tempDir(), "Sunset.mtz", listOf(chrome, camera))
        assertEquals("Sunset", set.title)
        val byPkg = set.byPackage()
        assertEquals(setOf("com.android.chrome", "com.android.camera", "org.example.notes"), byPkg.keys)
        assertArrayEquals(byteArrayOf(2), set.drawables.getValue(byPkg.getValue("com.android.chrome")).readBytes())
        // An icon named by activity is for that activity of its app.
        assertEquals(IconTarget("com.android.camera", "com.android.camera.Camera"), set.icons.first { it.first.pkg == "com.android.camera" }.first)
        assertArrayEquals(byteArrayOf(5), set.drawables.getValue(set.mask!!).readBytes())
        assertNull(set.back)
        // Folder pictures and animated icons aren't app icons.
        assertFalse(set.drawables.keys.any { "folder" in it })
    }

    @Test
    fun convertsAThemeToALauncherIconPackSource() {
        val set = IconPackFormats.read(themeWithIcons(), tempDir(), "Sunset.mtz", listOf(chrome, camera))
        val out = File(tempDir(), "pack.zip")
        val result = IconPackFormats.write(set, PackFormat.Adw, out, IconPackFormats.COPY_PNG, apps = listOf(chrome, camera))
        val files = entries(out)
        val filter = files.getValue("assets/appfilter.xml").toString(Charsets.UTF_8)
        assertTrue(filter, "<item component=\"ComponentInfo{com.android.chrome/com.google.android.apps.chrome.Main}\" drawable=\"com_android_chrome\" />" in filter)
        assertTrue(filter, "ComponentInfo{com.android.camera/com.android.camera.Camera}" in filter)
        assertTrue(filter, "<iconmask img1=\"icon_mask\" />" in filter)
        // Notes isn't on this phone, so there's no activity to name: it stays a picture only.
        assertFalse(filter, "org.example.notes" in filter)
        assertEquals(IconPackFormats.Result(written = 2, skipped = 1), result)
        assertArrayEquals(byteArrayOf(2), files.getValue("res/drawable-nodpi/com_android_chrome.png"))
        assertTrue("res/drawable-nodpi/org_example_notes.png" in files)
        assertArrayEquals(files.getValue("assets/appfilter.xml"), files.getValue("res/xml/appfilter.xml"))
        val drawables = files.getValue("res/xml/drawable.xml").toString(Charsets.UTF_8)
        assertTrue(drawables, "<item drawable=\"org_example_notes\" />" in drawables)
        assertFalse(drawables, "icon_mask" in drawables)
    }

    private fun adwSource(): File = file(
        "pack.zip",
        "assets/appfilter.xml" to """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <iconback img1="iconback" />
                <iconupon img1="iconupon" />
                <scale factor="0.8" />
                <item component="ComponentInfo{com.android.chrome/com.google.android.apps.chrome.Main}" drawable="chrome" />
                <item component="ComponentInfo{com.android.chrome/.Other}" drawable="chrome_alt" />
                <item component="ComponentInfo{com.whatsapp/com.whatsapp.Main}" drawable="whatsapp" />
                <item component=":BROWSER" drawable="chrome" />
                <item component="ComponentInfo{com.missing/com.missing.Main}" drawable="missing" />
            </resources>
        """.trimIndent().toByteArray(),
        // A compiled copy beside it must not be the one read.
        "res/xml/appfilter.xml" to byteArrayOf(3, 0, 8, 0),
        "res/drawable-nodpi/chrome.png" to byteArrayOf(1),
        "res/drawable-nodpi/chrome_alt.png" to byteArrayOf(7),
        "res/drawable-mdpi/whatsapp.png" to byteArrayOf(2),
        "res/drawable-xxxhdpi/whatsapp.png" to byteArrayOf(2, 2, 2),
        "res/drawable-nodpi/iconback.png" to byteArrayOf(3),
        "res/drawable-nodpi/iconupon.png" to byteArrayOf(4),
    )

    @Test
    fun readsALauncherIconPackSource() {
        val src = adwSource()
        assertEquals(PackFormat.Adw, IconPackFormats.detect(src))
        val set = IconPackFormats.read(src, tempDir(), "pack.zip")
        assertEquals(
            listOf(
                IconTarget("com.android.chrome", "com.google.android.apps.chrome.Main") to "chrome",
                IconTarget("com.android.chrome", "com.android.chrome.Other") to "chrome_alt",
                IconTarget("com.whatsapp", "com.whatsapp.Main") to "whatsapp",
            ),
            set.icons,
        )
        assertArrayEquals(byteArrayOf(2, 2, 2), set.drawables.getValue("whatsapp").readBytes())
        assertEquals("iconback", set.back)
        assertEquals("iconupon", set.upon)
        assertEquals(0.8f, set.scale)
    }

    @Test
    fun convertsALauncherIconPackToAThemeThatReadsBack() {
        val set = IconPackFormats.read(adwSource(), tempDir(), "pack.zip")
        val out = File(tempDir(), "Pack.mtz")
        val result = IconPackFormats.write(set, PackFormat.Mtz, out, IconPackFormats.COPY_PNG)
        assertEquals(IconPackFormats.Result(written = 4, skipped = 0), result)
        val theme = MtzFile.read(out)
        assertEquals("pack", theme.title)
        assertEquals(listOf("icons"), theme.parts)
        val files = entries(out)
        assertEquals("description.xml", files.keys.first())
        val icons = File(tempDir(), "icons.zip").apply { writeBytes(files.getValue("icons")) }
        val inner = entries(icons)
        assertEquals(
            setOf(
                "res/drawable-xxhdpi/icon_background.png",
                "res/drawable-xxhdpi/icon_border.png",
                "res/drawable-xxhdpi/com.android.chrome.png",
                "res/drawable-xxhdpi/com.whatsapp.png",
            ),
            inner.keys,
        )
        // MIUI names icons by package: an app's first icon wins.
        assertArrayEquals(byteArrayOf(1), inner.getValue("res/drawable-xxhdpi/com.android.chrome.png"))

        val again = IconPackFormats.read(out, tempDir(), "Pack.mtz")
        assertEquals(setOf("com.android.chrome", "com.whatsapp"), again.byPackage().keys)
        assertEquals(IconPackFormats.BACK, again.back)
    }

    @Test
    fun readsPicturesNamedByPackageComponentOrAppName() {
        val src = file(
            "pics.zip",
            "icons/com.android.chrome.png" to byteArrayOf(1),
            "icons/com.android.camera__com.android.camera.Camera.png" to byteArrayOf(2),
            "icons/Camera.png" to byteArrayOf(3),
            "icons/iconback.png" to byteArrayOf(4),
            "icons/readme.png" to byteArrayOf(5),
            "__MACOSX/icons/._com.android.chrome.png" to byteArrayOf(0),
        )
        assertEquals(PackFormat.Pictures, IconPackFormats.detect(src))
        val set = IconPackFormats.read(src, tempDir(), "pics.zip", listOf(chrome, camera))
        assertEquals(
            listOf(
                IconTarget("com.android.camera") to "camera",
                IconTarget("com.android.camera", "com.android.camera.Camera") to "com_android_camera_com_android_camera_camera",
                IconTarget("com.android.chrome") to "com_android_chrome",
            ),
            set.icons,
        )
        assertEquals("iconback", set.back)

        val out = File(tempDir(), "out.zip")
        IconPackFormats.write(set, PackFormat.Pictures, out, IconPackFormats.COPY_PNG)
        val files = entries(out)
        assertEquals(setOf("icon_background.png", "com.android.camera.png", "com.android.chrome.png"), files.keys)
        assertArrayEquals(byteArrayOf(3), files.getValue("com.android.camera.png"))
    }

    @Test
    fun writesTheIconsPartOnItsOwn() {
        val set = IconPackFormats.read(adwSource(), tempDir(), "pack.zip")
        val out = File(tempDir(), "icons.zip")
        IconPackFormats.write(set, PackFormat.MiuiIcons, out, IconPackFormats.COPY_PNG)
        assertEquals(PackFormat.MiuiIcons, IconPackFormats.detect(out))
        assertEquals(4, entries(out).size)
        assertEquals(setOf("com.android.chrome", "com.whatsapp"), IconPackFormats.read(out, tempDir(), "icons.zip").byPackage().keys)
    }

    @Test
    fun recognisesAppsAndRefusesOtherFiles() {
        val apk = file("pack.apk", "AndroidManifest.xml" to byteArrayOf(3, 0), "resources.arsc" to byteArrayOf(2), "res/a.png" to byteArrayOf(1))
        assertEquals(PackFormat.Apk, IconPackFormats.detect(apk))
        assertThrows(NotAnIconPackException::class.java) { IconPackFormats.read(apk, tempDir(), "pack.apk") }
        val text = File(tempDir(), "notes.mtz").apply { writeText("hello") }
        assertThrows(NotAnIconPackException::class.java) { IconPackFormats.detect(text) }
        assertThrows(NotAnIconPackException::class.java) { IconPackFormats.detect(file("docs.zip", "a.txt" to byteArrayOf(1))) }
        val noIcons = file("plain.mtz", "description.xml" to "<MIUI-Theme/>".toByteArray(), "wallpaper/a.jpg" to byteArrayOf(1))
        assertThrows(NotAnIconPackException::class.java) { IconPackFormats.read(noIcons, tempDir(), "plain.mtz") }
    }

    @Test
    fun namesAndComponents() {
        assertEquals("com_android_chrome", IconPackFormats.drawableName("com.android.chrome"))
        assertEquals("ic_4pda", IconPackFormats.drawableName("4PDA"))
        assertEquals("chrome_2", IconPackFormats.drawableName("chrome", setOf("chrome")))
        assertEquals(IconTarget("a.b", "a.b.Main"), IconPackFormats.componentTarget("ComponentInfo{a.b/.Main}"))
        assertNull(IconPackFormats.componentTarget(":CALENDAR"))
    }

    @Test
    fun picturesWhoseNamesClashGetTheirOwnFiles() {
        val names = listOf("My Icon", "my-icon", "MY_ICON", "my_icon_2")
        val source = file(
            "pack.zip",
            "assets/appfilter.xml" to names.withIndex().joinToString("", "<resources>", "</resources>") { (i, n) ->
                "<item component=\"ComponentInfo{a.b$i/.Main}\" drawable=\"$n\"/>"
            }.toByteArray(),
            *names.mapIndexed { i, n -> "res/drawable-nodpi/$n.png" to byteArrayOf(i.toByte()) }.toTypedArray(),
        )
        val set = IconPackFormats.read(source, tempDir(), "pack.zip")
        assertEquals(listOf("my_icon.png", "my_icon_2.png", "my_icon_3.png", "my_icon_2_2.png"), names.map { set.drawables.getValue(it).name })
        names.forEachIndexed { i, n -> assertArrayEquals(byteArrayOf(i.toByte()), set.drawables.getValue(n).readBytes()) }
    }

    @Test
    fun parallelWorkKeepsTheOrderAndReportsProgress() {
        val items = (1..200).toList()
        val got = ArrayList<Pair<Int, Int?>>()
        val progress = ArrayList<Float>()
        IconPackFormats.inParallel(items, { if (it % 7 == 0) null else it * 2 }, { progress += it }) { item, made -> got += item to made }
        assertEquals(items.map { it to if (it % 7 == 0) null else it * 2 }, got)
        assertEquals(items.map { it / 200f }, progress)
        assertThrows(IllegalStateException::class.java) {
            IconPackFormats.inParallel(items, { check(it != 150) }, {}) { _, _ -> }
        }
        IconPackFormats.inParallel(emptyList<Int>(), { it }, { error("nothing to do") }) { _, _ -> }
    }

    @Test
    fun skipsPicturesTheEncoderCantRead() {
        val set = IconPackFormats.read(adwSource(), tempDir(), "pack.zip")
        val out = File(tempDir(), "Pack.mtz")
        val onlyChrome = IconPackFormats.Encoder { f -> if (f.name.startsWith("chrome")) f.readBytes() else null }
        assertEquals(IconPackFormats.Result(written = 1, skipped = 3), IconPackFormats.write(set, PackFormat.Mtz, out, onlyChrome))
        assertThrows(NotAnIconPackException::class.java) {
            IconPackFormats.write(set, PackFormat.Mtz, File(tempDir(), "none.mtz"), { null })
        }
    }

    private fun narrowable(): IconSet {
        val dir = tempDir()
        fun pic(n: String) = File(dir, "$n.png").apply { writeBytes(byteArrayOf(1)) }
        return IconSet(
            title = "Pack",
            drawables = mapOf("chrome" to pic("chrome"), "notes" to pic("notes"), "back" to pic("back"), "mask" to pic("mask")),
            icons = listOf(IconTarget("com.android.chrome") to "chrome", IconTarget("org.example.notes") to "notes"),
            back = "back",
            mask = "mask",
        )
    }

    @Test
    fun narrowingWithDefaultOptionsKeepsEverything() {
        val set = narrowable()
        assertEquals(set, set.narrowed(ConvertOptions(), emptySet()))
    }

    @Test
    fun narrowingToInstalledAppsDropsOthersAndTheirPictures() {
        val out = narrowable().narrowed(ConvertOptions(onlyInstalled = true), setOf("com.android.chrome"))
        assertEquals(listOf(IconTarget("com.android.chrome") to "chrome"), out.icons)
        assertEquals(setOf("chrome", "back", "mask"), out.drawables.keys)
    }

    @Test
    fun narrowingCanDropTheLookForOtherApps() {
        val out = narrowable().narrowed(ConvertOptions(keepFallback = false), emptySet())
        assertFalse(out.hasFallback)
        assertEquals(setOf("chrome", "notes"), out.drawables.keys)
    }

    @Test
    fun narrowingToInstalledAppsWhenNoneAreInstalledFails() {
        assertThrows(NotAnIconPackException::class.java) {
            narrowable().narrowed(ConvertOptions(onlyInstalled = true), setOf("com.other"))
        }
    }
}
