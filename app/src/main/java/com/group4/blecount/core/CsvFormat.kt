package com.group4.blecount.core

import java.util.Locale

/**
 * Turns runs and observations into CSV text. Missing values (for example the RSSI of an
 * advertiser that was never heard, or the 60 s count of a run stopped at 20 s) are written
 * as empty cells, never as 0, so the analysis can tell "missing" apart from "zero".
 */
object CsvFormat {
    val RUN_COLUMNS = listOf(
        "run_id", "attempt_no", "run_type", "status", "end_reason",
        "scan_mode", "distance_m", "repetition", "schedule_slot",
        "adv_a_confirmed", "adv_b_confirmed", "true_count",
        "started_at_local", "planned_duration_ms", "actual_duration_ms",
        "count_10s", "count_30s", "count_60s", "distinct_tokens_total",
        "a_packets", "a_first_heard_ms", "a_mean_rssi_dbm",
        "b_packets", "b_first_heard_ms", "b_mean_rssi_dbm",
        "observation_count", "os_scan_filter",
        "scanner_model", "scanner_android", "app_version", "notes",
    )

    val OBSERVATION_COLUMNS = listOf(
        "run_id", "elapsed_ms", "received_elapsed_ms", "label", "hashed_token",
        "rssi_dbm", "scan_mode", "distance_m", "adv_mode", "adv_tx_power",
    )

    fun runValues(run: RunRecord, s: RunSummary): List<String> {
        require(s.checkpoints.size == 3) { "expected checkpoints at 10, 30 and 60 s" }
        return listOf(
            run.runId,
            run.attemptNo.toString(),
            run.runType.csvName,
            run.status.csvName,
            run.endReason,
            run.scanMode.csvName,
            run.distanceM.toString(),
            run.repetition.toString(),
            run.scheduleSlot?.toString() ?: "",
            run.advAConfirmed.toString(),
            run.advBConfirmed.toString(),
            run.trueCount.toString(),
            run.startedAtLocal,
            run.plannedDurationMs.toString(),
            run.actualDurationMs?.toString() ?: "",
            s.checkpoints[0].count?.toString() ?: "",
            s.checkpoints[1].count?.toString() ?: "",
            s.checkpoints[2].count?.toString() ?: "",
            s.distinctTokens.toString(),
            s.a.packets.toString(),
            s.a.firstHeardMs?.toString() ?: "",
            decimal(s.a.meanRssiDbm),
            s.b.packets.toString(),
            s.b.firstHeardMs?.toString() ?: "",
            decimal(s.b.meanRssiDbm),
            s.observationCount.toString(),
            run.osScanFilter.toString(),
            run.scannerModel,
            run.scannerAndroid,
            run.appVersion,
            run.notes,
        )
    }

    fun observationValues(o: ObservationRecord): List<String> = listOf(
        o.runId,
        o.elapsedMs.toString(),
        o.receivedElapsedMs.toString(),
        o.role.label,
        o.hashedToken,
        o.rssiDbm.toString(),
        o.scanMode.csvName,
        o.distanceM.toString(),
        o.advMode?.csvName ?: "",
        o.txPower?.csvName ?: "",
    )

    /** One CSV line (without the newline). Quotes a value only when it needs it. */
    fun line(values: List<String>): String = values.joinToString(",") { escape(it) }

    fun escape(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"" + value.replace("\"", "\"\"") + "\"" else value
    }

    fun decimal(value: Double?): String =
        if (value == null || value.isNaN()) "" else String.format(Locale.US, "%.2f", value)
}
