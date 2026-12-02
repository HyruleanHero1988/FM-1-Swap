package com.fmswitch.fm1kit.wl82

/** JVM-testable decisions for post-backup return from WL82 recovery USB to application MIDI. */
object Wl82ReconnectPolicy {
    const val DEFAULT_TIMEOUT_MS = 30_000L
    /** Reuse a verified full-flash snapshot during the same flash attempt / retry. */
    const val FLASH_BACKUP_REUSE_WINDOW_MS = 5 * 60 * 1000L

    fun shouldRetryRunApp(recoveryStillPresent: Boolean, runAppAttempts: Int, maxAttempts: Int = 2): Boolean =
        recoveryStillPresent && runAppAttempts < maxAttempts

    fun timedOut(elapsedMs: Long, timeoutMs: Long = DEFAULT_TIMEOUT_MS): Boolean = elapsedMs >= timeoutMs

    fun midiReady(midiIdentityPresent: Boolean, recoveryDeviceCount: Int): Boolean =
        midiIdentityPresent && recoveryDeviceCount == 0
}