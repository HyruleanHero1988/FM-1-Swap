package com.fmswitch.model

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.SystemClock
import com.fmswitch.fm1kit.wl82.BootloaderAnalysis
import com.fmswitch.fm1kit.wl82.BootloaderAnalysisParser
import com.fmswitch.fm1kit.wl82.BotTransport
import com.fmswitch.fm1kit.wl82.FlashMutationGuard
import com.fmswitch.fm1kit.wl82.FlashRestore
import com.fmswitch.fm1kit.wl82.ProtocolException
import com.fmswitch.fm1kit.wl82.Wl82RecoveryEntry
import com.fmswitch.usb.Wl82AndroidMidi
import com.fmswitch.usb.Wl82AndroidUsb
import java.io.Closeable

data class Wl82DiagnosticsResult(
    val log: List<String>,
    val bootloader: BootloaderAnalysis?,
    val issuedOpcodes: List<Int>,
)

class Wl82DiagnosticsSession(private val context: Context) {
    private val manager = context.getSystemService(UsbManager::class.java)
        ?: throw FlashImageBackupException("USB host is unavailable on this phone")

    fun run(
        logLine: (String) -> Unit,
        hasUsbPermission: (UsbDevice) -> Boolean,
        requestUsbPermission: (UsbDevice) -> Unit,
        enterRecoveryViaMidi: Boolean,
    ): Wl82DiagnosticsResult {
        Wl82ReadSafety.batteryGateMessage(context)?.let { throw FlashImageBackupException(it) }
        val lines = mutableListOf<String>()
        fun appendLog(text: String) {
            lines += text
            logLine(text)
        }
        appendLog("Battery gate passed")
        appendLog(Wl82ReadSafety.CABLE_GUIDANCE)
        var midiHold: Closeable? = null
        var wake: Wl82WakeLock? = null
        try {
            wake = Wl82WakeLock(context)
            appendLog("Wake lock held for USB read path")
            val previousNames = Wl82AndroidUsb.recoveryDevices(manager).map { it.deviceName }
            appendLog("Recovery USB devices before entry: ${previousNames.size}")
            val device = if (enterRecoveryViaMidi) {
                appendLog("Enter recovery: USB-MIDI soft key ${Wl82RecoveryEntry.SYSEX_HEX}")
                appendLog(Wl82RecoveryEntry.STOCK_FIRMWARE_NOTE)
                appendLog("Opening MIDI and sending SysEx (no OTA write, no WL82 flash opcodes)")
                midiHold = Wl82AndroidMidi.sendBootloaderReboot(context)
                appendLog("SysEx sent; waiting for 4C4A USB mass-storage (${Wl82RecoveryEntry.EXPECTED_USB_PID_NOTE})")
                val deviceName = waitForBootloader(previousNames.toSet()) { appendLog("Waiting for recovery USB…") }
                val found = Wl82AndroidUsb.recoveryDevices(manager).singleOrNull { it.deviceName == deviceName }
                    ?: throw FlashImageBackupException("Recovery USB device disappeared after SysEx")
                appendLog(
                    "Recovery USB appeared: VID %04X PID %04X".format(found.vendorId, found.productId),
                )
                found
            } else {
                Wl82AndroidUsb.recoveryDevices(manager).singleOrNull()
                    ?: throw FlashImageBackupException(
                        "No recovery USB device (VID ${"%04X".format(Wl82RecoveryEntry.EXPECTED_USB_VID)}). " +
                            Wl82RecoveryEntry.MANUAL_FM1,
                    )
            }
            return runOnDevice(device, ::appendLog, lines, hasUsbPermission, requestUsbPermission)
        } catch (error: ProtocolException) {
            if (enterRecoveryViaMidi) {
                throw FlashImageBackupException(
                    (error.message ?: "Could not open MIDI for recovery entry") + " " + Wl82RecoveryEntry.MANUAL_FM1,
                    error,
                )
            }
            throw FlashImageBackupException(error.message ?: "Diagnostics failed", error)
        } finally {
            runCatching { midiHold?.close() }
            runCatching { wake?.close() }
        }
    }

    private fun runOnDevice(
        device: UsbDevice,
        appendLog: (String) -> Unit,
        lines: MutableList<String>,
        hasUsbPermission: (UsbDevice) -> Boolean,
        requestUsbPermission: (UsbDevice) -> Unit,
    ): Wl82DiagnosticsResult {
        appendLog("Selected ${device.deviceName} (VID %04X PID %04X)".format(device.vendorId, device.productId))
        if (!hasUsbPermission(device)) {
            appendLog("Requesting Android USB permission")
            requestUsbPermission(device)
            throw FlashImageBackupException("USB permission is required for WL82 diagnostics")
        }
        appendLog("USB permission granted")
        var transport: BotTransport? = null
        try {
            appendLog("Opening BOT mass-storage interface")
            transport = BotTransport(Wl82AndroidUsb.open(manager, device))
            val connector = Wl82RecoveryConnect(context, manager)
            val session = connector.connect(transport, readOnlyAfterLoader = true, log = appendLog)
            transport = session.transport
            val protocol = session.protocol
            val guard = session.mutationGuard
                ?: throw FlashImageBackupException("Internal error: mutation guard missing on diagnostics path")
            val flashInfo = protocol.flashInfo()
            appendLog("JEDEC id 0x${"%06X".format(flashInfo.id)} type 0x${"%02X".format(flashInfo.type)}")
            appendLog("Reading protected boot area (${FlashRestore.PROTECTED_SIZE} bytes)")
            val boot = ByteArray(FlashRestore.PROTECTED_SIZE)
            var offset = 0
            while (offset < boot.size) {
                val length = minOf(256, boot.size - offset)
                val block = protocol.readFlash(offset.toLong(), length)
                block.copyInto(boot, offset)
                offset += length
            }
            val analysis = BootloaderAnalysisParser.analyzeBootArea(boot)
            appendLog("Bootloader: ${analysis.summary}")
            analysis.identity?.let { appendLog("AC79BLID board=${it.board} version=${it.version}") }
            appendLog(
                if (analysis.readsDeviceConfig) {
                    "Bootloader reads isd_config.ini from flash"
                } else {
                    "m-bootloader ≥1.4: config table not read at boot"
                },
            )
            val bootCfg = protocol.readBootDeviceConfig()
            appendLog("SPI setting from boot table: ${bootCfg?.spiSetting ?: "(none)"}")
            appendLog("SMK trim marker: ${if (protocol.hasSmkTrimMarker()) "present" else "absent"}")
            try {
                protocol.runApp()
                appendLog("Sent RUN_APP (device may return to application USB)")
            } catch (_: Exception) {
                appendLog("RUN_APP sent (no status; device may have reset)")
            }
            FlashMutationGuard.assertNoFlashMutations(guard.recordedOpcodes)
            appendLog("Opcode audit: no FB00/FB01/FB04 flash mutations")
            return Wl82DiagnosticsResult(lines.toList(), analysis, guard.recordedOpcodes)
        } catch (error: ProtocolException) {
            throw FlashImageBackupException(error.message ?: "Diagnostics failed", error)
        } finally {
            runCatching { transport?.close() }
        }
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
        throw FlashImageBackupException(
            "Recovery USB did not appear within 15s. ${Wl82RecoveryEntry.MANUAL_FM1}",
        )
    }
}