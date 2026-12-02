package com.fmswitch.fm1kit.wl82

import org.junit.Assert.assertEquals
import org.junit.Test

class OtaReadinessPolicyTest {
    @Test
    fun defaultsAreDocumented() {
        assertEquals(2_000L, OtaReadinessPolicy.SETTLE_MS)
        assertEquals(2, OtaReadinessPolicy.MIN_GOOD_PROBES)
    }
}