package com.fmswitch.model

/** Hidden SETUP gesture: seven taps on the build version line opens USB diagnostics. */
object UsbDiagnosticsUnlock {
    const val TAPS_REQUIRED = 7

    /**
     * @return updated tap count and whether diagnostics should open (counter resets on open).
     */
    fun registerTap(currentTaps: Int): Pair<Int, Boolean> {
        val next = currentTaps + 1
        return if (next >= TAPS_REQUIRED) {
            0 to true
        } else {
            next to false
        }
    }
}