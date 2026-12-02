package com.fmswitch.model

import android.content.Context
import android.os.PowerManager
import java.io.Closeable

/** Partial wake lock for multi-minute WL82 USB reads while the activity stays in the foreground. */
class Wl82WakeLock(context: Context) : Closeable {
    private val lock = (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fmswitch:wl82-read")

    init {
        lock.acquire(20 * 60 * 1000L)
    }

    override fun close() {
        if (lock.isHeld) lock.release()
    }
}