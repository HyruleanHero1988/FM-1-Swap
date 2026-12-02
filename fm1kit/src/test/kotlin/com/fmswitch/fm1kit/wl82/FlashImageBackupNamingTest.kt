package com.fmswitch.fm1kit.wl82

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashImageBackupNamingTest {
    @Test
    fun publishedNameMatchesSavedPattern() {
        val sha = "a".repeat(64)
        val name = FlashImageBackupNaming.publishedName(1_700_000_000_123, 7, sha, "FM-1_916")
        assertTrue(FlashImageBackupNaming.SAVED.matches(name))
        assertEquals(1_700_000_000_123L, FlashImageBackupNaming.parseCreatedAt(name))
        assertEquals(sha, FlashImageBackupNaming.parseSha256(name))
        assertEquals("FM-1_916", FlashImageBackupNaming.decodeFirmwareIdentity(name))
    }

    @Test
    fun validateImageSizeAcceptsOnlyOneMiB() {
        assertTrue(FlashImageBackupNaming.validateImageSize(0x100000L))
        assertFalse(FlashImageBackupNaming.validateImageSize(0xFFFFF))
    }

    @Test
    fun suggestedNameUsesIdentityOrUnknown() {
        val named = FlashImageBackupNaming.suggestedDisplayName("FM-1_916", 1_700_000_000_000)
        assertTrue(named.startsWith("FM-1_916 · "))
        val unknown = FlashImageBackupNaming.suggestedDisplayName(null, 1_700_000_000_000)
        assertTrue(unknown.startsWith("Unknown firmware · "))
    }

    @Test
    fun incompatiblePlatformGuard() {
        assertEquals(FlashBackupCompatibility.INCOMPATIBLE, flashBackupCompatibility(FlashBackupPlatform.FM1, FlashBackupPlatform.SMK37))
        assertEquals(FlashBackupCompatibility.COMPATIBLE, flashBackupCompatibility(FlashBackupPlatform.FM1, FlashBackupPlatform.FM1))
    }
}