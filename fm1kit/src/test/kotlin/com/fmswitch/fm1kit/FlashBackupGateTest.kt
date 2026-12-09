package com.fmswitch.fm1kit

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashBackupGateTest {
    @Test
    fun allowsKnownFm1Identity() {
        assertNull(FlashBackupGate.identityRefusal(FM1Identity.parse("FM-1_916")))
    }

    @Test
    fun allowsKnownSmkIdentity() {
        assertNull(FlashBackupGate.identityRefusal(FM1Identity.parse("SMK-37 Pro_900")))
    }

    @Test
    fun allowsLoaderIdentity() {
        assertNull(FlashBackupGate.identityRefusal(FM1Identity.parse("ota-FM-1_009")))
    }

    @Test
    fun refusesMissingIdentity() {
        val error = FlashBackupGate.identityRefusal(null)
        assertNotNull(error)
        assertTrue(error is FM1UpdateError.BackupFailed)
    }

    @Test
    fun refusesUnrecognisedIdentity() {
        val error = FlashBackupGate.identityRefusal(FM1Identity.parse("WEIRD_123"))
        assertNotNull(error)
        assertTrue(error!!.message!!.contains("not a recognised"))
    }
}