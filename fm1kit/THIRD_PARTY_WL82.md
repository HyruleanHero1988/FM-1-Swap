# WL82 flash backup / restore (MIT)

The `com.fmswitch.fm1kit.wl82` package and related Android USB glue adapt code from [fm1-backup-restore](https://github.com/workeffortwaste/fm1-backup-restore) by workeffortwaste, used under the [MIT License](https://github.com/workeffortwaste/fm1-backup-restore/blob/main/LICENSE).

Included logic:

- USB Bulk-Only Transport (`BotTransport`)
- JieLi WL82 recovery commands (`Fm1Protocol`)
- Full-flash read verification (`FlashBackup`)
- Bootloader-safe restore (`FlashRestore`, first 16 KiB protected)
- Recovery-entry SysEx (`Fm1BootloaderMidi`)
- Bundled `loaderblobs/usb/wl82loader.bin` from the same project

FM-1 Swap integrates this into its existing flash flow and SMK/FM-1 UI; it does not ship the standalone backup app's Material themes or diagnostics UI.

## m-bootloader detection (MIT)

`BootloaderAnalysis.kt` adapts BANKCB / `AC79BLID` parsing from [m-flasher](https://github.com/jvitkauskas/m-flasher) by jvitkauskas, used under the [MIT License](https://github.com/jvitkauskas/m-flasher/blob/main/LICENSE). Read-only analysis only; no flasher UI or write path is included.