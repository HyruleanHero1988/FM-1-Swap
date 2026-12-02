package com.fmswitch.usb

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Handler
import android.os.SystemClock
import com.fmswitch.model.FlashImageBackupException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Blocks the WL82 IO thread until Android grants access to a recovery USB device.
 * Uses [UsbManager.hasPermission] polling plus a latch released from the permission broadcast.
 */
class UsbPermissionBroker(
    private val managerProvider: () -> UsbManager,
    private val mainHandler: Handler,
) {
    @Volatile
    private var wake: CountDownLatch? = null

    @Volatile
    private var activeLog: ((String) -> Unit)? = null

    fun onPermissionBroadcast(extraGranted: Boolean, device: UsbDevice?) {
        val manager = managerProvider()
        val log = activeLog
        when {
            device != null -> {
                val has = manager.hasPermission(device)
                log?.invoke(
                    "USB permission broadcast received: EXTRA_DEVICE=${device.deviceName} " +
                        "extraGranted=$extraGranted hasPermission=$has",
                )
            }
            else -> {
                val recovery = Wl82AndroidUsb.recoveryDevices(manager)
                val anyGranted = recovery.any { manager.hasPermission(it) }
                log?.invoke(
                    "USB permission broadcast received: EXTRA_DEVICE=null " +
                        "extraGranted=$extraGranted recoveryHasPermission=$anyGranted",
                )
            }
        }
        wake?.countDown()
    }

    fun awaitRecoveryPermission(
        device: UsbDevice,
        log: (String) -> Unit,
        requestOnMain: (UsbDevice) -> Unit,
    ): UsbDevice {
        val manager = managerProvider()
        activeLog = log
        try {
            var target = Wl82AndroidUsb.resolveRecoveryDevice(manager, device.vendorId, device.productId) ?: device
            if (manager.hasPermission(target)) {
                log("USB hasPermission(${target.deviceName}) before request: true")
                return target
            }
            log("USB hasPermission(${target.deviceName}) before request: false")
            val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS
            var asked = false
            while (SystemClock.elapsedRealtime() < deadline) {
                target = Wl82AndroidUsb.resolveRecoveryDevice(manager, device.vendorId, device.productId) ?: target
                if (manager.hasPermission(target)) {
                    log("USB hasPermission(${target.deviceName}) after grant: true")
                    return target
                }
                if (!asked) {
                    log("Requesting Android USB permission for ${target.deviceName}")
                    asked = true
                    synchronized(this) { wake = CountDownLatch(1) }
                    mainHandler.post { requestOnMain(target) }
                }
                val latch = synchronized(this) {
                    wake ?: CountDownLatch(1).also { wake = it }
                }
                latch.await(POLL_MS, TimeUnit.MILLISECONDS)
                synchronized(this) { wake = CountDownLatch(1) }
            }
            throw FlashImageBackupException(
                "USB permission not granted within ${TIMEOUT_MS / 1000}s. " +
                    "If the system dialog appeared, tap Allow; otherwise try again from SETUP.",
            )
        } finally {
            synchronized(this) {
                wake = null
            }
            activeLog = null
        }
    }

    companion object {
        const val TIMEOUT_MS = 30_000L
        const val POLL_MS = 500L
    }
}