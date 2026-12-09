# FM-1 Swap

FM-1 Swap installs firmware on an M-VAVE FM-1 from an Android phone, over USB MIDI.
The firmware list ships in the app (the FM-1 Firmware Hub by zvenson, Benny Sparra's fm1-editor.com, RedtailWorks, and [FMDB](https://stanleygurvich.github.io/FMDB_FM1_FirmwareDatabase/) by [u/stanleygurvich](https://www.reddit.com/r/MVaveFM1/comments/1xdfjqy/ever_want_to_swap_firmware_on_the_go_i_built_an/), captured when this build was made). REFRESH
pulls a newer copy. Firmwares you save stay on the phone for offline flashing. M-VAVE's official V15 ships with the app (from
[fm1_open](https://github.com/m-vave/fm1_open), Apache-2.0), so it's always there to go back to.

**And now also: SMK-37.** From 0.7.0 the same app can flash M-VAVE SMK-37 Pro, Elite, and MKE-P37 (Starrykey 37 Play uses the Pro package) — official stock in-app (Pro/Elite V016, MKE-P37 V015), community packages, and a dedicated SMK catalogue. The FM-1 remains the star: TRY, patches, newer-chip marks, and the full FM-1 workflow are unchanged. Plug in an SMK, or set **SETUP ▸ KEYBOARD MODE** to SMK-37, when you need that side.

FM-1 Swap is a Kotlin / Jetpack Compose app. It plays a firmware on the phone before a write, keeps a backup when the running firmware can give one, and sends DX7 patches to a connected FM-1. The idea of swapping FM-1 firmware from a phone started with [ocean](https://github.com/ocean)'s [FM-SWITCH](https://github.com/ocean/FM-SWITCH).

Not affiliated with M-VAVE. Flashing custom firmware is at your own risk.

If you found this useful, consider [tipping me on Ko-fi](https://ko-fi.com/hyruleanhero1988).

## Download

How it works, what can go wrong, and the install link are on the site:
[FM-1 Swap](https://hyruleanhero1988.github.io/FM-1-Swap/).
The same site hosts [DX7 patches](https://hyruleanhero1988.github.io/FM-1-Swap/patches.html)
that the app's PATCHES screen, and a desktop browser, can send to a connected FM-1.
**TRY ON V15** on that screen loads a bank into Official V15's first 32 slots and starts it.

Download [FM-1 Swap 0.7.0](https://github.com/HyruleanHero1988/FM-1-Swap/releases/latest)
(`FM-1-Swap.apk`) from this GitHub release and install it on the phone. It
replaces an earlier release of FM-1 Swap already there. Sideload it on a phone.
USB MIDI to the FM-1 does not work on an emulator.

Install that file from this release and nowhere else. If Android refuses the
install because a different copy of the app is already on the phone, uninstall
that first, then install this file.

## What it does

- Opens on a firmware list baked into the app (no network required to see it). Official V15 is first; the rest are ranked by GitHub stars (and hub installs), so SLOOP, Felucca, X0X, JIANT and Melodee sit at the top instead of drowning alphabetically. Each row shows a shot from the project's GitHub page when the README has one (the first image under Screenshots, otherwise the first picture that isn't a logo), and otherwise from fm1-editor.com, FMDB, or the publisher. The snapshot includes Baud Girl's FM-1+VA, isod89's Clipper 1.0, M-VAVE's Official Open (the eight-track groovebox they ship as [FM1 Open](https://github.com/m-vave/fm1_open) — currently V14, whose `.fwsc` is inside the Workbench HTML), and RedtailWorks' LOF-1, ECO-1 and GRAV-1 (HYP-1 is already on the hub). **REFRESH** re-pulls the hub, fm1-editor.com, the RedtailWorks pack, [FMDB](https://stanleygurvich.github.io/FMDB_FM1_FirmwareDatabase/) (`feed.json`), and (in SMK-37 mode) genkigenki's SMK install page. FMDB enriches matching rows and adds community listings the other sources do not carry yet; hub packages always win over FMDB when both list the same build. Clipper and the experimental RedtailWorks machines are marked beta (shown unless **SETUP** hides them). OPEN-1 is a different synth, not an FM-1 firmware, so it is not listed.
- **Also supports SMK-37.** **SETUP ▸ KEYBOARD MODE** is AUTO (follows the plugged-in device), FM-1, or SMK-37. In SMK mode the catalogue is the SMK list: official M-VAVE stock (Pro/Elite V016 and MKE-P37 V015, flashable in-app), genkigenki Pro/Elite/MKE packages, SLOOP Pro / Clipper Pro, and Baud Girl's SMK-37+VA (Install / project links — no public `.fwsc` mirror). SAVE / FLASH picks the Pro, Elite, or MKE package from the connected keyboard (Starrykey uses Pro). SAVED filters by family; with no keyboard connected you can switch family on that screen. FM-1-only UI (TRY, newer-chip marks, patch restore, and the rest) stays out of the way in SMK mode. TRY remains FM-1 only.
- Marks every firmware **SAVES ON NEWER FM-1S**, **FAILS ON NEWER FM-1S**, or **UNTESTED ON NEWER FM-1S** (untested is the default), and has a **SAVES ON NEWER FM-1S** chip that shows only the confirmed ones. A firmware known to fail can't be flashed until you tick that you accept the risk, and an untested one shows a warning. See [Newer FM-1s](#newer-fm-1s-the-new-flash-chip).
- **FAVORITE** marks a firmware. **SORT** orders the catalogue by **FAVORITES** (marked ones first, in the order you set with EARLIER and LATER), **POPULAR**, **NAME**, **AUTHOR**, or **NEWEST**. **FAVORITES** hides everything you have not marked. Chips under that row filter the same groups as the firmware hub: synths, grooveboxes, drums, chords, trackers, for devs, other, vintage, in browser, and from source. With none marked, the list opens on Baud Girl, SLOOP, Clipper, HYP-1, Felucca, and Rainbow Mode. The marks are stored on the phone.
- Downloads `.fwsc` packages, checks SHA-256, and keeps them offline. A missing file says the firmware list may be out of date and offers **REFRESH**. On TRY, that refresh downloads the file when the listing has moved.
- When a newer release of the app is published, a line under the top bar says so. **UPDATE** downloads that APK and hands it to Android, which asks you to confirm before it installs. **LATER** hides the line for that version. SETUP still offers **UPDATE**.
- After a flash finishes, that firmware's row says when it was last installed, as day-month-year. Forks that report the same device name stay separate.
- **SETUP**, next to the version, has **TIP ON KO-FI**.
- Talks to a real FM-1 over class-compliant USB MIDI (Android MIDI API)
- On **DEVICE**, **PLAY TEST NOTES** sends a short G–C–G–F–E jingle on channels 1 and 2, then handshakes again so you can hear whether notes arrive and whether the USB-MIDI port stayed up. Hold C–B to send live notes. Stock firmware listens on channel 2; Felucca on 1–4. Grooveboxes such as SLOOP may stay quiet on a plain note-on — the handshake after is the cable test.
- **TRY** boots the exact `.fwsc` you would flash on a virtual FM-1 built into the app: [Joakim Eriksson's fm1-emu](https://github.com/joakimeriksson/fm1-emu) (MIT), which emulates the FM-1's JieLi AC791N, compiled to native code for Android (`native/fm1-jni`). Sound comes out of the phone, the screen and LEDs are the firmware's own, and the panel is drawn in Compose: tap keys and buttons (multi-touch), drag knobs up or down. By default the panel is traced as glowing vector lines in your phosphor colour, like a scope's electron beam, with afterglow on keys, LEDs and knob sweeps; **SETUP ▸ PHOSPHOR EMULATOR PANEL** switches back to the realistic panel. The firmware's own screen is never altered in either style. What you save on the emulated FM-1 (patches, patterns, settings) is kept per package. TRY starts the emulated chip at 240 MHz, the same speed as a real FM-1, with the machine running a little ahead of the audio output. If the phone can't keep real time, the clock steps down on its own (240 → 200 → 160 → 120) and reboots from the firmware's current flash. **SETUP ▸ CHOOSE EMULATOR CLOCK** locks a fixed 100, 160 or 240 instead, remembered per firmware. **SETUP ▸ RUN EMULATOR IN BACKGROUND** is off too. Off, TRY stops when you switch away or the screen turns off. On, it keeps sounding until you leave the TRY screen, which always stops it. Turning the phone does not stop it: the same session moves between the portrait and landscape frames. Sideways, the panel sits against one edge and the controls use the whole leftover margin, clipped so they cannot cover the knobs or the screen. In landscape, a full-screen toggle lets the panel fill the display; system back leaves full screen before it leaves TRY. **SETUP ▸ OPEN TRY FULL SCREEN** starts already full screen when sideways so you need not press FULL each time. Portrait has no full-screen mode. **SETUP ▸ STRETCH TRY PANEL** fills leftover space in landscape with a stretched chassis (larger keys and buttons); portrait keeps real proportions. Knobs stay round and the LCD keeps square pixels inside the bezel. A running TRY does not print its load. Each audio block may run at most 20 ms of emulated time, so a firmware that stalls costs bounded work. A firmware that has made no sound and drawn nothing after 6 emulated seconds is stopped with an explanation. M-VAVE's Official Open is one of these: its open SDK starts the FM-1's second core in a way fm1-emu doesn't model yet. It does play in M-VAVE's own [FM1 Workbench](https://open.m-vave.com/fm1-workbench), which is its synth engine compiled to WebAssembly rather than an emulated chip; that URL is listed on the firmware's page. By default the package TRY downloads goes straight into SAVED, ready to flash, so trying a firmware and then flashing it costs one download (**SETUP ▸ SAVE WHAT YOU TRY**). With that off, TRY keeps it only in a cache Android may clear, and SAVE, on the firmware page and on the emulator, puts it under SAVED. Either way a package already on the phone is never downloaded again, and a saved one plays offline. A USB MIDI keyboard plugged into the phone plays the virtual FM-1 while TRY is open. Every port the keyboard offers is listened to. Notes are rewritten to MIDI channel 2 no matter which channel the keyboard is set to, so a controller left on channel 1 still plays. Official V15 and Felucca both listen on channel 2. The FM-1 already open for flashing is not used as that keyboard. RedtailWorks' HYP-1, LOF-1, ECO-1 and GRAV-1 play in this same TRY emulator. Other firmwares whose authors publish a browser emulator (X0X, AMB-1, hub `/play/` pages) list those URLs on the firmware's page. **SETUP ▸ SIMULATED FM-1** remains a protocol dummy for flash tests and makes no sound.
- Before flashing a package TRY has never settled, FM-1 Swap boots it silently at 240 MHz. If that boot fails to start, or if a TRY you already ran stopped, the sheet shows a red warning and CONTINUE stays off until I UNDERSTAND is checked. A later TRY that does start clears the flag. **SKIP CHECK** writes without waiting for that boot and does not record a result for the check it stopped. Cancelling the sheet does not record a result either, and the probe does not touch the save a real TRY keeps. **FLASH** on a firmware page saves the package first when it is not already under SAVED, then opens that sheet. SAVE and FLASH do not open TRY.
- Stages, writes, and resumes interrupted flashes using the same protocol as FM1Kit
- Before a flash, automatically dumps the running firmware when it knows how. FM-1+VA (Baud Girl's range, `FM-1_079` through `FM-1_799`) is saved the same way Baud Girl's Device Manager does: 128 presets and 16 patterns as `.syx` files. Felucca, SLOOP, and anything that still answers their editor backup — Felucca commands 65–67, or SLOOP commands 34–36 on the same FL SysEx header — is saved as the same full backup those web editors write (projects, presets, settings, samples; SLOOP includes the FM6 bank, Felucca's own backup leaves that voice bank out). A copy of the `.fwsc` is kept too when this phone already has it. The write does not start if a dump that the device started then fails. Official V15, the loader, and firmware that never answers those requests still ask you to confirm you've backed up.
- Restores those backups later from **SAVED**, and restores V15 factory voices after installing official firmware
- Keeps the 8-bit phosphor look: Silkscreen, Departure Mono, VT323, CRT overlay, colour presets
- System / hardware BACK closes the emulator, pops firmware detail, clears search, dismisses dialogs, and returns to DEVICE before leaving the app. It does not abort a write in progress.

## Talking to the FM-1

The FM-1 is flashed entirely over USB-MIDI SysEx, not DFU or a vendor driver. Android's MIDI
service enumerates class-compliant USB-MIDI devices, which is what the FM-1 is. `MainActivity`
registers for `USB_DEVICE_ATTACHED` with `res/xml/device_filter.xml` (USB class 1, subclass 3).
That is the system prompt offering to open the app when an FM-1 is plugged in, including while
the app is closed. Leave the `UsbDevice` on that intent closed. `UsbManager.openDevice` or
`requestPermission` takes the port from the MIDI service, the FM-1 drops, and it enumerates
again, which brings the prompt back. Plug it in, accept the prompt if Android shows it, and
leave the DEVICE screen: once the identity sticks, the MIDI port is held open.

The protocol library in `fm1kit/` speaks the FM-1's USB MIDI protocol, following [ocean's FM1Kit](https://github.com/ocean/FM1Kit)
(MIT) and the [FM-1-RE](https://github.com/AL-255/FM-1-RE) notes (WTFPL). It contains
no GPL installer code.

Once the identity sticks, **DEVICE ▸ PLAY TEST NOTES** is the check that USB MIDI is
actually carrying channel-voice messages, not only SysEx handshakes.

## Newer FM-1s (the new flash chip)

FM-1s sold since autumn 2026 carry a different flash chip from the first units. The first units have a Puya, JEDEC ID `0x856014`. Newer ones have a UC25HQ80, ID `0xB36014`. Most firmwares were written when only the first chip existed and write the flash only when they see that ID. On a newer FM-1 such a firmware keeps your saves in RAM (gone at power-off), and it often can't take another update either: the installer stops, or M-UPGRADE refuses it. The unit isn't destroyed, because the chip's bootloader is in ROM, but it stays stuck until you recover it from a computer (see below). That is the "bricked" people report.

**How to tell which FM-1 you have.** There is no sure sign on the outside that anyone has published, and FM-1 Swap can't read the chip: the FM-1 reports its firmware identity (`FM-1_xxx`) over USB MIDI and nothing about the flash, and the Firmware Hub, which has the same MIDI access in a browser, says the same. No one has documented USB descriptors, serial numbers or chip markings as a way to tell, and the maintainer, who has only an older unit, couldn't check. What does work:

- **M-Flasher** (Windows, macOS, Linux) shows the flash ID as soon as the FM-1 is in download mode. `0xB36014` is a newer unit, `0x856014` is one of the first.
- **The signs.** Saves vanish at power-off, or the firmware says "save error", while M-VAVE's V15 keeps them, and the firmware isn't marked as saving on newer units.
- **When you bought it.** A unit bought from autumn 2026 is likely newer. That is a hint, not proof.

If you can't be sure, treat it as newer. SETUP has **WHICH FM-1 DO YOU HAVE?** with the same help and three buttons: **NEWER** (FIRMWARE opens on the confirmed ones), **OLDER** (hides these warnings), and **NOT SURE**, the default, which warns like newer.

**What the app does about it.**

- Each firmware is marked as saving, as failing, or untested on newer FM-1s. Untested is the default for anything no source has confirmed. The marks never guess a firmware is safe.
- The **SAVES ON NEWER FM-1S** chip under FIRMWARE shows only the firmwares confirmed to work there.
- A firmware known to fail shows a red warning on its page and on the flash sheet, and CONTINUE stays off until you tick that you accept the risk. This holds for a flash that first installs V15, too. An untested one shows an amber warning.
- Choosing **OLDER** in SETUP hides the warnings and the gate.

**Where the data comes from.** [The Firmware Hub](https://thefirmwarehub.com) (zvenson) reads a `chip` value out of every package it lists, and has its own "Saves on newer FM-1s" filter. Its `catalog.json` is CC BY 4.0: "Firmware list: The Firmware Hub – https://thefirmwarehub.com". FM-1 Swap changes it by reducing the `chip` value to three marks. `new` knows the newer chip, which the app marks as saving. `old` knows only the first units' chip, which the app marks as failing. `any` doesn't check the chip and the hub hasn't tried it on the newer one, so the app leaves it untested, even though the hub's own filter includes it. Official V15 is marked as saving from the hub's rescue page, which uses V15 keeping saves as the sign of a newer unit. [fm1-editor.com](https://fm1-editor.com/firmware/) has no per-firmware chip data. It mentions the chip in a couple of descriptions (CULTBOX "accepts both flash chips", which the hub agrees with, and a game "verified on the original flash chip"), which is not enough to mark anything, so it marks nothing here. [FMDB](https://stanleygurvich.github.io/FMDB_FM1_FirmwareDatabase/) (`feed.json`) also has no `chip` or JEDEC field; some release notes mention the newer chip in prose, but the app never infers compatibility from that text. Nobody has tested these on a newer unit for this app: the maintainer has only an older FM-1, so every mark is the community's, as read by the hub.

The marks are in `app/src/main/assets/catalogue/newchip.json`, one line per package, keyed by the package's SHA-256, so a mark never carries over to a different build of a firmware. A package that isn't in that file shows what the live hub list said when you pressed REFRESH, and is untested if it said nothing. If sources disagree, the failure wins. The list that ships in the app is older than the hub's data, so most of it shows as untested until you REFRESH.

To update the marks, run `scripts/update-newchip.py` (it fetches the hub's `catalog.json`, or reads a copy you pass it; the hub asks apps to read it at most once a day). It rewrites `newchip.json` and keeps lines marked `"origin": "manual"`. To mark a firmware by hand, for example one a user reports as bricking, add a line with its `sha256`, a `status` of `works`, `bricks` or `unknown`, `"origin": "manual"` and a `source` link.

**If one already got stuck.** Don't install again and again. The hub's [rescue page](https://thefirmwarehub.com/tools/rescue/) has the steps. M-Flasher and MvaveFM1Unbricker take the newer chip, put a firmware that knows it back through the chip's download mode, and keep a full backup of the flash first. Melodee's recovery tool refused the newer chip in its releases up to 1.6.1 when the hub last checked (5 Nov 2026).

## Building

You need JDK 17+ and the Android SDK (compile SDK 35). TRY's emulator also needs Rust
(1.87 or newer) with the Android targets, and the Android NDK:

```bash
rustup target add aarch64-linux-android x86_64-linux-android
scripts/build-fm1-native.sh     # fm1-emu v0.5.1 (Android JIT, P33, ISA fixes) -> app/src/main/jniLibs/*/libfm1emu.so
./gradlew :fm1kit:test          # protocol + simulated-device tests (no Android SDK UI)
./gradlew :app:assembleDebug    # APK at app/build/outputs/apk/debug/
BAKE_CATALOGUE=true ./gradlew :app:testDebugUnitTest --tests com.fmswitch.catalogue.BakeCatalogue
                                # rebuild the shipped firmware list from the live hub
```

Open the folder in Android Studio (Ladybug / Koala or later), let Gradle sync, and run on a
phone or emulator.

On the Android emulator there is no USB MIDI, so use **SETUP ▸ CONNECTION ▸ SIMULATED FM-1**
for flashing tests, or **FIRMWARE ▸ TRY** to play a firmware in the virtual device. On a
phone, plug the FM-1 into USB-C (OTG). Grant USB permission if Android asks.

`local.properties` should point at your SDK (copy `local.properties.example`):

```
sdk.dir=/path/to/Android/sdk
```

## GitHub Actions

`.github/workflows/ci.yml` runs on every push and pull request: it builds the native emulator,
runs its tests and the protocol tests, then `assembleDebug` and `assembleRelease`. On `main` it publishes `FM-1-Swap-debug.apk` to the
[android-debug](https://github.com/HyruleanHero1988/FM-1-Swap/releases/tag/android-debug) tag and `FM-1-Swap.apk` (versionName 0.7.0) to
[v0.7.0](https://github.com/HyruleanHero1988/FM-1-Swap/releases/tag/v0.7.0). It also uploads the
`app-debug` Actions artifact. You can retrigger it from the Actions tab with **Run workflow**.

CI vendors the Gradle wrapper, bundled V15, and fonts (fetched from
[ocean's FM-SWITCH](https://github.com/ocean/FM-SWITCH), where the idea started) before it runs Gradle, then uploads
`app-debug`. The firmware list is the committed snapshot at
`app/src/main/assets/catalogue/snapshot.json`; CI only rebakes it for that job if the
file is missing. Enable Actions on the GitHub repo if the workflow is waiting for approval.

## First flash on hardware

1. Acknowledge the safety notice.
2. On **DEVICE**, check the FM-1 appears and reports an identity. Only a handshake is sent.
3. Flash something you can recover from (Felucca, or bundled V15), with a computer installer
   ready as a fallback.
4. Unplug mid-write on purpose and confirm **RESUME** finishes it.

If the FM-1 won't start, some firmwares boot USB recovery with **OCT−** held at power-on.
That is a firmware feature, not a ROM one. Official V15 and Felucca 1.6.1 do not offer it.
A bricked chip that shows up as `WL80UBOOT` needs a computer and jl-uboot-tool;
FM-1 Swap cannot help there.

## Layout

```
fm1kit/     FM-1 protocol, packages, updater, simulated device
app/        Jetpack Compose UI (API 26+)
  assets/firmware/   bundled M-VAVE V15 + Apache-2.0 notice
  assets/licenses/   font OFL, fm1-emu MIT, and patch-bank notices
  java/com/fmswitch  screens, catalogue, USB MIDI transport, emu/ (TRY's engine and panel)
native/fm1-jni/      JNI wrapper around fm1-emu's machine (Rust), built into libfm1emu.so
```

## Credits

FM-1 Swap is for the M-VAVE FM-1, and from 0.7.0 it also flashes M-VAVE SMK-37 Pro / Elite / MKE-P37 (and Starrykey via the Pro package). Not affiliated with M-VAVE.

The FM-1 firmware list is assembled from [the FM-1 Firmware Hub](https://thefirmwarehub.com) by zvenson, [Benny Sparra's fm1-editor.com](https://fm1-editor.com/firmware/), and [RedtailWorks](https://rustypawz.github.io/fm1-HYP1/) (HYP-1, LOF-1, ECO-1, and GRAV-1). The SMK-37 catalogue draws on genkigenki's install page and M-VAVE's published stock packages. Each firmware is its author's. A row names them and links their page. Pictures come from that project's own page, from the hub, or from fm1-editor.com.

Patch banks 1–4 are the FM-1's own presets, captured by [KingParamount](https://github.com/KingParamount/fm1-factory-presets) and shared as DX7 banks under CC0. The voices come from Yamaha ROM and VRC cartridges and from BlackWinny's Dexed_cart 1.0 collection, as M-VAVE selected and renamed them. [Aquanode's](https://github.com/aquanodemusic/aquanode-soundscapes) banks are CC0, from aquanode-soundscapes.

The idea of swapping FM-1 firmware from a phone started with [ocean](https://github.com/ocean)'s [FM-SWITCH](https://github.com/ocean/FM-SWITCH) (MIT). The protocol in `fm1kit/` follows ocean's [FM1Kit](https://github.com/ocean/FM1Kit) (MIT) and the [FM-1-RE](https://github.com/AL-255/FM-1-RE) notes (WTFPL). TRY runs [Joakim Eriksson's fm1-emu](https://github.com/joakimeriksson/fm1-emu) (MIT).

Type in the app is Silkscreen (the [Silkscreen Project](https://github.com/googlefonts/silkscreen)), [Departure Mono by Helena Zhang](https://helenazhang.com), and [VT323 by Peter Hull](https://fonts.google.com/specimen/VT323). All three are under the SIL Open Font License.

## Licences

- App and `fm1kit`: MIT
- ocean's FM-SWITCH and FM1Kit: MIT, ocean
- Bundled `FM-1_015.fwsc`: Apache-2.0, M-VAVE, unmodified from [fm1_open](https://github.com/m-vave/fm1_open)
- FM-1 factory banks: the SysEx capture is CC0, KingParamount. The voices are Yamaha's and the Dexed_cart collection's, as M-VAVE selected them. See `app/src/main/assets/licenses/PATCHES.txt`
- Aquanode banks: CC0, Aquanode, from aquanode-soundscapes
- Fonts: SIL Open Font License
- fm1-emu (compiled into `libfm1emu.so`): MIT, Joakim Eriksson
