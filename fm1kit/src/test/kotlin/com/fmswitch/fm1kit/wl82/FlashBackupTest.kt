package com.fmswitch.fm1kit.wl82

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream

class FlashBackupTest {
    @Test
    fun dualReadMustMatch() {
        val memory = ByteArray(1024) { it.toByte() }
        val read: (Long, Int) -> ByteArray = { address, length ->
            memory.copyOfRange(address.toInt(), address.toInt() + length)
        }
        val hash = FlashBackup(read).run(
            size = 1024,
            output = ByteArrayOutputStream(),
            checkCancelled = {},
            progress = { _, _ -> },
        )
        assertEquals(64, hash.length)
    }

    @Test
    fun mismatchingReadsFail() {
        var pass = 0
        val read: (Long, Int) -> ByteArray = { address, length ->
            if (address == 0L) pass += 1
            if (pass >= 2 && address == 0L) ByteArray(length) { 0x7e }
            else ByteArray(length) { (address + length).toInt().toByte() }
        }
        assertThrows(ProtocolException::class.java) {
            FlashBackup(read).run(512, ByteArrayOutputStream(), {}, { _, _ -> })
        }
    }
}