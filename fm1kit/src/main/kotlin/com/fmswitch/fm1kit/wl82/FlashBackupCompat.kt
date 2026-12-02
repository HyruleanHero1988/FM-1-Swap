// Portions adapted from fm1-backup-restore (MIT) — https://github.com/workeffortwaste/fm1-backup-restore

package com.fmswitch.fm1kit.wl82

import com.fmswitch.fm1kit.DeviceFamily
import com.fmswitch.fm1kit.DeviceFamilyKind
import com.fmswitch.fm1kit.FM1Identity

/** Coarse platform tag stored with each 1 MiB flash snapshot (FM-1 Swap scope). */
enum class FlashBackupPlatform(val label: String) {
    FM1("FM-1"),
    SMK37("SMK-37"),
    UNKNOWN("Unknown"),
}

enum class FlashBackupCompatibility {
    COMPATIBLE,
    INCOMPATIBLE,
    UNKNOWN,
}

fun flashBackupCompatibility(source: FlashBackupPlatform, target: FlashBackupPlatform): FlashBackupCompatibility = when {
    source == FlashBackupPlatform.UNKNOWN || target == FlashBackupPlatform.UNKNOWN -> FlashBackupCompatibility.UNKNOWN
    source == target -> FlashBackupCompatibility.COMPATIBLE
    else -> FlashBackupCompatibility.INCOMPATIBLE
}

/** Running M-UPGRADE identity when flash metadata is unavailable. */
fun flashBackupPlatformFromIdentity(identity: String?): FlashBackupPlatform {
    val text = identity?.trim().orEmpty()
    if (text.isEmpty()) return FlashBackupPlatform.UNKNOWN
    val parsed = FM1Identity.parse(text) ?: return FlashBackupPlatform.UNKNOWN
    return when (DeviceFamily.deviceFamilyFor(parsed)) {
        DeviceFamilyKind.SMK37 -> FlashBackupPlatform.SMK37
        DeviceFamilyKind.FM1 -> FlashBackupPlatform.FM1
        DeviceFamilyKind.UNKNOWN -> FlashBackupPlatform.UNKNOWN
    }
}

/**
 * Recovery-mode evidence: the SMK trim marker only proves a shared keyboard platform, not the exact model.
 * When absent, MIDI identity is used as a hint.
 */
fun flashBackupPlatformFromRecovery(
    midiIdentity: String?,
    smkTrimMarkerPresent: Boolean,
): FlashBackupPlatform {
    if (smkTrimMarkerPresent) return FlashBackupPlatform.SMK37
    return flashBackupPlatformFromIdentity(midiIdentity)
}