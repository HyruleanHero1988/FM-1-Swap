package com.fmswitch.model

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.SystemClock
import com.fmswitch.fm1kit.wl82.Fm1Protocol
import com.fmswitch.fm1kit.wl82.Wl82ReconnectPolicy
import com.fmswitch.usb.Wl82AndroidUsb

class FlashImageBackupReconnectException(message: String) : FlashImageBackupException(message)

internal object Wl82ReturnToApplication {
    fun sendRunApp(proto: Fm1Protocol, label: String, log: (String) -> Unit) {
        log("$label: sending RUN_APP (leave WL82 download mode)")
        try {
            proto.runApp()
            log("$label: RUN_APP accepted")
        } catch (_: Exception) {
            log("$label: RUN_APP sent (device may reset before replying)")
        }
    }

    fun waitRecoveryGone(manager: UsbManager, log: (String) -> Unit, timeoutMs: Long): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val recovery = Wl82AndroidUsb.recoveryDevices(manager)
            if (recovery.isEmpty()) {
                log("Recovery USB (4C4A BOT) left the bus")
                return true
            }
            val name = recovery.singleOrNull()?.deviceName ?: "${recovery.size} devices"
            log("Waiting for recovery USB to disconnect ($name)")
            Thread.sleep(500)
        }
        return Wl82AndroidUsb.recoveryDevices(manager).isEmpty()
    }

    fun leaveRecoveryAndWaitForMidi(
        manager: UsbManager,
        protocol: Fm1Protocol,
        releaseBot: () -> Unit,
        reopenRecovery: (UsbDevice) -> Pair<Fm1Protocol, () -> Unit>,
        log: (String) -> Unit,
        awaitApplicationMidi: (log: (String) -> Unit) -> Boolean,
    ) {
        var runAppAttempts = 0
        runAppAttempts++
        sendRunApp(protocol, "First", log)
        log("Closing recovery BOT USB connection")
        releaseBot()
        var recoveryGone = waitRecoveryGone(manager, log, Wl82ReconnectPolicy.DEFAULT_TIMEOUT_MS)
        if (!recoveryGone &&
            Wl82ReconnectPolicy.shouldRetryRunApp(
                recoveryStillPresent = Wl82AndroidUsb.recoveryDevices(manager).isNotEmpty(),
                runAppAttempts = runAppAttempts,
            )
        ) {
            val recovery = Wl82AndroidUsb.recoveryDevices(manager).singleOrNull()
            if (recovery != null) {
                log("Recovery USB still on bus (${recovery.deviceName}); reopening for RUN_APP retry")
                val (retryProto, closeRetry) = reopenRecovery(recovery)
                runAppAttempts++
                sendRunApp(retryProto, "Retry", log)
                log("Closing recovery BOT USB connection after retry")
                runCatching { closeRetry() }
                releaseBot()
                recoveryGone = waitRecoveryGone(manager, log, Wl82ReconnectPolicy.DEFAULT_TIMEOUT_MS)
            }
        }
        if (!recoveryGone) {
            log("Recovery USB (4C4A BOT) did not disconnect after RUN_APP")
        }
        if (!awaitApplicationMidi(log)) {
            throw FlashImageBackupReconnectException(
                "Backup saved. Power-cycle the FM-1 and tap TRY AGAIN",
            )
        }
    }
}