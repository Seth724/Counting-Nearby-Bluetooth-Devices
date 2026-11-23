package com.group4.blecount.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import com.group4.blecount.core.AdvMode
import com.group4.blecount.core.ConditionKey
import com.group4.blecount.core.ObservationRecord
import com.group4.blecount.core.Role
import com.group4.blecount.core.RunRecord
import com.group4.blecount.core.RunStatus
import com.group4.blecount.core.RunType
import com.group4.blecount.core.ScanModeOption
import com.group4.blecount.core.TxPower
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

/** One line of the run log on the Export screen. */
data class RunLogRow(
    val attemptNo: Int,
    val runId: String,
    val runType: RunType,
    val status: RunStatus,
    val scanMode: ScanModeOption,
    val distanceM: Int,
    val repetition: Int,
    val observations: Int,
)

/**
 * Local storage in an SQLite database file inside the app (survives closing the app and
 * restarting the phone; deleted only if the app is uninstalled).
 *
 * All writes go through ONE background thread, in order. That keeps the screen smooth and
 * guarantees that a run's observations are saved before the run is marked "completed".
 */
class RunStore(context: Context) {

    private val helper = Helper(context.applicationContext)
    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "blecount-db") }

    /** Use with withContext(store.dispatcher) to read after all queued writes have finished. */
    val dispatcher: CoroutineDispatcher = executor.asCoroutineDispatcher()

    private val db: SQLiteDatabase get() = helper.writableDatabase

    private val _writeError = MutableStateFlow<String?>(null)

    /** Set if saving ever fails (e.g. storage full). Shown on screen instead of crashing the app. */
    val writeError: StateFlow<String?> = _writeError.asStateFlow()

    /** Runs a database write on the database thread; an error is reported, not thrown. */
    private fun write(block: () -> Unit) = executor.execute {
        try {
            block()
        } catch (e: Exception) {
            Log.e("RunStore", "database write failed", e)
            _writeError.value = "Saving data FAILED (${e.javaClass.simpleName}: ${e.message}). " +
                "Export what you have, free some storage, and restart the app."
        }
    }

    // ---------- writes (queued on the database thread) ----------

    fun insertRunAsync(run: RunRecord) = write {
        db.insertOrThrow(TABLE_RUNS, null, run.toValues())
    }

    /** Saves a batch of observations and records how far the scan has got (crash recovery). */
    fun appendObservationsAsync(runId: String, batch: List<ObservationRecord>, progressMs: Long) = write {
        db.beginTransaction()
        try {
            for (o in batch) db.insertOrThrow(TABLE_OBS, null, o.toValues())
            db.update(
                TABLE_RUNS,
                ContentValues().apply { put("actual_duration_ms", progressMs) },
                "run_id = ?",
                arrayOf(runId),
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun finishRunAsync(runId: String, status: RunStatus, reason: String, actualDurationMs: Long) = write {
        db.update(
            TABLE_RUNS,
            ContentValues().apply {
                put("status", status.csvName)
                put("end_reason", reason)
                put("actual_duration_ms", actualDurationMs)
            },
            "run_id = ?",
            arrayOf(runId),
        )
    }

    fun updateNotesAsync(runId: String, notes: String) = write {
        db.update(TABLE_RUNS, ContentValues().apply { put("notes", notes) }, "run_id = ?", arrayOf(runId))
    }

    // ---------- reads / startup (call from the database thread, or once at app start) ----------

    /**
     * Called once when the app starts. A run still marked "running" means the app was closed or
     * crashed in the middle of it: mark it interrupted and keep its partial readings.
     */
    fun markUnfinishedRunsInterrupted(): Int {
        val values = ContentValues().apply {
            put("status", RunStatus.INTERRUPTED.csvName)
            put("end_reason", "App was closed or crashed during the run; partial readings kept")
        }
        return db.update(TABLE_RUNS, values, "status = ?", arrayOf(RunStatus.RUNNING.csvName))
    }

    fun maxAttemptNo(): Int =
        db.rawQuery("SELECT COALESCE(MAX(attempt_no), 0) FROM $TABLE_RUNS", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    /** Valid formal runs so far: condition -> attempt number of the first completed run. */
    fun completedFormalConditions(): Map<ConditionKey, Int> {
        val sql = """
            SELECT scan_mode, distance_m, repetition, MIN(attempt_no) FROM $TABLE_RUNS
            WHERE run_type = ? AND status = ? AND adv_a_confirmed = 1 AND adv_b_confirmed = 1
            GROUP BY scan_mode, distance_m, repetition
        """.trimIndent()
        val result = mutableMapOf<ConditionKey, Int>()
        db.rawQuery(sql, arrayOf(RunType.FORMAL.csvName, RunStatus.COMPLETED.csvName)).use { c ->
            while (c.moveToNext()) {
                val key = ConditionKey(ScanModeOption.fromCsv(c.getString(0)), c.getInt(1), c.getInt(2))
                result[key] = c.getInt(3)
            }
        }
        return result
    }

    fun allRuns(): List<RunRecord> =
        db.query(TABLE_RUNS, null, null, null, null, null, "attempt_no ASC").use { c ->
            buildList { while (c.moveToNext()) add(c.toRun()) }
        }

    fun observationsFor(runId: String): List<ObservationRecord> =
        db.query(TABLE_OBS, null, "run_id = ?", arrayOf(runId), null, null, "elapsed_ms ASC, id ASC").use { c ->
            buildList { while (c.moveToNext()) add(c.toObservation()) }
        }

    fun runLog(): List<RunLogRow> {
        val sql = """
            SELECT r.attempt_no, r.run_id, r.run_type, r.status, r.scan_mode, r.distance_m, r.repetition,
                   (SELECT COUNT(*) FROM $TABLE_OBS o WHERE o.run_id = r.run_id)
            FROM $TABLE_RUNS r ORDER BY r.attempt_no DESC
        """.trimIndent()
        return db.rawQuery(sql, null).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        RunLogRow(
                            attemptNo = c.getInt(0),
                            runId = c.getString(1),
                            runType = RunType.fromCsv(c.getString(2)),
                            status = RunStatus.fromCsv(c.getString(3)),
                            scanMode = ScanModeOption.fromCsv(c.getString(4)),
                            distanceM = c.getInt(5),
                            repetition = c.getInt(6),
                            observations = c.getInt(7),
                        ),
                    )
                }
            }
        }
    }

    // ---------- conversion helpers ----------

    private fun RunRecord.toValues() = ContentValues().apply {
        put("run_id", runId)
        put("attempt_no", attemptNo)
        put("run_type", runType.csvName)
        put("scan_mode", scanMode.csvName)
        put("distance_m", distanceM)
        put("repetition", repetition)
        if (scheduleSlot != null) put("schedule_slot", scheduleSlot) else putNull("schedule_slot")
        put("adv_a_confirmed", if (advAConfirmed) 1 else 0)
        put("adv_b_confirmed", if (advBConfirmed) 1 else 0)
        put("started_at_local", startedAtLocal)
        put("planned_duration_ms", plannedDurationMs)
        if (actualDurationMs != null) put("actual_duration_ms", actualDurationMs) else putNull("actual_duration_ms")
        put("status", status.csvName)
        put("end_reason", endReason)
        put("os_scan_filter", if (osScanFilter) 1 else 0)
        put("scanner_model", scannerModel)
        put("scanner_android", scannerAndroid)
        put("app_version", appVersion)
        put("notes", notes)
    }

    private fun ObservationRecord.toValues() = ContentValues().apply {
        put("run_id", runId)
        put("elapsed_ms", elapsedMs)
        put("received_elapsed_ms", receivedElapsedMs)
        put("label", role.label)
        put("hashed_token", hashedToken)
        put("rssi_dbm", rssiDbm)
        put("scan_mode", scanMode.csvName)
        put("distance_m", distanceM)
        if (advMode != null) put("adv_mode", advMode.csvName) else putNull("adv_mode")
        if (txPower != null) put("adv_tx_power", txPower.csvName) else putNull("adv_tx_power")
    }

    private fun Cursor.str(col: String): String = getString(getColumnIndexOrThrow(col)) ?: ""
    private fun Cursor.int(col: String): Int = getInt(getColumnIndexOrThrow(col))
    private fun Cursor.long(col: String): Long = getLong(getColumnIndexOrThrow(col))
    private fun Cursor.longOrNull(col: String): Long? =
        getColumnIndexOrThrow(col).let { if (isNull(it)) null else getLong(it) }
    private fun Cursor.intOrNull(col: String): Int? =
        getColumnIndexOrThrow(col).let { if (isNull(it)) null else getInt(it) }

    private fun Cursor.toRun() = RunRecord(
        runId = str("run_id"),
        attemptNo = int("attempt_no"),
        runType = RunType.fromCsv(str("run_type")),
        scanMode = ScanModeOption.fromCsv(str("scan_mode")),
        distanceM = int("distance_m"),
        repetition = int("repetition"),
        scheduleSlot = intOrNull("schedule_slot"),
        advAConfirmed = int("adv_a_confirmed") == 1,
        advBConfirmed = int("adv_b_confirmed") == 1,
        startedAtLocal = str("started_at_local"),
        plannedDurationMs = long("planned_duration_ms"),
        actualDurationMs = longOrNull("actual_duration_ms"),
        status = RunStatus.fromCsv(str("status")),
        endReason = str("end_reason"),
        osScanFilter = int("os_scan_filter") == 1,
        scannerModel = str("scanner_model"),
        scannerAndroid = str("scanner_android"),
        appVersion = str("app_version"),
        notes = str("notes"),
    )

    private fun Cursor.toObservation() = ObservationRecord(
        runId = str("run_id"),
        elapsedMs = long("elapsed_ms"),
        receivedElapsedMs = long("received_elapsed_ms"),
        role = Role.entries.first { it.label == str("label") },
        hashedToken = str("hashed_token"),
        rssiDbm = int("rssi_dbm"),
        scanMode = ScanModeOption.fromCsv(str("scan_mode")),
        distanceM = int("distance_m"),
        advMode = AdvMode.fromCsv(str("adv_mode")),
        txPower = TxPower.fromCsv(str("adv_tx_power")),
    )

    private class Helper(context: Context) : SQLiteOpenHelper(context, "blecount.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE $TABLE_RUNS (
                    run_id TEXT PRIMARY KEY,
                    attempt_no INTEGER NOT NULL,
                    run_type TEXT NOT NULL,
                    scan_mode TEXT NOT NULL,
                    distance_m INTEGER NOT NULL,
                    repetition INTEGER NOT NULL,
                    schedule_slot INTEGER,
                    adv_a_confirmed INTEGER NOT NULL,
                    adv_b_confirmed INTEGER NOT NULL,
                    started_at_local TEXT NOT NULL,
                    planned_duration_ms INTEGER NOT NULL,
                    actual_duration_ms INTEGER,
                    status TEXT NOT NULL,
                    end_reason TEXT NOT NULL DEFAULT '',
                    os_scan_filter INTEGER NOT NULL,
                    scanner_model TEXT NOT NULL,
                    scanner_android TEXT NOT NULL,
                    app_version TEXT NOT NULL,
                    notes TEXT NOT NULL DEFAULT ''
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE $TABLE_OBS (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    run_id TEXT NOT NULL REFERENCES $TABLE_RUNS(run_id),
                    elapsed_ms INTEGER NOT NULL,
                    received_elapsed_ms INTEGER NOT NULL,
                    label TEXT NOT NULL,
                    hashed_token TEXT NOT NULL,
                    rssi_dbm INTEGER NOT NULL,
                    scan_mode TEXT NOT NULL,
                    distance_m INTEGER NOT NULL,
                    adv_mode TEXT,
                    adv_tx_power TEXT
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX idx_obs_run ON $TABLE_OBS(run_id)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // Version 1 is the only version so far. Never drop tables: that would delete measurements.
        }
    }

    private companion object {
        const val TABLE_RUNS = "runs"
        const val TABLE_OBS = "observations"
    }
}
