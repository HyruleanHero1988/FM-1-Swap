package com.fmswitch.model

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import com.fmswitch.fm1kit.wl82.BotTransport
import com.fmswitch.fm1kit.wl82.Fm1Protocol
import com.fmswitch.fm1kit.wl82.Wl82ReconnectPolicy
import com.fmswitch.usb.Wl82AndroidUsb

/** RUN_APP + MIDI wait when a full flash read is not needed (flash retry). */
internal object Wl82RecoveryExitOnly {
    fun leaveRecoveryIfPresent(
        context: Context,
        manager: UsbManager,
        obtainUsbPermission: (UsbDevice, (String) -> Unit) -> UsbDevice,
        log: (String) -> Unit,
        awaitApplicationMidi: (log: (String) -> Unit) -> Boolean,
    ) {
        val recovery = Wl82AndroidUsb.recoveryDevices(manager).singleOrNull()
        if (recovery == null) {
            log("No 4C4A recovery USB; waiting for application MIDI")
            if (!awaitApplicationMidi(log)) {
                throw FlashImageBackupReconnectException(
                    "Backup saved. Power-cycle the FM-1 and tap TRY AGAIN",
                )
            }
            return
        }
        fun openProtocol(device: UsbDevice): Pair<Fm1Protocol, () -> Unit> {
            val permitted = obtainUsbPermission(device) { line -> log(line) }
            val transport = BotTransport(Wl82AndroidUsb.open(manager, permitted))
            val session = Wl82RecoveryConnect(context, manager).connect(transport, readOnlyAfterLoader = true, log = log)
            return session.protocol to { runCatching { session.close() } }
        }
        var (protocol, close) = openProtocol(recovery)
        var attempts = 0
        try {
            while (true) {
                attempts++
                Wl82ReturnToApplication.sendRunApp(protocol, if (attempts == 1) "First" else "Retry", log)
                log("Closing recovery BOT USB connection")
                close()
                if (Wl82ReturnToApplication.waitRecoveryGone(manager, log, Wl82ReconnectPolicy.DEFAULT_TIMEOUT_MS)) break
                if (!Wl82ReconnectPolicy.shouldRetryRunApp(true, attempts)) break
                val still = Wl82AndroidUsb.recoveryDevices(manager).singleOrNull() ?: break
                log("Recovery USB still present; reopening for RUN_APP retry")
                val next = openProtocol(still)
                protocol = next.first
                close = next.second
            }
        } finally {
            runCatching { close() }
        }
        if (!awaitApplicationMidi(log)) {
            throw FlashImageBackupReconnectException(
                "Backup saved. Power-cycle the FM-1 and tap TRY AGAIN",
            )
        }
    }
}