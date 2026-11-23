package com.group4.blecount.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.group4.blecount.BleCountApp
import com.group4.blecount.ble.DeviceRole
import com.group4.blecount.core.CheckpointCount
import com.group4.blecount.core.ExperimentRules
import com.group4.blecount.core.FormalSchedule
import com.group4.blecount.core.RunStatus
import com.group4.blecount.core.RunType
import com.group4.blecount.core.ScanModeOption
import com.group4.blecount.experiment.DeviceRow
import com.group4.blecount.experiment.RunController
import com.group4.blecount.experiment.RunPhase
import com.group4.blecount.experiment.RunUiState
import java.util.Locale
import kotlin.math.abs

@Composable
fun ScanScreen(app: BleCountApp, onBack: () -> Unit) {
    val controller = app.runController
    val s by controller.state.collectAsState()
    val saveError by app.store.writeError.collectAsState()
    when (s.phase) {
        RunPhase.SETUP -> SetupContent(app, controller, s, onBack)
        RunPhase.RUNNING -> RunningContent(controller, s, saveError)
        RunPhase.FINISHED -> ResultContent(controller, s, saveError, onBack)
    }
}

// ------------------------------------------------------------------ setup

@Composable
private fun SetupContent(app: BleCountApp, controller: RunController, s: RunUiState, onBack: () -> Unit) {
    val setup = s.setup
    ScreenColumn(title = "Scan - set up a run", onBack = onBack) {
        val readiness = rememberBleReadiness(app.support, DeviceRole.SCANNER)
        ReadinessPanel(readiness)

        ChoiceRow(
            title = "Run type",
            options = RunType.entries,
            selected = setup.runType,
            label = { if (it == RunType.PRACTICE) "Practice" else "Formal" },
            onSelect = { t -> controller.updateSetup { it.copy(runType = t) } },
        )

        if (setup.runType == RunType.FORMAL) {
            val next = FormalSchedule.nextSlot(s.completedFormal.keys)
            StatusCard(
                title = "Formal runs done: ${s.completedFormal.size} / ${FormalSchedule.slots.size}",
                body = next?.let {
                    "Next in the schedule: slot ${it.slot} - ${it.scanMode.displayName}, ${it.distanceM} m, repetition ${it.repetition}"
                } ?: "All 18 formal runs are complete.",
                tone = Tone.INFO,
            )
            if (next != null) BigOutlinedButton("Fill in slot ${next.slot} from the schedule", { controller.applyNextScheduledSlot() })
            s.completedFormal[setup.conditionKey]?.let { attempt ->
                StatusCard(
                    "Already done",
                    "This mode/distance/repetition already has a completed formal run (attempt #$attempt). " +
                        "Another one would be flagged as a duplicate in the analysis.",
                    Tone.WARN,
                )
            }
        }

        ChoiceRow(
            title = "Scan mode",
            options = ScanModeOption.entries,
            selected = setup.scanMode,
            label = { it.displayName },
            onSelect = { m -> controller.updateSetup { it.copy(scanMode = m) } },
        )
        ChoiceRow(
            title = "Distance (scanner to advertisers)",
            options = ExperimentRules.DISTANCES_M,
            selected = setup.distanceM,
            label = { "$it m" },
            onSelect = { d -> controller.updateSetup { it.copy(distanceM = d) } },
        )
        ChoiceRow(
            title = "Repetition",
            options = ExperimentRules.REPETITIONS,
            selected = setup.repetition,
            label = { "$it" },
            onSelect = { r -> controller.updateSetup { it.copy(repetition = r) } },
        )

        SectionTitle("Ground truth: look at the advertiser screens now")
        CheckRow(setup.advAConfirmed, { v -> controller.updateSetup { it.copy(advAConfirmed = v) } }, "A's screen says ADVERTISING")
        CheckRow(setup.advBConfirmed, { v -> controller.updateSetup { it.copy(advBConfirmed = v) } }, "B's screen says ADVERTISING")
        BodyText("True count for this run: ${setup.trueCount}" + if (setup.runType == RunType.FORMAL) " (formal runs need 2)" else "")

        SectionTitle("Troubleshooting only")
        CheckRow(
            setup.useOsFilter,
            { v -> controller.updateSetup { it.copy(useOsFilter = v) } },
            "Use Android ScanFilter (recommended - keep ticked)",
        )

        val tick = rememberTicker(250)
        val gap = remember(tick) { controller.gapRemainingMs() }
        val blocker = ExperimentRules.startBlocker(setup.runType, setup.advAConfirmed, setup.advBConfirmed, gap)
        if (blocker != null) StatusCard("Not yet", blocker, Tone.WARN)
        s.errorMessage?.let { StatusCard("Could not start", it, Tone.ERROR) }

        BigButton("START 60-SECOND SCAN", { controller.start() }, enabled = readiness.ready && blocker == null, color = Green)
    }
}

// ------------------------------------------------------------------ running

@Composable
private fun RunningContent(controller: RunController, s: RunUiState, saveError: String?) {
    var confirmStop by remember { mutableStateOf(false) }
    BackHandler(enabled = true) { confirmStop = true } // Back = same as Stop (asks first)

    ScreenColumn(title = "Scanning...", onBack = null) {
        saveError?.let { StatusCard("Storage problem", it, Tone.ERROR) }
        BodyText("Attempt #${s.attemptNo}  -  ${s.runId}", Grey)
        BodyText(describe(s))

        Text(
            String.format(Locale.US, "%.1f s / 60 s", s.elapsedMs / 1000.0),
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold,
        )
        LinearProgressIndicator(
            progress = { (s.elapsedMs / ExperimentRules.RUN_DURATION_MS.toFloat()).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(14.dp),
        )

        StatusCard(
            title = "Devices counted: ${s.distinctCount}",
            body = "True count: ${s.trueCount}",
            tone = if (s.distinctCount == s.trueCount) Tone.OK else Tone.WARN,
            big = true,
        )
        CheckpointRow(s.checkpoints, s.trueCount)
        AdvertiserRows(s.devices)
        BodyText("Ignored packets (not ours): ${s.ignoredPackets}", Grey)
        BodyText("Keep the screen on and the tablet still. The scan always runs the full 60 s, even after both are found.")

        BigButton("STOP (marks run INTERRUPTED)", { confirmStop = true }, color = Red)
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Stop this run?") },
            text = { Text("It will be saved as INTERRUPTED with its partial readings. Repeat the condition afterwards.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmStop = false
                    controller.stopByOperator()
                }) { Text("Stop run", color = Red) }
            },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Keep scanning") } },
        )
    }
}

// ------------------------------------------------------------------ result

@Composable
private fun ResultContent(controller: RunController, s: RunUiState, saveError: String?, onBack: () -> Unit) {
    ScreenColumn(title = "Run finished", onBack = onBack) {
        saveError?.let { StatusCard("Storage problem", it, Tone.ERROR) }
        when (s.status) {
            RunStatus.COMPLETED -> StatusCard("COMPLETED", "Saved on this device. Attempt #${s.attemptNo}", Tone.OK, big = true)
            RunStatus.INTERRUPTED -> StatusCard(
                "INTERRUPTED",
                s.endReason + "\nPartial readings are saved. Repeat this condition - the retry gets a new run ID.",
                Tone.WARN,
                big = true,
            )
            else -> StatusCard(
                "FAILED",
                s.endReason + "\nThe attempt is saved as failed. Fix the problem and repeat the condition.",
                Tone.ERROR,
                big = true,
            )
        }
        BodyText("${s.runId}  -  ${describe(s)}", Grey)

        SectionTitle("Counts (cumulative, same scan)")
        for (cp in s.checkpoints) {
            val sec = cp.atMs / 1000
            val text = if (cp.count == null) {
                "not reached"
            } else {
                "${cp.count} device(s)   error = ${abs(cp.count - s.trueCount)}"
            }
            KeyValueRow("By $sec s", text)
        }
        KeyValueRow("True count", "${s.trueCount}")

        AdvertiserRows(s.devices)

        SectionTitle("Notes (optional, saved with this run)")
        var notes by rememberSaveable(s.runId) { mutableStateOf("") }
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("e.g. someone walked past at 40 s") },
        )
        BigOutlinedButton(if (s.notesSaved) "Note saved - save again" else "Save note", { controller.saveNotes(notes) })

        val tick = rememberTicker(250)
        val gap = remember(tick) { controller.gapRemainingMs() }
        BigButton(
            if (gap > 0) "NEXT RUN  (scan possible in ${(gap + 999) / 1000} s)" else "NEXT RUN",
            { controller.newRun() },
        )
    }
}

// ------------------------------------------------------------------ shared pieces

private fun describe(s: RunUiState): String {
    val type = if (s.setup.runType == RunType.FORMAL) "FORMAL" else "Practice"
    return "$type  -  ${s.setup.scanMode.displayName}  -  ${s.setup.distanceM} m  -  repetition ${s.setup.repetition}"
}

@Composable
private fun CheckpointRow(checkpoints: List<CheckpointCount>, trueCount: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        for (cp in checkpoints) {
            val sec = cp.atMs / 1000
            Box(Modifier.weight(1f)) {
                StatusCard(
                    title = "${sec}s: ${cp.count ?: "..."}",
                    tone = when (cp.count) {
                        null -> Tone.NEUTRAL
                        trueCount -> Tone.OK
                        else -> Tone.WARN
                    },
                )
            }
        }
    }
}

@Composable
private fun AdvertiserRows(devices: List<DeviceRow>) {
    SectionTitle("Advertisers heard")
    for (label in listOf("A", "B")) {
        val heard = devices.filter { it.label == label }
        if (heard.isEmpty()) {
            StatusCard("$label  -  not heard", "RSSI missing", Tone.NEUTRAL)
        } else {
            for (d in heard) {
                StatusCard(
                    title = "$label  -  heard  (code ${d.checkCode ?: "?"})",
                    body = String.format(
                        Locale.US,
                        "First at %.1f s - %d packets - last RSSI %d dBm - mean %.1f dBm",
                        d.firstHeardMs / 1000.0, d.packets, d.lastRssi, d.meanRssi,
                    ),
                    tone = Tone.OK,
                )
            }
        }
        if (heard.size > 1) {
            StatusCard(
                "Warning: ${heard.size} different $label tokens",
                "Either two devices are set to $label, or $label was stopped and restarted. Each counts as a separate device.",
                Tone.ERROR,
            )
        }
    }
}
