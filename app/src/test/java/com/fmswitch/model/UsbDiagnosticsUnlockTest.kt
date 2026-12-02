package com.fmswitch.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbDiagnosticsUnlockTest {
    @Test
    fun opensOnSeventhTapAndResets() {
        var taps = 0
        repeat(6) {
            val (updated, open) = UsbDiagnosticsUnlock.registerTap(taps)
            taps = updated
            assertFalse(open)
        }
        val (after, open) = UsbDiagnosticsUnlock.registerTap(taps)
        assertTrue(open)
        assertEquals(0, after)
    }

    @Test
    fun countersAccumulateUntilSeven() {
        var taps = 0
        repeat(3) {
            val (updated, open) = UsbDiagnosticsUnlock.registerTap(taps)
            taps = updated
            assertFalse(open)
        }
        assertEquals(3, taps)
    }
}