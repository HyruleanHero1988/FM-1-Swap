# m-bootloader and M-Flasher — research for FM-1 Swap

**Status:** Research only (no product code changes in this document).  
**Date:** 2026-12-02 (updated: owner direction — implement feasible brick protection on-device)  
**Author:** Cursor Cloud Agent (FM-1 Swap repo)

## Purpose of this document

FM-1 Swap will add **on-phone brick protection** aligned with what M-Flasher already does on desktop: **full-chip backup**, **m-bootloader detection**, and **guarded m-bootloader install**, wherever Android USB host allows. This report is the **build plan and safety spec** for that work—not a recommendation to defer it to PC tools.

**Product goals (in order):**

1. **Full 1 MiB flash backup** (includes boot area), with M-Flasher-compatible integrity checks where possible.
2. **Reliable bootloader identification** (`stock` vs `m-bootloader` + version), using the same flash parse rules as M-Flasher.
3. **Guarded m-bootloader install** (boot area only), only after backups and validation pass.

OTA **firmware flashing stays on USB-MIDI** (`FM1Updater`); **download-mode work uses USB host** (mass-storage Bulk-Only Transport + JieLi vendor commands). The app is not limited to MIDI-only for brick protection.

## Primary sources

| Resource | URL |
| --- | --- |
| m-bootloader (source, SPEC, releases) | https://github.com/jvitkauskas/m-bootloader |
| m-bootloader specification | https://github.com/jvitkauskas/m-bootloader/blob/main/docs/SPEC.md |
| m-flasher (desktop installer) | https://github.com/jvitkauskas/m-flasher |
| M-Flasher user guide (web) | https://jvitkauskas.github.io/m-apps/flasher/guide/ |
| M-Flasher safety rules | https://github.com/jvitkauskas/m-flasher/blob/main/docs/safety.md |
| jl-uboot-tool (related protocol, Python) | https://github.com/kagaimiq/jl-uboot-tool |
| Community background (Reddit) | https://www.reddit.com/r/MVaveFM1/comments/1xobcui/why_you_should_install_mbootloader_before/ |

Both m-bootloader and m-flasher are MIT-licensed (copyright Julius Vitkauskas, 2026). See [Licensing](#9-licensing).

---

## Safety requirements (normative for implementation)

These mirror M-Flasher’s `docs/safety.md` and `src/ops.rs`. **Do not ship** download-mode write paths unless every **MUST** below is implemented. Treat them as acceptance criteria, not nice-to-haves.

### Before any write (including bootloader install)

| ID | Requirement | M-Flasher source |
| --- | --- | --- |
| **S1** | Read the **entire** 1 MiB flash (`FLASH_SIZE = 0x100000`) before planning a write. | `Session::open` (`ops.rs`) |
| **S2** | **Second full read**; refuse if images differ or (when available) chip **CRC32** (`FC41`) does not match host CRC32. | `ops.rs` ~163–198; `jl.rs` `CRC32` |
| **S3** | **Identify model** from flash (bootloader tag, layout, flash JEDEC ID); refuse cross-model `.boot` / package. | `boards.rs` `Analysis::model`; `plan_bootloader` |
| **S4** | For bootloader install: **`bankcb_check`**, board tag match, **`build_short_boot_area`** / chip-key record intact; refuse damaged key. | `formats.rs`, `plan_bootloader` |
| **S5** | Warn on flash JEDEC IDs **not** in M-Flasher’s tested set (`flash_tested`). | `boards.rs` `flash_tested`; `plan_bootloader` warnings |
| **S6** | **Persist a full backup** to phone storage (1 MiB `.bin` + sidecar `.json` metadata) **before the first erase** in a session; include SHA-256. | `Session::save_backup`, `check_backup_file` |
| **S7** | User must **confirm** the planned sector list (boot-only for m-bootloader: **4 sectors**, 16 KiB at `0x00000–0x03FFF`). | `Plan::describe`, UI review step |

### During write

| ID | Requirement | M-Flasher source |
| --- | --- | --- |
| **S8** | Touch **only** allowed ranges (bootloader install: `(0, BOOT_AREA)` only). | `plan_bootloader` `allowed` |
| **S9** | Erase/program **4 KiB sectors** individually; skip `0xFF`-only program chunks where safe. | `Session::apply` `runs()` |
| **S10** | After each programmed span: **verify** via on-chip CRC32 for that range **or** full read-back; **one retry**; then **abort** with “do not power off” if still bad. | `Session::apply` loop |
| **S11** | **Foreground** operation with **wake lock**; block or warn on low battery; discourage USB hubs / charge-only cables in copy. | *Policy (desktop); required on phone* |

### After write

| ID | Requirement | M-Flasher source |
| --- | --- | --- |
| **S12** | Re-read boot area (or full flash) and re-run **`bootloader_identity`**; show result before releasing user. | `Analysis::boot` |
| **S13** | Instruct user to **power-cycle**; optional `restart` ROM snippet only when transport still active (**unverified** on Android lifecycle). | `jl.rs` `RESTART` |

### Phone-specific mitigations (required in UX + engineering)

| Risk | Mitigation |
| --- | --- |
| App backgrounded / screen off | Foreground service + `WAKE_LOCK`; pause or cancel on `onStop` without user ack |
| USB unplug / cable wiggle | S6 backup on disk first; S10 detect transport errors; resume only from backup + download mode |
| Low battery | Refuse writes below threshold (e.g. 20% + charging recommended) |
| User powers off mid-boot-write | Copy M-Flasher: explicit **“do not switch off”** during S9–S10; REC → download mode may still work with m-bootloader stage 0 (**unverified** for partial boot write) |
| Wrong disk / wrong device | Match **VID `0x4C4A` PID `0x8057`** + INQUIRY `WL82` / `UBOOT1.00` only |

---

## 1. How m-bootloader works

### 1.1 Role and flash layout

The JieLi AC791N (WL82) mask **ROM** always provides USB download mode (`WL80UBOOT` / VID:PID `4C4A:8057`). What m-bootloader replaces is the **second-stage bootloader** in SPI flash: the **first 16 KiB** (“boot area”), separate from the **application (firmware) region** starting at **0x04000**.

```text
0x00000  boot area, 16 KiB: flash header, file table, uboot.boot @ 0xA0, isd_config.ini, …
0x04000  app area: encrypted app.bin, region descriptors (VM, BTIF, USR, …)
…        firmware-dependent data regions
0xFF000  key_mac (Bluetooth MAC, efuse page)
```

Sources: m-flasher `src/formats.rs` (module doc, lines 5–17); m-bootloader SPEC §5.2.

### 1.2 Recovery menu and forced download mode

| Device | Recovery menu | Forced USB download mode |
| --- | --- | --- |
| FM-1 | **PLAY** | **REC** |
| SMK-37 Pro / Elite | **SEQ PLAY** | **SEQ REC** |

Stock / running firmware: SysEx **`F0 22 24 35 7D F7`** (FM-1 Swap `FM1Message.UPGRADE_COMMAND`; M-Flasher `midi.rs` `SOFT_KEY`) requests ROM download mode without keys. Dead firmware: keys (m-bootloader) or hardware USB_KEY (SPEC §4.3).

### 1.3 Versions (install assets)

Current line **v3.0**; bundled in M-Flasher as `data/bootloader-fm1.boot` / `bootloader-smk37.boot`. Require **m-bootloader ≥ 1.4** behaviour for FM-1 016 configs; pin loader version with M-Flasher ≥ 0.9.1.

**Unverified on hardware in this research:** SMK-37 Elite (v3.0 release notes); UC25HQ80 (`0xB36014`) new FM-1 flash.

---

## 2. M-Flasher protocol reference (desktop)

### 2.1 Session steps (map 1:1 to Kotlin)

| Step | Action | Code |
| --- | --- | --- |
| 1 | Find device INQUIRY → vendor `WL82`, product `UBOOT1.00` | `scsi.rs` `VENDOR`/`PRODUCT`; `Connection::open` (`jl.rs`) |
| 2 | Probe `FC40` identify; refuse if foreign loader online (`FC0A`) | `jl.rs` `start` |
| 3 | Upload `mflr-loader-*.bin` to `0x01C20000` or `0x01C28000` in **512-byte** blocks via `FB06` + `crc_cipher` key `0xFFFFFFFF` | `jl.rs` `upload`, `crc_cipher` |
| 4 | `FB08` jump to loader; confirm `IDENTIFY` (`FC40`) returns `MFLR` | `jump_to_loader` |
| 5 | `READ_KEY` / `FC09` + `ONLINE_DEVICE` / `FC0A` → chip key + JEDEC ID | `Connection::start` |
| 6 | `READ_FLASH` / `FD05` read 1 MiB (chunked; up to 16 KiB per read after setup) | `Flash::read`, `read_io` |
| 7 | Optional `CRC32` / `FC41` over range | `Flash::crc32` |
| 8 | Writes: `FB01` erase sector, `FB04` program; display ops `FC43–45` optional | `Flash::erase`, `program` |

Command framing: **16-byte CDB**, big-endian opcode, padded `0xFF` (`jl.rs` `cdb()`). USB path uses **Bulk-Only Transport** CBW/CSW (`usb.rs`), 10 s timeout.

### 2.2 Detection logic (after read)

Port `stored_bootloader()` → `bankcb_check()` → `bootloader_identity()` for `AC79BLID` at payload `+0x40` (`formats.rs` ~248–258). UI strings from `Analysis::boot` (`boards.rs`).

### 2.3 Bootloader install plan

`plan_bootloader`: only `(0, BOOT_AREA)`; `build_short_boot_area` for m-bootloader ≥ 1.4; **4× 4 KiB sectors** typical (`ops.rs`).

---

## 3. Dual USB architecture in FM-1 Swap

| Mode | USB identity | Stack today | Brick-protection stack |
| --- | --- | --- | --- |
| Normal / OTA | MIDI (class 1, subclass 3) | `UsbMidiTap`, `FM1Updater` | Unchanged |
| Download mode | **VID `0x4C4A` PID `0x8057`**, BOT mass storage | Not implemented | **New:** `UsbManager` + interface claim + BOT/SCSI |

Manifest already declares `android.hardware.usb.host` optional (`AndroidManifest.xml`). Plug-in filter today is **MIDI-only** (`device_filter.xml`); download mode needs a **second meta-data filter** for `vendor-id`/`product-id` or a runtime enumerate.

**Important:** `MainActivity` deliberately **does not open** `UsbDevice` from the attach intent so Android MIDI keeps the port (`MainActivity.kt` `leaveUsbDeviceClosed`). Download-mode flow must **open the device only in a dedicated session** after soft-key re-enumeration, and release the interface before returning to MIDI flashing.

### 3.1 What MIDI cannot do

While firmware runs, **bootloader type is not exposed** via `FM1Identity` or OTA reads at `0xA0` (installer serves staged image only). **Definitive detection requires download-mode full read** (§2.2)—same as M-Flasher.

---

## 4. Android USB Host feasibility

### 4.1 Can Android speak M-Flasher’s protocol?

**Research conclusion: plausibly yes**, by implementing the same path as m-flasher **`usb.rs`** (libusb BOT), not Linux `/dev/sg*` (`scsi.rs`).

| Topic | Assessment |
| --- | --- |
| **Transport** | Android `UsbDeviceConnection.bulkTransfer()` on mass-storage **Bulk IN/OUT** endpoints (interface class **8**). Implement CBW → data → CSW (`usb.rs` `transfer()`). |
| **INQUIRY** | SCSI command `0x12` with 36-byte response (`scsi.rs` `inquiry()`). |
| **Vendor commands** | Vendor-specific CDBs (`FB06`, `FB08`, `FD05`, …)—no `/dev/sg` on Android; BOT is the right layer. |
| **Interface claiming** | Must `claimInterface()` on the bulk MS interface. If kernel `usb-storage` binds first → **`UsbManager` permission** + timely claim; may need **USB device detach** pattern or user disconnect from “USB storage” notification (**unverified** per OEM). `DISCONNECT_CLAIM` ioctl is **not** exposed on public Android API—apps cannot use Linux usbfs the same way libusb does on desktop. |
| **Transfer sizes** | M-Flasher adapts chunk size via `FC14` (`USB_BUFFER_SIZE`), clamped **256–4096** (`jl.rs`). Reads bump to **16384** after loader start. Android `bulkTransfer` max is often **16 KiB–64 KiB** per call (OEM-dependent). **Unverified:** need spike on Pixel + 2–3 vendor phones. |
| **Timeouts** | Desktop **10 s** per command (`usb.rs` `TIMEOUT`). Map to `bulkTransfer` timeout ms; retry policy from `jl.rs` `attempts()` (4 tries, backoff). |
| **RAM loader size** | `mflr-loader-a.bin` / `b.bin` ≈ **6016 / 6020 bytes** → ~12×512 `FB06` uploads (`data/` in m-flasher)—modest on USB 2.0 full-speed FM-1. |
| **Session duration** | Full read ~1.2 s on good USB (M-Flasher `usage.md`); acceptable for foreground service. |
| **Permissions** | `USB_PERMISSION` intent for `4C4A:8057`; no root unlike Linux udev. |

**Blockers to validate in Phase 0 spike (unverified until tested):**

1. OEM lets app **claim** MS interface without permanent kernel lockout.
2. Re-enumeration after soft key is visible to `UsbManager` without replugging.
3. Stable throughput on OTG + USB-C phone + FM-1 data cable (no hub).

No public **Android app** was found that implements M-Flasher’s `MFLR` loader protocol for AC791N (**unverified** gap in ecosystem). jl-uboot-tool is **Python/desktop** only; AC791N listed “unknown” in its README.

### 4.2 libaums / similar

Libraries like **libaums** implement **SCSI over BOT** for **UMS file access**—useful reference for CBW/CSW and `bulkTransfer` patterns—not for JieLi **vendor opcodes**. FM-1 Swap should **not** mount the disk; it should send **pass-through 16-byte CDBs** like `usb.rs`, not READ(10) to LUN.

---

## 5. Entering download mode from the phone

| Path | Stock bootloader | m-bootloader | From app? |
| --- | --- | --- | --- |
| **Soft key SysEx** | Yes, if firmware runs (V15, V16, Felucca, …) | Yes (same ROM path) | **Yes** — send `UPGRADE_COMMAND` / `SOFT_KEY` on first MIDI port (`midi.rs`, `FM1Message.kt`) |
| **Hold REC / SEQ REC** | No | Yes | **No** — user physical action |
| **Recovery menu → Download** | No | Yes (menu item) | **No** without user at keys |
| **Dead firmware** | Often auto ROM mode or USB_KEY | REC → download; corrupt stage 1 may still work via stage 0 | **Partial** — if already in `8057` mode, skip soft key |

**Recommended app flow:**

1. Device connected in **MIDI mode** (existing discovery).
2. User starts “**Chip backup / Bootloader**” → app sends **soft key** (`MidiUnit::soft_key` semantics).
3. Wait **3–15 s** for detach + **VID/PID `4C4A:8057`** attach (`usage.md` timing).
4. Request USB permission; open BOT session; run §2.1.
5. On exit, user power-cycles for normal MIDI again (or `restart` if still in download mode — **unverified** on Android).

If soft key fails (firmware does not implement it), show instructions for **REC at power-on** and detect download mode when user reconnects.

---

## 6. Capabilities once download mode works

Ranked by **value / risk** for FM-1 Swap:

### (a) Full-chip backup + detection — **Phase 1 (read-only)**

| Aspect | Detail |
| --- | --- |
| **Delivers** | 1 MiB `.bin` + `.json` (model, bootloader string, flash ID, sha256, tool version); **S1–S2, S6**; `bootloader_identity` → UI “stock” vs `m-bootloader X.Y` |
| **Risks** | Mis-identified USB device (mitigate S3 + VID/PID); read corruption (mitigate S2); storage quota ~1 MiB per backup |
| **Phone mitigations** | Foreground only; wake lock; verify double read; offer export/share |

**Feasibility:** High **if** Phase 0 OTG spike passes.

### (b) Guarded m-bootloader install — **Phase 2 (write)**

| Aspect | Detail |
| --- | --- |
| **Delivers** | Install bundled `bootloader-fm1.boot` / `smk37` matching identified model; **S4–S10, S12** |
| **Risks** | Boot area brick on interrupted write (§2.5); wrong board binary; older m-bootloader vs 016 `BAD CONFIG` (warn per `plan_bootloader`) |
| **Phone mitigations** | Mandatory prior full backup (S6); sector verify + retry (S10); charging + cable copy; **no write** without explicit typed confirm |

**Feasibility:** Medium — same protocol as desktop, stricter UX required.

### (c) Full restore from backup — **Phase 3 (optional)**

M-Flasher `plan_restore` with `keep_bootloader` option. Higher product complexity; factory calibration rules for cross-unit restore (`ops.rs`). Defer until (a)(b) stable.

### (d) Firmware install via download mode — **Out of scope for v1**

FM-1 Swap already flashes via MIDI without touching boot; duplicating `plan_firmware` in download mode adds little for m-bootloader goals.

---

## 7. Kotlin / protocol port estimate

| Component | Source | Port notes |
| --- | --- | --- |
| BOT + SCSI execute | `usb.rs` | ~350 LOC; Android `UsbDeviceConnection` |
| JieLi session | `jl.rs` | ~400 LOC core (`upload`, `jump`, `read`, `erase`, `program`, retries) |
| Flash formats | `formats.rs` | **~800 LOC** — ENC, boot table, `bootloader_identity`, `build_short_boot_area`, CRCs; highest bug risk |
| Ops / safety | `ops.rs` | Plan/apply/session ~500 LOC; mirror **Safety requirements** |
| Bundled loader blobs | `data/mflr-loader-*.bin` | Ship in APK assets (MIT); version pin with m-flasher release |

**Licensing:** MIT allows port + redistribution; include copyright; read `data/NOTICE.md` for blob attribution; **notify Julius Vitkauskas** before shipping bundled m-bootloader binaries (courtesy + version sync).

**Alternatives:**

- **JNI + Rust** static lib linking m-flasher crates (single source of truth; heavier build).
- **Pure Kotlin** in `fm1kit` module (fits existing `Fm1Updater` test patterns).

**Effort (rough, unverified):** Phase 0 spike 3–5 days; Phase 1 protocol + formats port 2–3 weeks; Phase 2 install + UI 1–2 weeks; device QA matrix ongoing.

**Existing Java/Kotlin JieLi Android implementations:** None identified for **WL82 / MFLR** vendor commands (**unverified**).

---

## 8. Stock firmware vs m-bootloader (product copy)

- **FM-1 Swap MIDI flash** never writes `0x00000–0x3FFF` (`FirmwareContainer.applicationRange`).
- **Official M-VAVE** packages via M-UPGRADE / web installers **do** replace boot area—user must reinstall m-bootloader afterward.
- Catalogue: `mvave-official` (FM-1_015), SMK `mvave-smk-stock-v016` — warn in brick-protection UI and before any **non-Swap** official update.

---

## 9. Licensing

MIT for m-bootloader, m-flasher, and ported logic. Ship **NOTICE** for embedded `.boot` and `mflr-loader` blobs. Coordinate with upstream on pinned **m-bootloader 3.x** and M-Flasher loader **1.3** (bundled in desktop) vs **1.4** in m-bootloader repo.

---

## 10. SMK-37 Pro / Elite

Same `smk37` boot image; SEQ PLAY / SEQ REC. Elite **less tested** upstream (v3.0 release). FM-1 Swap should **gate Elite writes** behind extra warning until hardware QA exists (**unverified**).

---

## 11. Interaction with editor auto-backup-before-flash

Editor backups (Felucca/SLOOP/Baud Girl SysEx) **do not** include bootloader. After Phase 1, prompt users: “**Chip backup** (1 MiB) includes bootloader; editor backup does not.” Optional: require chip backup once before first catalogue flash (**product decision**).

---

## 12. Phased implementation plan

### Phase 0 — OTG protocol spike (no user-facing release)

- [ ] Soft key from existing MIDI stack → detect `4C4A:8057`.
- [ ] INQUIRY + upload loader + read **0x100000** on **≥3 phones** (Pixel, Samsung, one budget).
- [ ] Document `bulkTransfer` sizes, claim failures, re-enumeration timing.
- **Exit criterion:** Double read bit-identical + CRC32 match when loader supports it.

### Phase 1 — Ship read-only brick protection

- [ ] New `fm1kit` module (e.g. `JlDownloadSession`): S1, S2, S6 for backup; parse → `BootKind` + version string.
- [ ] UI: **Chip backup**, **Bootloader status**, export backup; link to m-flasher for desktop parity.
- [ ] Foreground service + wake lock + battery gate (S11).
- [ ] Unit tests: `formats` vectors from m-flasher `formats.rs` `mod tests`.
- **Exit criterion:** All **S1–S2, S6**; detection matches M-Flasher on captured fixture dumps (**unverified** until golden files checked in).

### Phase 2 — Guarded m-bootloader install

- [ ] Download pinned `.boot` from assets; `plan_bootloader` equivalent in Kotlin.
- [ ] UI: review 4 sectors, warnings for untested flash / 016 config.
- [ ] Implement S8–S12; hard abort on verify failure.
- [ ] Require existing chip backup **<24 h** or fresh backup in same session.
- **Exit criterion:** Install 3.0 on test FM-1; REC enters download mode; MIDI flash still works; FM-1 Swap detection matches.

### Phase 3 — Hardening and SMK

- [ ] SMK-37 Pro paths; Elite only after hardware pass.
- [ ] Optional restore with `keep_bootloader` default true.
- [ ] Integrate status into SETUP (“Bootloader: m-bootloader 3.0” / “stock” / “unknown — run chip backup”).

### Real-device test matrix (minimum)

| Case | Expect |
| --- | --- |
| Stock V15, soft key → backup | `stock (M-VAVE)` |
| m-bootloader 3.0, soft key → backup | `m-bootloader 3.0-…` |
| Install m-bootloader from stock | Boot only changes; app firmware intact |
| Interrupt USB during boot write (test jig) | App aborts; user can retry from download mode (**unverified**) |
| FM-1 Swap MIDI flash after install | Still skips boot area |
| New flash `0xB36014` | Warning + read works (**unverified**) |

---

## Appendix A: FM-1 Swap vs targets

| Capability | Today (MIDI) | Target (USB host) |
| --- | --- | --- |
| Firmware flash | Yes | No change |
| Full 1 MiB backup | No | **Phase 1** |
| Bootloader detect | No | **Phase 1** |
| m-bootloader install | No | **Phase 2** |
| Safety parity with M-Flasher | Partial (app-only writes) | **S1–S13** on download path |

## Appendix B: Soft key bytes

M-Flasher `midi.rs`: `[0xF0, 0x22, 0x24, 0x35, 0x7D, 0xF7]` — identical to `FM1Message.UPGRADE_COMMAND` in `FM1Message.kt`.

---

*End of research document.*