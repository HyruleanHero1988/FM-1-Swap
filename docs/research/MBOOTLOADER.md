# m-bootloader and M-Flasher — research for FM-1 Swap

**Status:** Research only (no product code changes in this document).  
**Date:** 2026-12-02  
**Author:** Cursor Cloud Agent (FM-1 Swap repo)

## Primary sources

| Resource | URL |
| --- | --- |
| m-bootloader (source, SPEC, releases) | https://github.com/jvitkauskas/m-bootloader |
| m-bootloader specification | https://github.com/jvitkauskas/m-bootloader/blob/main/docs/SPEC.md |
| m-flasher (desktop installer) | https://github.com/jvitkauskas/m-flasher |
| M-Flasher user guide (web) | https://jvitkauskas.github.io/m-apps/flasher/guide/ |
| Community background (Reddit) | https://www.reddit.com/r/MVaveFM1/comments/1xobcui/why_you_should_install_mbootloader_before/ |

Both projects are MIT-licensed (copyright Julius Vitkauskas, 2026). See [Licensing](#5-licensing).

---

## 1. How m-bootloader works

### 1.1 Role and flash layout

The JieLi AC791N (WL82) mask **ROM** always provides USB download mode (`WL80UBOOT` / VID:PID `4C4A:8057`). What m-bootloader replaces is the **second-stage bootloader** in SPI flash: the **first 16 KiB** (“boot area”), separate from the **application (firmware) region** starting at **0x04000**.

Layout (FM-1 and SMK-37, 1 MiB flash) — documented identically in m-flasher and the SPEC:

```text
0x00000  boot area, 16 KiB: flash header, file table, uboot.boot @ 0xA0, isd_config.ini, …
0x04000  app area: encrypted app.bin, region descriptors (VM, BTIF, USR, …)
…        firmware-dependent data regions
0xFF000  key_mac (Bluetooth MAC, efuse page)
```

Sources:

- m-flasher `src/formats.rs` (module doc comment, lines 5–17): https://github.com/jvitkauskas/m-flasher/blob/main/src/formats.rs
- m-bootloader SPEC §5.2 (table through `0x04000`): https://github.com/jvitkauskas/m-bootloader/blob/main/docs/SPEC.md

The stock JieLi image uses `uboot.boot` in a BANKCB container (~0x3830 bytes payload). m-bootloader occupies the same slot (`0xA0`) but adds identity block `AC79BLID`, board tag (`fm1` / `smk37`), and version string (see `bootloader_identity()` in m-flasher `formats.rs`).

### 1.2 Recovery menu and forced download mode

**Hardware shortcuts** (hold ~1 s while powering on):

| Device | Recovery menu | Forced USB download mode |
| --- | --- | --- |
| FM-1 | **PLAY** | **REC** |
| SMK-37 Pro / Elite | **SEQ PLAY** | **SEQ REC** |

Sources: m-bootloader README; SPEC §7–§8 (key map table ~lines 659–665); M-Flasher `docs/usage.md` (“Download mode” section).

**Behaviour (summary):**

- **Checked boot:** firmware checksum verified before start; damaged firmware opens recovery (often **MIDI mode** first) instead of booting the app.
- **Recovery menu:** boot app, download mode, boot anyway (once, bad CRC), optional SD card item with hardware mod; no “wipe flash” item (by design).
- **Download mode:** writes `usb_update_mode` to retained RAM `0x01C7FD80` and software-resets into mask-ROM USB mass storage (SPEC §4.2).
- **Stock bootloader:** no key-based download mode; working stock firmware can use SysEx `F0 22 24 35 7D F7` (same as FM-1 Swap’s `UPGRADE_COMMAND`) to enter ROM download mode — but **not** if firmware is dead (SPEC §4.2).

### 1.3 Architecture: stage 0 / stage 1

m-bootloader is two linked stages in one flash payload (SPEC §4.4):

- **Stage 0:** ROM entry, clocks, **key scan**, REC/PLAY handling, jump to download mode **without** depending on flash or stage 1.
- **Stage 1:** packed; app validation, menu, MIDI installer path, etc. Pack CRC failure → download mode.

Implication: even a **corrupt stage 1**, stage 0 may still offer **REC → download mode** (design intent). A **corrupt stage 0 / boot header / file table** is more serious; SPEC §4.3 documents **USB_KEY** (RP2040 bit-banging) when the bootloader itself is invalid.

### 1.4 Versions

| Version line | Notes |
| --- | --- |
| **3.0** (2026-11-22, tag `v3.0`) | Full Rust rewrite; behaviour matches 2.4; flash loader 1.4 in repo (M-Flasher still bundles loader 1.3). Requires **M-Flasher ≥ 0.9.1** (tested with 0.12.1). |
| **2.4 / 2.2** | Prior stable line; SMK-37 Pro tested. |
| **2.0** | Shortened `isd_config` handling; can cause `BAD CONFIG` if downgraded over newer install. |
| **1.4+** | Reads full unit config; needed for FM-1 **016**-style config (older versions may show `BAD CONFIG` every boot — firmware still bootable via menu). |
| **1.0–1.3** | Earlier; M-Flasher docs describe 1.3 vs 016. |
| Pre-1.0 open builds | Bare git commit in version string (“earlier open bootloader” in M-Flasher `boards.rs`). |

Release assets per version: `fm1-uboot.boot`, `smk37-uboot.boot`, matching `.fwsc` for M-UPGRADE, stage packages, `mflr-loader-*.bin`.

Source: https://github.com/jvitkauskas/m-bootloader/releases (especially v3.0 notes).

**Unverified on hardware by this research:** SMK-37 **Elite** (called out as not tested in v3.0 release notes); UC25HQ80 (`0xB36014`) “new” FM-1 flash (listed as untested in same notes, though M-Flasher marks it as supported with warning).

---

## 2. How M-Flasher installs m-bootloader

### 2.1 Connection path (USB protocol)

M-Flasher does **not** use USB-MIDI for flashing. It uses **mask-ROM USB download mode**:

1. User enters download mode (REC at power-on, menu, SysEx from running firmware, or broken-firmware auto-fallback).
2. Host sees SCSI device **WL82 / UBOOT1.00** (`4C4A:8057`).
3. **Identify** device (`INQUIRY`); refuse if another tool’s loader is stuck in RAM.
4. **Upload** embedded `mflr-loader-a.bin` or `-b.bin` to RAM `0x01C20000` / `0x01C28000` via ROM commands `FB06` (write memory, CRC-scrambled 512-byte blocks) and `FB08` (jump).
5. Loader exposes opcodes `FD05` read flash, `FB00`/`FB01` erase, `FB04` program, `FC41` on-chip **CRC32**, `FC09` chip key, etc. (jl.rs header comments).

Source: `m-flasher/src/jl.rs` (lines 1–30, `Connection::start`, `upload`, `jump_to_loader`, `Flash::read`/`erase`/`program`).

Linux uses **/dev/sg\*** (SCSI generic); Windows/macOS need elevated access to detach the OS mass-storage driver (`docs/usage.md`).

### 2.2 Detecting stock vs m-bootloader

After a full 1 MiB flash read, detection is **offline on the image**:

- Parse boot file table → decode `uboot.boot` at `0xA0`.
- `bankcb_check()` + `bootloader_identity()`: if payload contains `AC79BLID` at `+0x40`, board tag and version → **m-bootloader** (`BootKind::Open`).
- Otherwise → **stock (M-VAVE)** (`BootKind::Stock`).

Source: `m-flasher/src/formats.rs` (`bootloader_identity`, ~lines 248–258); `m-flasher/src/boards.rs` (`Analysis::boot`, ~lines 156–188).

UI shows e.g. `m-bootloader 3.0-cd3eecf (fm1)` vs `stock (M-VAVE)`.

### 2.3 Install plan (what gets written)

**Install m-bootloader** (`plan_bootloader`):

- Allowed range: **`0x00000–0x03FFF` only** (16 KiB).
- Builds new boot area via `build_short_boot_area()` (m-bootloader ≥ 1.4: keep chip-key record + minimal settings) or `build_boot_area()` for stock reinstall from package.
- **Does not** touch app area or user data.
- Refuses wrong board tag, damaged chip-key record, oversized bootloader, etc.

**Install firmware (.fwsc)** (`plan_firmware`):

- Writes from **`0x04000`** through package `flash.bin` length; **explicitly keeps** the unit’s boot area (`notes`: “the unit's boot area is kept”).

Source: `m-flasher/src/ops.rs` (`plan_bootloader`, `plan_firmware`).

### 2.4 Verification and read-back

Session open (`Session::open`):

- Read full flash twice; compare; optional **chip CRC32** (`FC41`) must match host CRC32 (`ops.rs` ~lines 163–198).

During write (`Session::apply`):

- Auto **backup** to disk before first erase in session.
- Per changed 4 KiB sector: erase → program → verify via **on-chip CRC32** or full **read-back**; **one retry**; on second failure, **stop** with message to keep unit powered and retry (`ops.rs` ~lines 489–538).

`docs/safety.md` summarises the same rules.

### 2.5 Interrupted bootloader write — brick risk?

**Not a guaranteed hard brick**, but **high severity** if the user powers off mid-write:

| Mitigation | Limit |
| --- | --- |
| Pre-write backup on disk | Does not help the **device** until user reflashes from PC |
| Only 16 KiB boot sectors | Smaller blast radius than full flash |
| Verify + retry before declaring success | Partial write possible if **power/USB lost during erase/program** before verify |
| m-bootloader **stage 0** | **Unverified:** may still allow REC → download mode if stage 0 + file table intact |
| Corrupt boot header/table | Likely needs **USB_KEY** or factory service path (SPEC §4.3) |
| M-Flasher still connected after verify failure | Message: “Do not switch the unit off” — implies **download mode session may still be usable** to retry |

**Conclusion:** Interrupted M-Flasher bootloader install is **not** documented as an instant unrecoverable brick, but it can exceed phone/USB-MIDI recovery and require **PC + download mode** (or hardware probe). Treat as **true brick from the phone app’s perspective**.

---

## 3. Can FM-1 Swap detect m-bootloader over existing USB?

### 3.1 What FM-1 Swap uses today

- **USB-MIDI** SysEx OTA protocol (`FM1Message.kt`): handshake, staged loader, write to flash addresses in the **application** image.
- Firmware install uses **`applicationRange`**, which **excludes the first 0x4000 bytes**:

```39:44:fm1kit/src/main/kotlin/com/fmswitch/fm1kit/FirmwareContainer.kt
    val applicationRange: IntRange
        get() = if (flash.size > BOOT_AREA_LENGTH) {
            (flash.offset + BOOT_AREA_LENGTH) until flash.range.last + 1
        } else {
            flash.range
```

```204:210:fm1kit/src/main/kotlin/com/fmswitch/fm1kit/FM1Updater.kt
            val progress = WriteProgress(package_.container.applicationRange)
            writing = serve(
                loader.connection,
                package_.logicalImage,
```

- Product docs already state the app **cannot read flash chip ID over USB** (`docs/index.html`, release notes).

There is **no** integration with download-mode SCSI, `mflr` loader protocol, or raw boot-area reads in normal operation.

### 3.2 Reliable detection while firmware is running?

**No reliable method identified** without new protocol work.

| Approach | Feasibility |
| --- | --- |
| Parse `FM-1_015`-style USB identity | Reports **firmware**, not bootloader |
| OTA read syscall for physical `0xA0` boot payload | Running **app firmware** does not expose full raw flash read to installers; loader only serves **staged image** addresses during update (**unverified** whether any firmware forwards boot reads) |
| `UPGRADE_COMMAND` then inspect | Enters **staging loader**, not a boot-metadata query |
| User holds PLAY → recovery **MIDI mode** | Device may appear as `ota-FM-1_900` / `ota-SMK-37 Pro_900` (m-bootloader SPEC §11.6; release notes) — same **`ota-` prefix** FM-1 Swap already uses for **stock/custom loaders** (`FM1Identity.kt`). Distinguishing m-bootloader recovery from Felucca/SLOOP stage loaders requires **parsing bootloader binary or menu behaviour**, not identity string alone |

M-Flasher’s definitive check (`bootloader_identity` on decoded `uboot.boot`) needs a **full flash image** or download-mode read — **not** available through FM-1 Swap’s MIDI OTA path today.

### 3.3 Possible partial signals (weak / unverified)

- User-reported preference (“I installed m-bootloader”).
- If future versions probe **recovery MIDI mode** (user instruction: power on with PLAY), compare loader behaviour/trailer bytes against known m-bootloader stage images — **would need spec work and safety review**.
- Catalogue warning when flashing **official** packages (see §7) — indirect, not detection.

---

## 4. Integration options (ranked by safety)

### (a) Detect only + warn / link to M-Flasher

**Safety:** Highest.  
**Detection:** Honest UX: “FM-1 Swap **cannot** detect m-bootloader on a running unit.” Link to [M-Flasher guide](https://jvitkauskas.github.io/m-apps/flasher/guide/) and m-bootloader README. Optional link to Reddit explainer.

### (b) Detect and guide (recommended)

**Safety:** High.  
Combine (a) with:

- First-flash / SETUP education: install m-bootloader on PC **before** aggressive experimentation; REC vs OCT− recovery paths.
- **Per-catalogue-entry** notes: official stock vs community packages and boot area (§7).
- Optional **self-attestation** toggle + reminder to reinstall m-bootloader after official M-VAVE update.
- If device connected in **`ota-*_900` loader** after user-held PLAY: show “recovery mode” help (not a definitive “m-bootloader yes/no”).

### (c) Install m-bootloader from inside FM-1 Swap

**Safety:** Lowest. **Not recommended** on Android with the current stack.

**Risks:**

- Writing boot area is **more dangerous** than app-only OTA (brick if interrupted).
- Requires **download mode** + **SCSI/`FB06`/`FD05` protocol** + bundled `.boot` — entirely different from MIDI OTA.
- Android USB host: no privileged SCSI detach, inconsistent `sg` access, no desktop M-Flasher safety workflow (double read, chip CRC32, auto backup file).
- Legal/support: FM-1 Swap would become a bootloader distributor (see §5).
- SMK/FM-1 board mis-identification → wrong `smk37` vs `fm1` image bricks boot.

**What would make (c) as safe as practicable (still worse than M-Flasher):**

- Port or subprocess **m-flasher** logic (Rust `ops.rs` + `jl.rs`) with identical verify/backup rules.
- Mandatory full-flash backup to phone storage; refuse on CRC mismatch.
- Refuse untested flash IDs; refuse damaged chip-key.
- **Desktop-only** first; Android only if USB-OTG SCSI generic access proven on target devices (**unverified**).

**Android feasibility:** **Effectively not possible** without a major new USB subsystem; current app is **USB-MIDI only** for device flashing.

---

## 5. Licensing

| Component | License | Redistribution in FM-1 Swap |
| --- | --- | --- |
| m-bootloader source | MIT | Allowed with copyright + permission notice |
| m-flasher | MIT | Same |
| Bundled `bootloader-fm1.boot` / `bootloader-smk37.boot` in M-Flasher | MIT + see `data/NOTICE.md` | Bundling binaries is **legally permitted** under MIT, butNOTICE may add attribution for embedded assets |

**Recommendation:**

1. Include MIT notices in app **licenses/NOTICE** if shipping binaries or substantial derived code.
2. **Ask Julius Vitkauskas** before bundling m-bootloader binaries or implying official endorsement — courteous and reduces version skew (M-Flasher ≥ 0.9.1 for 3.0, etc.).
3. Prefer **linking** to upstream releases over vendoring `.boot` files in the APK.

---

## 6. SMK-37 Pro / Elite support

| Item | Status |
| --- | --- |
| m-bootloader build | Single `smk37` tag; `smk37-uboot.boot` |
| Keys | SEQ PLAY (menu), SEQ REC (download) |
| M-Flasher board model | `SMK-37 Pro / Elite`; packages for Pro and Elite |
| Testing | Pro: extensive (release notes, SPEC). **Elite: “not tested”** on v3.0 build (release notes). **Unverified** on real Elite hardware in this research |
| FM-1 Swap | SMK catalogue + same OTA stack; boot area skip same as FM-1 (`BOOT_AREA_LENGTH`) |

Sources: m-bootloader README; v3.0 release “Not tested” list; `m-flasher/src/boards.rs` (`SMK37`); FM-1 Swap `smk.json`.

---

## 7. Stock firmware vs m-bootloader

### 7.1 Does official V15/V16 overwrite the bootloader?

**Yes**, when the install path writes the **full M-VAVE package boot area** (as M-UPGRADE and M-VAVE’s web updater do). m-bootloader release notes explicitly warn that **official M-VAVE updates and Baud Girl’s installer put the stock bootloader back**.

Reddit OP (Update 1): official **v15 via thefirmwarehub.com** overwrote m-bootloader; restoring **v15 backup via FM-1 Backup & Restore** did **not**; **m-flasher full backup/restore** with bootloader in image **did** restore m-bootloader; **SLOOP** install did **not** overwrite.

### 7.2 FM-1 Swap catalogue — what would overwrite boot?

FM-1 Swap’s flash path **never writes `0x00000–0x3FFF`** (see §3.1). Therefore **no catalogue entry flashed through FM-1 Swap alone** replaces the bootloader.

| Entry class | Overwrites boot via FM-1 Swap? | Overwrites boot if user uses M-UPGRADE / full-package tool? |
| --- | --- | --- |
| **`mvave-official`** (`FM-1_015`, bundled V15) | **No** | **Yes** (official package contains stock boot area) |
| **SMK `mvave-smk-stock-v016`** (`SMK-37 Pro_016`, etc.) | **No** | **Yes** |
| Community `.fwsc` (SLOOP, Felucca, Melodee, …) | **No** | Usually **no** (installers target app area; stand-in boot in package is not written — M-Flasher `check_boot_area` / Felucca builder behaviour) |

**FM-1_016:** Not currently in FM-1 Swap FM-1 catalogue snapshot (only **V15** under `mvave-official`). If added later, same rule applies: **Swap = no boot write**; **official updater = boot write**.

**User-visible recommendation:** After any **official M-VAVE** update outside FM-1 Swap, **reinstall m-bootloader** with M-Flasher.

---

## 8. Planned auto-backup-before-flash

FM-1 Swap already backs up **editor/librarian payloads** (Felucca, SLOOP, Baud Girl, etc.) where supported — see `docs/index.html` §Backups and `EditorBackup.kt`. That is **firmware userdata over MIDI**, not a **full 1 MiB flash dump**.

**Alignment with m-bootloader / M-Flasher:**

| Mechanism | Touches boot area? |
| --- | --- |
| FM-1 Swap pre-flash editor backup | **No** — SysEx object transfer only |
| FM-1 Swap firmware write | **No** — `applicationRange` from `0x4000` |
| M-Flasher full backup | **Yes** — includes boot; JSON metadata records bootloader string |
| Reddit / FM-1 Backup & Restore (other app) | **No** boot touch (per Reddit; **unverified** by this agent) |

A future **auto-backup-before-flash** feature in FM-1 Swap, if it remains **OTA/editor-based**, would **still not touch or snapshot the bootloader**, same as today’s writes. Users who want a **bootloader-inclusive rollback** need **M-Flasher full backup** (or equivalent full image).

**Product copy suggestion:** When prompting backup before flash, add one line: “This saves firmware settings/patches, **not** the bootloader; use M-Flasher on a PC for a full flash backup including m-bootloader.”

---

## Recommendation

**Adopt option (b): educate and guide, link to M-Flasher; do not install m-bootloader from the Android app.**

Rationale:

1. FM-1 Swap **already preserves** m-bootloader during flashes (app-only writes) — a major user benefit worth highlighting.
2. **Cannot reliably detect** m-bootloader on a running unit over current USB-MIDI.
3. Bootloader install belongs on **desktop M-Flasher** (safety, verification, download mode).
4. MIT allows linking and notices; **bundling** is optional and should follow author coordination.

### Rough implementation plan (option b)

1. **SETUP / safety screen** — Short “m-bootloader” card: what it fixes (REC → download mode), link to M-Flasher install guide and m-bootloader releases; cite Reddit thread optionally.
2. **Before first community flash** — One-time modal: recommend m-bootloader on PC first; explain FM-1 Swap does not install or detect it.
3. **Official firmware entries** — For `mvave-official` and `mvave-smk-stock-v016`, warn that **M-VAVE’s own updater** (not FM-1 Swap) restores stock bootloader; after using M-UPGRADE, reinstall m-bootloader.
4. **Bricked / recovery section** (existing copy in `Catalogue.kt` / docs) — Add bullet: with m-bootloader, hold **REC** (FM-1) and use M-Flasher; without it, OCT−/USB recovery depends on firmware; link jl-uboot-tool / Transporter as today.
5. **Optional preference** — “I use m-bootloader” (local only) to suppress repeated prompts; no false “detected” state.
6. **Licenses** — If only linking: no binary bundle; optional `NOTICE` entry pointing to upstream MIT.
7. **QA** — Manual matrix on FM-1 with m-bootloader: flash SLOOP via Swap → REC still enters download mode (**unverified** in CI here).

**Out of scope for FM-1 Swap:** Porting M-Flasher (`jl.rs`/`scsi.rs`) to Android; vendoring `*.boot` without maintainer agreement.

---

## Appendix: FM-1 Swap vs M-Flasher (quick reference)

| | FM-1 Swap | M-Flasher |
| --- | --- | --- |
| Transport | USB-MIDI SysEx | USB download mode + SCSI |
| Flash region | `0x4000` … (app) | Full flash or boot-only or app from `.fwsc` |
| Bootloader install | No | Yes (`plan_bootloader`) |
| Detect m-bootloader | No | Yes (after full read) |
| Pre-write backup | Editor data (when supported) | Full 1 MiB + `.json` |

---

*End of research document.*