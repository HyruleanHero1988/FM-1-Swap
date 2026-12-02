// Portions adapted from fm1-backup-restore (MIT) — https://github.com/workeffortwaste/fm1-backup-restore

package com.fmswitch.model

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.SystemClock
import com.fmswitch.fm1kit.wl82.BotTransport
import com.fmswitch.fm1kit.wl82.FlashBackup
import com.fmswitch.fm1kit.wl82.FlashBackupPlatform
import com.fmswitch.fm1kit.wl82.FlashRestore
import com.fmswitch.fm1kit.wl82.Fm1Protocol
import com.fmswitch.fm1kit.wl82.ProtocolException
import com.fmswitch.fm1kit.wl82.flashBackupPlatformFromRecovery
import com.fmswitch.usb.Wl82AndroidMidi
import com.fmswitch.usb.Wl82AndroidUsb
import java.io.BufferedOutputStream
import java.io.Closeable

class FlashImageBackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

class Wl82BackupSession(private val context: Context) {
    private val manager = context.getSystemService(UsbManager::class.java)
        ?: throw FlashImageBackupException("USB host is unavailable on this phone")

    fun capture(
        store: FlashImageBackupStore,
        midiIdentity: String?,
        expectedPlatform: FlashBackupPlatform,
        onProgress: (done: Long, total: Long, label: String) -> Unit,
        hasUsbPermission: (UsbDevice) -> Boolean,
        requestUsbPermission: (UsbDevice) -> Unit,
    ): FlashImageBackup {
        val total = FlashRestore.FLASH_SIZE.toLong()
        var transport: BotTransport? = null
        var midiHold: Closeable? = null
        try {
            releaseHeldMidi()
            val previousNames = Wl82AndroidUsb.recoveryDevices(manager).map { it.deviceName }.toSet()
            midiHold = Wl82AndroidMidi.sendBootloaderReboot(context)
            val deviceName = waitForBootloader(previousNames) { onProgress(0, total, "Waiting for recovery USB") }
            val device = Wl82AndroidUsb.recoveryDevices(manager).singleOrNull { it.deviceName == deviceName }
                ?: throw FlashImageBackupException("Recovery USB device disappeared")
            if (!hasUsbPermission(device)) {
                requestUsbPermission(device)
                throw FlashImageBackupException("USB permission is required to read flash in recovery mode")
            }
            val opened = BotTransport(Wl82AndroidUsb.open(manager, device))
            transport = opened
            val protocol = connectLoader(opened) { transport = it }
            val smkMarker = protocol.hasSmkTrimMarker()
            val platform = flashBackupPlatformFromRecovery(midiIdentity, smkMarker)
            if (expectedPlatform != FlashBackupPlatform.UNKNOWN &&
                platform != FlashBackupPlatform.UNKNOWN &&
                platform != expectedPlatform
            ) {
                throw FlashImageBackupException("Connected device looks like ${platform.label}, not ${expectedPlatform.label}")
            }
            val pending = store.createPending()
            var phaseLabel = "Reading flash"
            val hash = BufferedOutputStream(pending.outputStream(), 65536).use { output ->
                FlashBackup(protocol::readFlash).run(
                    size = total,
                    output = output,
                    checkCancelled = {},
                    progress = { phase, bytes ->
                        phaseLabel = phase
                        onProgress(bytes, total, phase)
                    },
                )
            }
            onProgress(total, total, "Verifying saved backup")
            return store.publish(pending, hash, midiIdentity, platform)
        } catch (error: ProtocolException) {
            throw FlashImageBackupException(error.message ?: "Flash backup failed", error)
        } catch (error: FlashImageBackupException) {
            throw error
        } catch (error: Exception) {
            throw FlashImageBackupException(error.message ?: "Flash backup failed", error)
        } finally {
            runCatching { transport?.close() }
            runCatching { midiHold?.close() }
        }
    }

    fun restore(
        store: FlashImageBackupStore,
        entry: FlashImageBackup,
        onProgress: (done: Long, total: Long, label: String) -> Unit,
        hasUsbPermission: (UsbDevice) -> Boolean,
        requestUsbPermission: (UsbDevice) -> Unit,
    ) {
        val image = store.open(entry).use { it.readBytes() }
        require(image.size == FlashRestore.FLASH_SIZE)
        var transport: BotTransport? = null
        try {
            val device = Wl82AndroidUsb.recoveryDevices(manager).singleOrNull()
                ?: throw FlashImageBackupException("Connect the device in recovery mode (hold OCT− at power-on, or let the app restart it)")
            if (!hasUsbPermission(device)) {
                requestUsbPermission(device)
                throw FlashImageBackupException("USB permission is required to restore flash")
            }
            val opened = BotTransport(Wl82AndroidUsb.open(manager, device))
            transport = opened
            val protocol = connectLoader(opened) { transport = it }
            com.fmswitch.fm1kit.wl82.FlashRestore(protocol).run(
                image = image,
                confirmedCapacity = FlashRestore.FLASH_SIZE.toLong(),
                checkCancelled = {},
                mutationStarting = {},
                progress = { phase, bytes, total -> onProgress(bytes, total, phase) },
            )
        } catch (error: ProtocolException) {
            throw FlashImageBackupException(error.message ?: "Restore failed", error)
        } finally {
            runCatching { transport?.close() }
        }
    }

    private data class Session(val transport: BotTransport, val protocol: Fm1Protocol)

    private fun connectLoader(initial: BotTransport, onTransport: (BotTransport) -> Unit): Fm1Protocol {
        var session = Session(initial, Fm1Protocol(initial))
        val identity = session.protocol.identify()
        if (identity.needsLoader) {
            val loaderBytes = context.assets.open(Fm1Protocol.LOADER_ASSET).use { it.readBytes() }
            session.protocol.uploadLoader(loaderBytes) {}
            try {
                session.protocol.startLoader()
            } catch (_: Exception) {
                // Loader jump may drop USB before replying.
            }
            session.transport.close()
            Thread.sleep(500)
            session = reconnectProtocol()
            onTransport(session.transport)
        } else {
            session.protocol.probeLoader()
        }
        session.protocol.flashInfo().requireFm1Nor()
        return session.protocol
    }

    private fun reconnectProtocol(): Session {
        val deadline = SystemClock.elapsedRealtime() + 15_000
        var last: Exception? = null
        while (SystemClock.elapsedRealtime() < deadline) {
            val device = Wl82AndroidUsb.recoveryDevices(manager).singleOrNull()
            if (device != null && manager.hasPermission(device)) {
                var bot: BotTransport? = null
                try {
                    bot = BotTransport(Wl82AndroidUsb.open(manager, device))
                    val protocol = Fm1Protocol(bot)
                    protocol.identify()
                    protocol.probeLoader()
                    return Session(bot, protocol)
                } catch (error: Exception) {
                    last = error
                    runCatching { bot?.close() }
                }
            }
            Thread.sleep(200)
        }
        throw FlashImageBackupException("Loader did not reconnect: ${last?.message ?: "device missing"}")
    }

    private fun waitForBootloader(previousNames: Set<String>, tick: () -> Unit): String {
        val deadline = SystemClock.elapsedRealtime() + 15_000
        var sawDisconnect = previousNames.isEmpty()
        while (SystemClock.elapsedRealtime() < deadline) {
            tick()
            val devices = Wl82AndroidUsb.recoveryDevices(manager)
            if (devices.size > 1) throw FlashImageBackupException("Multiple recovery USB devices found. Connect only one.")
            if (devices.isEmpty()) sawDisconnect = true
            val device = devices.singleOrNull()
            if (device != null && (sawDisconnect || device.deviceName !in previousNames)) return device.deviceName
            Thread.sleep(200)
        }
        throw FlashImageBackupException("Recovery USB interface did not appear. Check the cable and try again.")
    }

    private fun releaseHeldMidi() {
        // FM-1 Swap holds MIDI across scans; recovery entry needs a clean reboot.
        Thread.sleep(150)
    }
}