// Portions adapted from fm1-backup-restore (MIT) — https://github.com/workeffortwaste/fm1-backup-restore

package com.fmswitch.fm1kit.wl82

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.regex.Pattern

/** Helpers for on-disk flash backup filenames (`fm1-{epochMs13}-{n}-{sha256}[…].bin`). */
object FlashImageBackupNaming {
    const val MAX_NAME_LENGTH = 72
    private val HASH = Pattern.compile("[0-9a-f]{64}")
    val PENDING = Regex("fm1-[0-9]{13}-[0-9]+\\.partial")
    val SAVED = Regex(
        "fm1-([0-9]{13})-([0-9]+)-([0-9a-f]{64})(?:-fw-((?:[0-9a-f]{2}){1,$MAX_NAME_LENGTH}))?\\.bin",
    )

    fun isValidSha256(hex: String): Boolean = HASH.matcher(hex).matches()

    fun firmwareSuffix(identity: String?): String? {
        val text = identity?.trim().orEmpty()
        if (text.isEmpty()) return null
        require(text.length in 1..MAX_NAME_LENGTH && text.all { it.code in 32..126 }) {
            "Invalid firmware identity"
        }
        return "-fw-${RestoreImage.hex(text.toByteArray(Charsets.US_ASCII))}"
    }

    fun publishedName(createdAt: Long, counter: Long, sha256: String, firmwareIdentity: String?): String {
        require(isValidSha256(sha256))
        val suffix = firmwareIdentity?.let { firmwareSuffix(it) }.orEmpty()
        return "fm1-$createdAt-$counter-$sha256$suffix.bin"
    }

    fun displayTimestamp(createdAt: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(createdAt))

    fun parseCreatedAt(fileName: String): Long? = SAVED.matchEntire(fileName)?.groupValues?.getOrNull(1)?.toLongOrNull()

    fun parseSha256(fileName: String): String? = SAVED.matchEntire(fileName)?.groupValues?.getOrNull(3)

    fun decodeFirmwareIdentity(fileName: String): String? {
        val encoded = SAVED.matchEntire(fileName)?.groupValues?.getOrNull(4).orEmpty()
        if (encoded.isEmpty()) return null
        require(encoded.length % 2 == 0) { "Invalid firmware identity encoding" }
        val bytes = encoded.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        require(bytes.all { it.toInt() in 32..126 }) { "Invalid firmware identity" }
        return String(bytes, Charsets.US_ASCII)
    }

    fun validateImageSize(size: Long): Boolean = size == FlashRestore.FLASH_SIZE.toLong()

    fun suggestedDisplayName(firmwareIdentity: String?, createdAt: Long): String {
        val stamp = displayTimestamp(createdAt)
        val identity = firmwareIdentity?.trim()
        return if (identity.isNullOrEmpty()) {
            "Unknown firmware · $stamp"
        } else {
            "$identity · $stamp"
        }
    }

    fun normalizeDisplayName(raw: String): String? {
        val name = raw.trim()
        if (name.isEmpty()) return null
        require(name.length <= 80) { "Name is too long" }
        require(name.all { it.code >= 0x20 && it.code != 0x7f }) { "Invalid name" }
        return name
    }
}