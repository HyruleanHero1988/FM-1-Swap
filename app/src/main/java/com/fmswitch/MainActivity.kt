package com.fmswitch

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.fmswitch.model.AppViewModel
import com.fmswitch.ui.RootScreen
import com.fmswitch.usb.Wl82AndroidUsb

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()
    private val usbPermissionAction get() = "$packageName.USB_PERMISSION"
    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != usbPermissionAction) return
            val manager = getSystemService(UsbManager::class.java) ?: return
            val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }
            val extraGranted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            val granted = when {
                device != null -> manager.hasPermission(device)
                else -> {
                    val recoveryGranted = Wl82AndroidUsb.recoveryDevices(manager).any { manager.hasPermission(it) }
                    extraGranted || recoveryGranted
                }
            }
            model.onUsbPermissionBroadcast(extraGranted, device, granted)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        leaveUsbDeviceClosed(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.registerReceiver(
                this,
                usbReceiver,
                IntentFilter(usbPermissionAction),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(usbReceiver, IntentFilter(usbPermissionAction))
        }
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        setContent {
            LaunchedEffect(model.isWriting, model.playingFirmware) {
                if (model.isWriting || model.playingFirmware != null) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            RootScreen(model)
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(usbReceiver) }
        super.onDestroy()
    }

    fun requestUsbPermission(device: UsbDevice) {
        val manager = getSystemService(UsbManager::class.java) ?: return
        val resolved = Wl82AndroidUsb.resolveRecoveryDevice(manager, device.vendorId, device.productId) ?: device
        val before = manager.hasPermission(resolved)
        android.util.Log.i("UsbPermission", "requestUsbPermission ${resolved.deviceName} hasPermission(before)=$before")
        if (before) {
            model.onUsbPermissionBroadcast(extraGranted = true, device = resolved, granted = true)
            return
        }
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val permissionIntent = Intent(usbPermissionAction).setPackage(packageName)
        val pending = PendingIntent.getBroadcast(
            this,
            resolved.deviceId,
            permissionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or mutable,
        )
        manager.requestPermission(resolved, pending)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        leaveUsbDeviceClosed(intent)
        setIntent(intent)
        if (!model.isWriting) model.scan(force = false)
    }

    /**
     * The plug-in prompt includes the UsbDevice. Leave it closed.
     * UsbManager.openDevice takes the port from the MIDI service, the FM-1
     * drops USB, and the prompt comes back.
     */
    private fun leaveUsbDeviceClosed(intent: Intent?) {
        intent?.removeExtra(UsbManager.EXTRA_DEVICE)
    }

    override fun onResume() {
        super.onResume()
        model.noteReturnedFromUpdate()
        if (!model.isWriting) model.scan(force = false)
    }
}
