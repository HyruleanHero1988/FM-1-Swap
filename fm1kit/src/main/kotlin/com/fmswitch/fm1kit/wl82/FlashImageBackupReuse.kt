package com.fmswitch.fm1kit.wl82

/** Recent full-flash snapshots with the same firmware identity may be reused instead of re-reading. */
object FlashImageBackupReuse {
    const val WINDOW_MS: Long = 5 * 60 * 1000L
}