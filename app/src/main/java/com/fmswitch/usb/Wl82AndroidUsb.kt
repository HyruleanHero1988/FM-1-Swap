// Portions adapted from fm1-backup-restore (MIT) — https://github.com/workeffortwaste/fm1-backup-restore

package com.fmswitch.usb

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import com.fmswitch.fm1kit.wl82.BulkIo
import com.fmswitch.fm1kit.wl82.ProtocolException

object Wl82AndroidUsb {
    fun recoveryDevices(manager: UsbManager): List<UsbDevice> = manager.deviceList.values.filter { device ->
        device.vendorId == 0x4c4a && massStorageInterfaces(device).size == 1
    }.sortedBy { it.deviceName }

    /** Picks the lone recovery device matching VID/PID after USB re-enumeration (path may change). */
    fun resolveRecoveryDevice(manager: UsbManager, vendorId: Int, productId: Int): UsbDevice? {
        val matches = recoveryDevices(manager).filter { it.vendorId == vendorId && it.productId == productId }
        return when (matches.size) {
            1 -> matches.single()
            0 -> recoveryDevices(manager).singleOrNull()
            else -> matches.minByOrNull { it.deviceName }
        }
    }

    private fun massStorageInterfaces(device: UsbDevice): List<UsbInterface> =
        (0 until device.interfaceCount).map(device::getInterface).filter { usbInterface ->
            usbInterface.interfaceClass == 0x08 && usbInterface.interfaceSubclass == 0x06 &&
                usbInterface.interfaceProtocol == 0x50 && bulkEndpoints(usbInterface) != null
        }

    private fun bulkEndpoints(usbInterface: UsbInterface): Pair<UsbEndpoint, UsbEndpoint>? {
        val bulk = (0 until usbInterface.endpointCount).map(usbInterface::getEndpoint)
            .filter { endpoint -> endpoint.type == UsbConstants.USB_ENDPOINT_XFER_BULK }
        val input = bulk.singleOrNull { endpoint -> endpoint.direction == UsbConstants.USB_DIR_IN } ?: return null
        val output = bulk.singleOrNull { endpoint -> endpoint.direction == UsbConstants.USB_DIR_OUT } ?: return null
        return input to output
    }

    fun open(manager: UsbManager, device: UsbDevice): BulkIo {
        check(manager.hasPermission(device)) { "Grant USB permission, then try again" }
        val usbInterface = massStorageInterfaces(device).singleOrNull()
            ?: throw ProtocolException("Expected exactly one Mass Storage BOT interface")
        val (input, output) = bulkEndpoints(usbInterface) ?: throw ProtocolException("Missing bulk endpoints")
        val connection = manager.openDevice(device) ?: throw ProtocolException("Could not open the connected USB device")
        if (!connection.claimInterface(usbInterface, true)) {
            connection.close()
            throw ProtocolException("Could not claim USB interface; disconnect other USB apps")
        }
        return ConnectionIo(connection, usbInterface, input, output)
    }

    private class ConnectionIo(
        private val connection: UsbDeviceConnection,
        private val usbInterface: UsbInterface,
        private val input: UsbEndpoint,
        private val output: UsbEndpoint,
    ) : BulkIo {
        override fun write(data: ByteArray) = connection.bulkTransfer(output, data, data.size, 5000)
        override fun read(data: ByteArray) = connection.bulkTransfer(input, data, data.size, 5000)
        override fun reset() {
            connection.controlTransfer(0x21, 0xff, 0, usbInterface.id, null, 0, 1000)
            connection.controlTransfer(0x02, 0x01, 0, input.address, null, 0, 1000)
            connection.controlTransfer(0x02, 0x01, 0, output.address, null, 0, 1000)
        }
        override fun close() {
            try {
                connection.releaseInterface(usbInterface)
            } finally {
                connection.close()
            }
        }
    }
}