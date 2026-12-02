package com.fmswitch.model

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

object Wl82ReadSafety {
    const val CABLE_GUIDANCE =
        "Use a data-capable USB cable directly to the phone (no passive charge-only adapters). " +
            "Keep FM-1 Swap open until the read finishes."

    fun batteryGateMessage(context: Context, minimumPercent: Int = 20): String? {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val sticky = context.registerReceiver(null, filter) ?: return null
        val level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val percent = if (level < 0 || scale <= 0) -1 else (100f * level / scale).toInt()
        val status = sticky.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        if (charging) return null
        if (percent in 0 until minimumPercent) {
            return "Battery is at $percent%. Plug in power or charge above $minimumPercent% before a long USB flash read."
        }
        return null
    }
}