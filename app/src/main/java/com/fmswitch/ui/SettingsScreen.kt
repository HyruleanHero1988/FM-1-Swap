package com.fmswitch.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fmswitch.BuildConfig
import com.fmswitch.catalogue.DeviceUiMode
import com.fmswitch.catalogue.SafetyNotice
import com.fmswitch.fm1kit.DeviceFamilyKind
import com.fmswitch.model.Appearance
import com.fmswitch.model.AppIcon
import com.fmswitch.model.AppViewModel
import com.fmswitch.model.TransportKind
import com.fmswitch.model.UnitGeneration
import com.fmswitch.theme.LocalPhosphor
import com.fmswitch.theme.MonoText
import com.fmswitch.theme.NoteText
import com.fmswitch.theme.PhosphorPreset
import com.fmswitch.theme.PixelBox
import com.fmswitch.theme.PixelButton
import com.fmswitch.theme.PixelPanel
import com.fmswitch.theme.PixelToggle
import com.fmswitch.theme.ScreenHeader
import com.fmswitch.theme.pixelText

@Composable
fun SettingsScreen(model: AppViewModel) {
    val theme = LocalPhosphor.current
    val context = LocalContext.current
    val smk = model.setupTargetFamily == DeviceFamilyKind.SMK37
    @Suppress("UNUSED_EXPRESSION")
    model.themeTick
    @Suppress("UNUSED_EXPRESSION")
    model.listTick
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        ScreenHeader("SETUP")
        model.lastBootloaderSummary?.let { summary ->
            PixelPanel(title = "BOOTLOADER (LAST READ)") {
                MonoText(summary, size = 14)
                NoteText("From the most recent 1 MiB snapshot or USB diagnostics read.", size = 13)
            }
        }
        PixelPanel(title = "FULL FLASH BACKUPS") {
            NoteText(
                "Older snapshots beyond the limit are removed automatically. Choose KEEP ALL to never delete. Starred backups are always kept.",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 6, 12, 24, 48).forEach { count ->
                    PixelButton(
                        if (count == 0) "KEEP ALL" else "KEEP $count",
                        compact = true,
                        prominent = model.settings.flashBackupKeepCount == count,
                    ) {
                        model.settings.flashBackupKeepCount = count
                        model.listTick++
                    }
                }
            }
        }
        PixelPanel(title = "SAFETY + RECOVERY") {
            MonoText(SafetyNotice.TEXT, size = 14)
            Spacer(Modifier.height(8.dp))
            MonoText(
                if (smk) {
                    "If the SMK-37 won't start after a flash, reconnect it and resume from SAVED, or install M-VAVE stock V016 from FIRMWARE (OFFICIAL). Some recoveries need a computer and M-UPGRADE from m-vave.com/download."
                } else {
                    SafetyNotice.RECOVERY
                },
                size = 14,
            )
        }
        PixelPanel(title = "KEYBOARD MODE") {
            MonoText(
                "AUTO follows a connected device. Otherwise the firmware list, SAVED list, and flashing target FM-1 or SMK-37 only.",
                size = 14,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DeviceUiMode.entries.forEach { mode ->
                    PixelButton(
                        mode.label,
                        compact = true,
                        prominent = model.settings.deviceUiMode == mode,
                    ) { model.setDeviceUiMode(mode) }
                }
            }
        }
        if (!smk) {
            PixelPanel(title = "WHICH FM-1 DO YOU HAVE?") {
                UnitGenerationHelp()
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UnitGeneration.entries.forEach { unit ->
                        PixelButton(
                            unit.label,
                            compact = true,
                            prominent = model.settings.unitGeneration == unit,
                        ) { model.setUnitGeneration(unit) }
                    }
                }
                NoteText(
                    when (model.settings.unitGeneration) {
                        UnitGeneration.UNSURE -> "Not sure is treated like newer: firmwares known to fail, or not tested, on newer FM-1s show a warning."
                        UnitGeneration.NEWER -> "FIRMWARE opens on SAVES ON NEWER FM-1S, and a firmware known to fail can't be flashed until you accept the risk."
                        UnitGeneration.OLDER -> "The newer-FM-1 warnings are hidden. Only pick this if you know your FM-1 has the first units' chip."
                    },
                )
            }
            PixelPanel(title = "IF IT WON'T START AT ALL") {
                MonoText(SafetyNotice.ROM_RECOVERY, size = 14)
                SafetyNotice.ROM_LINKS.forEach { link ->
                    BasicText(
                        "▸ ${link.label.uppercase()}",
                        style = pixelText(11.sp, bold = true, color = theme.bright),
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .clickable { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url))) },
                    )
                }
            }
        }
        PixelPanel(title = "COLOUR + SCREEN") {
            MonoText("APPEARANCE", size = 14)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Appearance.entries.forEach { mode ->
                    PixelButton(
                        mode.label,
                        compact = true,
                        prominent = model.settings.appearance == mode,
                    ) {
                        model.settings.appearance = mode
                        model.bumpTheme()
                    }
                }
            }
            NoteText("SYSTEM follows the phone. LIGHT puts the phosphor on paper. DARK is the CRT look.")
            Spacer(Modifier.height(8.dp))
            MonoText("APP ICON", size = 14)
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppIcon.entries.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { icon ->
                            AppIconChip(
                                icon = icon,
                                selected = model.settings.appIcon == icon,
                                onClick = { model.setAppIcon(icon) },
                            )
                        }
                    }
                }
            }
            NoteText("The plastic of your FM-1, not the phosphor. Some phones take a moment to change the home-screen picture. A themed icon may flatten it to one colour.")
            Spacer(Modifier.height(8.dp))
            MonoText("COLOUR", size = 14)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PhosphorPreset.entries.forEach { preset ->
                    val selected = model.settings.phosphorHex.equals(preset.hex, true)
                    BasicText(
                        preset.label,
                        style = pixelText(10.sp, bold = true, color = if (selected) theme.background else theme.bright),
                        modifier = Modifier
                            .clickable {
                                model.settings.phosphorHex = preset.hex
                                model.bumpTheme()
                            }
                            .background(if (selected) theme.bright else theme.surface, PixelBox(2.dp))
                            .border(2.dp, theme.bright, PixelBox(2.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            MonoText("GLOW  ${(model.settings.glow * 100).toInt()}%", size = 14)
            Row {
                PixelButton("-", compact = true) {
                    model.settings.glow = (model.settings.glow - 0.05f).coerceIn(0f, 1f)
                    model.bumpTheme()
                }
                PixelButton("+", compact = true) {
                    model.settings.glow = (model.settings.glow + 0.05f).coerceIn(0f, 1f)
                    model.bumpTheme()
                }
            }
            PixelButton("RESET LOOK", compact = true) {
                model.settings.resetLook()
                model.bumpTheme()
            }
            PixelToggle("CRT SCANLINES", model.settings.scanlines) {
                model.settings.scanlines = it
                model.bumpTheme()
            }
            PixelToggle("CRT FLICKER", model.settings.flicker) {
                model.settings.flicker = it
                model.bumpTheme()
            }
            if (!smk) {
                PixelToggle("PHOSPHOR EMULATOR PANEL", model.settings.phosphorPanel) {
                    model.settings.phosphorPanel = it
                    model.bumpTheme()
                }
                NoteText("TRY draws the virtual FM-1 as glowing vector lines in this colour, like a scope's electron beam. Off shows the realistic panel. The firmware's own screen is never changed either way.")
                PixelToggle("CHOOSE EMULATOR CLOCK", model.settings.chooseEmulatorClock) {
                    model.settings.chooseEmulatorClock = it
                    model.bumpTheme()
                }
                NoteText("Off, TRY starts at the same speed as a real FM-1 and steps down on its own (240 → 200 → 160 → 120) if the phone can't keep up. On, TRY offers a fixed 100, 160 or 240, remembered per firmware.")
                PixelToggle("RUN EMULATOR IN BACKGROUND", model.settings.backgroundEmulator) {
                    model.settings.backgroundEmulator = it
                    model.bumpTheme()
                }
                NoteText("Off, TRY stops when you switch away or the screen turns off. On, it keeps sounding until you leave TRY. Leaving TRY always stops it. Turning the phone does not: the panel changes shape and the firmware keeps running.")
                PixelToggle("OPEN TRY FULL SCREEN", model.settings.tryOpensFullScreen) {
                    model.settings.tryOpensFullScreen = it
                    model.bumpTheme()
                }
                NoteText("On, TRY starts with the panel filling the display, as if you had pressed FULL. You can still exit full screen with FULL or system back.")
                PixelToggle("STRETCH TRY PANEL", model.settings.stretchTryPanel) {
                    model.settings.stretchTryPanel = it
                    model.bumpTheme()
                }
                NoteText("On, sideways TRY fills leftover space so keys and buttons get larger. Portrait keeps the FM-1's real proportions. Knobs stay round, and the firmware's screen keeps its square pixels inside the bezel.")
            }
        }
        PixelPanel(title = "CONNECTION") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TransportKind.entries.forEach { kind ->
                    PixelButton(
                        kind.label,
                        compact = true,
                        prominent = model.settings.transportKind == kind,
                    ) {
                        model.settings.transportKind = kind
                        model.configureTransport()
                        model.bumpTheme()
                    }
                }
            }
            NoteText(
                if (smk) {
                    "Plug the SMK-37 straight into the phone if you can. Hubs often hide it. Close other MIDI apps first. Once it answers, leave this app open so the connection doesn't blink on and off."
                } else {
                    "Plug the FM-1 straight into the phone if you can. Hubs often hide it. Close other MIDI apps first. Once it answers, leave this app open so the connection doesn't blink on and off. SIMULATED FM-1 is not a synth. It stands in for an FM-1 so you can try a flash. To hear a firmware, open it on FIRMWARE and press TRY."
                },
            )
            if (model.settings.transportKind == TransportKind.SIMULATED) {
                PixelToggle("START IN USB RECOVERY MODE", model.settings.simulatedRecoveryMode) {
                    model.settings.simulatedRecoveryMode = it
                    model.configureTransport()
                    model.bumpTheme()
                }
                PixelToggle("INTERRUPT THE PRETEND FLASH HALFWAY", model.settings.simulatedCablePull) {
                    model.settings.simulatedCablePull = it
                    model.configureTransport()
                    model.bumpTheme()
                }
                PixelToggle("READ THE WRITE BACK", model.settings.simulatedReadsBackwards) {
                    model.settings.simulatedReadsBackwards = it
                    model.configureTransport()
                    model.bumpTheme()
                }
                PixelToggle("CHECK THE WRITE AFTERWARDS", model.settings.simulatedVerifies) {
                    model.settings.simulatedVerifies = it
                    model.configureTransport()
                    model.bumpTheme()
                }
                PixelButton("RESET THE STAND-IN", enabled = !model.isWriting) { model.configureTransport() }
            }
        }
        PixelPanel(title = "FLASHING") {
            PixelToggle("ALWAYS VIA OFFICIAL FIRMWARE", model.settings.alwaysViaOfficial) {
                model.settings.alwaysViaOfficial = it
                model.bumpTheme()
            }
            PixelToggle("SHOW BETA RELEASES", model.settings.showBeta) {
                model.settings.showBeta = it
                model.bumpTheme()
            }
            PixelToggle("SHOW LISTINGS WITHOUT A PACKAGE", model.settings.showLinksOnly) {
                model.settings.showLinksOnly = it
                model.bumpTheme()
            }
            if (!smk) {
                PixelToggle("SAVE WHAT YOU TRY", model.settings.autoSaveTried) {
                    model.settings.autoSaveTried = it
                    model.bumpTheme()
                }
                NoteText("On, TRY keeps the firmware under SAVED. Off, it does not keep it. A firmware already on the phone is not downloaded again.")
            }
        }
        PixelPanel(title = "BUILD") {
            var buildTaps by remember { mutableIntStateOf(0) }
            MonoText(
                "FM-1 SWAP  ${BuildConfig.VERSION_NAME}",
                size = 14,
                modifier = Modifier.clickable {
                    buildTaps++
                    if (buildTaps >= 7) {
                        buildTaps = 0
                        model.openUsbDiagnostics()
                    }
                },
            )
            BasicText(
                "▸ TIP ON KO-FI",
                style = pixelText(11.sp, bold = true, color = theme.bright),
                modifier = Modifier
                    .padding(top = 8.dp)
                    .clickable {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://ko-fi.com/hyruleanhero1988")),
                        )
                    },
            )
            if (model.appUpdate != null) {
                Spacer(Modifier.height(8.dp))
                AppUpdateNotice(model, inSettings = true)
            }
            Spacer(Modifier.height(8.dp))
            NoteText("When a newer release is out, UPDATE downloads it. Android asks you to confirm.")
            Spacer(Modifier.height(6.dp))
            NoteText("If a new download says App not installed, uninstall this one once, then install the new file. After that, later downloads install over this one.")
        }
        PixelPanel(title = "CREDITS") {
            MonoText("FM-1 Swap for the M-VAVE FM-1. Not affiliated with M-VAVE.", size = 14)
            Spacer(Modifier.height(10.dp))
            MonoText("THE LIST", size = 13, dim = true)
            NoteText("The firmware list is assembled from the FM-1 Firmware Hub by zvenson, Benny Sparra's fm1-editor.com, and RedtailWorks. Each firmware is its author's. A row names them and links their page. Pictures come from that project's own page, from the hub, or from fm1-editor.com. Official V15 is M-VAVE's, Apache-2.0, unmodified from fm1_open.")
            CreditLink("FIRMWARE HUB", "https://thefirmwarehub.com")
            CreditLink("FM1-EDITOR.COM", "https://fm1-editor.com/firmware/")
            CreditLink("REDTAILWORKS", "https://rustypawz.github.io/fm1-HYP1/")
            CreditLink("FM1_OPEN", "https://github.com/m-vave/fm1_open")
            Spacer(Modifier.height(10.dp))
            MonoText("PATCHES", size = 13, dim = true)
            NoteText("Banks 1–4 are the FM-1's own presets, captured by KingParamount and shared as DX7 banks under CC0. The voices come from Yamaha ROM and VRC cartridges and from BlackWinny's Dexed_cart 1.0 collection, as M-VAVE selected and renamed them. Aquanode's banks are CC0, from aquanode-soundscapes.")
            CreditLink("KINGPARAMOUNT", "https://github.com/KingParamount/fm1-factory-presets")
            CreditLink("AQUANODE", "https://github.com/aquanodemusic/aquanode-soundscapes")
            Spacer(Modifier.height(10.dp))
            MonoText("THE APP", size = 13, dim = true)
            NoteText("The idea of swapping FM-1 firmware from a phone started with ocean. The protocol follows FM1Kit (MIT) and the FM-1-RE notes (WTFPL). TRY runs Joakim Eriksson's fm1-emu (MIT), compiled into the app.")
            CreditLink("OCEAN", "https://github.com/ocean/FM-SWITCH")
            CreditLink("FM1KIT", "https://github.com/ocean/FM1Kit")
            CreditLink("FM-1-RE", "https://github.com/AL-255/FM-1-RE")
            CreditLink("FM1-EMU", "https://github.com/joakimeriksson/fm1-emu")
            Spacer(Modifier.height(10.dp))
            MonoText("TYPE", size = 13, dim = true)
            NoteText("Silkscreen is from the Silkscreen Project. Departure Mono is by Helena Zhang. VT323 is by Peter Hull. All three are under the SIL Open Font License.")
            CreditLink("SILKSCREEN", "https://github.com/googlefonts/silkscreen")
            CreditLink("DEPARTURE MONO", "https://helenazhang.com")
            CreditLink("VT323", "https://fonts.google.com/specimen/VT323")
        }
    }
}

@Composable
private fun CreditLink(label: String, url: String) {
    val context = LocalContext.current
    val theme = LocalPhosphor.current
    BasicText(
        "▸ $label",
        style = pixelText(11.sp, bold = true, color = theme.bright),
        modifier = Modifier
            .padding(top = 8.dp)
            .clickable {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            },
    )
}

@Composable
private fun AppIconChip(icon: AppIcon, selected: Boolean, onClick: () -> Unit) {
    val theme = LocalPhosphor.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .size(36.dp)
                .border(2.dp, if (selected) theme.bright else theme.dim, PixelBox(2.dp))
                .padding(4.dp)
                .background(icon.body, PixelBox(1.dp)),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val gap = (1.5.dp).toPx()
                drawRect(
                    Color(0xFF111111),
                    topLeft = Offset(w * 0.10f, h * 0.14f),
                    size = Size(w * 0.30f, h * 0.28f),
                )
                val pad = (w * 0.10f).coerceAtLeast(2f)
                for (row in 0..1) {
                    for (col in 0..3) {
                        drawRect(
                            icon.pad,
                            topLeft = Offset(w * 0.48f + col * (pad + gap), h * 0.14f + row * (pad + gap)),
                            size = Size(pad, pad),
                        )
                    }
                }
                val keyW = w * 0.08f
                val keyH = h * 0.22f
                for (i in 0..6) {
                    drawRect(
                        icon.key,
                        topLeft = Offset(w * 0.10f + i * (keyW + gap), h * 0.62f),
                        size = Size(keyW, keyH),
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        MonoText(icon.alias.uppercase(), size = 9, dim = !selected)
    }
}
