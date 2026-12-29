package com.dnslock.family

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtectionInfoPopupTest {

    private fun dismisses(offset: Float, velocity: Float) =
        shouldDismissSwipe(offset, size = 1000, velocity = velocity, minFling = 200)

    @Test
    fun longDragOrFlickDismissesInBothDirections() {
        assertTrue(dismisses(400f, 0f))
        assertTrue(dismisses(-400f, 0f))
        assertTrue(dismisses(60f, 900f))
        assertTrue(dismisses(-60f, -900f))
    }

    @Test
    fun shortDragOrFlickBackKeepsTheBanner() {
        assertFalse(dismisses(100f, 50f))
        assertFalse(dismisses(100f, -900f))
        assertFalse(dismisses(0f, 900f))
    }
}
