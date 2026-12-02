// Portions adapted from fm1-backup-restore (MIT) — https://github.com/workeffortwaste/fm1-backup-restore

package com.fmswitch.model

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.SystemClock
import com.fmswitch.fm1kit.wl82.BootloaderAnalysisParser
import com.fmswitch.fm1kit.wl82.BotTransport
import com.fmswitch.fm1kit.wl82.FlashBackup
import com.fmswitch.fm1kit.wl82.FlashBackupPlatform
import com.fmswitch.fm1kit.wl82.FlashMutationGuard
import com.fmswitch.fm1kit.wl82.FlashRestore
import com.fmswitch.fm1kit.wl82.ProtocolException
import com.fmswitch.fm1kit.wl82.flashBackupPlatformFromRecovery
import com.fmswitch.usb.Wl82AndroidMidi
import com.fmswitch.usb.Wl82AndroidUsb
import java.io.BufferedOutputStream
import java.io.Closeable

open class FlashImageBackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

class Wl82BackupSession(private val context: Context) {
    private val manager = context.getSystemService(UsbManager::class.java)
        ?: throw FlashImageBackupException("USB host is unavailable on this phone")

    fun capture(
        store: FlashImageBackupStore,
        midiIdentity: String?,
        expectedPlatform: FlashBackupPlatform,
        onProgress: (done: Long, total: Long, label: String) -> Unit,
        obtainUsbPermission: (UsbDevice, (String) -> Unit) -> UsbDevice,
        awaitApplicationMidi: (log: (String) -> Unit) -> Boolean,
    ): FlashImageBackup {
        Wl82ReadSafety.batteryGateMessage(context)?.let {
            throw FlashImageBackupException(it)
        }
        val total = FlashRestore.FLASH_SIZE.toLong()
        var transport: BotTransport? = null
        var midiHold: Closeable? = null
        var wake: Wl82WakeLock? = null
        try {
            wake = Wl82WakeLock(context)
            releaseHeldMidi()
            val previousNames = Wl82AndroidUsb.recoveryDevices(manager).map { it.deviceName }.toSet()
            midiHold = Wl82AndroidMidi.sendBootloaderReboot(context)
            val device = waitForBootloader(previousNames) { onProgress(0, total, "Waiting for recovery USB") }
            val permitted = obtainUsbPermission(device) { line -> onProgress(0, total, line) }
            val opened = BotTransport(Wl82AndroidUsb.open(manager, permitted))
            transport = opened
            val connector = Wl82RecoveryConnect(context, manager)
            val connected = connector.connect(opened, readOnlyAfterLoader = true) {}
            transport = connected.transport
            val protocol = connected.protocol
            connected.mutationGuard?.let { FlashMutationGuard.assertNoFlashMutations(it.recordedOpcodes) }
            val bootArea = readBootArea(protocol)
            val bootloader = BootloaderAnalysisParser.analyzeBootArea(bootArea)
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
            connected.mutationGuard?.let { FlashMutationGuard.assertNoFlashMutations(it.recordedOpcodes) }
            val entry = store.publish(pending, hash, midiIdentity, platform, bootloader)
            Wl82ReturnToApplication.leaveRecoveryAndWaitForMidi(
                manager = manager,
                protocol = protocol,
                releaseBot = {
                    runCatching { transport?.close() }
                    transport = null
                    runCatching { connected.close() }
                },
                reopenRecovery = { recoveryDevice ->
                    val permitted = obtainUsbPermission(recoveryDevice) { line -> onProgress(total, total, line) }
                    val reopened = BotTransport(Wl82AndroidUsb.open(manager, permitted))
                    val retrySession = Wl82RecoveryConnect(context, manager)
                        .connect(reopened, readOnlyAfterLoader = true) {}
                    retrySession.protocol to { runCatching { retrySession.close() } }
                },
                log = { line -> onProgress(total, total, line) },
                awaitApplicationMidi = awaitApplicationMidi,
            )
            return entry
        } catch (error: ProtocolException) {
            throw FlashImageBackupException(error.message ?: "Flash backup failed", error)
        } catch (error: FlashImageBackupException) {
            throw error
        } catch (error: Exception) {
            throw FlashImageBackupException(error.message ?: "Flash backup failed", error)
        } finally {
            runCatching { transport?.close() }
            transport = null
            runCatching { midiHold?.close() }
            runCatching { wake?.close() }
        }
    }

    private fun readBootArea(protocol: com.fmswitch.fm1kit.wl82.Fm1Protocol): ByteArray {
        val boot = ByteArray(FlashRestore.PROTECTED_SIZE)
        var offset = 0
        while (offset < boot.size) {
            val length = minOf(256, boot.size - offset)
            val block = protocol.readFlash(offset.toLong(), length)
            block.copyInto(boot, offset)
            offset += length
        }
        return boot
    }

    fun restore(
        store: FlashImageBackupStore,
        entry: FlashImageBackup,
        onProgress: (done: Long, total: Long, label: String) -> Unit,
        obtainUsbPermission: (UsbDevice, (String) -> Unit) -> UsbDevice,
    ) {
        val image = store.open(entry).use { it.readBytes() }
        require(image.size == FlashRestore.FLASH_SIZE)
        var transport: BotTransport? = null
        try {
            val device = Wl82AndroidUsb.recoveryDevices(manager).singleOrNull()
                ?: throw FlashImageBackupException("Connect the device in recovery mode (hold OCT− at power-on, or let the app restart it)")
            val permitted = obtainUsbPermission(device) { line -> onProgress(0, image.size.toLong(), line) }
            val opened = BotTransport(Wl82AndroidUsb.open(manager, permitted))
            transport = opened
            val connector = Wl82RecoveryConnect(context, manager)
            val connected = connector.connect(opened, readOnlyAfterLoader = false) {}
            transport = connected.transport
            com.fmswitch.fm1kit.wl82.FlashRestore(connected.protocol).run(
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

    private fun waitForBootloader(previousNames: Set<String>, tick: () -> Unit): UsbDevice {
        val deadline = SystemClock.elapsedRealtime() + 15_000
        var sawDisconnect = previousNames.isEmpty()
        while (SystemClock.elapsedRealtime() < deadline) {
            tick()
            val devices = Wl82AndroidUsb.recoveryDevices(manager)
            if (devices.size > 1) throw FlashImageBackupException("Multiple recovery USB devices found. Connect only one.")
            if (devices.isEmpty()) sawDisconnect = true
            val device = devices.singleOrNull()
            if (device != null && (sawDisconnect || device.deviceName !in previousNames)) return device
            Thread.sleep(200)
        }
        throw FlashImageBackupException("Recovery USB interface did not appear. Check the cable and try again.")
    }

    private fun releaseHeldMidi() {
        // FM-1 Swap holds MIDI across scans; recovery entry needs a clean reboot.
        Thread.sleep(150)
    }
}