package dev.mtzapplier.editor

import dev.mtzapplier.MtzFile
import dev.mtzapplier.NotAThemeException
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

class ThemeProjectTest {
    private fun tempDir(): File = Files.createTempDirectory("proj").toFile().apply { deleteOnExit() }

    private fun zipBytes(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, data) in entries) {
                z.putNextEntry(ZipEntry(name)); z.write(data); z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun mtz(vararg entries: Pair<String, ByteArray>): File =
        File.createTempFile("theme", ".mtz").apply { deleteOnExit(); writeBytes(zipBytes(*entries)) }

    private val description = "<MIUI-Theme><title>Sunset</title><uiVersion>16</uiVersion></MIUI-Theme>".toByteArray()

    @Test
    fun unpacksNestedPartsIntoFoldersAndPacksThemBack() {
        val icons = zipBytes("res/drawable-xxhdpi/com.android.chrome.png" to byteArrayOf(1, 2, 3))
        val src = mtz(
            "description.xml" to description,
            "icons" to icons,
            "wallpaper/default_wallpaper.jpg" to byteArrayOf(9),
            "preview/preview_icons_0.jpg" to byteArrayOf(8),
        )
        val project = ThemeProject(tempDir())
        val expanded = ThemeArchive.expand(src, project.root)
        assertEquals(setOf("wallpaper", "preview"), expanded.folders)
        assertArrayEquals(byteArrayOf(1, 2, 3), project.read("icons/res/drawable-xxhdpi/com.android.chrome.png"))

        val out = File(tempDir(), "out.mtz")
        ThemeArchive.pack(project.root, out)
        ZipFile(out).use { z ->
            val names = z.entries().toList().map { it.name }
            assertEquals("description.xml", names.first())
            assertEquals(listOf("description.xml", "icons", "preview/preview_icons_0.jpg", "wallpaper/default_wallpaper.jpg"), names)
            val inner = File.createTempFile("icons", ".zip").apply { deleteOnExit() }
            z.getInputStream(z.getEntry("icons")).use { i -> inner.outputStream().use { i.copyTo(it) } }
            ZipFile(inner).use { assertEquals(listOf("res/drawable-xxhdpi/com.android.chrome.png"), it.entries().toList().map { e -> e.name }) }
        }
        // The packed theme reads as a theme with the same parts.
        assertEquals(listOf("icons", "wallpaper"), MtzFile.read(out).parts)
    }

    @Test
    fun refusesZipsWithoutDescriptionAndStoreThemes() {
        assertThrows(NotAThemeException::class.java) { ThemeArchive.expand(mtz("a.txt" to byteArrayOf(1)), tempDir()) }
        assertThrows(ProtectedThemeException::class.java) {
            ThemeArchive.expand(mtz("description.xml" to description, "rights/theme.mrm" to byteArrayOf(1)), tempDir())
        }
        val notZip = File.createTempFile("plain", ".mtz").apply { writeText("hello"); deleteOnExit() }
        assertThrows(NotAThemeException::class.java) { ThemeArchive.expand(notZip, tempDir()) }
    }

    @Test
    fun skipsEntriesThatWouldLeaveTheFolder() {
        val dir = tempDir()
        ThemeArchive.expand(mtz("description.xml" to description, "../evil.txt" to byteArrayOf(1)), File(dir, "theme"))
        assertFalse(File(dir, "evil.txt").exists())
    }

    @Test
    fun undoAndRedoRestoreEveryFileAStepTouched() {
        val p = ThemeProject(tempDir())
        p.edit("Create") { it.writeText("a.txt", "one"); it.writeText("dir/b.txt", "b") }
        p.edit("Change") {
            it.writeText("a.txt", "two")
            it.delete("dir")
            it.writeText("c.txt", "new")
        }
        assertEquals("two", p.readText("a.txt"))
        assertFalse(p.exists("dir/b.txt"))
        assertEquals("Change", p.undoLabel)

        assertEquals("Change", p.undo())
        assertEquals("one", p.readText("a.txt"))
        assertEquals("b", p.readText("dir/b.txt"))
        assertFalse(p.exists("c.txt"))
        assertEquals("Change", p.redoLabel)

        assertEquals("Change", p.redo())
        assertEquals("two", p.readText("a.txt"))
        assertFalse(p.exists("dir"))
        assertEquals("new", p.readText("c.txt"))

        p.undo(); p.undo()
        assertNull(p.readText("a.txt"))
        assertNull(p.undo())
        // A new step drops the steps that were undone.
        p.edit("Other") { it.writeText("z.txt", "z") }
        assertNull(p.redoLabel)
    }

    @Test
    fun aFailedStepPutsEverythingBack() {
        val p = ThemeProject(tempDir())
        p.edit("Create") { it.writeText("a.txt", "one") }
        assertThrows(IllegalStateException::class.java) {
            p.edit("Broken") { it.writeText("a.txt", "two"); it.writeText("b.txt", "b"); error("boom") }
        }
        assertEquals("one", p.readText("a.txt"))
        assertFalse(p.exists("b.txt"))
        assertEquals("Create", p.undoLabel)
    }

    @Test
    fun keepsAtMostTheLastSteps() {
        val p = ThemeProject(tempDir())
        repeat(ThemeProject.MAX_STEPS + 5) { i -> p.edit("Step $i") { it.writeText("a.txt", "$i") } }
        var n = 0
        while (p.undo() != null) n++
        assertEquals(ThemeProject.MAX_STEPS, n)
        assertEquals("4", p.readText("a.txt"))
    }

    @Test
    fun editsThemeValuesAndDescription() {
        val p = ThemeProject(tempDir())
        p.edit("Colors") {
            it.values("com.android.systemui") { set("color", "status_bar_textColor", "#FF112233") }
            it.values("com.android.systemui", dark = true) { set("color", "status_bar_textColor", "#FFEEEEEE") }
            it.description { this["title"] = "A & B"; this["uiVersion"] = "16" }
        }
        val values = ThemeValues.parse(p.readText("com.android.systemui/theme_values.xml"))
        assertEquals("#FF112233", values["color", "status_bar_textColor"])
        assertEquals("#FFEEEEEE", ThemeValues.parse(p.readText("com.android.systemui/nightmode/theme_values.xml"))["color", "status_bar_textColor"])
        assertEquals("A & B", ThemeDescription.parse(p.readText("description.xml"))["title"])
        assertEquals("A & B", MtzFile.read(packed(p)).title)

        p.edit("Clear") { it.values("com.android.systemui") { set("color", "status_bar_textColor", null) } }
        assertFalse(p.exists("com.android.systemui/theme_values.xml"))
    }

    private fun packed(p: ThemeProject) = File(tempDir(), "x.mtz").also { ThemeArchive.pack(p.root, it) }

    @Test
    fun convertsUiVersionAndFontName() {
        val p = ThemeProject(tempDir())
        p.edit("Setup") {
            it.description { this["title"] = "F"; this["uiVersion"] = "11" }
            it.writeText("fonts/MiLanProVF.ttf", "font")
        }
        val hyper = SystemVersion.ALL.first { it.label == "HyperOS 2" }
        p.edit("Convert") { ThemeTools.convert(it, hyper) }
        assertEquals(hyper.uiVersion, ThemeDescription.parse(p.readText("description.xml"))["uiVersion"])
        assertEquals("font", p.readText("fonts/MiSansVF.ttf"))
        assertFalse(p.exists("fonts/MiLanProVF.ttf"))
    }

    @Test
    fun combinesPartsOfAnotherTheme() {
        val p = ThemeProject(tempDir())
        p.edit("Setup") { it.writeText("icons/old.png", "old"); it.writeText("fonts/x.ttf", "keep") }
        val other = tempDir()
        File(other, "icons/new.png").apply { parentFile.mkdirs(); writeText("new") }
        File(other, "fonts/y.ttf").apply { parentFile.mkdirs(); writeText("not taken") }
        p.edit("Combine") { ThemeTools.combine(it, other, listOf("icons")) }
        assertEquals(listOf("fonts/x.ttf", "icons/new.png"), p.files())
        p.undo()
        assertEquals(listOf("fonts/x.ttf", "icons/old.png"), p.files())
    }

    @Test
    fun combinedFontTakesTheNameThisThemesSystemReads() {
        val p = ThemeProject(tempDir())
        p.edit("Setup") { it.writeText("description.xml", "<MIUI-Theme><uiVersion>14</uiVersion></MIUI-Theme>") }
        val other = tempDir()
        File(other, "fonts/MiSansVF.ttf").apply { parentFile.mkdirs(); writeText("hyperos font") }
        p.edit("Combine") { ThemeTools.combine(it, other, listOf("fonts")) }
        assertEquals(listOf("description.xml", "fonts/MiLanProVF.ttf"), p.files())
        assertEquals("hyperos font", p.readText("fonts/MiLanProVF.ttf"))
    }
}
