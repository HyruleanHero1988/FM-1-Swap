package com.fmswitch.fm1kit.wl82

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class Wl82RecoveryEntryTest {
    @Test
    fun recoverySysexMatchesFm1BootloaderMidiPolicy() {
        assertArrayEquals(
            byteArrayOf(0xf0.toByte(), 0x22, 0x24, 0x35, 0x7d, 0xf7.toByte()),
            Wl82RecoveryEntry.SYSEX_BYTES,
        )
    }
}