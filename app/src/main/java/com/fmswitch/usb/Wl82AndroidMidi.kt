// Portions adapted from fm1-backup-restore (MIT) — https://github.com/workeffortwaste/fm1-backup-restore

package com.fmswitch.usb

import android.content.Context
import android.hardware.usb.UsbDevice
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.fmswitch.fm1kit.FM1Message
import com.fmswitch.fm1kit.wl82.Fm1BootloaderMidi
import com.fmswitch.fm1kit.wl82.ProtocolException
import java.io.Closeable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Sends the WL82 recovery SysEx, keeping the MIDI port open until the caller closes it. */
object Wl82AndroidMidi {
    @Suppress("DEPRECATION")
    private fun usbMidiDevices(manager: MidiManager): List<MidiDeviceInfo> {
        val all = if (Build.VERSION.SDK_INT >= 33) {
            manager.getDevicesForTransport(MidiManager.TRANSPORT_MIDI_BYTE_STREAM).toList()
        } else {
            manager.devices.toList()
        }
        return all.filter { info ->
            if (info.type != MidiDeviceInfo.TYPE_USB) return@filter false
            @Suppress("DEPRECATION")
            val usb = info.properties.getParcelable<UsbDevice>(MidiDeviceInfo.PROPERTY_USB_DEVICE)
            usb?.let {
                val streaming = (0 until it.interfaceCount).any { index ->
                    val iface = it.getInterface(index)
                    iface.interfaceClass == 1 && iface.interfaceSubclass == 3
                }
                Fm1BootloaderMidi.matchesUsb(it.vendorId, it.productId, streaming)
            } == true
        }
    }

  private fun hasMidiStreaming(device: UsbDevice): Boolean =
        (0 until device.interfaceCount).any { index ->
            val iface = device.getInterface(index)
            iface.interfaceClass == 1 && iface.interfaceSubclass == 3
        }

    fun sendBootloaderReboot(context: Context): Closeable {
        val manager = context.getSystemService(MidiManager::class.java)
            ?: throw ProtocolException("Android MIDI is unavailable on this phone")
        val devices = usbMidiDevices(manager)
        if (devices.isEmpty()) {
            throw ProtocolException("No supported USB MIDI device found for recovery entry")
        }
        if (devices.size > 1) {
            throw ProtocolException("More than one supported USB MIDI device found. Connect only one.")
        }
        val deviceInfo = devices.single()
        val handler = Handler(Looper.getMainLooper())
        val device = openDevice(manager, deviceInfo, handler)
        val inputPorts = deviceInfo.ports.filter { it.type == MidiDeviceInfo.PortInfo.TYPE_INPUT }.map { it.portNumber }
        val portNumber = inputPorts.singleOrNull()
            ?: throw ProtocolException("Could not find a MIDI port to send the recovery command")
        val input = device.openInputPort(portNumber)
            ?: throw ProtocolException("MIDI port is busy or disconnected")
        Fm1BootloaderMidi.send { bytes -> input.send(bytes, 0, bytes.size) }
        return Closeable {
            runCatching { input.close() }
            runCatching { device.close() }
        }
    }

    fun queryIdentity(context: Context): String? {
        val manager = context.getSystemService(MidiManager::class.java) ?: return null
        val devices = usbMidiDevices(manager)
        val deviceInfo = devices.singleOrNull() ?: return null
        val handler = Handler(Looper.getMainLooper())
        val device = openDevice(manager, deviceInfo, handler)
        return try {
            val outputPorts = deviceInfo.ports.filter { it.type == MidiDeviceInfo.PortInfo.TYPE_OUTPUT }.map { it.portNumber }
            val inputPorts = deviceInfo.ports.filter { it.type == MidiDeviceInfo.PortInfo.TYPE_INPUT }.map { it.portNumber }
            val inputNumber = inputPorts.firstOrNull() ?: return null
            val input = device.openInputPort(inputNumber) ?: return null
            try {
                val response = CompletableFuture<ByteArray>()
                val receivers = outputPorts.mapNotNull { number ->
                    device.openOutputPort(number)?.also { output ->
                        output.connect(object : android.media.midi.MidiReceiver() {
                            override fun onSend(data: ByteArray, offset: Int, count: Int, timestamp: Long) {
                                if (data[offset].toInt() and 0xff == 0xF0) response.complete(data.copyOfRange(offset, offset + count))
                            }
                        })
                    }
                }
                try {
                    input.send(FM1Message.HANDSHAKE_QUERY, 0, FM1Message.HANDSHAKE_QUERY.size)
                    val sysex = response.get(2, TimeUnit.SECONDS)
                    com.fmswitch.fm1kit.FM1Identity.fromHandshakeReply(sysex)?.text
                } catch (_: TimeoutException) {
                    null
                } finally {
                    receivers.forEach { runCatching { it.close() } }
                    runCatching { input.close() }
                }
            } catch (_: Exception) {
                null
            }
        } finally {
            runCatching { device.close() }
        }
    }

    private fun openDevice(manager: MidiManager, info: MidiDeviceInfo, handler: Handler): MidiDevice {
        val latch = CompletableFuture<MidiDevice>()
        manager.openDevice(info, { opened ->
            if (opened != null) latch.complete(opened) else latch.completeExceptionally(ProtocolException("Could not open MIDI device"))
        }, handler)
        return try {
            latch.get(5, TimeUnit.SECONDS)
        } catch (error: Exception) {
            throw ProtocolException(error.message ?: "Could not open MIDI device")
        }
    }
}