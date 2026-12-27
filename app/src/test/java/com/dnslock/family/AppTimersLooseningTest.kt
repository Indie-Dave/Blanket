package com.dnslock.family

import com.dnslock.family.AppTimersManager.BlockWindow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Only loosening changes show the survey; everything else saves directly. */
class AppTimersLooseningTest {

    private val evening = listOf(BlockWindow(20 * 60, 22 * 60))

    private fun loosening(
        oldLimit: Int,
        newLimit: Int,
        oldWindows: List<BlockWindow> = emptyList(),
        newWindows: List<BlockWindow> = emptyList()
    ) = AppTimersManager.isLoosening(oldLimit, oldWindows, newLimit, newWindows)

    @Test
    fun loweringOrAddingLimitsNeedsNoSurvey() {
        assertFalse(loosening(60, 30))
        assertFalse(loosening(0, 30))
        assertFalse(loosening(60, 60, emptyList(), evening))
    }

    @Test
    fun raisingOrRemovingLimitsNeedsSurvey() {
        assertTrue(loosening(30, 60))
        assertTrue(loosening(30, 0))
    }

    @Test
    fun loweringLimitWhileDroppingBlockedTimeNeedsSurvey() {
        assertTrue(loosening(60, 30, evening, emptyList()))
    }
}
