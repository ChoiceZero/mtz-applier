package dev.mtzapplier.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ThemePartsTest {
    private fun project(vararg files: Pair<String, String>): ThemeProject {
        val p = ThemeProject(Files.createTempDirectory("part").toFile().apply { deleteOnExit() })
        p.edit("Create") { e -> files.forEach { (path, text) -> e.writeText(path, text) } }
        return p
    }

    private fun values(vararg v: Pair<String, String>) =
        ThemeValues().apply { v.forEach { (name, value) -> set("color", name, value) } }.toXml()

    private val sysui = Catalog.SYSTEMUI
    private val statusBar = ThemeParts.of(Catalog.sections.getValue("statusbar"))

    @Test
    fun takesTheStatusBarWholeAndLeavesTheRestAlone() {
        val mine = project(
            "description.xml" to "<MIUI-Theme><title>Mine</title></MIUI-Theme>",
            "$sysui/theme_values.xml" to values("status_bar_textColor" to "#FF000000"),
            "$sysui/res/drawable-xxhdpi/stat_sys_wifi.png" to "mine",
            "icons/res/drawable-xxhdpi/com.android.chrome.png" to "my icon",
        )
        val other = project(
            "$sysui/theme_values.xml" to values("status_bar_textColor" to "#FFFFFFFF"),
            "$sysui/res/drawable-xxhdpi/stat_sys_battery.png" to "theirs",
            "icons/res/drawable-xxhdpi/com.android.chrome.png" to "their icon",
        )
        assertTrue(ThemeParts.has(other.root, statusBar))
        mine.edit("Take") { ThemeParts.take(it, other.root, statusBar) }

        assertEquals("#FFFFFFFF", ThemeValues.parse(mine.readText("$sysui/theme_values.xml"))["color", "status_bar_textColor"])
        assertEquals("theirs", mine.readText("$sysui/res/drawable-xxhdpi/stat_sys_battery.png"))
        assertFalse(mine.exists("$sysui/res/drawable-xxhdpi/stat_sys_wifi.png"))
        // Other parts stay as they were.
        assertEquals("my icon", mine.readText("icons/res/drawable-xxhdpi/com.android.chrome.png"))
        assertEquals("Mine", mine.title)

        // It is one step that can be undone.
        mine.undo()
        assertEquals("mine", mine.readText("$sysui/res/drawable-xxhdpi/stat_sys_wifi.png"))
        assertFalse(mine.exists("$sysui/res/drawable-xxhdpi/stat_sys_battery.png"))
    }

    @Test
    fun takesOnlyTheValuesAndFilesOfAFieldPart() {
        val fingerprint = ThemeParts.of(Catalog.sections.getValue("fingerprint"))
        val mine = project(
            "$sysui/theme_values.xml" to values("gxzw_icon_color" to "#FF111111", "qs_tile_bg_color" to "#FF222222"),
            "$sysui/res/drawable-xxhdpi/gxzw_icon_normal.png" to "mine",
            "$sysui/res/drawable-xxhdpi/gxzw_anim_light_00.png" to "my frame",
        )
        val other = project(
            "$sysui/res/drawable-xxhdpi/gxzw_icon_normal.png" to "theirs",
            "$sysui/res/drawable-xxhdpi/gxzw_custom_extra.png" to "extra",
            "$sysui/nightmode/theme_values.xml" to values("gxzw_icon_color" to "#FF333333"),
        )
        mine.edit("Take") { ThemeParts.take(it, other.root, fingerprint) }

        val light = ThemeValues.parse(mine.readText("$sysui/theme_values.xml"))
        assertNull(light["color", "gxzw_icon_color"])
        assertEquals("#FF222222", light["color", "qs_tile_bg_color"])
        assertEquals("#FF333333", ThemeValues.parse(mine.readText("$sysui/nightmode/theme_values.xml"))["color", "gxzw_icon_color"])
        assertEquals("theirs", mine.readText("$sysui/res/drawable-xxhdpi/gxzw_icon_normal.png"))
        assertEquals("extra", mine.readText("$sysui/res/drawable-xxhdpi/gxzw_custom_extra.png"))
        assertFalse(mine.exists("$sysui/res/drawable-xxhdpi/gxzw_anim_light_00.png"))
    }

    @Test
    fun matchesPartsByPrefixAndKeepsTheTitle() {
        val mine = project(
            "description.xml" to "<MIUI-Theme><title>Mine</title><designer>Me</designer><version>1.0</version></MIUI-Theme>",
            "clock_2x4/manifest.xml" to "mine",
        )
        val other = project(
            "description.xml" to "<MIUI-Theme><title>Theirs</title><designer>Them</designer><uiVersion>16</uiVersion></MIUI-Theme>",
            "clock_2x2/manifest.xml" to "theirs",
        )
        mine.edit("Take") {
            ThemeParts.take(it, other.root, ThemeParts.clockWidgets)
            ThemeParts.take(it, other.root, ThemeParts.details)
        }
        assertFalse(mine.exists("clock_2x4"))
        assertEquals("theirs", mine.readText("clock_2x2/manifest.xml"))
        val d = ThemeDescription.parse(mine.readText(ThemeDescription.FILE))
        assertEquals("Mine", d["title"])
        assertEquals("Them", d["designer"])
        assertEquals("16", d["uiVersion"])
        assertNull(d["version"])
    }

    @Test
    fun aThemeWithoutThePartHasNothingToTake() {
        val other = project("wallpaper/default_wallpaper.jpg" to "w")
        assertFalse(ThemeParts.has(other.root, statusBar))
        assertFalse(ThemeParts.has(other.root, ThemeParts.colors))
        assertTrue(ThemeParts.has(other.root, ThemeParts.of(Catalog.sections.getValue("wallpaper"))))
        assertFalse(ThemeParts.has(File(other.root, "missing"), ThemeParts.icons))
    }
}
