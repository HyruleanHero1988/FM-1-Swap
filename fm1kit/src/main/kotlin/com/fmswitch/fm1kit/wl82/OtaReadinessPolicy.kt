package com.fmswitch.fm1kit.wl82

/** Timing after WL82 RUN_APP before OTA upgrade SysEx (Felucca-class firmware needs USB-MIDI stack up). */
object OtaReadinessPolicy {
    const val SETTLE_MS = 2_000L
    const val PROBE_TIMEOUT_MS = 20_000L
    const val PROBE_INTERVAL_MS = 500L
    const val MIN_GOOD_PROBES = 2
}