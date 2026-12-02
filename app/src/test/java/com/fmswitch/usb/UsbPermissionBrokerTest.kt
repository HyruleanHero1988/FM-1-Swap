package com.fmswitch.usb

import org.junit.Assert.assertEquals
import org.junit.Test

class UsbPermissionBrokerTest {
    @Test
    fun pollTimingConstants() {
        assertEquals(30_000L, UsbPermissionBroker.TIMEOUT_MS)
        assertEquals(500L, UsbPermissionBroker.POLL_MS)
    }
}