package com.group4.blecount.experiment

import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Base64
import androidx.core.content.edit
import com.group4.blecount.BuildConfig
import com.group4.blecount.ble.BleScanner
import com.group4.blecount.ble.BleSupport
import com.group4.blecount.ble.DeviceInfo
import com.group4.blecount.ble.DeviceRole
import com.group4.blecount.ble.RawAdvertisement
import com.group4.blecount.core.CheckpointCount
import com.group4.blecount.core.ConditionKey
import com.group4.blecount.core.ExperimentRules
import com.group4.blecount.core.FormalSchedule
import com.group4.blecount.core.ObservationRecord
import com.group4.blecount.core.PacketFormat
import com.group4.blecount.core.RunAccumulator
import com.group4.blecount.core.RunIds
import com.group4.blecount.core.RunRecord
import com.group4.blecount.core.RunStatus
import com.group4.blecount.core.RunType
import com.group4.blecount.core.ScanModeOption
import com.group4.blecount.core.TokenHasher
import com.group4.blecount.data.RunStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.security.SecureRandom
import java.time.ZonedDateTime
import java.util.Locale

/** What the operator chooses on the scanner before pressing Start. */
data class RunSetup(
    val runType: RunType = RunType.PRACTICE,
    val scanMode: ScanModeOption = ScanModeOption.LOW_LATENCY,
    val distanceM: Int = 1,
    val repetition: Int = 1,
    val advAConfirmed: Boolean = false,
    val advBConfirmed: Boolean = false,
    val useOsFilter: Boolean = true,
) {
    val conditionKey: ConditionKey get() = ConditionKey(scanMode, distanceM, repetition)
    val trueCount: Int get() = (if (advAConfirmed) 1 else 0) + (if (advBConfirmed) 1 else 0)
}

enum class RunPhase { SETUP, RUNNING, FINISHED }

/** One heard advertiser as shown on screen. */
data class DeviceRow(
    val label: String,
    val checkCode: String?,
    val firstHeardMs: Long,
    val packets: Int,
    val lastRssi: Int,
    val meanRssi: Double,
)

data class RunUiState(
    val phase: RunPhase = RunPhase.SETUP,
    val setup: RunSetup = RunSetup(),
    val runId: String? = null,
    val attemptNo: Int? = null,
    val trueCount: Int = 0,
    val elapsedMs: Long = 0,
    val distinctCount: Int = 0,
    val devices: List<DeviceRow> = emptyList(),
    val checkpoints: List<CheckpointCount> = ExperimentRules.CHECKPOINTS_MS.map { CheckpointCount(it, null) },
    val ignoredPackets: Int = 0,
    val status: RunStatus? = null,
    val endReason: String = "",
    val errorMessage: String? = null,
    val notesSaved: Boolean = false,
    /** Valid completed formal runs: condition -> attempt number. */
    val completedFormal: Map<ConditionKey, Int> = emptyMap(),
)

/**
 * Runs one experiment attempt on the scanner:
 *
 *  1. Start: new run ID, count reset to zero, run row saved as "running", one scan started.
 *  2. Each received packet: decode -> ignore if not ours -> hash token -> count -> queue for saving.
 *  3. Every second: queued packets are saved (so a crash loses at most ~1 s).
 *  4. At 60 s (monotonic clock): scan stopped, run saved as "completed".
 *     Stop button / app leaving the screen / Bluetooth off -> "interrupted". Scan error -> "failed".
 */
class RunController(
    private val store: RunStore,
    private val scanner: BleScanner,
    private val prefs: SharedPreferences,
    private val support: BleSupport,
    recoveredRuns: Int,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _state = MutableStateFlow(RunUiState(completedFormal = store.completedFormalConditions()))
    val state: StateFlow<RunUiState> = _state.asStateFlow()

    /** Shown on the home screen if the app was closed in the middle of a run last time. */
    val recoveryMessage: String? =
        if (recoveredRuns > 0) {
            "$recoveredRuns run(s) were still in progress when the app last closed. They are saved as " +
                "INTERRUPTED with their partial readings."
        } else {
            null
        }

    private var nextAttemptNo = store.maxAttemptNo() + 1
    private val salt: ByteArray = loadOrCreateSalt()

    /** tokenHex -> (hashed token, check code). Memory only; never saved. */
    private val tokenCache = HashMap<String, Pair<String, String>>()

    private var current: RunRecord? = null
    private var accumulator = RunAccumulator()
    private var startNanos = 0L
    private val pending = ArrayList<ObservationRecord>()
    private var ignoredPackets = 0
    private var tickerJob: Job? = null

    // ---------------- setup ----------------

    fun updateSetup(change: (RunSetup) -> RunSetup) {
        if (_state.value.phase == RunPhase.RUNNING) return
        _state.update { it.copy(setup = change(it.setup), errorMessage = null) }
    }

    fun applyNextScheduledSlot() {
        val slot = FormalSchedule.nextSlot(_state.value.completedFormal.keys) ?: return
        updateSetup {
            it.copy(runType = RunType.FORMAL, scanMode = slot.scanMode, distanceM = slot.distanceM, repetition = slot.repetition)
        }
    }

    /** Milliseconds until another scan may start (15 s rule). */
    fun gapRemainingMs(): Long {
        val last = prefs.getLong(KEY_LAST_SCAN, -1L).takeIf { it >= 0 }
        return ExperimentRules.remainingGapMs(SystemClock.elapsedRealtime(), last)
    }

    // ---------------- run lifecycle ----------------

    fun start() {
        val s = _state.value
        if (s.phase == RunPhase.RUNNING) return
        val setup = s.setup
        ExperimentRules.startBlocker(setup.runType, setup.advAConfirmed, setup.advBConfirmed, gapRemainingMs())?.let { reason ->
            _state.update { it.copy(errorMessage = reason) }
            return
        }
        // Re-check right now (the screen's check can be up to 1 s old).
        support.problems(DeviceRole.SCANNER).firstOrNull()?.let { problem ->
            _state.update { it.copy(errorMessage = "${problem.title}: ${problem.explanation}") }
            return
        }

        val now = ZonedDateTime.now()
        val run = RunRecord(
            runId = RunIds.newRunId(now), // every attempt, including a retry, gets a new ID
            attemptNo = nextAttemptNo++,
            runType = setup.runType,
            scanMode = setup.scanMode,
            distanceM = setup.distanceM,
            repetition = setup.repetition,
            scheduleSlot = if (setup.runType == RunType.FORMAL) FormalSchedule.slotFor(setup.conditionKey)?.slot else null,
            advAConfirmed = setup.advAConfirmed,
            advBConfirmed = setup.advBConfirmed,
            startedAtLocal = RunIds.localTimestamp(now),
            plannedDurationMs = ExperimentRules.RUN_DURATION_MS,
            actualDurationMs = 0L,
            status = RunStatus.RUNNING,
            endReason = "",
            osScanFilter = setup.useOsFilter,
            scannerModel = DeviceInfo.model,
            scannerAndroid = DeviceInfo.android,
            appVersion = BuildConfig.VERSION_NAME,
            notes = "",
        )
        current = run
        accumulator = RunAccumulator() // count starts at zero
        pending.clear()
        ignoredPackets = 0
        store.insertRunAsync(run)
        markScanActivity()

        _state.value = RunUiState(
            phase = RunPhase.RUNNING,
            setup = setup,
            runId = run.runId,
            attemptNo = run.attemptNo,
            trueCount = run.trueCount,
            completedFormal = s.completedFormal,
        )

        // Time zero of the run on the monotonic clock (not affected by changes to the phone's clock).
        startNanos = SystemClock.elapsedRealtimeNanos()
        val error = scanner.start(
            mode = setup.scanMode,
            useOsFilter = setup.useOsFilter,
            onAdvertisement = ::onAdvertisement,
            onFailure = { message -> finish(RunStatus.FAILED, message) },
        )
        if (error != null) {
            finish(RunStatus.FAILED, error)
            return
        }

        tickerJob = scope.launch {
            var lastFlushMs = 0L
            while (true) {
                val elapsed = elapsedMs()
                if (elapsed >= ExperimentRules.RUN_DURATION_MS) {
                    finish(RunStatus.COMPLETED, "")
                    return@launch
                }
                publishLive(elapsed)
                if (elapsed - lastFlushMs >= 1_000) {
                    flush(elapsed)
                    lastFlushMs = elapsed
                    // Android 8-11 silently stops delivering scan results when Location is switched
                    // off (no error, no broadcast we listen to), so check it once per second.
                    if (support.locationSwitchNeeded(DeviceRole.SCANNER) && !support.isLocationOn()) {
                        finish(RunStatus.INTERRUPTED, "Location was turned off at ${seconds(elapsed)} s")
                        return@launch
                    }
                    if (!support.isBluetoothOn()) {
                        finish(RunStatus.INTERRUPTED, "Bluetooth was turned off at ${seconds(elapsed)} s")
                        return@launch
                    }
                }
                // Wake up every 100 ms, or exactly at 60 s if that comes sooner.
                delay(minOf(100L, ExperimentRules.RUN_DURATION_MS - elapsed).coerceAtLeast(1L))
            }
        }
    }

    /** Called by Android (through BleScanner) for every packet that passed the scan filter. */
    private fun onAdvertisement(raw: RawAdvertisement) {
        val run = current ?: return
        if (_state.value.phase != RunPhase.RUNNING) return

        val packet = PacketFormat.decode(raw.serviceData)
        if (packet == null || !packet.role.isCountable) {
            ignoredPackets++ // not ours, wrong version, or a device-check test packet
            return
        }

        val receivedMs = (SystemClock.elapsedRealtimeNanos() - startNanos) / 1_000_000
        // Use the time Android's Bluetooth stack stamped on the result (same monotonic clock as
        // startNanos). If that stamp is impossible (before the scan started, or later than our
        // callback), fall back to the callback time.
        val stamped = (raw.timestampNanos - startNanos) / 1_000_000
        val elapsed = if (raw.timestampNanos > 0 && stamped in 0..receivedMs) stamped else receivedMs

        val (hashed, checkCode) = tokenCache.getOrPut(packet.tokenHex) {
            TokenHasher.hash(packet.token, salt) to TokenHasher.checkCode(packet.token)
        }
        if (!accumulator.add(elapsed, hashed, packet.role, raw.rssiDbm, checkCode)) return // after 60 s

        pending += ObservationRecord(
            runId = run.runId,
            elapsedMs = elapsed,
            receivedElapsedMs = receivedMs,
            role = packet.role,
            hashedToken = hashed,
            rssiDbm = raw.rssiDbm,
            scanMode = run.scanMode,
            distanceM = run.distanceM,
            advMode = packet.advMode,
            txPower = packet.txPower,
        )
    }

    fun stopByOperator() = finish(RunStatus.INTERRUPTED, "Stopped by operator at ${seconds(elapsedMs())} s")

    /** MainActivity calls this when the app is no longer visible (home button, screen off, ...). */
    fun onAppLeftForeground() {
        if (_state.value.phase != RunPhase.RUNNING) return
        finish(
            RunStatus.INTERRUPTED,
            "App left the screen at ${seconds(elapsedMs())} s (home button, screen turned off, or another app)",
        )
    }

    fun onBluetoothOff() {
        if (_state.value.phase != RunPhase.RUNNING) return
        finish(RunStatus.INTERRUPTED, "Bluetooth was turned off at ${seconds(elapsedMs())} s")
    }

    private fun finish(requestedStatus: RunStatus, requestedReason: String) {
        val run = current ?: return
        if (_state.value.phase != RunPhase.RUNNING) return
        scanner.stop()
        markScanActivity()
        tickerJob?.cancel()
        tickerJob = null

        val actualMs = elapsedMs()
        // A Stop (or app/Bluetooth event) that lands after the full 60 s still counts as a full run.
        val fullLength = actualMs >= ExperimentRules.RUN_DURATION_MS
        val status = if (requestedStatus == RunStatus.INTERRUPTED && fullLength) RunStatus.COMPLETED else requestedStatus
        val reason = if (status == RunStatus.COMPLETED) "" else requestedReason
        flush(actualMs)
        store.finishRunAsync(run.runId, status, reason, actualMs)

        var completed = _state.value.completedFormal
        val key = ConditionKey(run.scanMode, run.distanceM, run.repetition)
        val validFormal = status == RunStatus.COMPLETED && run.runType == RunType.FORMAL &&
            run.advAConfirmed && run.advBConfirmed
        if (validFormal && key !in completed) completed = completed + (key to run.attemptNo)

        _state.update {
            it.copy(
                phase = RunPhase.FINISHED,
                elapsedMs = minOf(actualMs, ExperimentRules.RUN_DURATION_MS),
                distinctCount = accumulator.distinctCount,
                devices = deviceRows(),
                checkpoints = accumulator.checkpointCounts(actualMs),
                ignoredPackets = ignoredPackets,
                status = status,
                endReason = reason,
                completedFormal = completed,
            )
        }
    }

    /** Back to the setup screen. Advertiser ticks are cleared so they are checked again every run. */
    fun newRun() {
        val s = _state.value
        if (s.phase != RunPhase.FINISHED) return
        var setup = s.setup.copy(advAConfirmed = false, advBConfirmed = false)
        if (s.status == RunStatus.COMPLETED && setup.runType == RunType.FORMAL) {
            FormalSchedule.nextSlot(s.completedFormal.keys)?.let { slot ->
                setup = setup.copy(scanMode = slot.scanMode, distanceM = slot.distanceM, repetition = slot.repetition)
            }
        }
        current = null
        _state.value = RunUiState(setup = setup, completedFormal = s.completedFormal)
    }

    fun saveNotes(text: String) {
        val runId = _state.value.runId ?: return
        store.updateNotesAsync(runId, text.trim())
        _state.update { it.copy(notesSaved = true) }
    }

    // ---------------- helpers ----------------

    private fun publishLive(elapsed: Long) {
        _state.update {
            it.copy(
                elapsedMs = elapsed,
                distinctCount = accumulator.distinctCount,
                devices = deviceRows(),
                checkpoints = accumulator.checkpointCounts(elapsed),
                ignoredPackets = ignoredPackets,
            )
        }
    }

    private fun flush(progressMs: Long) {
        val run = current ?: return
        val batch = ArrayList(pending)
        pending.clear()
        store.appendObservationsAsync(run.runId, batch, progressMs)
    }

    private fun deviceRows() = accumulator.devices().map {
        DeviceRow(it.role.label, it.checkCode, it.firstSeenMs, it.packets, it.lastRssi, it.meanRssi)
    }

    private fun elapsedMs(): Long = (SystemClock.elapsedRealtimeNanos() - startNanos) / 1_000_000

    private fun markScanActivity() {
        prefs.edit { putLong(KEY_LAST_SCAN, SystemClock.elapsedRealtime()) }
    }

    private fun loadOrCreateSalt(): ByteArray {
        prefs.getString(KEY_SALT, null)?.let { return Base64.decode(it, Base64.NO_WRAP) }
        val fresh = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit { putString(KEY_SALT, Base64.encodeToString(fresh, Base64.NO_WRAP)) }
        return fresh
    }

    private fun seconds(ms: Long) = String.format(Locale.US, "%.1f", ms / 1000.0)

    private companion object {
        const val KEY_LAST_SCAN = "last_scan_activity_elapsed_ms"
        const val KEY_SALT = "token_hash_salt"
    }
}
