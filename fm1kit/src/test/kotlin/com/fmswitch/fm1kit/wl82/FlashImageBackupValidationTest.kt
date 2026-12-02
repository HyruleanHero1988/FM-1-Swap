package com.fmswitch.fm1kit.wl82

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class FlashImageBackupValidationTest {
    @Test
    fun sizeAndHashMustMatch() {
        val dir = java.nio.file.Files.createTempDirectory("flash-backup-val").toFile()
        val bytes = ByteArray(FlashRestore.FLASH_SIZE) { (it * 3).toByte() }
        val sha = RestoreImage.hex(MessageDigest.getInstance("SHA-256").digest(bytes))
        val good = File(dir, "good.bin")
        good.writeBytes(bytes)
        val bad = File(dir, "bad.bin")
        bad.writeBytes(bytes.copyOf(FlashRestore.FLASH_SIZE - 1))
        assertTrue(FlashImageBackupValidation.matches(good, sha))
        assertFalse(FlashImageBackupValidation.matches(bad, sha))
        dir.deleteRecursively()
    }
}