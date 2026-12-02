package com.fmswitch.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.fmswitch.catalogue.DeviceUiMode
import com.fmswitch.fm1kit.DeviceFamilyKind
import com.fmswitch.fm1kit.mightHaveEditorBackup
import com.fmswitch.fm1kit.supportsBaudGirlBackup
import com.fmswitch.model.BackupOffer
import com.fmswitch.model.AppViewModel
import com.fmswitch.model.FlashImageBackup
import com.fmswitch.fm1kit.wl82.FlashImageBackupNaming
import com.fmswitch.model.BackupRestore
import com.fmswitch.model.FlashProbe
import com.fmswitch.model.StoredFirmware
import com.fmswitch.model.lastInstalledMarker
import com.fmswitch.model.flashCanProceed
import com.fmswitch.model.riskWarning
import com.fmswitch.theme.LocalPhosphor
import com.fmswitch.theme.MonoText
import com.fmswitch.theme.NoteText
import com.fmswitch.theme.PixelBox
import com.fmswitch.theme.PixelButton
import com.fmswitch.theme.PixelPanel
import com.fmswitch.theme.PixelProgressBar
import com.fmswitch.theme.PixelTag
import com.fmswitch.theme.PixelToggle
import com.fmswitch.theme.ScreenHeader
import com.fmswitch.theme.formattedBytes
import com.fmswitch.theme.monoText
import com.fmswitch.theme.pixelText

@Composable
fun LibraryScreen(model: AppViewModel) {
    val theme = LocalPhosphor.current
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    var confirmingClear by remember { mutableStateOf(false) }
    var flashing by remember { mutableStateOf<StoredFirmware?>(null) }
    var renamingFlashBackup by remember { mutableStateOf<FlashImageBackup?>(null) }
    var deletingFlashBackup by remember { mutableStateOf<FlashImageBackup?>(null) }
    @Suppress("UNUSED_EXPRESSION")
    model.libraryTick
    @Suppress("UNUSED_EXPRESSION")
    model.backupTick
    @Suppress("UNUSED_EXPRESSION")
    model.flashImageBackupTick
    @Suppress("UNUSED_EXPRESSION")
    model.historyTick
    @Suppress("UNUSED_EXPRESSION")
    model.listTick
    BackHandler(enabled = confirmingClear) { confirmingClear = false }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@rememberLauncherForActivityResult
        val name = uri.lastPathSegment?.substringAfterLast('/')?.removeSuffix(".fwsc") ?: "Imported"
        model.importFirmware(bytes, name).fold(
            onSuccess = { item ->
                message = if (item.source == "official") {
                    "Official firmware verified and saved."
                } else {
                    "Saved ${item.name} (${item.product}). It isn't in the list, so check where it came from."
                }
            },
            onFailure = { message = it.message },
        )
    }
    val smk = model.savedFilterFamily == DeviceFamilyKind.SMK37
    val saved = model.savedItemsForCurrentFamily()
    val connected = model.identity != null
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenHeader(if (smk) "SAVED · SMK" else "SAVED") {
            PixelButton("IMPORT", compact = true) {
                picker.launch(arrayOf("*/*"))
            }
        }
        if (!connected) {
            PixelPanel(title = "KEYBOARD MODE") {
                NoteText("No keyboard connected. Pick FM-1 or SMK-37 to browse that family's saved packages (same as SETUP).")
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
        } else {
            NoteText(
                "Showing packages for the connected ${model.savedFilterFamily.productLabel}.",
            )
        }
        NoteText(
            when {
                smk ->
                    "FLASH writes a connected SMK-37. These stay on the phone. Import a .fwsc or SAVE one from FIRMWARE."
                model.tryEmulatorEnabled ->
                    "TRY plays one on the virtual FM-1. FLASH writes it to a connected FM-1. These stay on the phone. Clearing them keeps the bundled V15."
                else ->
                    "FLASH writes it to a connected FM-1. These stay on the phone. Clearing them keeps the bundled V15."
            },
        )
        message?.let { MonoText(it, size = 14) }
        if (saved.isEmpty()) {
            MonoText(
                if (smk) {
                    "No SMK-37 packages saved yet. Open FIRMWARE for stock V016 / community builds, or IMPORT a .fwsc."
                } else {
                    "No FM-1 packages in this list. Switch KEYBOARD MODE, or IMPORT a .fwsc."
                },
                size = 14,
                dim = true,
            )
        }
        saved.forEach { item ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(theme.surface)
                    .padding(12.dp),
            ) {
                Row {
                    BasicText(item.name.uppercase(), style = pixelText(13.sp, bold = true, color = theme.bright), modifier = Modifier.weight(1f))
                    when (item.source) {
                        "official" -> PixelTag("OFFICIAL")
                        "imported" -> PixelTag("IMPORT", inverted = false)
                        else -> PixelTag("SAVED")
                    }
                }
                MonoText("${item.version}  ·  ${item.product}  ·  ${formattedBytes(item.size)}", size = 13, dim = true)
                model.history.lastFor(item)?.let { installed ->
                    MonoText(lastInstalledMarker(installed, item.version), size = 13)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (model.tryEmulatorEnabled) {
                        PixelButton("TRY", compact = true, prominent = true) { model.trySaved(item) }
                    }
                    PixelButton("FLASH", compact = true, prominent = true) { flashing = item }
                    if (item.source != "official") {
                        PixelButton("REMOVE", compact = true) { model.remove(item) }
                    }
                }
            }
        }
        if (model.flashImageBackups.items.isNotEmpty()) {
            var exportFlashTarget by remember { mutableStateOf<com.fmswitch.model.FlashImageBackup?>(null) }
            val exportFlash = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
                val target = exportFlashTarget ?: return@rememberLauncherForActivityResult
                exportFlashTarget = null
                if (uri == null) return@rememberLauncherForActivityResult
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    model.exportFlashImageBackup(target, out)
                    message = "Exported full flash snapshot."
                }
            }
            PixelPanel(title = "FULL FLASH BACKUPS") {
                NoteText(
                    "Complete 1 MiB snapshots read in recovery before each flash. Restore never writes the first 16 KiB (bootloader).",
                )
                model.flashImageBackups.items.forEach { entry ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(theme.surface)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText(
                                if (entry.favorite) "★  " else "",
                                style = pixelText(14.sp, bold = true, color = theme.bright),
                            )
                            BasicText(entry.displayTitle.uppercase(), style = pixelText(12.sp, bold = true, color = theme.bright))
                        }
                        MonoText("${entry.platformKind.label}  ·  ${entry.sha256.take(12)}…", size = 12, dim = true)
                        entry.bootloaderSummary?.let { MonoText(it, size = 12, dim = true) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PixelButton(
                                if (entry.favorite) "STARRED" else "STAR",
                                compact = true,
                                prominent = entry.favorite,
                            ) { model.toggleFlashBackupFavorite(entry) }
                            PixelButton("RENAME", compact = true) { renamingFlashBackup = entry }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PixelButton("RESTORE", compact = true, prominent = true, enabled = connected && !model.isWriting) {
                                model.restoreFlashImageBackup(entry)
                            }
                            PixelButton("EXPORT", compact = true) {
                                exportFlashTarget = entry
                                exportFlash.launch("fm1-flash-${entry.createdAt}.zip")
                            }
                            PixelButton("REMOVE", compact = true) {
                                if (entry.favorite) deletingFlashBackup = entry else model.removeFlashImageBackup(entry)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        if (model.backups.items.isNotEmpty()) {
            PixelPanel(title = "PRESET BACKUPS") {
                NoteText("Presets, patterns, or editor data saved before a flash when the firmware allows it.")
                model.backups.items.forEach { backup ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(theme.surface)
                            .padding(10.dp),
                    ) {
                        BasicText(backup.title.uppercase(), style = pixelText(12.sp, bold = true, color = theme.bright))
                        MonoText(backup.summary, size = 13, dim = true)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (backup.presetsFile != null || backup.archiveFile != null) {
                                PixelButton("RESTORE", compact = true, prominent = true, enabled = !model.isWriting) {
                                    model.restoreBackup(backup, presets = true, patterns = true)
                                }
                            }
                            PixelButton("REMOVE", compact = true) { model.removeBackup(backup) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        PixelPanel(title = "ON THIS PHONE") {
            MonoText(
                "${saved.size} shown  ·  ${model.library.items.size} total  ·  ${formattedBytes(model.library.items.sumOf { it.size })}",
                size = 14,
            )
            PixelButton("CLEAR SAVED FIRMWARES") { confirmingClear = true }
            if (confirmingClear) {
                NoteText(
                    if (smk) "This deletes saved packages on this phone (bundled FM-1 V15 is kept)."
                    else "This keeps bundled V15 and deletes the rest.",
                )
                PixelButton("CONFIRM CLEAR", prominent = true) {
                    model.clearLibrary()
                    confirmingClear = false
                }
            }
        }
    }
    if (model.backupRestore !is BackupRestore.Idle) {
        BackupRestoreSheet(model) { model.dismissBackupRestore() }
    }
    flashing?.let { item ->
        val requires = item.catalogueID?.let { model.catalogue.entry(it)?.requiresOfficialFirmware } ?: false
        FlashConfirmSheet(model, item, requires) {
            flashing = null
            if (!model.isWriting) model.scan(force = true)
        }
    }
    renamingFlashBackup?.let { entry ->
        FlashBackupNameDialog(
            entry = entry,
            onDismiss = { renamingFlashBackup = null },
            onSave = { name ->
                model.saveFlashBackupDisplayName(entry, name)
                renamingFlashBackup = null
            },
            mode = FlashBackupNameDialogMode.Rename,
        )
    }
    deletingFlashBackup?.let { entry ->
        FlashBackupDeleteDialog(
            entry = entry,
            onDismiss = { deletingFlashBackup = null },
            onConfirm = {
                model.removeFlashImageBackup(entry)
                deletingFlashBackup = null
            },
        )
    }
}

enum class FlashBackupNameDialogMode { AfterCapture, Rename }

@Composable
fun FlashBackupNameDialog(
    entry: FlashImageBackup,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    mode: FlashBackupNameDialogMode = FlashBackupNameDialogMode.AfterCapture,
) {
    val theme = LocalPhosphor.current
    var text by remember(entry.id) {
        mutableStateOf(
            entry.displayName
                ?: FlashImageBackupNaming.suggestedDisplayName(entry.firmwareIdentity, entry.createdAt),
        )
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .background(theme.background)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenHeader(
                when (mode) {
                    FlashBackupNameDialogMode.AfterCapture -> "NAME THIS BACKUP?"
                    FlashBackupNameDialogMode.Rename -> "RENAME BACKUP"
                },
            )
            NoteText(
                when (mode) {
                    FlashBackupNameDialogMode.AfterCapture ->
                        "Suggested name is kept if you tap SKIP. The flash keeps going in the background."
                    FlashBackupNameDialogMode.Rename ->
                        "This name is stored in metadata only; the flash file on disk is unchanged."
                },
            )
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                textStyle = monoText(14.sp, theme.bright),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(theme.surface)
                    .padding(10.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PixelButton(
                    if (mode == FlashBackupNameDialogMode.AfterCapture) "SKIP" else "CANCEL",
                    modifier = Modifier.weight(1f),
                ) { onDismiss() }
                PixelButton("SAVE", modifier = Modifier.weight(1f), prominent = true) { onSave(text) }
            }
        }
    }
}

@Composable
fun FlashBackupDeleteDialog(
    entry: FlashImageBackup,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val theme = LocalPhosphor.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .background(theme.background)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenHeader("DELETE STARRED?")
            MonoText("Remove \"${entry.displayTitle}\" from this phone?", size = 15)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PixelButton("KEEP", modifier = Modifier.weight(1f)) { onDismiss() }
                PixelButton("DELETE", modifier = Modifier.weight(1f), prominent = true) { onConfirm() }
            }
        }
    }
}

@Composable
fun FlashConfirmSheet(
    model: AppViewModel,
    target: StoredFirmware,
    requiresOfficial: Boolean,
    onDismiss: () -> Unit,
) {
    val theme = LocalPhosphor.current
    val steps = model.plan(target, requiresOfficial)
    var checkedKind by remember { mutableStateOf<com.fmswitch.fm1kit.InstallKind?>(null) }
    var checkError by remember { mutableStateOf<String?>(null) }
    var backedUp by remember { mutableStateOf(false) }
    val missingOfficial = (requiresOfficial || model.settings.alwaysViaOfficial) &&
        target.source != "official" && model.library.official == null
    val stepKey = steps.joinToString("|") { it.sha256.lowercase() }
    androidx.compose.runtime.DisposableEffect(stepKey, model.identity?.text) {
        model.prepareBackupOffer()
        model.beginFlashProbe(steps)
        onDispose {
            model.cancelFlashProbe()
            model.cancelBackupProbe()
        }
    }
    val probe = model.flashProbe
    val failed = (probe as? FlashProbe.Settled)?.failed.orEmpty()
    var understood by remember(failed) { mutableStateOf(false) }
    val backupPending = model.backupOffer is BackupOffer.Checking ||
        (model.backupOffer is BackupOffer.Unknown && model.identity?.mightHaveEditorBackup == true)
    val newChipGate = model.newChipGateFor(steps)
    var newChipUnderstood by remember(newChipGate.bricking) { mutableStateOf(false) }
    val checking = probe is FlashProbe.Idle || probe is FlashProbe.Checking || backupPending
    androidx.compose.runtime.LaunchedEffect(stepKey, model.identity?.text) {
        val first = steps.firstOrNull()
        if (model.identity?.isLoader == true) {
            checkedKind = null
        } else if (first != null) {
            runCatching { model.check(first) }
                .onSuccess { checkedKind = it.kind }
                .onFailure { checkError = it.message }
        }
        model.finishBackupOffer()
    }
    val switching = checkedKind == com.fmswitch.fm1kit.InstallKind.SWITCHING_FIRMWARE
    val sameIdentity = checkedKind == com.fmswitch.fm1kit.InstallKind.SAME_IDENTITY
    val sheetCap = (LocalConfiguration.current.screenHeightDp - 48).dp
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = sheetCap)
                .background(theme.background)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ScreenHeader(
                when {
                    switching -> "SWITCH FIRMWARE?"
                    sameIdentity -> "REINSTALL OR UPDATE?"
                    else -> "FLASH?"
                },
            )
            steps.forEachIndexed { index, step ->
                MonoText("${index + 1}. ${step.name} ${step.version}", size = 17)
            }
            if (!model.isSmkMode) {
                NewChipFlashNotice(newChipGate, newChipUnderstood) { newChipUnderstood = it }
            }
            if (missingOfficial) {
                MonoText("This needs the official firmware first, and none is saved. Add it under SAVED.", size = 14)
            }
            if (model.identity?.isLoader == true) {
                val label = if (model.isSmkMode) "SMK-37" else "FM-1"
                NoteText("The $label is in its update loader, so this finishes that update.")
            } else if (model.settings.transportKind == com.fmswitch.model.TransportKind.USB_MIDI) {
                NoteText(
                    "First, the app restarts the device into recovery and saves a verified 1 MiB flash snapshot on this phone. If that fails, the write stops unless you choose FLASH WITHOUT BACKUP.",
                )
            }
            checkError?.let { MonoText(it, size = 14) }
            val autoBackup = model.identity?.supportsBaudGirlBackup == true || model.backupOffer.auto
            when {
                model.backupOffer is BackupOffer.Checking || backupPending -> MonoText(
                    if (model.isSmkMode) {
                        "Seeing whether this firmware can be backed up from the SMK-37…"
                    } else {
                        "Seeing whether this firmware can be backed up from the FM-1…"
                    },
                    size = 15,
                )
                model.identity?.supportsBaudGirlBackup == true -> NoteText(
                    "Before writing, this saves the 128 presets and 16 patterns, and a copy of the firmware if it is already on this phone.",
                )
                model.backupOffer is BackupOffer.Felucca -> NoteText(
                    "Before writing, this saves the music now playing, the projects, your presets, settings and samples. The FM6 voice bank is included only when this firmware lists it. If you already keep Felucca's own backup, hold onto that too.",
                )
                model.backupOffer is BackupOffer.Sloop -> NoteText(
                    "Before writing, this saves the projects, presets, FM6 bank, samples and settings.",
                )
                switching -> {
                    MonoText(
                        "This firmware has no backup this app can take. Switching can erase its projects and samples. Back them up in its own editor first.",
                        size = 14,
                    )
                    com.fmswitch.theme.PixelToggle("I'VE BACKED UP", backedUp) { backedUp = it }
                }
            }
            NoteText("Takes a minute or two per step. Stay in the app until it finishes.")
            when (probe) {
                FlashProbe.Idle, is FlashProbe.Checking -> {
                    MonoText(
                        if (probe is FlashProbe.Checking) "Checking whether ${probe.name} starts…"
                        else "Checking whether this firmware starts…",
                        size = 15,
                    )
                    PixelProgressBar(null)
                    NoteText("SKIP CHECK writes without waiting for this.")
                    PixelButton("SKIP CHECK") { model.skipFlashProbe(steps) }
                }
                is FlashProbe.Settled -> {
                    probe.note?.let { MonoText(it, size = 14) }
                    if (probe.failed.isNotEmpty()) {
                        RiskNotice(probe.failed, understood) { understood = it }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PixelButton("CANCEL", modifier = Modifier.weight(1f), onClick = onDismiss)
                PixelButton(
                    when {
                        checking -> "CHECKING"
                        failed.isNotEmpty() -> "CONTINUE"
                        switching -> "SWITCH"
                        sameIdentity -> "INSTALL"
                        else -> "START"
                    },
                    modifier = Modifier.weight(1f),
                    prominent = true,
                    enabled = flashCanProceed(
                        checking = checking,
                        risky = failed.isNotEmpty(),
                        understood = understood,
                        missingOfficial = missingOfficial,
                        switching = switching,
                        backedUp = backedUp,
                        autoBackup = autoBackup,
                        backupPending = backupPending,
                        newChipRisk = newChipGate.needsAcknowledgement,
                        newChipUnderstood = newChipUnderstood,
                    ),
                ) {
                    model.flash(
                        steps,
                        confirmsSwitchingFirmware = switching && (backedUp || autoBackup),
                        confirmsSameIdentity = sameIdentity,
                        acknowledgesNewChipRisk = newChipUnderstood,
                    )
                    onDismiss()
                }
            }
        }
    }
}

@Composable
private fun RiskNotice(names: List<String>, understood: Boolean, onUnderstood: (Boolean) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(RiskWash, PixelBox())
            .border(3.dp, RiskRed, PixelBox())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BasicText("RISK", style = pixelText(34.sp, bold = true, color = RiskRed))
        BasicText(riskWarning(names), style = monoText(17.sp, RiskRed))
        PixelToggle("I UNDERSTAND", understood, onUnderstood)
    }
}

private val RiskRed = Color(0xFFFF3B30)
private val RiskWash = Color(0xFF3A0C0C)

@Composable
fun BackupRestoreSheet(model: AppViewModel, onDismiss: () -> Unit) {
    val theme = LocalPhosphor.current
    Dialog(
        onDismissRequest = {
            if (!model.backupRestore.isRunning) {
                model.dismissBackupRestore()
                onDismiss()
            }
        },
    ) {
        Column(
            Modifier
                .background(theme.background)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ScreenHeader("RESTORE BACKUP")
            when (val state = model.backupRestore) {
                BackupRestore.Idle -> MonoText("Nothing to restore.", size = 14)
                is BackupRestore.Writing -> {
                    MonoText("Writing ${state.label.lowercase()} back to the FM-1…", size = 15)
                    PixelProgressBar(state.fraction.toFloat())
                    NoteText("Keep the cable connected, and stop playback on the FM-1. A restore replaces what it is holding.")
                }
                BackupRestore.Succeeded ->                 MonoText(
                    "The FM-1 now holds that backup.",
                    size = 15,
                )
                is BackupRestore.Failed -> MonoText(state.message, size = 15)
            }
            if (!model.backupRestore.isRunning) {
                PixelButton("CLOSE", prominent = true) {
                    model.dismissBackupRestore()
                    onDismiss()
                }
            }
        }
    }
}
