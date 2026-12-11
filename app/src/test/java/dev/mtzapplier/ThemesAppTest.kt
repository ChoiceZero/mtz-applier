package dev.mtzapplier

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemesAppTest {
    @Test
    fun sendsWhatMtzTesterSendsByDefault() {
        assertEquals(
            mapOf(
                "api_called_from" to "com.android.thememanager",
                "theme_file_path" to "/storage/emulated/0/Download/MtzApplier/Sunset.mtz",
                "ver2_step" to "ver2_step_apply",
            ),
            ThemesApp.applyExtras("/storage/emulated/0/Download/MtzApplier/Sunset.mtz", ApplyMethod.Apply),
        )
    }

    @Test
    fun theLegacyWayDoesNotRestoreAnEarlierState() {
        assertEquals(
            mapOf(
                "api_called_from" to "com.android.thememanager",
                "theme_file_path" to "/x.mtz",
                "RestorFromConfigurationChange" to false,
            ),
            ThemesApp.applyExtras("/x.mtz", ApplyMethod.Legacy),
        )
    }

    @Test
    fun saysWhatHappenedAfterAHandoff() {
        assertEquals("Theme sent. If Themes asks, tap Apply.", ThemeHandoff.Opened("x").message(reapplied = false))
        assertEquals("Theme reapplied. If Themes asks, tap Apply.", ThemeHandoff.Opened("x").message(reapplied = true))
        assertEquals(
            "Themes refused the theme. Uninstall Themes updates, then try again.",
            ThemeHandoff.Blocked("x", themesUpdated = true).message(reapplied = false),
        )
        assertEquals(
            "Themes refused the theme. Saved Download/MtzApplier/a.mtz.",
            ThemeHandoff.Blocked("Download/MtzApplier/a.mtz", themesUpdated = false).message(reapplied = false),
        )
        assertEquals(
            "This phone has no Themes app. Saved Download/MtzApplier/a.mtz.",
            ThemeHandoff.NoThemesApp("Download/MtzApplier/a.mtz").message(reapplied = false),
        )
    }
}
