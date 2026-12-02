package com.fmswitch.fm1kit.wl82

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashImageBackupRetentionTest {
    @Test
    fun favoritesAreNeverPruned() {
        val entries = listOf(
            RetentionEntry("a", 3, favorite = false),
            RetentionEntry("b", 2, favorite = true),
            RetentionEntry("c", 1, favorite = false),
        )
        val drop = FlashImageBackupRetention.idsToPrune(entries, maxNonFavorite = 1)
        assertEquals(listOf("c"), drop)
        assertTrue(drop.none { it == "b" })
    }

    @Test
    fun keepAllPrunesNothing() {
        val drop = FlashImageBackupRetention.idsToPrune(
            listOf(RetentionEntry("a", 1, favorite = false)),
            maxNonFavorite = 0,
        )
        assertTrue(drop.isEmpty())
    }
}