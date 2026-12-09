package com.fmswitch.fm1kit

/**
 * Rules for whether a flash may start when a pre-flash backup is required or identity is unclear.
 * Keeps backup/identity policy testable without the Android UI layer.
 */
object FlashBackupGate {
    /**
     * Returns an error when the connected device cannot be treated as a known FM-1 or SMK-37 target.
     * Loaders are allowed here because [FM1Updater.resume] does not rely on a pre-flash dump.
     */
    fun identityRefusal(identity: FM1Identity?): FM1UpdateError? {
        if (identity == null) {
            return FM1UpdateError.BackupFailed("the connected device did not report an identity")
        }
        if (identity.isLoader) return null
        if (DeviceFamily.deviceFamilyFor(identity) == DeviceFamilyKind.UNKNOWN) {
            return FM1UpdateError.BackupFailed(
                "this device reports ${identity.text}, which is not a recognised FM-1 or SMK-37 identity",
            )
        }
        return null
    }
}