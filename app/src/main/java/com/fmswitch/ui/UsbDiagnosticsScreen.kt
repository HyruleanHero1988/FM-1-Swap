package com.fmswitch.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.fmswitch.fm1kit.wl82.Wl82RecoveryEntry
import com.fmswitch.model.AppViewModel
import com.fmswitch.model.UsbDiagnosticsState
import com.fmswitch.model.Wl82ReadSafety
import com.fmswitch.theme.BlinkingCursor
import com.fmswitch.theme.MonoText
import com.fmswitch.theme.NoteText
import com.fmswitch.theme.PixelButton
import com.fmswitch.theme.PixelPanel
import com.fmswitch.theme.ScreenHeader

@Composable
fun UsbDiagnosticsScreen(model: AppViewModel) {
    val state = model.usbDiagnostics
    if (state is UsbDiagnosticsState.Hidden) return
    val context = LocalContext.current
    BackHandler(enabled = !state.isRunning) { model.dismissUsbDiagnostics() }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenHeader("USB DIAGNOSTICS") {
            if (!state.isRunning) {
                PixelButton("CLOSE", compact = true) { model.dismissUsbDiagnostics() }
            }
        }
        PixelPanel(title = "READ-ONLY WL82 CHECK") {
            NoteText(
                "Loads the bundled RAM loader and reads boot metadata. No flash erase or program commands.",
            )
            Spacer(Modifier.height(8.dp))
            NoteText(Wl82ReadSafety.CABLE_GUIDANCE)
        }
        when (state) {
            UsbDiagnosticsState.Open -> Unit
            is UsbDiagnosticsState.Running -> {
                Row {
                    MonoText("Running…", size = 15)
                    BlinkingCursor()
                }
            }
            is UsbDiagnosticsState.Finished -> {
                state.bootloaderSummary?.let { MonoText("Bootloader: $it", size = 15) }
                PixelButton("COPY LOG", prominent = true) {
                    copyLog(context, model.usbDiagnosticsLogText())
                }
            }
            is UsbDiagnosticsState.Failed -> {
                MonoText(state.message, size = 15)
                PixelButton("COPY LOG", prominent = true) {
                    copyLog(context, model.usbDiagnosticsLogText())
                }
            }
            UsbDiagnosticsState.Hidden, UsbDiagnosticsState.Open -> Unit
        }
        val lines = when (state) {
            is UsbDiagnosticsState.Running -> state.lines
            is UsbDiagnosticsState.Finished -> state.lines
            is UsbDiagnosticsState.Failed -> state.lines
            UsbDiagnosticsState.Hidden, UsbDiagnosticsState.Open -> emptyList()
        }
        PixelPanel(title = "LOG") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                lines.forEach { MonoText(it, size = 12, dim = true) }
            }
        }
        if (state is UsbDiagnosticsState.Open || state is UsbDiagnosticsState.Failed) {
            PixelPanel(title = "ENTER RECOVERY") {
                NoteText(
                    "With the FM-1 or SMK-37 connected in normal USB-MIDI mode, sends SysEx " +
                        "${Wl82RecoveryEntry.SYSEX_HEX} (same as pre-flash backup). Then waits for download USB 4C4A.",
                )
                Spacer(Modifier.height(12.dp))
                PixelButton(
                    "ENTER RECOVERY",
                    prominent = true,
                    enabled = model.canEnterRecoveryViaMidi && !state.isRunning,
                ) {
                    model.runUsbDiagnostics(enterRecoveryViaMidi = true)
                }
                if (!model.canEnterRecoveryViaMidi) {
                    Spacer(Modifier.height(8.dp))
                    NoteText("Plug in the synth over USB and wait until DEVICE shows a firmware identity, then try again.")
                }
                Spacer(Modifier.height(12.dp))
                PixelButton(
                    "DEVICE ALREADY IN RECOVERY",
                    enabled = !state.isRunning,
                ) {
                    model.runUsbDiagnostics(enterRecoveryViaMidi = false)
                }
            }
            PixelPanel(title = "MANUAL RECOVERY") {
                NoteText(Wl82RecoveryEntry.MANUAL_FM1)
                Spacer(Modifier.height(8.dp))
                NoteText(Wl82RecoveryEntry.STOCK_FIRMWARE_NOTE)
            }
        }
    }
}

private fun copyLog(context: Context, text: String) {
    if (text.isBlank()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("FM-1 Swap WL82 diagnostics", text))
}