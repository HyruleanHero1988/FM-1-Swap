package com.fmswitch.fm1kit.wl82

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Wl82ReconnectPolicyTest {
    @Test
    fun retriesRunAppWhileRecoveryPresent() {
        assertTrue(Wl82ReconnectPolicy.shouldRetryRunApp(recoveryStillPresent = true, runAppAttempts = 1))
        assertFalse(Wl82ReconnectPolicy.shouldRetryRunApp(recoveryStillPresent = true, runAppAttempts = 2))
        assertFalse(Wl82ReconnectPolicy.shouldRetryRunApp(recoveryStillPresent = false, runAppAttempts = 0))
    }

    @Test
    fun midiReadyRequiresIdentityAndNoRecovery() {
        assertTrue(Wl82ReconnectPolicy.midiReady(midiIdentityPresent = true, recoveryDeviceCount = 0))
        assertFalse(Wl82ReconnectPolicy.midiReady(midiIdentityPresent = true, recoveryDeviceCount = 1))
        assertFalse(Wl82ReconnectPolicy.midiReady(midiIdentityPresent = false, recoveryDeviceCount = 0))
    }
}