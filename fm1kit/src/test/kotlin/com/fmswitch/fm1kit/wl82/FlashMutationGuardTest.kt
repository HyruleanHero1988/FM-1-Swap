package com.fmswitch.fm1kit.wl82

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashMutationGuardTest {
    @Test
    fun blocksEraseAndProgramOpcodes() {
        val inner = RecordingTransport()
        val guard = FlashMutationGuard(inner)
        val protocol = Fm1Protocol(guard)
        protocol.identify()
        protocol.flashInfo()
        assertThrows(ProtocolException::class.java) { protocol.eraseSector(0x4000) }
        assertThrows(ProtocolException::class.java) {
            protocol.writeFlash(0x4000, byteArrayOf(0, 1, 2, 3))
        }
        FlashMutationGuard.assertNoFlashMutations(guard.recordedOpcodes)
    }

    @Test
    fun allowsReadOpcode() {
        val inner = RecordingTransport()
        val guard = FlashMutationGuard(inner)
        val protocol = Fm1Protocol(guard)
        protocol.readFlash(0, 16)
        FlashMutationGuard.assertNoFlashMutations(guard.recordedOpcodes)
    }

    private class RecordingTransport : ScsiTransport {
        override fun execute(cdb: ByteArray, inputLength: Int, output: ByteArray): ByteArray {
            if (cdb.size >= 2 && cdb[0] == 0x12.toByte()) {
                val data = ByteArray(36)
                "%-8s".format("WL82").toByteArray().copyInto(data, 8)
                "%-16s".format("DEVICE1.00").toByteArray().copyInto(data, 16)
                "0100".toByteArray().copyInto(data, 32)
                return data
            }
            val command = ((cdb[0].toInt() and 0xff) shl 8) or (cdb[1].toInt() and 0xff)
            if (command == 0xfc0a) {
                val reply = ByteArray(16) { 0xff.toByte() }
                reply[0] = 0xfc.toByte()
                reply[1] = 0x0a.toByte()
                reply[2] = 0x03
                return reply
            }
            if (command == 0xfd05) {
                return ByteArray(inputLength) { 0xff.toByte() }
            }
            if (command == 0xfb01 || command == 0xfb04) {
                val reply = ByteArray(16) { 0xff.toByte() }
                reply[0] = cdb[0]
                reply[1] = cdb[1]
                return reply
            }
            return ByteArray(inputLength)
        }
    }
}