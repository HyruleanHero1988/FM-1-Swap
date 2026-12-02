// Portions adapted from fm1-backup-restore (MIT) — https://github.com/workeffortwaste/fm1-backup-restore

package com.fmswitch.model

import android.content.Context
import android.hardware.usb.UsbManager
import android.os.SystemClock
import com.fmswitch.fm1kit.wl82.BotTransport
import com.fmswitch.fm1kit.wl82.FlashMutationGuard
import com.fmswitch.fm1kit.wl82.Fm1Identity
import com.fmswitch.fm1kit.wl82.Fm1Protocol
import com.fmswitch.fm1kit.wl82.ScsiTransport
import com.fmswitch.usb.Wl82AndroidUsb
import java.io.Closeable

class Wl82RecoveryConnect(private val context: Context, private val manager: UsbManager) {
    data class Session(
        val transport: BotTransport,
        val protocol: Fm1Protocol,
        val identity: Fm1Identity,
        val mutationGuard: FlashMutationGuard?,
    ) : Closeable {
        override fun close() {
            transport.close()
        }
    }

    fun connect(
        transport: BotTransport,
        readOnlyAfterLoader: Boolean,
        log: (String) -> Unit,
    ): Session {
        var sessionTransport = transport
        var guard: FlashMutationGuard? = null
        val protocolTransport: ScsiTransport = if (readOnlyAfterLoader) {
            FlashMutationGuard(transport).also { guard = it }
        } else {
            transport
        }
        var protocol = Fm1Protocol(protocolTransport)
        log("SCSI inquiry (WL82 download mode)")
        val identity = protocol.identify()
        log("Product ${identity.product}, revision ${identity.revision}")
        if (identity.needsLoader) {
            log("Uploading wl82loader.bin to device RAM")
            val loaderBytes = context.assets.open(Fm1Protocol.LOADER_ASSET).use { it.readBytes() }
            protocol.uploadLoader(loaderBytes) {}
            log("Starting RAM loader (device may disconnect briefly)")
            try {
                protocol.startLoader()
            } catch (_: Exception) {
                // Loader jump may drop USB before replying.
            }
            transport.close()
            Thread.sleep(500)
            val reconnected = reconnect(log)
            sessionTransport = reconnected.transport
            guard = if (readOnlyAfterLoader) FlashMutationGuard(reconnected.transport) else null
            protocol = Fm1Protocol(guard ?: reconnected.transport)
            log("Loader reconnected: ${reconnected.identity.product}")
        } else {
            log("Probing running loader")
            protocol.probeLoader()
        }
        protocol.flashInfo().requireFm1Nor()
        log("Flash metadata accepted (SPI NOR, 1 MiB)")
        return Session(sessionTransport, protocol, identity, guard)
    }

    fun reconnect(log: (String) -> Unit): Session {
        val deadline = SystemClock.elapsedRealtime() + 15_000
        var last: Exception? = null
        while (SystemClock.elapsedRealtime() < deadline) {
            val device = Wl82AndroidUsb.recoveryDevices(manager).singleOrNull()
            if (device != null && manager.hasPermission(device)) {
                var bot: BotTransport? = null
                try {
                    bot = BotTransport(Wl82AndroidUsb.open(manager, device))
                    val protocol = Fm1Protocol(bot)
                    val identity = protocol.identify()
                    protocol.probeLoader()
                    log("Reconnected to ${identity.product}")
                    return Session(bot, protocol, identity, mutationGuard = null)
                } catch (error: Exception) {
                    last = error
                    runCatching { bot?.close() }
                }
            }
            Thread.sleep(200)
        }
        throw FlashImageBackupException("Loader did not reconnect: ${last?.message ?: "device missing"}")
    }
}