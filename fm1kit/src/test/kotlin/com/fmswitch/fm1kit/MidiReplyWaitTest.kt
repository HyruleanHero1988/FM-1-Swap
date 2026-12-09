package com.fmswitch.fm1kit

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
class MidiReplyWaitTest {
    @Test
    fun receiveMatchingReturnsParsedReply() = runTest {
        val connection = ScriptedConnection(
            script = listOf(
                ScriptStep.Delay(10),
                ScriptStep.Deliver(byteArrayOf(0xF0.toByte(), 0x01, 0xF7.toByte())),
            ),
        )
        val reply = connection.receiveMatching(timeoutMs = 500) { sysex ->
            if (sysex.size == 3 && sysex[1] == 0x01.toByte()) "ok" else null
        }
        assertEquals("ok", reply)
    }

    @Test
    fun receiveMatchingTimesOut() = runTest {
        val connection = ScriptedConnection(script = listOf(ScriptStep.Delay(50)))
        val reply = connection.receiveMatching(timeoutMs = 20) { "never" }
        assertNull(reply)
    }

    @Test
    fun receiveMatchingIgnoresUnexpectedUntilDeadline() = runTest {
        val connection = ScriptedConnection(
            script = listOf(
                ScriptStep.Deliver(byteArrayOf(0x00)),
                ScriptStep.Deliver(byteArrayOf(0xF0.toByte(), 0x02, 0xF7.toByte())),
            ),
        )
        val reply = connection.receiveMatching(timeoutMs = 500) { sysex ->
            if (sysex.getOrNull(1) == 0x02.toByte()) "wanted" else null
        }
        assertEquals("wanted", reply)
    }

    @Test
    fun transactSysexSendsOncePerAttempt() = runTest {
        val sends = AtomicInteger(0)
        val connection = ScriptedConnection(
            script = listOf(
                ScriptStep.Delay(30),
                ScriptStep.Deliver(byteArrayOf(0xF0.toByte(), 0x09, 0xF7.toByte())),
            ),
        )
        val reply = connection.transactSysex(
            timeoutMs = 200,
            attempts = 2,
            send = { sends.incrementAndGet() },
            parse = { sysex -> if (sysex[1] == 0x09.toByte()) 9 else null },
        )
        assertEquals(9, reply)
        assertEquals(1, sends.get())
    }

    @Test
    fun transactSysexRetriesAfterBusyMatch() = runTest {
        val sends = AtomicInteger(0)
        val connection = ScriptedConnection(
            script = listOf(
                ScriptStep.Deliver(byteArrayOf(0xF0.toByte(), 0x02, 0xF7.toByte())),
                ScriptStep.Deliver(byteArrayOf(0xF0.toByte(), 0x00, 0xF7.toByte())),
            ),
        )
        val reply = connection.transactSysex(
            timeoutMs = 500,
            attempts = 2,
            send = { sends.incrementAndGet() },
            parse = { sysex -> sysex[1].toInt() },
            accept = { true },
            retryAfterMatch = { value, _ -> value == 2 },
        )
        assertEquals(0, reply)
        assertEquals(2, sends.get())
    }

    @Test
    fun receiveMatchingStopsWhenConnectionLost() = runTest {
        val connection = ScriptedConnection(script = emptyList())
        connection.isLost = true
        assertNull(connection.receiveMatching(timeoutMs = 500) { "x" })
    }

    private sealed class ScriptStep {
        data class Delay(val ms: Long) : ScriptStep()
        data class Deliver(val bytes: ByteArray) : ScriptStep()
    }

    private class ScriptedConnection(
        private val script: List<ScriptStep>,
    ) : MidiConnection {
        override val port = MidiPortDescriptor("test", "test")
        override var isLost: Boolean = false
        private var index = 0

        override fun send(sysex: ByteArray) = Unit

        override suspend fun receive(timeoutMs: Long): ByteArray? {
            while (index < script.size) {
                when (val step = script[index++]) {
                    is ScriptStep.Delay -> kotlinx.coroutines.delay(step.ms)
                    is ScriptStep.Deliver -> return step.bytes
                }
            }
            kotlinx.coroutines.delay(timeoutMs.coerceAtMost(50))
            return null
        }

        override fun drain() = Unit

        override fun close() {
            isLost = true
        }
    }
}