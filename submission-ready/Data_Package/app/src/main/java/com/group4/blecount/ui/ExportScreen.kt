package com.group4.blecount.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.group4.blecount.BleCountApp
import com.group4.blecount.core.RunType
import com.group4.blecount.data.RunLogRow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ExportScreen(app: BleCountApp, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<String, Tone>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val log by produceState(initialValue = emptyList<RunLogRow>(), reload) {
        value = withContext(app.store.dispatcher) { app.store.runLog() }
    }

    ScreenColumn(title = "Export data", onBack = onBack) {
        BodyText(
            "Creates two files with ALL attempts recorded on this device:\n" +
                "- runs.csv: one row per attempt (practice, formal, interrupted, failed)\n" +
                "- observations.csv: one row per received advertisement",
        )

        BigButton("SAVE CSVs TO DOWNLOADS", {
            scope.launch {
                busy = true
                result = try {
                    val files = app.exporter.writeExport()
                    val where = app.exporter.saveToDownloads(files)
                    "Saved ${files.runCount} runs and ${files.observationCount} observations to:\n$where" to Tone.OK
                } catch (e: Exception) {
                    "Export failed: ${e.message}" to Tone.ERROR
                }
                busy = false
                reload++
            }
        }, enabled = !busy)

        BigOutlinedButton("Share CSVs (Google Drive, Gmail, Quick Share...)", {
            scope.launch {
                busy = true
                try {
                    val files = app.exporter.writeExport()
                    context.startActivity(app.exporter.shareIntent(files))
                    result = "Prepared ${files.runCount} runs and ${files.observationCount} observations for sharing." to Tone.OK
                } catch (e: Exception) {
                    result = "Share failed: ${e.message}" to Tone.ERROR
                }
                busy = false
            }
        }, enabled = !busy)

        result?.let { (text, tone) -> StatusCard(if (tone == Tone.OK) "Done" else "Problem", text, tone) }

        SectionTitle("Attempts on this device (newest first)")
        if (log.isEmpty()) BodyText("No runs recorded yet.", Grey)
        for (row in log) {
            val type = if (row.runType == RunType.FORMAL) "FORMAL" else "practice"
            KeyValueRow(
                "#${row.attemptNo} $type ${row.status.csvName}",
                "${row.scanMode.displayName}, ${row.distanceM} m, rep ${row.repetition} - ${row.observations} packets",
            )
        }
    }
}
