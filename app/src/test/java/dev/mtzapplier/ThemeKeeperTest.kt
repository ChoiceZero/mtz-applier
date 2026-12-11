package dev.mtzapplier

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeKeeperTest {
    @Test
    fun abortsOnlyTheOrderedTrialOverBroadcast() {
        assertTrue(ThemeKeeper.shouldAbort("miui.intent.action.CHECK_TIME_UP", ordered = true))
        // An unordered broadcast can't be aborted (Android throws), so it's left alone.
        assertFalse(ThemeKeeper.shouldAbort("miui.intent.action.CHECK_TIME_UP", ordered = false))
        assertFalse(ThemeKeeper.shouldAbort("android.intent.action.SCREEN_OFF", ordered = true))
        assertFalse(ThemeKeeper.shouldAbort(null, ordered = true))
    }
}
