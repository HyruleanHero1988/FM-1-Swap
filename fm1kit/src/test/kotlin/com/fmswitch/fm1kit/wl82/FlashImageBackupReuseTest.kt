package com.fmswitch.fm1kit.wl82

import org.junit.Assert.assertEquals
import org.junit.Test

class FlashImageBackupReuseTest {
    @Test
    fun reuseWindowIsFiveMinutes() {
        assertEquals(5 * 60 * 1000L, FlashImageBackupReuse.WINDOW_MS)
    }
}