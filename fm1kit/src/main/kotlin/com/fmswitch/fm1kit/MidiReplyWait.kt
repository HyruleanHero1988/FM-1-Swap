package com.fmswitch.fm1kit

import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/** What to do when a single [MidiConnection.receive] call times out before the overall deadline. */
enum class MidiReceiveTimeoutBehavior {
    /** Keep waiting until the overall [timeoutMs] elapses. */
    CONTINUE,

    /** Stop waiting for this attempt (outer logic may retry). */
    BREAK,
}

/**
 * Waits up to [timeoutMs] for an incoming message that [parse] accepts.
 * Returns null when the deadline passes or [whileOpen] is false.
 */
suspend fun <T> MidiConnection.receiveMatching(
    timeoutMs: Long,
    whileOpen: () -> Boolean = { !isLost },
    onSingleReceiveTimeout: MidiReceiveTimeoutBehavior = MidiReceiveTimeoutBehavior.CONTINUE,
    parse: (ByteArray) -> T?,
): T? {
    val deadline = System.nanoTime() + timeoutMs * 1_000_000L
    while (whileOpen() && System.nanoTime() < deadline) {
        coroutineContext.ensureActive()
        val remaining = ((deadline - System.nanoTime()) / 1_000_000L).coerceAtLeast(1)
        val sysex = receive(remaining)
        if (sysex == null) {
            if (onSingleReceiveTimeout == MidiReceiveTimeoutBehavior.BREAK) break
            continue
        }
        parse(sysex)?.let { return it }
    }
    return null
}

/**
 * Optionally drains, sends, and waits for a matching SysEx reply, retrying up to [attempts] times.
 *
 * [retryAfterMatch] returns true to discard a matched reply and try another attempt (Baud Girl "busy").
 */
suspend fun <T> MidiConnection.transactSysex(
    timeoutMs: Long,
    attempts: Int = 1,
    drainBeforeSend: Boolean = true,
    whileOpen: () -> Boolean = { !isLost },
    onSingleReceiveTimeout: MidiReceiveTimeoutBehavior = MidiReceiveTimeoutBehavior.CONTINUE,
    beforeAttempt: suspend () -> Unit = {},
    send: suspend () -> Unit,
    parse: (ByteArray) -> T?,
    accept: (T) -> Boolean = { true },
    retryAfterMatch: (T, attemptIndex: Int) -> Boolean = { _, _ -> false },
): T? {
    repeat(attempts) { attempt ->
        coroutineContext.ensureActive()
        if (!whileOpen()) return null
        beforeAttempt()
        if (drainBeforeSend) drain()
        send()
        val matched = receiveMatching(
            timeoutMs = timeoutMs,
            whileOpen = whileOpen,
            onSingleReceiveTimeout = onSingleReceiveTimeout,
        ) { sysex ->
            val decoded = parse(sysex) ?: return@receiveMatching null
            if (!accept(decoded)) return@receiveMatching null
            decoded
        }
        if (matched != null) {
            if (retryAfterMatch(matched, attempt) && attempt < attempts - 1) return@repeat
            return matched
        }
    }
    return null
}