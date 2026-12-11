package dev.mtzapplier

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MtzFileTest {
    private fun zip(vararg entries: Pair<String, String>): File {
        val file = File.createTempFile("theme", ".mtz").apply { deleteOnExit() }
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, text) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return file
    }

    @Test
    fun readsWhatTheThemeSaysAboutItselfAndWhatItThemes() {
        val description = """
            <?xml version="1.0" encoding="utf-8"?>
            <MIUI-Theme>
                <version>2.1</version>
                <uiVersion>15</uiVersion>
                <author>Ana</author>
                <designer>Ana &amp; Co</designer>
                <title>Sunset</title>
                <title_zh_CN>日落</title_zh_CN>
                <description>Warm icons</description>
            </MIUI-Theme>
        """.trimIndent()
        val info = MtzFile.read(
            zip(
                "description.xml" to description,
                "icons" to "nested zip",
                "wallpaper/default_wallpaper.jpg" to "jpg",
                "preview/preview_icons_0.jpg" to "jpg",
                "com.android.systemui" to "nested zip",
            ),
        )
        assertEquals(
            MtzInfo(
                title = "Sunset",
                designer = "Ana & Co",
                author = "Ana",
                version = "2.1",
                uiVersion = "15",
                parts = listOf("icons", "wallpaper", "com.android.systemui"),
            ),
            info,
        )
    }

    @Test
    fun readsCdataAndLeavesOutMissingFields() {
        val info = MtzFile.read(zip("description.xml" to "<MIUI-Theme><title><![CDATA[A <b> theme]]></title></MIUI-Theme>"))
        assertEquals("A <b> theme", info.title)
        assertNull(info.designer)
        assertEquals(emptyList<String>(), info.parts)
    }

    @Test
    fun readsStoredEntriesWithDataDescriptors() {
        // Some zip tools write STORED entries with a trailing data descriptor, which
        // ZipInputStream refuses ("only DEFLATED entries can have EXT descriptor").
        val description = "<MIUI-Theme><title>Stored</title></MIUI-Theme>".toByteArray()
        val crc = java.util.zip.CRC32().apply { update(description) }.value
        val name = "description.xml".toByteArray()
        val out = ByteArrayOutputStream()
        fun le(v: Long, n: Int) = repeat(n) { out.write(((v shr (8 * it)) and 0xFF).toInt()) }
        le(0x04034b50, 4); le(20, 2); le(0x08, 2); le(0, 2); le(0, 4) // local header, flag 8, STORED
        le(0, 4); le(0, 4); le(0, 4); le(name.size.toLong(), 2); le(0, 2); out.write(name)
        out.write(description)
        le(0x08074b50, 4); le(crc, 4); le(description.size.toLong(), 4); le(description.size.toLong(), 4)
        val central = out.size()
        le(0x02014b50, 4); le(20, 2); le(20, 2); le(0x08, 2); le(0, 2); le(0, 4)
        le(crc, 4); le(description.size.toLong(), 4); le(description.size.toLong(), 4)
        le(name.size.toLong(), 2); le(0, 2); le(0, 2); le(0, 2); le(0, 2); le(0, 4); le(0, 4); out.write(name)
        val centralSize = out.size() - central
        le(0x06054b50, 4); le(0, 2); le(0, 2); le(1, 2); le(1, 2)
        le(centralSize.toLong(), 4); le(central.toLong(), 4); le(0, 2)
        val file = File.createTempFile("stored", ".mtz").apply { deleteOnExit(); writeBytes(out.toByteArray()) }
        assertEquals("Stored", MtzFile.read(file).title)
    }

    @Test
    fun refusesFilesThatAreNotThemes() {
        assertThrows(NotAThemeException::class.java) {
            MtzFile.read(File.createTempFile("text", ".mtz").apply { deleteOnExit(); writeText("just text") })
        }
        assertThrows(NotAThemeException::class.java) {
            MtzFile.read(zip("icons" to "nested zip"))
        }
    }

    @Test
    fun savesUnderTheFilesOwnNameWithoutFoldersOrOddCharacters() {
        assertEquals("Sunset (1).mtz", MtzFile.safeFileName("Sunset (1).mtz"))
        assertEquals("Sunset.mtz", MtzFile.safeFileName("Sunset.MTZ"))
        assertEquals("Cool_theme.mtz", MtzFile.safeFileName("Cool:theme"))
        assertEquals("evil.mtz", MtzFile.safeFileName("../../evil.mtz"))
        assertEquals("theme.mtz", MtzFile.safeFileName(null))
        assertEquals("theme.mtz", MtzFile.safeFileName("..."))
    }

    @Test
    fun namesTheCommonParts() {
        assertEquals("Icons", MtzFile.partLabel("icons"))
        assertEquals("Status bar", MtzFile.partLabel("com.android.systemui"))
        assertEquals("com.example.app", MtzFile.partLabel("com.example.app"))
    }
}
