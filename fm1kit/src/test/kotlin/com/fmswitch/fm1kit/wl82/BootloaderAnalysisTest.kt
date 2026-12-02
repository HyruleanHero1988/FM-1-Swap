package com.fmswitch.fm1kit.wl82

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BootloaderAnalysisTest {
    @Test
    fun rejectsShortBootArea() {
        val result = BootloaderAnalysisParser.bankcbCheck(ByteArray(8))
        assertTrue(result.isFailure)
    }

    @Test
    fun recognizesAc79BlidPayload() {
        val boot = ByteArray(0x200)
        val payload = ByteArray(0x80)
        "AC79BLID".toByteArray().copyInto(payload, 0x40)
        "FM1-1".toByteArray().copyInto(payload, 0x48)
        "2.0-test".toByteArray().copyInto(payload, 0x50)
        embedBankcb(boot, payload, offset = 0x10)
        val identity = BootloaderAnalysisParser.bootloaderIdentity(boot)
        requireNotNull(identity)
        assertEquals("FM1-1", identity.board)
        assertEquals("2.0-test", identity.version)
        val analysis = BootloaderAnalysisParser.analyzeBootArea(boot)
        assertEquals(false, analysis.readsDeviceConfig)
    }

    @Test
    fun stockBootWithoutBankcb() {
        val analysis = BootloaderAnalysisParser.analyzeBootArea(ByteArray(0x4000))
        assertNull(analysis.identity)
        assertTrue(analysis.readsDeviceConfig)
    }

    private fun embedBankcb(container: ByteArray, payload: ByteArray, offset: Int) {
        container[0] = 1
        container[1] = 0
        val size = payload.size
        container[2] = (size and 0xff).toByte()
        container[3] = ((size shr 8) and 0xff).toByte()
        container[8] = (offset and 0xff).toByte()
        container[9] = ((offset shr 8) and 0xff).toByte()
        container[10] = ((offset shr 16) and 0xff).toByte()
        container[11] = ((offset shr 24) and 0xff).toByte()
        val pcrc = Fm1Protocol.crc16(payload)
        container[12] = (pcrc and 0xff).toByte()
        container[13] = ((pcrc shr 8) and 0xff).toByte()
        val hcrc = Fm1Protocol.crc16(container.copyOfRange(0, 14))
        container[14] = (hcrc and 0xff).toByte()
        container[15] = ((hcrc shr 8) and 0xff).toByte()
        payload.copyInto(container, offset)
    }
}