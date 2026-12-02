package com.fmswitch.model

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fmswitch.BuildConfig
import com.fmswitch.catalogue.CatalogueEntry
import com.fmswitch.catalogue.MissingPackage
import com.fmswitch.catalogue.NewChipSupport
import com.fmswitch.catalogue.catalogueListUpdated
import com.fmswitch.catalogue.missingFileAfterRefresh
import com.fmswitch.catalogue.FirmwareKind
import com.fmswitch.catalogue.FirmwareSort
import com.fmswitch.catalogue.SafetyNotice
import com.fmswitch.catalogue.DevicePlatform
import com.fmswitch.catalogue.DeviceUiMode
import com.fmswitch.catalogue.matchesFamily
import com.fmswitch.catalogue.officialCatalogueEntry
import com.fmswitch.catalogue.targetsPlatform
import com.fmswitch.fm1kit.DeviceFamily
import com.fmswitch.fm1kit.DeviceFamilyKind
import com.fmswitch.fm1kit.BaudGirlLibrarian
import com.fmswitch.fm1kit.BaudGirlSnapshot
import com.fmswitch.fm1kit.EditorArchive
import com.fmswitch.fm1kit.EditorBackupKind
import com.fmswitch.fm1kit.EditorLibrarian
import com.fmswitch.fm1kit.mightHaveEditorBackup
import com.fmswitch.fm1kit.ConnectionTone
import com.fmswitch.fm1kit.Dx7Bank
import com.fmswitch.fm1kit.FM1Identity
import com.fmswitch.fm1kit.PatchPlan
import com.fmswitch.fm1kit.planBankSend
import com.fmswitch.fm1kit.planVoiceSend
import com.fmswitch.fm1kit.FM1UpdateError
import com.fmswitch.fm1kit.FM1Updater
import com.fmswitch.fm1kit.MidiNotes
import com.fmswitch.fm1kit.supportsBaudGirlBackup
import com.fmswitch.fm1kit.FoundDevice
import com.fmswitch.fm1kit.InstallCheck
import com.fmswitch.fm1kit.InstallKind
import com.fmswitch.fm1kit.InstallOptions
import com.fmswitch.fm1kit.MidiPortDescriptor
import com.fmswitch.fm1kit.MidiTransport
import com.fmswitch.fm1kit.OpenFirmware
import com.fmswitch.fm1kit.SimulatedFM1
import com.fmswitch.fm1kit.SimulatedOptions
import com.fmswitch.fm1kit.UnavailableTransport
import com.fmswitch.fm1kit.UpdateEvent
import com.fmswitch.fm1kit.isOpen
import com.fmswitch.fm1kit.wl82.FlashBackupCompatibility
import com.fmswitch.fm1kit.wl82.FlashBackupPlatform
import com.fmswitch.fm1kit.wl82.flashBackupCompatibility
import com.fmswitch.fm1kit.wl82.flashBackupPlatformFromIdentity
import com.fmswitch.fm1kit.wl82.FlashRestore
import com.fmswitch.emu.EmulatorClock
import com.fmswitch.emu.Fm1Engine
import com.fmswitch.midi.AndroidMidiTransport
import com.fmswitch.usb.UsbPermissionBroker
import com.fmswitch.usb.Wl82AndroidMidi
import com.fmswitch.usb.Wl82AndroidUsb
import com.fmswitch.fm1kit.wl82.OtaReadinessPolicy
import com.fmswitch.fm1kit.wl82.Wl82ReconnectPolicy
import android.hardware.usb.UsbDevice
import android.os.SystemClock
import kotlinx.coroutines.runBlocking
import com.fmswitch.icon.AppIconApplier
import com.fmswitch.theme.PhosphorTheme
import com.fmswitch.update.AppRelease
import com.fmswitch.update.AppUpdatePhase
import com.fmswitch.update.CHECK_INTERVAL_MS
import com.fmswitch.update.INSTALL_ABORTED
import com.fmswitch.update.MAX_APK_BYTES
import com.fmswitch.update.PREF_CHECKED_AT
import com.fmswitch.update.PREF_DISMISSED_VERSION
import com.fmswitch.update.PREF_INSTALL_STATUS
import com.fmswitch.update.PREF_OFFER_SIZE
import com.fmswitch.update.PREF_OFFER_URL
import com.fmswitch.update.PREF_OFFER_VERSION
import com.fmswitch.update.RELEASES_LATEST
import com.fmswitch.update.UPDATE_DOWNLOAD_FAILED
import com.fmswitch.update.UPDATE_INSTALL_FAILED
import com.fmswitch.update.UPDATE_SIZE_MISMATCH
import com.fmswitch.update.UpdateDownloadException
import com.fmswitch.update.UpdateInstaller
import com.fmswitch.update.fetchUpdateBytes
import com.fmswitch.update.offerUpdate
import com.fmswitch.update.trustedApkUrl
import com.fmswitch.update.appRelease
import android.os.Handler
import android.os.Looper
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

enum class AppTab(val title: String, val glyph: String) {
    DEVICE("DEVICE", "▣"),
    FIRMWARE("FIRMWARE", "≡"),
    PATCHES("PATCHES", "♫"),
    LIBRARY("SAVED", "▼"),
    SETTINGS("SETUP", "◆"),
}

sealed class FlashPhase {
    data object Preparing : FlashPhase()
    data class BackingUp(val done: Int, val total: Int) : FlashPhase()
    data class Staging(val requests: Int) : FlashPhase()
    data object WaitingForLoader : FlashPhase()
    data class Writing(val amount: Double) : FlashPhase()
    data class Verifying(val amount: Double) : FlashPhase()
    data object Rebooting : FlashPhase()
    data class Succeeded(val identity: String) : FlashPhase()
    data class Failed(val message: String, val canResume: Boolean) : FlashPhase()

    val label: String
        get() = when (this) {
            Preparing -> "CONNECTING"
            is BackingUp -> "BACKING UP"
            is Staging -> "CHECKING THE FILE"
            WaitingForLoader -> "RESTARTING"
            is Writing -> "WRITING"
            is Verifying -> "VERIFYING"
            Rebooting -> "REBOOTING"
            is Succeeded -> "DONE"
            is Failed -> "STOPPED"
        }

    val isRunning: Boolean get() = this !is Succeeded && this !is Failed
    val fraction: Float?
        get() = when (this) {
            is BackingUp -> if (total == 0) 0f else done.toFloat() / total
            is Staging -> (requests / 75.0).coerceAtMost(1.0).toFloat()
            is Writing -> amount.toFloat()
            is Verifying -> amount.toFloat()
            is Succeeded -> 1f
            else -> null
        }
}

data class FlashJob(
    val steps: List<StoredFirmware>,
    val confirmsSwitchingFirmware: Boolean = false,
    val confirmsSameIdentity: Boolean = false,
    val index: Int = 0,
    val phase: FlashPhase = FlashPhase.Preparing,
    /** Firmware this step replaces, one entry per step, captured when the flash starts. */
    val fromLabels: List<String> = emptyList(),
    /** User chose to continue after a failed mandatory full-flash snapshot. */
    val skipFlashImageBackup: Boolean = false,
    val flashImageBackupFailed: Boolean = false,
    /** Identity when the flash sequence started (for reusing a recent 1 MiB snapshot on retry). */
    val deviceIdentityAtStart: String? = null,
)

sealed class VoiceRestore {
    data object Idle : VoiceRestore()
    data class Writing(val fraction: Double) : VoiceRestore()
    data object Succeeded : VoiceRestore()
    data class Failed(val message: String) : VoiceRestore()
    val isRunning: Boolean get() = this is Writing
}

sealed class UsbDiagnosticsState {
    data object Hidden : UsbDiagnosticsState()
    data object Open : UsbDiagnosticsState()
    data class Running(val lines: List<String> = emptyList()) : UsbDiagnosticsState()
    data class Finished(val lines: List<String>, val bootloaderSummary: String?) : UsbDiagnosticsState()
    data class Failed(val message: String, val lines: List<String>) : UsbDiagnosticsState()
    val isRunning: Boolean get() = this is Running
}

sealed class BackupRestore {
    data object Idle : BackupRestore()
    data class Writing(val label: String, val fraction: Double) : BackupRestore()
    data object Succeeded : BackupRestore()
    data class Failed(val message: String) : BackupRestore()
    val isRunning: Boolean get() = this is Writing
}

sealed class MidiCheck {
    data object Idle : MidiCheck()
    data class Played(
        val stillAnswering: Boolean,
        val identity: String?,
        val simulated: Boolean,
        val loader: Boolean,
        val notesSent: Int,
    ) : MidiCheck()
    data class Failed(val message: String) : MidiCheck()
}

/** The package TRY hands to the bundled emulator: the same file a flash would write. */
sealed class EmulatorPackage {
    data object Preparing : EmulatorPackage()
    data class Ready(val file: File, val sha256: String) : EmulatorPackage()
    data class Failed(val message: String, val missing: Boolean = false) : EmulatorPackage()
}

/** What a flash can save off the running FM-1 before it writes. */
sealed class BackupOffer {
    data object Unknown : BackupOffer()
    data object Checking : BackupOffer()
    data object BaudGirl : BackupOffer()
    data object Felucca : BackupOffer()
    data object Sloop : BackupOffer()
    data object None : BackupOffer()

    val auto: Boolean
        get() = this is BaudGirl || this is Felucca || this is Sloop
}

/** A silent TRY run before a flash, for every package that has never been tried. */
sealed class FlashProbe {
    data object Idle : FlashProbe()
    data class Checking(val name: String) : FlashProbe()
    data class Settled(val failed: List<String>, val note: String? = null) : FlashProbe()
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("fmswitch", Context.MODE_PRIVATE)
    val settings = AppSettings(prefs)
    val library = FirmwareLibrary(application)
    val catalogue = CatalogueStore(application)
    val history = FlashHistory(prefs)
    val backups = BackupStore(application)
    val flashImageBackups = FlashImageBackupStore(application)
    private val tryLedger = TryLedger(
        initial = decodeTryVerdicts(prefs.getString(TRY_VERDICTS, null)),
        persist = { prefs.edit().putString(TRY_VERDICTS, encodeTryVerdicts(it)).apply() },
    )

    var tab by mutableStateOf(AppTab.DEVICE)
    var identity by mutableStateOf<FM1Identity?>(null)

    val effectiveDeviceFamily: DeviceFamilyKind
        get() = DevicePlatform.effective(settings.deviceUiMode, identity)

    /** SETUP / catalogue target when nothing is plugged in: AUTO → FM-1; explicit SMK-37 unchanged. */
    val setupTargetFamily: DeviceFamilyKind
        get() = when (settings.deviceUiMode) {
            DeviceUiMode.FM1 -> DeviceFamilyKind.FM1
            DeviceUiMode.SMK37 -> DeviceFamilyKind.SMK37
            DeviceUiMode.AUTO -> identity?.let { DeviceFamily.deviceFamilyFor(it) } ?: DeviceFamilyKind.FM1
        }

    val tryEmulatorEnabled: Boolean
        get() = effectiveDeviceFamily != DeviceFamilyKind.SMK37

    /** True when the firmware list / flash UI is in SMK-37 keyboard mode. */
    val isSmkMode: Boolean
        get() = effectiveDeviceFamily == DeviceFamilyKind.SMK37

    /**
     * Family used to filter SAVED. A connected keyboard wins; otherwise SETUP KEYBOARD MODE
     * (AUTO defaults to FM-1).
     */
    val savedFilterFamily: DeviceFamilyKind
        get() {
            val connected = identity?.let { DeviceFamily.deviceFamilyFor(it) }
            if (connected == DeviceFamilyKind.FM1 || connected == DeviceFamilyKind.SMK37) return connected
            return effectiveDeviceFamily
        }

    fun catalogueEntries(): List<CatalogueEntry> {
        val platform = effectiveDeviceFamily
        return catalogue.entries
            .filter { it.targetsPlatform(platform) }
            .map { it.forDevice(identity) }
    }

    /** Saved packages for the current keyboard family (connected device, or KEYBOARD MODE). */
    fun savedItemsForCurrentFamily(): List<StoredFirmware> {
        val family = savedFilterFamily
        return library.sortedItems.filter { item ->
            item.matchesFamily(family, item.catalogueID?.let { catalogue.entry(it) })
        }
    }

    /** Catalogue row with Pro / Elite / MKE package filled for the connected keyboard. */
    fun catalogueEntry(id: String): CatalogueEntry? =
        catalogue.entry(id)?.forDevice(identity)

    fun setDeviceUiMode(mode: DeviceUiMode) {
        settings.deviceUiMode = mode
        if (isSmkMode && settings.firmwareKind == FirmwareKind.NEW_CHIP) {
            settings.firmwareKind = FirmwareKind.ALL
        }
        syncUpdaterDeviceLabel()
        listTick++
    }

    private fun syncUpdaterDeviceLabel() {
        updater.deviceLabel = effectiveDeviceFamily.productLabel.let { label ->
            if (label == "device") "FM-1" else label
        }
    }

    private fun deviceNotFound(): Nothing =
        throw FM1UpdateError.DeviceNotFound(updater.deviceLabel)

    var isScanning by mutableStateOf(false)
        private set
    var ports by mutableStateOf<List<MidiPortDescriptor>>(emptyList())
        private set
    var job by mutableStateOf<FlashJob?>(null)
        private set
    var voiceRestore by mutableStateOf<VoiceRestore>(VoiceRestore.Idle)
    var patchStatus by mutableStateOf<String?>(null)
        private set
    var patchSending by mutableStateOf(false)
        private set
    var backupRestore by mutableStateOf<BackupRestore>(BackupRestore.Idle)
        private set
    var lastBackup by mutableStateOf<DeviceBackup?>(null)
        private set
    var backupTick by mutableIntStateOf(0)
    var flashImageBackupTick by mutableIntStateOf(0)
    var flashBackupNamePrompt by mutableStateOf<FlashImageBackup?>(null)
    var usbDiagnostics by mutableStateOf<UsbDiagnosticsState>(UsbDiagnosticsState.Hidden)
    var lastBootloaderSummary by mutableStateOf<String?>(null)
    var setupBuildVersionTapCount by mutableIntStateOf(0)
        private set
    var pendingUsbPermission by mutableStateOf<android.hardware.usb.UsbDevice?>(null)
    var log by mutableStateOf<List<String>>(emptyList())
        private set
    var transportName by mutableStateOf("")
        private set
    var transportError by mutableStateOf<String?>(null)
        private set
    var probeProblem by mutableStateOf<String?>(null)
        private set
    var catalogueTick by mutableIntStateOf(0)
    var isRefreshingCatalogue by mutableStateOf(false)
        private set
    var listTick by mutableIntStateOf(0)
    var libraryTick by mutableIntStateOf(0)
    var historyTick by mutableIntStateOf(0)
        private set
    var themeTick by mutableIntStateOf(0)
    var glow by mutableFloatStateOf(settings.glow)
    var downloadingIds by mutableStateOf(setOf<String>())
        private set
    var midiCheck by mutableStateOf<MidiCheck>(MidiCheck.Idle)
    var isCheckingMidi by mutableStateOf(false)
        private set
    var playingFirmware by mutableStateOf<CatalogueEntry?>(null)
        private set
    var emulatorPackage by mutableStateOf<EmulatorPackage>(EmulatorPackage.Preparing)
        private set
    /** DX7 bank written into Official V15 when this TRY starts. Null for an ordinary TRY. */
    var emulatorBank by mutableStateOf<ByteArray?>(null)
        private set
    var flashProbe by mutableStateOf<FlashProbe>(FlashProbe.Idle)
    private var probeGeneration = 0
    var backupOffer by mutableStateOf<BackupOffer>(BackupOffer.Unknown)
        private set
    var appUpdate by mutableStateOf<AppRelease?>(null)
        private set
    var appUpdateDismissed by mutableStateOf<String?>(null)
        private set
    var appUpdatePhase by mutableStateOf<AppUpdatePhase>(AppUpdatePhase.Idle)
        private set
    private var emulatorJob: Job? = null
    private var catalogueJob: Job? = null
    private var probeJob: Job? = null
    private var updateJob: Job? = null
    private var updateChecked = false
    private val updatePrefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == PREF_INSTALL_STATUS) mainHandler.post { noteReturnedFromUpdate() }
    }

    fun theme(dark: Boolean): PhosphorTheme = settings.theme(dark).also { themeTick }
    val isWriting: Boolean get() =
        job?.phase?.isRunning == true || voiceRestore.isRunning || backupRestore.isRunning || usbDiagnostics.isRunning
    val needsSafetyNotice: Boolean get() = settings.acknowledgedNoticeVersion < SafetyNotice.VERSION

    private var transport: MidiTransport = UnavailableTransport
    private var updater = FM1Updater(UnavailableTransport)
    private var watch: AutoCloseable? = null
    private var scanJob: Job? = null
    private var scanGeneration = 0
    private var held: FoundDevice? = null
    private var ignorePortChangesUntil = 0L
    private var backupRestoreSeq = 0
    private var backupProbeSeq = 0
    private val mainHandler = Handler(Looper.getMainLooper())
    private val usbPermissionBroker = UsbPermissionBroker({ usbManager() }, mainHandler)
    var simulated: SimulatedFM1? = null
        private set

    init {
        prefs.registerOnSharedPreferenceChangeListener(updatePrefListener)
        configureTransport()
        restoreAppUpdate()
        refreshAppUpdate()
        lastBootloaderSummary = flashImageBackups.items.firstOrNull()?.bootloaderSummary
    }

    fun bumpTheme() {
        glow = settings.glow
        themeTick++
    }

    fun setAppIcon(icon: AppIcon) {
        if (settings.appIcon == icon) return
        settings.appIcon = icon
        AppIconApplier.apply(getApplication(), icon)
        themeTick++
    }

    fun acknowledgeNotice() {
        settings.acknowledgedNoticeVersion = SafetyNotice.VERSION
        themeTick++
    }

    fun configureTransport() {
        if (isWriting) return
        watch?.close()
        releaseHeld()
        simulated?.shutdown()
        simulated = null
        transportError = null
        probeProblem = null
        transport = when (settings.transportKind) {
            TransportKind.USB_MIDI -> try {
                AndroidMidiTransport(getApplication())
            } catch (error: Exception) {
                transportError = error.message
                UnavailableTransport
            }
            TransportKind.SIMULATED -> SimulatedFM1(
                SimulatedOptions(
                    startsInRecoveryMode = settings.simulatedRecoveryMode,
                    unplugDuringWriteAt = if (settings.simulatedCablePull) 0.45 else null,
                    writesBackwards = settings.simulatedReadsBackwards,
                    checksAfterWriting = settings.simulatedVerifies,
                ),
            ).also { simulated = it }
        }
        transportName = settings.transportKind.label
        updater = FM1Updater(transport)
        syncUpdaterDeviceLabel()
        identity = null
        ports = emptyList()
        watch = transport.changes {
            viewModelScope.launch {
                delay(800)
                if (isWriting) return@launch
                if (System.currentTimeMillis() < ignorePortChangesUntil) return@launch
                scan(force = false)
            }
        }
        viewModelScope.launch { scan(force = true) }
    }

    /** USB MIDI devices this app already has open for the real FM-1. TRY leaves those alone. */
    fun claimedMidiDeviceIds(): Set<Int> =
        (transport as? AndroidMidiTransport)?.claimedDeviceIds().orEmpty()

    fun scan(force: Boolean = false) {
        if (isWriting) return
        if (isScanning && !force) return
        scanJob?.cancel()
        val generation = ++scanGeneration
        scanJob = viewModelScope.launch {
            isScanning = true
            try {
                ports = transport.ports()
                if (playingFirmware != null) return@launch
                val current = held
                if (current != null && current.connection.isLost) {
                    releaseHeld()
                }
                if (!force && held != null && identity != null && ports.any { it.id == held!!.connection.port.id }) {
                    return@launch
                }
                releaseHeld()
                ignorePortChangesUntil = System.currentTimeMillis() + 2_000
                val found = updater.find()
                if (isWriting) {
                    found?.connection?.close()
                    return@launch
                }
                probeProblem = if (found == null) updater.lastProbeProblem else null
                if (found != null) {
                    identity = found.identity
                    held = found
                    syncUpdaterDeviceLabel()
                    ignorePortChangesUntil = System.currentTimeMillis() + 2_000
                } else {
                    identity = null
                    syncUpdaterDeviceLabel()
                }
            } finally {
                if (generation == scanGeneration) isScanning = false
            }
        }
    }

    private fun releaseHeld() {
        held?.connection?.close()
        held = null
    }

    fun plan(forTarget: StoredFirmware, requiresOfficial: Boolean): List<StoredFirmware> {
        val official = library.official
        return if (forTarget.source != "official" &&
            (requiresOfficial || settings.alwaysViaOfficial) &&
            official != null &&
            identity?.text != official.product
        ) {
            listOf(official, forTarget)
        } else {
            listOf(forTarget)
        }
    }

    suspend fun check(item: StoredFirmware): InstallCheck {
        releaseHeld()
        ignorePortChangesUntil = System.currentTimeMillis() + 2_000
        return withContext(Dispatchers.Default) {
            updater.check(library.loadPackage(item))
        }
    }

    /**
     * Boot every selected package that TRY has never settled, silently, at the real FM-1 clock.
     * A package that fails to start is flagged. One that already failed a TRY, foreground or not, is named
     * without being booted again. Leaving the sheet, or SKIP CHECK, cancels the probe and does not record
     * a result for a boot still running.
     */
    fun beginFlashProbe(steps: List<StoredFirmware>) {
        probeJob?.cancel()
        val generation = ++probeGeneration
        val plan = planFlashTry(steps.map { it.sha256 to it.name }, tryLedger::verdict)
        if (plan.probe.isEmpty()) {
            flashProbe = FlashProbe.Settled(plan.failedNames)
            probeJob = null
            return
        }
        val bySha = steps.associateBy { it.sha256.lowercase() }
        probeJob = viewModelScope.launch {
            val failed = plan.failedNames.toMutableList()
            for (sha in plan.probe) {
                if (generation != probeGeneration) return@launch
                val item = bySha[sha] ?: continue
                flashProbe = FlashProbe.Checking(item.name)
                val started = try {
                    val bytes = withContext(Dispatchers.IO) { library.file(item).readBytes() }
                    emulateForRisk(bytes)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (generation != probeGeneration) return@launch
                    flashProbe = FlashProbe.Settled(failed, error.userMessage())
                    return@launch
                }
                if (generation != probeGeneration) return@launch
                if (started) tryLedger.note(sha, started = true) else {
                    tryLedger.note(sha, started = false)
                    failed += item.name
                }
            }
            if (generation != probeGeneration) return@launch
            flashProbe = FlashProbe.Settled(failed)
        }
    }

    /** Stop the virtual start check and leave already-known failures on the sheet. */
    fun skipFlashProbe(steps: List<StoredFirmware>) {
        probeGeneration++
        probeJob?.cancel()
        probeJob = null
        val failed = planFlashTry(steps.map { it.sha256 to it.name }, tryLedger::verdict).failedNames
        flashProbe = FlashProbe.Settled(failed)
    }

    fun cancelFlashProbe() {
        probeGeneration++
        probeJob?.cancel()
        probeJob = null
        flashProbe = FlashProbe.Idle
    }

    /** Decides the confirm-sheet copy before the MIDI probe. Baud Girl is known from the identity alone. */
    fun prepareBackupOffer() {
        backupProbeSeq++
        val id = identity
        backupOffer = when {
            id == null || id.isLoader -> BackupOffer.None
            id.supportsBaudGirlBackup -> BackupOffer.BaudGirl
            id.mightHaveEditorBackup -> BackupOffer.Checking
            else -> BackupOffer.None
        }
    }

    /** Asks a Felucca-family or SLOOP device which backup it actually answers. */
    suspend fun finishBackupOffer() {
        if (backupOffer != BackupOffer.Checking) return
        val seq = backupProbeSeq
        val kind = try {
            withContext(Dispatchers.Default) {
                val found = updater.find() ?: return@withContext null
                try {
                    EditorLibrarian().detect(found.connection)
                } finally {
                    found.connection.close()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if (seq != backupProbeSeq) return
        backupOffer = when (kind) {
            EditorBackupKind.FELUCCA -> BackupOffer.Felucca
            EditorBackupKind.SLOOP -> BackupOffer.Sloop
            null -> BackupOffer.None
        }
    }

    fun cancelBackupProbe() {
        backupProbeSeq++
        backupOffer = BackupOffer.Unknown
    }

    /** A foreground TRY. A stop flags the package; a start clears that flag. */
    fun noteTry(sha: String, started: Boolean) {
        tryLedger.note(sha, started)
    }

    /** What is known of this saved package on a newer FM-1. Matched by checksum, so an imported copy of a listed file counts. */
    fun newChipSupport(item: StoredFirmware): NewChipSupport = catalogue.newChipFor(item.sha256)

    fun newChipGateFor(steps: List<StoredFirmware>): NewChipGate =
        if (isSmkMode) {
            NewChipGate()
        } else {
            newChipGate(steps.map { it.name to newChipSupport(it) }, settings.unitGeneration)
        }

    fun setUnitGeneration(unit: UnitGeneration) {
        settings.unitGeneration = unit
        if (unit == UnitGeneration.NEWER && !isSmkMode) settings.firmwareKind = FirmwareKind.NEW_CHIP
        listTick++
    }

    /** [acknowledgesNewChipRisk] is the user's explicit yes to flashing a package known to fail on newer FM-1s. */
    fun flash(
        steps: List<StoredFirmware>,
        confirmsSwitchingFirmware: Boolean,
        confirmsSameIdentity: Boolean,
        acknowledgesNewChipRisk: Boolean = false,
    ) {
        if (steps.isEmpty() || isWriting) return
        if (!newChipFlashAllowed(newChipGateFor(steps), acknowledgesNewChipRisk)) return
        log = emptyList()
        lastBackup = null
        val autoBackup = identity?.supportsBaudGirlBackup == true || backupOffer.auto
        val running = deviceFirmwareLabel(
            identityText = identity?.text,
            loader = identity?.isLoader == true,
            saved = library.items,
            catalogue = catalogue.entries,
            lastInstall = identity?.text?.let { history.lastInstall(it) },
        )
        job = FlashJob(
            steps,
            confirmsSwitchingFirmware = confirmsSwitchingFirmware || autoBackup,
            confirmsSameIdentity = confirmsSameIdentity,
            fromLabels = flashFromLabels(running, steps),
            deviceIdentityAtStart = identity?.text,
        )
        viewModelScope.launch {
            runFlash(0)
        }
    }

    fun resumeFlash() {
        val current = job ?: return
        if (current.phase.isRunning) return
        val reuse = current.deviceIdentityAtStart?.let { flashImageBackups.findReusableForFlash(it) }
        job = current.copy(
            phase = FlashPhase.Preparing,
            skipFlashImageBackup = current.skipFlashImageBackup || reuse != null,
        )
        if (reuse != null) {
            appendLog("Reusing full flash backup ${reuse.displayTitle}; skipping another 1 MiB read.")
            flashBackupNamePrompt = null
        }
        viewModelScope.launch {
            releaseHeld()
            runFlash(current.index)
        }
    }

    fun dismissFlash() {
        if (job?.phase?.isRunning == true) return
        job = null
        scan()
    }

    private suspend fun runFlash(startIndex: Int) {
        val current = job ?: return
        var recoveryHandoffForOta = false
        if (startIndex == 0) {
            if (!current.skipFlashImageBackup) {
                try {
                    captureFlashImageBackup()
                    recoveryHandoffForOta = true
                } catch (error: FlashImageBackupReconnectException) {
                    appendLog("✕ ${error.message}")
                    job = job?.copy(
                        phase = FlashPhase.Failed(
                            error.message ?: "Full flash backup saved; FM-1 did not return to USB-MIDI",
                            canResume = true,
                        ),
                        skipFlashImageBackup = true,
                    )
                    return
                } catch (error: FlashImageBackupException) {
                    appendLog("✕ ${error.message}")
                    job = job?.copy(
                        phase = FlashPhase.Failed(
                            error.message ?: "Full flash backup failed",
                            canResume = false,
                        ),
                        flashImageBackupFailed = true,
                    )
                    return
                }
            } else if (
                current.deviceIdentityAtStart != null &&
                flashImageBackups.findReusableForFlash(current.deviceIdentityAtStart) != null
            ) {
                try {
                    ensureApplicationAfterRecovery(::appendLog)
                    recoveryHandoffForOta = true
                } catch (error: FlashImageBackupReconnectException) {
                    appendLog("✕ ${error.message}")
                    job = job?.copy(
                        phase = FlashPhase.Failed(error.message!!, canResume = true),
                    )
                    return
                }
            }
            try {
                ensureIdentityForPresetBackup()
                captureBackup()
            } catch (error: Exception) {
                appendLog("✕ ${error.userMessage()}")
                val reuseIdentity = job?.deviceIdentityAtStart
                val hasRecentFlashBackup = reuseIdentity?.let {
                    flashImageBackups.findReusableForFlash(it) != null
                } == true
                job = job?.copy(
                    phase = FlashPhase.Failed(
                        if (hasRecentFlashBackup) {
                            "Backup saved. Power-cycle the FM-1 and tap TRY AGAIN"
                        } else {
                            error.userMessage()
                        },
                        canResume = hasRecentFlashBackup,
                    ),
                    skipFlashImageBackup = hasRecentFlashBackup || job?.skipFlashImageBackup == true,
                )
                return
            }
            if (recoveryHandoffForOta) {
                awaitFirmwareMidiReadyForOta(::appendLog)
            }
        }
        releaseHeld()
        ignorePortChangesUntil = System.currentTimeMillis() + 2_000
        val allowSibling = current.steps.firstNotNullOfOrNull { step ->
            step.catalogueID?.let { catalogueEntry(it)?.allowSiblingSmkModel }
        } == true
        val options = InstallOptions(
            confirmsSwitchingFirmware = current.confirmsSwitchingFirmware,
            confirmsSameIdentity = current.confirmsSameIdentity,
            allowSiblingSmkModels = allowSibling,
        )
        for (index in startIndex until current.steps.size) {
            val item = current.steps[index]
            job = job?.copy(index = index, phase = FlashPhase.Preparing)
            appendLog("▸ ${item.name} ${item.version} (${item.product})")
            try {
                val package_ = withContext(Dispatchers.IO) { library.loadPackage(item) }
                simulated?.prepare(package_)
                val isLoaderRunning = identity?.isLoader == true
                var otaRetried = false
                val installed = run {
                    while (true) {
                        try {
                            return@run withContext(Dispatchers.Default) {
                                if (isLoaderRunning) {
                                    updater.resume(package_) { applyEvent(it) }
                                } else {
                                    updater.install(package_, options) { applyEvent(it) }
                                }
                            }
                        } catch (error: Exception) {
                            if (
                                !otaRetried &&
                                recoveryHandoffForOta &&
                                isOtaStagingHandoffFailure(error)
                            ) {
                                otaRetried = true
                                appendLog("OTA: staging handoff failed; reopening MIDI and retrying once.")
                                awaitFirmwareMidiReadyForOta(::appendLog)
                            } else {
                                throw error
                            }
                        }
                    }
                    @Suppress("UNREACHABLE_CODE")
                    throw IllegalStateException("unreachable")
                }
                identity = installed
                history.record(item)
                historyTick++
            } catch (error: Exception) {
                appendLog("✕ ${error.userMessage()}")
                job = job?.copy(phase = FlashPhase.Failed(error.userMessage(), isResumable(error)))
                return
            }
        }
        job = job?.copy(phase = FlashPhase.Succeeded(identity?.text.orEmpty()))
        appendLog("✓ Finished.")
        lastBackup?.let { appendLog("Backup kept on this phone: ${it.summary}.") }
    }

    fun flashWithoutImageBackup() {
        val current = job ?: return
        if (!current.flashImageBackupFailed) return
        job = current.copy(skipFlashImageBackup = true, flashImageBackupFailed = false, phase = FlashPhase.Preparing)
        viewModelScope.launch { runFlash(0) }
    }

    fun removeFlashImageBackup(entry: FlashImageBackup) {
        flashImageBackups.delete(entry)
        flashImageBackupTick++
    }

    fun exportFlashImageBackup(entry: FlashImageBackup, destination: java.io.OutputStream) {
        flashImageBackups.exportZip(entry, destination)
    }

    fun onUsbPermissionBroadcast(extraGranted: Boolean, device: UsbDevice?, granted: Boolean) {
        android.util.Log.i(
            "UsbPermission",
            "onUsbPermissionBroadcast extraGranted=$extraGranted granted=$granted device=${device?.deviceName}",
        )
        usbPermissionBroker.onPermissionBroadcast(extraGranted, device)
        if (granted) pendingUsbPermission = null
    }

    private fun obtainRecoveryUsbPermission(device: UsbDevice, log: (String) -> Unit): UsbDevice =
        usbPermissionBroker.awaitRecoveryPermission(device, log) { pending -> pendingUsbPermission = pending }

    private suspend fun captureFlashImageBackup() {
        val current = identity
        if (current == null || current.isLoader) return
        if (settings.transportKind != TransportKind.USB_MIDI) {
            appendLog("Simulated transport: skipping full 1 MiB flash snapshot.")
            return
        }
        releaseHeld()
        val skipping = job?.skipFlashImageBackup == true
        val reuseIdentity = job?.deviceIdentityAtStart ?: current.text
        val reusable = if (skipping) flashImageBackups.findReusableForFlash(reuseIdentity) else null
        if (reusable != null) {
            appendLog("Reusing recent full flash backup ${reusable.displayTitle} (no second 1 MiB read).")
            flashBackupNamePrompt = null
            reusable.bootloaderSummary?.let { lastBootloaderSummary = it }
            withContext(Dispatchers.IO) { ensureApplicationAfterRecovery(::appendLog) }
            return
        }
        val expected = when (effectiveDeviceFamily) {
            DeviceFamilyKind.FM1 -> FlashBackupPlatform.FM1
            DeviceFamilyKind.SMK37 -> FlashBackupPlatform.SMK37
            DeviceFamilyKind.UNKNOWN -> FlashBackupPlatform.UNKNOWN
        }
        job = job?.copy(phase = FlashPhase.BackingUp(0, FlashRestore.FLASH_SIZE))
        appendLog("Reading the full 1 MiB firmware flash twice (bootloader-safe snapshot). The device will restart into recovery.")
        val awaitMidi: ((String) -> Unit) -> Boolean = { log ->
            runBlocking { awaitApplicationMidiAfterBackup(log) }
        }
        val session = Wl82BackupSession(getApplication())
        val entry = withContext(Dispatchers.IO) {
            session.capture(
                store = flashImageBackups,
                midiIdentity = current.text,
                expectedPlatform = expected,
                onProgress = { done, total, label ->
                    mainHandler.post {
                        if (job?.phase is FlashPhase.BackingUp) {
                            job = job?.copy(phase = FlashPhase.BackingUp(done.toInt(), total.toInt()))
                        }
                        if (total > 0 && done % 65536 == 0L) appendLog("… $label ${(100 * done / total).toInt()}%")
                        else if (total > 0 && done >= total) appendLog("… $label")
                    }
                },
                obtainUsbPermission = ::obtainRecoveryUsbPermission,
                awaitApplicationMidi = awaitMidi,
            )
        }
        settings.flashBackupKeepCount.takeIf { it > 0 }?.let { flashImageBackups.enforceKeepLimit(it) }
        flashImageBackups.pruneRecentDuplicates(entry)
        flashImageBackups.reload()
        flashImageBackupTick++
        entry.bootloaderSummary?.let { summary ->
            lastBootloaderSummary = summary
            appendLog("Bootloader: $summary")
        }
        appendLog("Full flash backup saved: ${entry.displayTitle}.")
        queueFlashBackupNamePrompt(entry)
    }

    private suspend fun ensureApplicationAfterRecovery(log: (String) -> Unit) {
        val app = getApplication<Application>()
        val manager = usbManager()
        val awaitMidi: ((String) -> Unit) -> Boolean = { line ->
            runBlocking { awaitApplicationMidiAfterBackup(line) }
        }
        withContext(Dispatchers.IO) {
            Wl82RecoveryExitOnly.leaveRecoveryIfPresent(
                context = app,
                manager = manager,
                obtainUsbPermission = { device, lines -> obtainRecoveryUsbPermission(device, lines) },
                log = log,
                awaitApplicationMidi = awaitMidi,
            )
        }
    }

    private suspend fun awaitApplicationMidiAfterBackup(log: (String) -> Unit): Boolean {
        val app = getApplication<Application>()
        val manager = usbManager()
        val deadline = SystemClock.elapsedRealtime() + Wl82ReconnectPolicy.DEFAULT_TIMEOUT_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            val recoveryCount = Wl82AndroidUsb.recoveryDevices(manager).size
            val midiHint = Wl82AndroidMidi.queryIdentity(app)
            log("Application reconnect: recoveryDevices=$recoveryCount midiProbe=${midiHint ?: "none"}")
            if (Wl82ReconnectPolicy.midiReady(midiIdentityPresent = midiHint != null, recoveryDeviceCount = recoveryCount)) {
                if (reconnectMidiDuringFlash(log)) return true
            }
            if (midiHint != null && recoveryCount == 0) {
                if (reconnectMidiDuringFlash(log)) return true
            }
            delay(500)
        }
        return reconnectMidiDuringFlash(log)
    }

    private suspend fun reconnectMidiDuringFlash(log: (String) -> Unit): Boolean =
        withContext(Dispatchers.Default) {
            releaseHeld()
            ignorePortChangesUntil = System.currentTimeMillis() + 2_000
            val found = updater.find()
            if (found != null && !found.identity.isLoader) {
                identity = found.identity
                held = found
                syncUpdaterDeviceLabel()
                log("Application reconnect: held ${found.identity.text}")
                true
            } else {
                runCatching { found?.connection?.close() }
                log("Application reconnect: no application MIDI device yet")
                false
            }
        }

    private suspend fun ensureIdentityForPresetBackup() {
        if (identity != null && identity?.isLoader != true) return
        val deadline = SystemClock.elapsedRealtime() + Wl82ReconnectPolicy.DEFAULT_TIMEOUT_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            if (reconnectMidiDuringFlash(::appendLog)) return
            delay(500)
        }
        deviceNotFound()
    }

    /** Non-blocking on the flash screen. Skipped when capture reuses a recent backup (PR #18). */
    private fun queueFlashBackupNamePrompt(entry: FlashImageBackup) {
        flashBackupNamePrompt = entry
    }

    private suspend fun awaitFirmwareMidiReadyForOta(log: (String) -> Unit) {
        releaseHeld()
        (transport as? com.fmswitch.midi.AndroidMidiTransport)?.closeAllOpenConnections()
        val settleStart = SystemClock.elapsedRealtime()
        log("OTA prep: post-recovery settle ${OtaReadinessPolicy.SETTLE_MS}ms (fresh MIDI port)")
        delay(OtaReadinessPolicy.SETTLE_MS)
        log("OTA prep: settle done (+${SystemClock.elapsedRealtime() - settleStart}ms)")
        val deadline = SystemClock.elapsedRealtime() + OtaReadinessPolicy.PROBE_TIMEOUT_MS
        var goodProbes = 0
        var attempt = 0
        while (SystemClock.elapsedRealtime() < deadline) {
            attempt++
            val probeStart = SystemClock.elapsedRealtime()
            val probe = withContext(Dispatchers.Default) {
                releaseHeld()
                (transport as? com.fmswitch.midi.AndroidMidiTransport)?.closeAllOpenConnections()
                val found = updater.find({ identity -> !identity.isLoader })
                if (found != null) {
                    val text = found.identity.text
                    found.connection.close()
                    text
                } else {
                    null
                }
            }
            val elapsed = SystemClock.elapsedRealtime() - probeStart
            if (probe != null) {
                goodProbes++
                log("OTA prep: identity probe #$attempt ok (+${elapsed}ms) $probe (good=$goodProbes)")
                if (goodProbes >= OtaReadinessPolicy.MIN_GOOD_PROBES) {
                    log(
                        "OTA prep: MIDI ready for upgrade after ${SystemClock.elapsedRealtime() - settleStart}ms total",
                    )
                    return
                }
            } else {
                goodProbes = 0
                log("OTA prep: identity probe #$attempt no answer (+${elapsed}ms)")
            }
            delay(OtaReadinessPolicy.PROBE_INTERVAL_MS)
        }
        deviceNotFound()
    }

    private fun isOtaStagingHandoffFailure(error: Exception): Boolean = when (error) {
        is FM1UpdateError.Disconnected -> error.phase == FM1UpdateError.Phase.STAGING
        is FM1UpdateError.Stalled -> error.phase == FM1UpdateError.Phase.STAGING
        is FM1UpdateError.UnexpectedFinish -> error.phase == FM1UpdateError.Phase.STAGING
        else -> false
    }

    fun dismissFlashBackupNamePrompt() {
        flashBackupNamePrompt = null
    }

    fun saveFlashBackupDisplayName(entry: FlashImageBackup, name: String) {
        runCatching {
            flashImageBackups.updateDisplayName(entry.id, name)
            flashImageBackupTick++
        }
        if (flashBackupNamePrompt?.id == entry.id) flashBackupNamePrompt = null
    }

    fun toggleFlashBackupFavorite(entry: FlashImageBackup) {
        flashImageBackups.setFavorite(entry.id, !entry.favorite)
        flashImageBackupTick++
    }

    fun onSetupBuildVersionTap() {
        if (usbDiagnostics.isRunning || job?.phase?.isRunning == true) return
        val (next, open) = UsbDiagnosticsUnlock.registerTap(setupBuildVersionTapCount)
        setupBuildVersionTapCount = next
        if (open) openUsbDiagnostics()
    }

    fun openUsbDiagnostics() {
        if (usbDiagnostics.isRunning || job?.phase?.isRunning == true) return
        setupBuildVersionTapCount = 0
        usbDiagnostics = UsbDiagnosticsState.Open
    }

    fun dismissUsbDiagnostics() {
        if (usbDiagnostics.isRunning) return
        usbDiagnostics = UsbDiagnosticsState.Hidden
    }

    val canEnterRecoveryViaMidi: Boolean
        get() = settings.transportKind == TransportKind.USB_MIDI &&
            identity != null &&
            identity?.isLoader != true

    fun runUsbDiagnostics(enterRecoveryViaMidi: Boolean) {
        if (usbDiagnostics.isRunning) return
        if (enterRecoveryViaMidi && !canEnterRecoveryViaMidi) {
            usbDiagnostics = UsbDiagnosticsState.Failed(
                "Connect the FM-1 or SMK-37 over USB in normal mode first, then try ENTER RECOVERY.",
                emptyList(),
            )
            return
        }
        usbDiagnostics = UsbDiagnosticsState.Running()
        val lines = mutableListOf<String>()
        viewModelScope.launch {
            try {
                releaseHeld()
                val session = Wl82DiagnosticsSession(getApplication())
                val result = withContext(Dispatchers.IO) {
                    session.run(
                        logLine = { line ->
                            synchronized(lines) {
                                lines += line
                                val snapshot = lines.toList()
                                mainHandler.post { usbDiagnostics = UsbDiagnosticsState.Running(snapshot) }
                            }
                        },
                        obtainUsbPermission = ::obtainRecoveryUsbPermission,
                        enterRecoveryViaMidi = enterRecoveryViaMidi,
                    )
                }
                result.bootloader?.summary?.let { lastBootloaderSummary = it }
                usbDiagnostics = UsbDiagnosticsState.Finished(result.log, result.bootloader?.summary)
                scan(force = true)
            } catch (error: Exception) {
                usbDiagnostics = UsbDiagnosticsState.Failed(
                    error.message ?: "Diagnostics failed",
                    synchronized(lines) { lines.toList() },
                )
            }
        }
    }

    fun usbDiagnosticsLogText(): String = when (val state = usbDiagnostics) {
        is UsbDiagnosticsState.Running -> state.lines.joinToString("\n")
        is UsbDiagnosticsState.Finished -> state.lines.joinToString("\n")
        is UsbDiagnosticsState.Failed -> state.lines.joinToString("\n")
        else -> ""
    }

    fun restoreFlashImageBackup(entry: FlashImageBackup) {
        val connected = identity?.text
        val target = flashBackupPlatformFromIdentity(connected)
        when (flashBackupCompatibility(entry.platformKind, target)) {
            FlashBackupCompatibility.INCOMPATIBLE -> {
                backupRestore = BackupRestore.Failed(
                    "This backup is for ${entry.platformKind.label}. The connected device looks like ${target.label}.",
                )
                return
            }
            else -> Unit
        }
        backupRestore = BackupRestore.Writing(entry.title, 0.0)
        viewModelScope.launch {
            try {
                releaseHeld()
                val session = Wl82BackupSession(getApplication())
                withContext(Dispatchers.IO) {
                    session.restore(
                        store = flashImageBackups,
                        entry = entry,
                        onProgress = { done, total, _ ->
                            val fraction = if (total == 0L) 0.0 else done.toDouble() / total
                            mainHandler.post { backupRestore = BackupRestore.Writing(entry.title, fraction) }
                        },
                        obtainUsbPermission = ::obtainRecoveryUsbPermission,
                    )
                }
                backupRestore = BackupRestore.Succeeded
                scan(force = true)
            } catch (error: Exception) {
                backupRestore = BackupRestore.Failed(error.message ?: "Restore failed")
            }
        }
    }

    private fun usbManager() =
        getApplication<Application>().getSystemService(android.hardware.usb.UsbManager::class.java)
            ?: throw FlashImageBackupException("USB is unavailable")

    private suspend fun captureBackup() {
        val current = identity
        if (current == null || current.isLoader) {
            appendLog("Nothing to back up. The FM-1 is in its update loader.")
            return
        }
        job = job?.copy(phase = FlashPhase.BackingUp(0, 1))
        val snapshot: BaudGirlSnapshot?
        val archive: EditorArchive?
        if (DeviceFamily.deviceFamilyFor(current) == DeviceFamilyKind.SMK37) {
            appendLog("SMK-37: this app does not back up presets before a flash yet. Save anything you need in the firmware's own editor.")
            snapshot = null
            archive = null
        } else if (current.supportsBaudGirlBackup) {
            appendLog("Backing up 128 presets and 16 patterns from ${current.text}.")
            snapshot = dumpBaudGirl(current)
            archive = null
        } else if (current.mightHaveEditorBackup) {
            snapshot = null
            archive = dumpEditor(current.text)
        } else {
            snapshot = null
            archive = null
            appendLog("${current.text} has nothing this app can save from it. Keeping a firmware copy if this phone has one.")
        }
        val firmware = library.items.firstOrNull { it.product == current.text }
        val bytes = firmware?.let { item ->
            withContext(Dispatchers.IO) { runCatching { library.file(item).readBytes() }.getOrNull() }
        }
        if (snapshot == null && archive == null && (firmware == null || bytes == null)) {
            appendLog("Nothing to keep: this phone doesn't have a copy of that firmware.")
            lastBackup = null
            return
        }
        archive?.firmware?.let { name ->
            val running = job
            if (running != null) job = running.copy(fromLabels = withDeviceFirmwareName(running.fromLabels, name))
        }
        lastBackup = withContext(Dispatchers.IO) {
            backups.save(current.text, snapshot, firmware, bytes, archive)
        }
        backupTick++
        val saved = lastBackup!!
        appendLog(
            buildString {
                append("Saved backup of ${saved.identity}")
                if (saved.presetCount > 0) append(" (${saved.presetCount} presets, ${saved.patternCount} patterns)")
                if (saved.archiveObjects > 0) append(" (${saved.archiveObjects} parts)")
                if (saved.firmwareName != null) append(" plus ${saved.firmwareName}")
                append(".")
            },
        )
    }

    private suspend fun dumpBaudGirl(current: FM1Identity): BaudGirlSnapshot {
        val found = held ?: updater.find()?.also { held = it } ?: deviceNotFound()
        return withContext(Dispatchers.Default) {
            BaudGirlLibrarian().dump(found.connection, current) { done, total -> postBackupProgress(done, total) }
        }
    }

    private suspend fun dumpEditor(identityText: String): EditorArchive? {
        appendLog("Looking for a Felucca or SLOOP backup on $identityText.")
        val found = held ?: updater.find()?.also { held = it } ?: deviceNotFound()
        val archive = withContext(Dispatchers.Default) {
            EditorLibrarian().capture(found.connection, identityText) { done, total -> postBackupProgress(done, total) }
        }
        if (archive == null) {
            appendLog("$identityText has no backup this app can take. Keeping a firmware copy if this phone has one.")
        } else {
            val samples = if (archive.objects.any { it.id >= 32 && it.bytes.isNotEmpty() }) ", including samples" else ""
            appendLog("Backing up ${archive.firmware} (${archive.kind.title} backup$samples).")
        }
        return archive
    }

    private fun postBackupProgress(done: Int, total: Int) {
        mainHandler.post {
            if (job?.phase is FlashPhase.BackingUp) {
                job = job?.copy(phase = FlashPhase.BackingUp(done, total))
            }
        }
    }

    private fun applyEvent(event: UpdateEvent) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { applyEvent(event) }
            return
        }
        when (event) {
            is UpdateEvent.Connected -> appendLog("Connected: ${event.identity.text}")
            is UpdateEvent.Staging -> job = job?.copy(phase = FlashPhase.Staging(event.requests))
            UpdateEvent.WaitingForLoader -> {
                job = job?.copy(phase = FlashPhase.WaitingForLoader)
                appendLog("The FM-1 accepted it and is restarting into update mode.")
            }
            is UpdateEvent.LoaderFound -> appendLog("Loader: ${event.identity.text}")
            is UpdateEvent.Writing -> job = job?.copy(phase = FlashPhase.Writing(event.fraction))
            is UpdateEvent.Checking -> {
                if (job?.phase !is FlashPhase.Verifying) {
                    appendLog("Written. The FM-1 is reading it back to check it.")
                }
                job = job?.copy(phase = FlashPhase.Verifying(event.fraction))
            }
            UpdateEvent.Rebooting -> {
                job = job?.copy(phase = FlashPhase.Rebooting)
                appendLog("Rebooting into the new firmware.")
            }
            is UpdateEvent.Finished -> appendLog("Device reports ${event.identity.text}.")
        }
    }

    fun restoreFactoryVoices() {
        if (isWriting) return
        voiceRestore = VoiceRestore.Writing(0.0)
        viewModelScope.launch {
            releaseHeld()
            try {
                val official = library.official ?: throw FM1UpdateError.FactoryVoicesUnavailable
                val package_ = withContext(Dispatchers.IO) { library.loadPackage(official) }
                withContext(Dispatchers.Default) {
                    updater.restoreFactoryVoices(package_) { fraction ->
                        voiceRestore = VoiceRestore.Writing(fraction)
                    }
                }
                voiceRestore = VoiceRestore.Succeeded
            } catch (error: Exception) {
                voiceRestore = VoiceRestore.Failed(error.userMessage())
            } finally {
                scan(force = true)
            }
        }
    }

    fun dismissVoiceRestore() {
        if (!voiceRestore.isRunning) voiceRestore = VoiceRestore.Idle
    }

    fun restoreBackup(backup: DeviceBackup, presets: Boolean, patterns: Boolean) {
        if (isWriting) return
        if (backup.archiveFile != null) {
            restoreEditorBackup(backup)
            return
        }
        if (!presets && !patterns) return
        val identity = identity
        if (identity == null || !identity.supportsBaudGirlBackup) {
            backupRestore = BackupRestore.Failed("Restoring presets and patterns needs FM-1+VA running (FM-1_079 or later).")
            return
        }
        val restoreSeq = ++backupRestoreSeq
        backupRestore = BackupRestore.Writing("CONNECTING", 0.0)
        viewModelScope.launch {
            releaseHeld()
            try {
                val snapshot = withContext(Dispatchers.IO) { backups.loadPresets(backup) }
                    ?: throw FM1UpdateError.BackupFailed("the backup files are missing")
                val found = withContext(Dispatchers.Default) { updater.find() }
                    ?: deviceNotFound()
                try {
                    if (!found.identity.supportsBaudGirlBackup) {
                        throw FM1UpdateError.BackupUnavailable(found.identity.text)
                    }
                    val librarian = BaudGirlLibrarian()
                    if (presets) {
                        withContext(Dispatchers.Default) {
                            librarian.restorePresets(found.connection, snapshot.presets) { done, total ->
                                postRestoreProgress(restoreSeq, "PRESETS", done, total)
                            }
                        }
                    }
                    if (patterns) {
                        val bank = snapshot.patterns
                        withContext(Dispatchers.Default) {
                            librarian.restorePatterns(found.connection, bank) { done, total ->
                                postRestoreProgress(restoreSeq, "PATTERNS", done, total)
                            }
                        }
                    }
                    if (restoreSeq == backupRestoreSeq) backupRestore = BackupRestore.Succeeded
                } finally {
                    found.connection.close()
                }
            } catch (error: Exception) {
                if (restoreSeq == backupRestoreSeq) backupRestore = BackupRestore.Failed(error.userMessage())
            } finally {
                scan(force = true)
            }
        }
    }

    private fun restoreEditorBackup(backup: DeviceBackup) {
        val restoreSeq = ++backupRestoreSeq
        backupRestore = BackupRestore.Writing("BACKUP", 0.0)
        viewModelScope.launch {
            releaseHeld()
            try {
                val archive = withContext(Dispatchers.IO) { backups.loadArchive(backup) }
                    ?: throw FM1UpdateError.BackupFailed("the backup file is missing")
                val found = withContext(Dispatchers.Default) { updater.find() }
                    ?: deviceNotFound()
                try {
                    withContext(Dispatchers.Default) {
                        EditorLibrarian().restore(found.connection, archive) { done, total ->
                            postRestoreProgress(restoreSeq, archive.kind.title, done, total)
                        }
                    }
                    if (restoreSeq == backupRestoreSeq) backupRestore = BackupRestore.Succeeded
                } finally {
                    found.connection.close()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (restoreSeq == backupRestoreSeq) backupRestore = BackupRestore.Failed(error.userMessage())
            } finally {
                scan(force = true)
            }
        }
    }

    private fun postRestoreProgress(seq: Int, label: String, done: Int, total: Int) {
        mainHandler.post {
            if (seq != backupRestoreSeq || backupRestore !is BackupRestore.Writing) return@post
            backupRestore = BackupRestore.Writing(label, if (total == 0) 0.0 else done.toDouble() / total)
        }
    }

    fun dismissBackupRestore() {
        if (!backupRestore.isRunning) backupRestore = BackupRestore.Idle
    }

    fun removeBackup(backup: DeviceBackup) {
        backups.remove(backup)
        if (lastBackup?.id == backup.id) lastBackup = null
        backupTick++
    }

    suspend fun save(entry: CatalogueEntry): Result<StoredFirmware> = runCatching {
        val resolved = entry.forDevice(identity)
        downloadingIds = downloadingIds + resolved.id
        try {
            val item = library.download(resolved)
            libraryTick++
            item
        } finally {
            downloadingIds = downloadingIds - resolved.id
        }
    }

    fun importFirmware(bytes: ByteArray, name: String): Result<StoredFirmware> = runCatching {
        val item = library.importBytes(bytes, name)
        libraryTick++
        item
    }

    fun remove(item: StoredFirmware) {
        library.remove(item)
        libraryTick++
    }

    fun clearLibrary() {
        library.clear()
        libraryTick++
    }

    fun refreshCatalogue() {
        if (catalogueJob?.isActive == true) return
        catalogueJob = viewModelScope.launch { refreshCatalogueNow() }
    }

    /** REFRESH on a missing-file screen. When the list now points somewhere else, download that. */
    fun refreshMissingFirmware() {
        val entry = playingFirmware ?: return
        if (catalogueJob?.isActive == true) return
        catalogueJob = viewModelScope.launch {
            refreshCatalogueNow()
            if (playingFirmware?.id != entry.id) return@launch
            val fresh = catalogueEntry(entry.id)
            val still = missingFileAfterRefresh(
                catalogueListUpdated(catalogue.errorMessage),
                entry,
                fresh,
            )
            if (still != null) {
                emulatorPackage = EmulatorPackage.Failed(still, missing = true)
            } else if (fresh != null) {
                openEmulator(fresh, cancelRefresh = false, bank = emulatorBank)
            }
        }
    }

    private suspend fun refreshCatalogueNow() {
        isRefreshingCatalogue = true
        try {
            catalogue.refresh { catalogueTick++ }
            catalogueTick++
        } finally {
            isRefreshingCatalogue = false
        }
    }

    fun setFirmwareSort(sort: FirmwareSort) {
        settings.firmwareSort = sort
        listTick++
    }

    fun setFirmwareKind(kind: FirmwareKind) {
        settings.firmwareKind = kind
        listTick++
    }

    fun setCuratedOnly(on: Boolean) {
        settings.curatedOnly = on
        listTick++
    }

    fun toggleCurated(id: String) {
        settings.curation = if (id in settings.curation) {
            settings.curation.filterNot { it == id }
        } else {
            settings.curation + id
        }
        listTick++
    }

    fun moveCuration(id: String, earlier: Boolean) {
        val current = settings.curation.toMutableList()
        val index = current.indexOf(id)
        val target = index + if (earlier) -1 else 1
        if (index < 0 || target !in current.indices) return
        current.add(target, current.removeAt(index))
        settings.curation = current
        listTick++
    }

    fun playTestNotes() {
        if (isWriting || isCheckingMidi) return
        isCheckingMidi = true
        midiCheck = MidiCheck.Idle
        viewModelScope.launch {
            try {
                val found = held ?: updater.find()?.also { held = it }
                    ?: deviceNotFound()
                identity = found.identity
                val result = withContext(Dispatchers.Default) {
                    ConnectionTone.play(found.connection) { updater.handshake(it) }
                }
                if (result.identity != null) identity = result.identity
                midiCheck = MidiCheck.Played(
                    stillAnswering = result.stillAnswering,
                    identity = (result.identity ?: found.identity).text,
                    simulated = simulated != null,
                    loader = (result.identity ?: found.identity).isLoader,
                    notesSent = result.notesSent,
                )
            } catch (error: Exception) {
                midiCheck = MidiCheck.Failed(error.userMessage())
            } finally {
                isCheckingMidi = false
            }
        }
    }

    fun sendVoice(bank: Dx7Bank, index: Int) = sendPatches { planVoiceSend(it, bank, index) }

    fun sendBank(bank: Dx7Bank) = sendPatches { planBankSend(it, bank) }

    private fun sendPatches(planFor: (FM1Identity) -> PatchPlan) {
        if (isWriting || patchSending || isCheckingMidi) return
        if (simulated != null) {
            patchStatus = "SIMULATED FM-1 is not a synth. Plug in a real FM-1 to send a patch."
            return
        }
        patchSending = true
        patchStatus = "SENDING…"
        viewModelScope.launch {
            try {
                var found = held?.takeUnless { it.connection.isLost }
                if (found == null) {
                    held?.connection?.let { runCatching { it.close() } }
                    held = null
                    found = updater.find()?.also { held = it } ?: deviceNotFound()
                }
                identity = found.identity
                when (val plan = planFor(found.identity)) {
                    is PatchPlan.Refused -> patchStatus = plan.reason
                    is PatchPlan.Ready -> {
                        withContext(Dispatchers.Default) {
                            plan.messages.forEachIndexed { index, message ->
                                found.connection.send(message)
                                if (plan.messages.size > 1 && index < plan.messages.lastIndex) delay(5)
                            }
                        }
                        patchStatus = plan.done
                    }
                }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                patchStatus = error.userMessage()
            } finally {
                patchSending = false
            }
        }
    }

    fun sendLiveNote(note: Int, on: Boolean) {
        val connection = held?.connection ?: return
        if (connection.isLost || isWriting) return
        for (channel in MidiNotes.TEST_CHANNELS) {
            val bytes = if (on) MidiNotes.noteOn(channel, note) else MidiNotes.noteOff(channel, note)
            runCatching { connection.send(bytes) }
        }
    }

    fun openEmulator(entry: CatalogueEntry, cancelRefresh: Boolean = true, bank: ByteArray? = null) {
        if (!tryEmulatorEnabled) return
        emulatorJob?.cancel()
        if (cancelRefresh) catalogueJob?.cancel()
        emulatorBank = bank
        val resolved = entry.forDevice(identity)
        playingFirmware = resolved
        emulatorPackage = EmulatorPackage.Preparing
        val keep = settings.autoSaveTried && resolved.isDownloadable
        emulatorJob = viewModelScope.launch {
            if (keep) downloadingIds = downloadingIds + resolved.id
            val prepared = try {
                val staged = library.stageForPlay(resolved, keep)
                if (staged.savedNow) libraryTick++
                EmulatorPackage.Ready(staged.file, staged.sha256)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                EmulatorPackage.Failed(
                    error.userMessage(),
                    missing = error is MissingPackage && error.code == 404,
                )
            } finally {
                if (keep) downloadingIds = downloadingIds - resolved.id
            }
            if (playingFirmware?.id == resolved.id) emulatorPackage = prepared
        }
    }

    /** Play a package already on the SAVED screen, including imports that are not in the list. */
    fun trySaved(item: StoredFirmware) {
        val listed = item.catalogueID?.let { catalogue.entry(it) }
        val entry = listed?.takeIf {
            it.sha256 == null || it.sha256.equals(item.sha256, ignoreCase = true)
        } ?: run {
            CatalogueEntry(
                id = listed?.id ?: "saved-${item.sha256.take(16)}",
                name = item.name,
                author = item.author ?: listed?.author,
                version = item.version,
                product = item.product,
                size = item.size,
                sha256 = item.sha256,
                packageURL = item.packageURL ?: listed?.packageURL,
                links = listed?.links ?: emptyList(),
                photoURL = listed?.photoURL,
                photoAlt = listed?.photoAlt,
                what = listed?.what,
                beta = listed?.beta ?: false,
                isOfficial = item.source == "official" || listed?.isOfficial == true,
            )
        }
        openEmulator(entry)
    }

    /** Load this bank into Official V15's first 32 slots and start TRY. */
    fun tryOfficialWithBank(bank: Dx7Bank) {
        openEmulator(officialCatalogueEntry(), bank = bank.bankMessage())
    }

    fun closeEmulator() {
        emulatorJob?.cancel()
        catalogueJob?.cancel()
        emulatorJob = null
        playingFirmware = null
        emulatorBank = null
        emulatorPackage = EmulatorPackage.Preparing
        isRefreshingCatalogue = false
        scan(force = false)
    }

    fun probablyRunning(identity: FM1Identity): String {
        val matches = catalogue.entriesMatching(identity.text)
        val last = history.lastInstall(identity.text)
        val official = library.official?.takeIf { it.product == identity.text }
        return buildString {
            if (last != null) append("Last flashed from this phone: ${last.name} ${last.version}. ")
            if (official != null) append("Matches official firmware ${official.name}. ")
            if (matches.isNotEmpty()) {
                append(matches.joinToString { "${it.name} ${it.version ?: ""}" }.trim())
                append(". ")
            }
            if (OpenFirmware.isOpen(identity.text)) append("M-VAVE's FM1 Open, or a build of it. ")
            if (isEmpty()) append("This app doesn't know a firmware that reports that.")
        }
    }

    /**
     * Silent boot used only to learn whether this package starts. No save file: a probe must not
     * restore or overwrite what a real TRY kept, and a bad save must not condemn the package.
     */
    private suspend fun emulateForRisk(bytes: ByteArray): Boolean {
        val engine = Fm1Engine(bytes, null, EmulatorClock.DEFAULT, audible = false)
        var started = false
        try {
            withTimeout(PROBE_WALL_MS) {
                while (true) {
                    when (val status = engine.status) {
                        is Fm1Engine.Status.Stopped -> return@withTimeout
                        is Fm1Engine.Status.Running -> if (status.live) {
                            started = true
                            return@withTimeout
                        }
                        Fm1Engine.Status.Booting -> Unit
                    }
                    delay(50)
                }
            }
        } catch (timeout: TimeoutCancellationException) {
            started = false
        } finally {
            withContext(NonCancellable) { engine.close() }
        }
        return started
    }

    private fun appendLog(line: String) {
        log = log + line
    }

    private fun isResumable(error: Throwable): Boolean = when (error) {
        is FM1UpdateError.Disconnected -> error.phase == FM1UpdateError.Phase.WRITING
        is FM1UpdateError.Stalled -> error.phase == FM1UpdateError.Phase.WRITING
        is FM1UpdateError.LoaderNotFound -> true
        else -> false
    }

    fun startAppUpdate() {
        val offer = appUpdate ?: return
        if (appUpdatePhase is AppUpdatePhase.Downloading || appUpdatePhase is AppUpdatePhase.Installing) return
        val context = getApplication<Application>()
        if (!context.packageManager.canRequestPackageInstalls()) {
            appUpdatePhase = AppUpdatePhase.NeedsPermission
            val screen = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(screen)
            } catch (_: ActivityNotFoundException) {
                appUpdatePhase = AppUpdatePhase.Failed(UPDATE_INSTALL_FAILED)
            }
            return
        }
        downloadAndInstall(offer)
    }

    /** LATER hides the line for this version. A newer version shows again. */
    fun dismissAppUpdate() {
        val version = appUpdate?.version ?: return
        if (appUpdatePhase !is AppUpdatePhase.Installing) {
            updateJob?.cancel()
            updateJob = null
        }
        appUpdateDismissed = version
        appUpdatePhase = AppUpdatePhase.Idle
        prefs.edit().putString(PREF_DISMISSED_VERSION, version).apply()
    }

    /**
     * After the install permission screen, or after Android's confirm sheet.
     * Cancelling the confirm sheet returns to the offer. Other install failures say so.
     */
    fun noteReturnedFromUpdate() {
        val status = prefs.getString(PREF_INSTALL_STATUS, null)
        if (status != null) {
            prefs.edit().remove(PREF_INSTALL_STATUS).apply()
            appUpdatePhase = when (status) {
                INSTALL_ABORTED -> AppUpdatePhase.Idle
                else -> AppUpdatePhase.Failed(UPDATE_INSTALL_FAILED)
            }
            return
        }
        if (appUpdatePhase is AppUpdatePhase.NeedsPermission &&
            getApplication<Application>().packageManager.canRequestPackageInstalls()
        ) {
            appUpdate?.let { downloadAndInstall(it) }
        }
    }

    private fun restoreAppUpdate() {
        appUpdateDismissed = prefs.getString(PREF_DISMISSED_VERSION, null)
        val version = prefs.getString(PREF_OFFER_VERSION, null) ?: return
        val url = prefs.getString(PREF_OFFER_URL, null) ?: return
        if (!trustedApkUrl(url)) return
        val stored = AppRelease(version, url, prefs.getLong(PREF_OFFER_SIZE, 0L))
        appUpdate = offerUpdate(BuildConfig.VERSION_NAME, stored)
    }

    private fun refreshAppUpdate() {
        if (BuildConfig.DEBUG || BuildConfig.VERSION_NAME.endsWith("-debug")) return
        if (updateChecked) return
        updateChecked = true
        val last = prefs.getLong(PREF_CHECKED_AT, 0L)
        val now = System.currentTimeMillis()
        if (last != 0L && now - last < CHECK_INTERVAL_MS) return
        viewModelScope.launch {
            val release = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = fetchUpdateBytes(RELEASES_LATEST, maxBytes = 1_000_000)
                    appRelease(bytes.toString(Charsets.UTF_8))
                }.getOrNull()
            } ?: return@launch
            prefs.edit().putLong(PREF_CHECKED_AT, System.currentTimeMillis()).apply()
            val offer = offerUpdate(BuildConfig.VERSION_NAME, release)
            if (offer == null) {
                clearStoredOffer()
                appUpdate = null
                appUpdatePhase = AppUpdatePhase.Idle
            } else {
                persistOffer(offer)
                appUpdate = offer
            }
        }
    }

    private fun downloadAndInstall(offer: AppRelease) {
        appUpdatePhase = AppUpdatePhase.Downloading
        updateJob?.cancel()
        updateJob = viewModelScope.launch {
            val apk = try {
                withContext(Dispatchers.IO) {
                    val bytes = fetchUpdateBytes(offer.apkUrl, maxBytes = MAX_APK_BYTES)
                    if (offer.size > 0 && bytes.size.toLong() != offer.size) {
                        throw UpdateDownloadException(UPDATE_SIZE_MISMATCH)
                    }
                    val dir = File(getApplication<Application>().cacheDir, "updates")
                    if (!dir.isDirectory && !dir.mkdirs()) {
                        throw UpdateDownloadException(UPDATE_DOWNLOAD_FAILED)
                    }
                    File(dir, "FM-1-Swap.apk").also { it.writeBytes(bytes) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: UpdateDownloadException) {
                appUpdatePhase = AppUpdatePhase.Failed(error.message ?: UPDATE_DOWNLOAD_FAILED)
                return@launch
            } catch (_: Exception) {
                appUpdatePhase = AppUpdatePhase.Failed(UPDATE_DOWNLOAD_FAILED)
                return@launch
            }
            appUpdatePhase = AppUpdatePhase.Installing
            try {
                withContext(Dispatchers.IO) { UpdateInstaller.commit(getApplication(), apk) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                appUpdatePhase = AppUpdatePhase.Failed(UPDATE_INSTALL_FAILED)
            }
        }
    }

    private fun persistOffer(offer: AppRelease) {
        prefs.edit()
            .putString(PREF_OFFER_VERSION, offer.version)
            .putString(PREF_OFFER_URL, offer.apkUrl)
            .putLong(PREF_OFFER_SIZE, offer.size)
            .apply()
    }

    private fun clearStoredOffer() {
        prefs.edit()
            .remove(PREF_OFFER_VERSION)
            .remove(PREF_OFFER_URL)
            .remove(PREF_OFFER_SIZE)
            .apply()
    }

    override fun onCleared() {
        prefs.unregisterOnSharedPreferenceChangeListener(updatePrefListener)
        updateJob?.cancel()
        probeJob?.cancel()
        watch?.close()
        releaseHeld()
        simulated?.shutdown()
    }

    private companion object {
        const val TRY_VERDICTS = "tryVerdicts"
        /** Six emulated seconds, with room for a phone running the probe at a few times realtime. */
        const val PROBE_WALL_MS = 30_000L
    }
}

fun switchingKind(kind: InstallKind?): Boolean = kind == InstallKind.SWITCHING_FIRMWARE
fun sameIdentityKind(kind: InstallKind?): Boolean = kind == InstallKind.SAME_IDENTITY
