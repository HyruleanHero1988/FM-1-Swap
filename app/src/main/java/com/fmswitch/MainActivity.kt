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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.fmswitch.model.AppViewModel
import com.fmswitch.ui.RootScreen

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()
    private val usbPermissionAction get() = "$packageName.USB_PERMISSION"
    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != usbPermissionAction) return
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            model.onUsbPermissionResult(granted)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        leaveUsbDeviceClosed(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(usbReceiver, IntentFilter(usbPermissionAction), RECEIVER_NOT_EXPORTED)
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
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val intent = PendingIntent.getBroadcast(this, 0, Intent(usbPermissionAction).setPackage(packageName), flags)
        manager.requestPermission(device, intent)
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
