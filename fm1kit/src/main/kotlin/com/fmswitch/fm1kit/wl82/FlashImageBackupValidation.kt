package com.fmswitch.fm1kit.wl82

import java.io.File
import java.security.MessageDigest

object FlashImageBackupValidation {
    fun matches(file: File, expectedSha256: String): Boolean {
        if (!file.isFile || !FlashImageBackupNaming.validateImageSize(file.length())) return false
        val digest = MessageDigest.getInstance("SHA-256")
        var processed = 0L
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                processed += count
                if (processed > FlashRestore.FLASH_SIZE) return false
                digest.update(buffer, 0, count)
            }
        }
        return processed == FlashRestore.FLASH_SIZE.toLong() &&
            RestoreImage.hex(digest.digest()) == expectedSha256
    }
}