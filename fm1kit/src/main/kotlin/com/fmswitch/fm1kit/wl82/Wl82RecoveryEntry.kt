package com.fmswitch.fm1kit.wl82

/**
 * Software entry into JieLi WL82 USB download mode while firmware is running.
 * Same SysEx as [Fm1BootloaderMidi] / fm1-backup-restore and m-flasher community tooling.
 *
 * Not the same as [com.fmswitch.fm1kit.FM1Message.UPGRADE_COMMAND] (`… 7F …`), which enters the
 * in-app OTA loader over a different USB profile.
 */
object Wl82RecoveryEntry {
    val SYSEX_BYTES = byteArrayOf(0xf0.toByte(), 0x22, 0x24, 0x35, 0x7d, 0xf7.toByte())

    const val SYSEX_HEX = "F0 22 24 35 7D F7"

    const val EXPECTED_USB_VID = 0x4c4a

    /** Observed in community docs for WL82 download (BOT mass storage). PID may vary; we match VID + BOT. */
    const val EXPECTED_USB_PID_NOTE = "8057 (common) or any 4C4A BOT interface"

    const val MANUAL_FM1 =
        "If the device won't reboot from the phone: power the FM-1 off. Hold OCT− (left octave down). " +
            "Switch on while keeping OCT− held until the phone shows a new USB device (4C4A download / mass storage)."

    const val MANUAL_SMK =
        "If SysEx entry fails on SMK-37, use M-VAVE's documented recovery gesture for that keyboard " +
            "(often octave keys at power-on; check SMK docs). FM-1 Swap uses the same WL82 SysEx when firmware accepts it."

    const val STOCK_FIRMWARE_NOTE =
        "M-VAVE stock V15 and some third-party firmwares do not honor the download SysEx. " +
            "Those units need the manual OCT− at power-on path. Melodee/Hortator and many community builds do honor it."
}