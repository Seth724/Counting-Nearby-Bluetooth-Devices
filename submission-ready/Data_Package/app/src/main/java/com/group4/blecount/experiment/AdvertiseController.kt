package com.group4.blecount.experiment

import android.os.SystemClock
import com.group4.blecount.ble.BleAdvertiser
import com.group4.blecount.ble.BleSupport
import com.group4.blecount.core.AdvMode
import com.group4.blecount.core.PacketFormat
import com.group4.blecount.core.Role
import com.group4.blecount.core.TokenHasher
import com.group4.blecount.core.TxPower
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

enum class AdvPhase { IDLE, STARTING, ADVERTISING, FAILED }

data class AdvUiState(
    val role: Role = Role.A,
    /** Default: about 1 packet per second (see README, "Why these advertising settings"). */
    val advMode: AdvMode = AdvMode.LOW_POWER,
    val txPower: TxPower = TxPower.MEDIUM,
    val phase: AdvPhase = AdvPhase.IDLE,
    /** Short code derived from the current token; the scanner shows the same code. */
    val checkCode: String? = null,
    val startedAtElapsedMs: Long? = null,
    val appliedSettings: String? = null,
    val message: String? = null,
)

data class AdvTestState(val running: Boolean = false, val success: Boolean? = null, val message: String? = null)

/**
 * Advertiser side (devices A and B).
 *
 * Token rule: a new random 4-byte token is created every time Start is pressed and stays the same
 * until Stop. The scanner counts distinct tokens, so restarting an advertiser in the middle of a
 * run would make it count as a new device. That is why the screen says "do not press Stop
 * during a run".
 */
class AdvertiseController(private val support: BleSupport) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val advertiser = BleAdvertiser(support)
    private val testAdvertiser = BleAdvertiser(support)
    private val random = SecureRandom()
    private var testJob: Job? = null

    private val _state = MutableStateFlow(AdvUiState())
    val state: StateFlow<AdvUiState> = _state.asStateFlow()

    private val _test = MutableStateFlow(AdvTestState())
    val testState: StateFlow<AdvTestState> = _test.asStateFlow()

    private val isActive get() = _state.value.phase == AdvPhase.STARTING || _state.value.phase == AdvPhase.ADVERTISING

    fun selectRole(role: Role) { if (!isActive) _state.update { it.copy(role = role, message = null) } }
    fun selectMode(mode: AdvMode) { if (!isActive) _state.update { it.copy(advMode = mode) } }
    fun selectTxPower(tx: TxPower) { if (!isActive) _state.update { it.copy(txPower = tx) } }

    fun start() {
        if (isActive) return
        cancelRunningTest("Test cancelled because real advertising was started.")
        val s = _state.value
        val token = ByteArray(PacketFormat.TOKEN_SIZE).also { random.nextBytes(it) }
        val payload = PacketFormat.encode(s.role, token, s.advMode, s.txPower)

        // Not "Advertising" yet: we wait until Android confirms in onStartSuccess.
        _state.update {
            it.copy(phase = AdvPhase.STARTING, checkCode = null, startedAtElapsedMs = null, appliedSettings = null, message = null)
        }
        advertiser.start(payload, s.advMode, s.txPower) { result ->
            when (result) {
                is BleAdvertiser.Result.Started -> _state.update {
                    it.copy(
                        phase = AdvPhase.ADVERTISING,
                        checkCode = TokenHasher.checkCode(token),
                        startedAtElapsedMs = SystemClock.elapsedRealtime(),
                        appliedSettings = "Android applied: mode ${modeName(result.modeInEffect)}, " +
                            "TX power ${txName(result.txPowerInEffect)}",
                    )
                }
                is BleAdvertiser.Result.Failed -> _state.update {
                    it.copy(phase = AdvPhase.FAILED, checkCode = null, message = result.message)
                }
            }
        }
    }

    fun stop() {
        advertiser.stop()
        _state.update {
            it.copy(
                phase = AdvPhase.IDLE,
                checkCode = null,
                startedAtElapsedMs = null,
                appliedSettings = null,
                message = "Stopped. Starting again creates a NEW token (the scanner would count it as a new device).",
            )
        }
    }

    fun onBluetoothOff() {
        cancelRunningTest("Bluetooth was turned off during the test. Turn it on and test again.")
        if (!isActive) return
        advertiser.stop()
        _state.update {
            it.copy(
                phase = AdvPhase.FAILED,
                checkCode = null,
                startedAtElapsedMs = null,
                message = "Bluetooth was turned off, so advertising stopped. Turn Bluetooth on and press Start " +
                    "(this creates a new token).",
            )
        }
    }

    /**
     * Device Check: the only reliable way to know whether a phone can advertise is to try.
     * Sends a TEST packet (never counted by the scanner) and stops after 2 seconds.
     */
    fun runAdvertisingTest() {
        if (_test.value.running) return
        when (_state.value.phase) {
            AdvPhase.ADVERTISING -> {
                _test.value = AdvTestState(success = true, message = "This device is advertising right now, so it CAN advertise.")
                return
            }
            AdvPhase.STARTING -> {
                _test.value = AdvTestState(message = "The Advertise screen is still starting. Wait for its result, then test again.")
                return
            }
            else -> Unit
        }
        _test.value = AdvTestState(running = true, message = "Asking Android to advertise a test packet...")
        val token = ByteArray(PacketFormat.TOKEN_SIZE).also { random.nextBytes(it) }
        val payload = PacketFormat.encode(Role.TEST, token, AdvMode.BALANCED, TxPower.MEDIUM)

        // Some Bluetooth stacks never answer. Give up after 5 s so the button works again.
        testJob?.cancel()
        testJob = scope.launch {
            delay(5_000)
            if (_test.value.running && _test.value.success == null) {
                testAdvertiser.stop()
                _test.value = AdvTestState(
                    running = false,
                    success = null,
                    message = "Android did not answer within 5 seconds. Turn Bluetooth off and on and test again. " +
                        "If it keeps happening, use this device as the SCANNER.",
                )
            }
        }

        testAdvertiser.start(payload, AdvMode.BALANCED, TxPower.MEDIUM) { result ->
            testJob?.cancel()
            when (result) {
                is BleAdvertiser.Result.Started -> {
                    _test.value = AdvTestState(
                        running = true,
                        success = true,
                        message = "Android confirmed advertising. This device CAN be advertiser A or B.",
                    )
                    testJob = scope.launch {
                        delay(2_000)
                        testAdvertiser.stop()
                        _test.update { it.copy(running = false) }
                    }
                }
                is BleAdvertiser.Result.Failed -> _test.value = AdvTestState(
                    running = false,
                    success = false,
                    message = result.message + " -> Use this device as the SCANNER.",
                )
            }
        }
    }

    /** Stops a test in progress and re-enables the test button. A finished result is kept. */
    private fun cancelRunningTest(messageIfUnfinished: String) {
        if (!_test.value.running) return
        testJob?.cancel()
        testAdvertiser.stop()
        _test.update { if (it.success == null) AdvTestState(message = messageIfUnfinished) else it.copy(running = false) }
    }

    private fun modeName(mode: Int) = AdvMode.fromCode(mode)?.csvName ?: "code $mode"
    private fun txName(tx: Int) = TxPower.fromCode(tx)?.csvName ?: "code $tx"
}
