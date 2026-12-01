package com.group4.blecount.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvFormatTest {

    private fun run(status: RunStatus, actualMs: Long?, reason: String = "", notes: String = "") = RunRecord(
        runId = "TEST-R1", attemptNo = 7, runType = RunType.FORMAL, scanMode = ScanModeOption.LOW_LATENCY,
        distanceM = 5, repetition = 2, scheduleSlot = 4, advAConfirmed = true, advBConfirmed = true,
        startedAtLocal = "2026-01-01T10:00:00+05:30", plannedDurationMs = 60_000, actualDurationMs = actualMs,
        status = status, endReason = reason, osScanFilter = true, scannerModel = "Test Model",
        scannerAndroid = "14 (API 34)", appVersion = "1.0", notes = notes,
    )

    private fun valuesByColumn(values: List<String>) = CsvFormat.RUN_COLUMNS.zip(values).toMap()

    @Test
    fun zeroDetectionRunStillProducesARowWithZeroCountsAndBlankRssi() {
        val summary = RunSummary.from(emptyList(), reachedMs = 60_002)
        val row = valuesByColumn(CsvFormat.runValues(run(RunStatus.COMPLETED, 60_002), summary))
        assertEquals("0", row["count_10s"])
        assertEquals("0", row["count_60s"])
        assertEquals("0", row["a_packets"])
        assertEquals("", row["a_mean_rssi_dbm"]) // missing, not zero
        assertEquals("", row["b_first_heard_ms"])
        assertEquals("2", row["true_count"])
        assertEquals("completed", row["status"])
    }

    @Test
    fun interruptedRunLeavesUnreachedCheckpointsBlank() {
        val summary = RunSummary.from(emptyList(), reachedMs = 15_000)
        val row = valuesByColumn(
            CsvFormat.runValues(run(RunStatus.INTERRUPTED, 15_000, "Stopped by operator at 15.0 s"), summary),
        )
        assertEquals("interrupted", row["status"])
        assertEquals("0", row["count_10s"])
        assertEquals("", row["count_30s"])
        assertEquals("", row["count_60s"])
        assertEquals("Stopped by operator at 15.0 s", row["end_reason"])
    }

    @Test
    fun headerAndRowHaveSameLength() {
        val values = CsvFormat.runValues(run(RunStatus.COMPLETED, 60_000), RunSummary.from(emptyList(), 60_000))
        assertEquals(CsvFormat.RUN_COLUMNS.size, values.size)
        val obs = ObservationRecord("R", 1, 2, Role.A, "abcd", -70, ScanModeOption.LOW_POWER, 1, null, null)
        assertEquals(CsvFormat.OBSERVATION_COLUMNS.size, CsvFormat.observationValues(obs).size)
    }

    @Test
    fun textWithCommasAndQuotesIsQuoted() {
        assertEquals("plain", CsvFormat.escape("plain"))
        assertEquals("\"a, b\"", CsvFormat.escape("a, b"))
        assertEquals("\"say \"\"hi\"\"\"", CsvFormat.escape("say \"hi\""))
        assertEquals("x,\"y,z\",", CsvFormat.line(listOf("x", "y,z", "")))
    }

    @Test
    fun observationRowFormat() {
        val o = ObservationRecord("R1", 1234, 1240, Role.B, "f00dfeed", -81, ScanModeOption.LOW_POWER, 3, AdvMode.LOW_POWER, TxPower.MEDIUM)
        assertEquals(
            "R1,1234,1240,B,f00dfeed,-81,LOW_POWER,3,LOW_POWER,MEDIUM",
            CsvFormat.line(CsvFormat.observationValues(o)),
        )
    }
}
