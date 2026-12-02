// Portions adapted from m-flasher (MIT) — https://github.com/jvitkauskas/m-flasher

package com.fmswitch.fm1kit.wl82

/** Parsed m-bootloader identity when the boot area contains a BANKCB container with AC79BLID. */
data class BootloaderIdentity(val board: String, val version: String)

/**
 * Read-only boot-area analysis (no USB). [identity] is null for stock JieLi or unknown layouts.
 * [readsDeviceConfig] follows m-flasher: stock and pre-1.4 m-bootloader read isd_config.ini.
 */
data class BootloaderAnalysis(
    val identity: BootloaderIdentity?,
    val readsDeviceConfig: Boolean,
    val bankcbValid: Boolean,
) {
    val summary: String
        get() = when (val id = identity) {
            null -> if (bankcbValid) "Boot area BANKCB (no m-bootloader tag)" else "Stock or unknown bootloader"
            else -> "m-bootloader ${id.board} ${id.version}"
        }
}

object BootloaderAnalysisParser {
  data class BankcbContainer(val headerCrc: Int, val payloadCrc: Int, val payload: ByteArray)

    fun bankcbCheck(boot: ByteArray): Result<ByteArray> {
        if (boot.size < 16) return Result.failure(FormatException("boot area too short for BANKCB header"))
        val bank = littleEndian16(boot, 0)
        val size = littleEndian16(boot, 2)
        val offset = littleEndian32(boot, 8).toInt()
        val payloadCrc = littleEndian16(boot, 12)
        val headerCrc = littleEndian16(boot, 14)
        val headerOk = bank == 1 && Fm1Protocol.crc16(boot.copyOfRange(0, 14)) == headerCrc
        if (!headerOk || offset < 0 || size < 0 || offset + size > boot.size) {
            return Result.failure(FormatException("not a valid BANKCB container"))
        }
        val payload = boot.copyOfRange(offset, offset + size)
        if (Fm1Protocol.crc16(payload) != payloadCrc) {
            return Result.failure(FormatException("BANKCB payload CRC mismatch"))
        }
        return Result.success(payload)
    }

    fun bootloaderIdentity(boot: ByteArray): BootloaderIdentity? {
        val payload = bankcbCheck(boot).getOrNull() ?: return null
        if (payload.size < 0x70) return null
        if (!payload.copyOfRange(0x40, 0x48).contentEquals(AC79BLID)) return null
        val board = asciiCString(payload, 0x48, 8) ?: return null
        val version = asciiCString(payload, 0x50, 32) ?: return null
        return BootloaderIdentity(board, version)
    }

    fun readsDeviceConfig(boot: ByteArray): Boolean {
        val identity = bootloaderIdentity(boot) ?: return true
        val number = identity.version.substringBefore('-')
        val parts = number.split('.')
        if (parts.size != 2) return true
        val major = parts[0].toIntOrNull() ?: return true
        val minor = parts[1].toIntOrNull() ?: return true
        return major < 1 || (major == 1 && minor < 4)
    }

    fun analyzeBootArea(boot: ByteArray): BootloaderAnalysis {
        val bankcbValid = bankcbCheck(boot).isSuccess
        val identity = bootloaderIdentity(boot)
        return BootloaderAnalysis(
            identity = identity,
            readsDeviceConfig = readsDeviceConfig(boot),
            bankcbValid = bankcbValid,
        )
    }

    private val AC79BLID = "AC79BLID".toByteArray(Charsets.US_ASCII)

    private fun littleEndian16(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xff) or ((bytes[offset + 1].toInt() and 0xff) shl 8)

    private fun littleEndian32(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xff) or
            ((bytes[offset + 1].toLong() and 0xff) shl 8) or
            ((bytes[offset + 2].toLong() and 0xff) shl 16) or
            ((bytes[offset + 3].toLong() and 0xff) shl 24)

    private fun asciiCString(bytes: ByteArray, offset: Int, maxLen: Int): String? {
        val end = (offset until minOf(offset + maxLen, bytes.size))
            .firstOrNull { bytes[it] == 0.toByte() } ?: return null
        if (bytes.copyOfRange(offset, end).any { (it.toInt() and 0xff) !in 32..126 }) return null
        return String(bytes, offset, end - offset, Charsets.US_ASCII)
    }

    class FormatException(message: String) : Exception(message)
}