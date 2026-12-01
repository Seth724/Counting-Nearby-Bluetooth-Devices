package com.group4.blecount.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.group4.blecount.BleCountApp
import com.group4.blecount.ble.DeviceRole
import com.group4.blecount.core.AdvMode
import com.group4.blecount.core.Role
import com.group4.blecount.core.TxPower
import com.group4.blecount.experiment.AdvPhase
import java.util.Locale

@Composable
fun AdvertiseScreen(app: BleCountApp, onBack: () -> Unit) {
    val controller = app.advertiseController
    val s by controller.state.collectAsState()
    val active = s.phase == AdvPhase.STARTING || s.phase == AdvPhase.ADVERTISING

    // While advertising, Back is disabled so nobody leaves (and later restarts) by accident.
    BackHandler(enabled = active) { }

    ScreenColumn(title = "Advertise", onBack = if (active) null else onBack) {
        val readiness = rememberBleReadiness(app.support, DeviceRole.ADVERTISER)
        ReadinessPanel(readiness)

        ChoiceRow(
            title = "1. Which advertiser is this device?",
            options = listOf(Role.A, Role.B),
            selected = s.role,
            label = { "Advertiser ${it.label}" },
            onSelect = controller::selectRole,
            enabled = !active,
        )

        SectionTitle("2. Advertising settings - must be the SAME on A and B for all runs")
        ChoiceRow(
            title = "Advertise mode",
            options = AdvMode.entries,
            selected = s.advMode,
            label = {
                when (it) {
                    AdvMode.LOW_POWER -> "Low power\n~1/s"
                    AdvMode.BALANCED -> "Balanced\n~4/s"
                    AdvMode.LOW_LATENCY -> "Low latency\n~10/s"
                }
            },
            onSelect = controller::selectMode,
            enabled = !active,
        )
        ChoiceRow(
            title = "Transmit power",
            options = TxPower.entries,
            selected = s.txPower,
            label = { it.displayName },
            onSelect = controller::selectTxPower,
            enabled = !active,
        )
        BodyText("Default for the study: Low power (~1 packet per second) + Medium power.", Grey)

        SectionTitle("3. Status")
        when (s.phase) {
            AdvPhase.IDLE -> StatusCard("Not advertising", s.message ?: "Press START below.", Tone.NEUTRAL)
            AdvPhase.STARTING -> StatusCard("Starting...", "Waiting for Android to confirm.", Tone.WARN)
            AdvPhase.FAILED -> StatusCard("Advertising failed", s.message, Tone.ERROR)
            AdvPhase.ADVERTISING -> {
                val tick = rememberTicker(1_000)
                val runningFor = remember(tick, s.startedAtElapsedMs) {
                    s.startedAtElapsedMs?.let { (SystemClock.elapsedRealtime() - it) / 1000 } ?: 0L
                }
                StatusCard(
                    title = "ADVERTISING  -  ${s.role.label}",
                    body = "Confirmed by Android.\n" +
                        "Check code: ${s.checkCode}  (the scanner shows the same code)\n" +
                        "Running for ${String.format(Locale.US, "%d:%02d", runningFor / 60, runningFor % 60)}\n" +
                        (s.appliedSettings ?: ""),
                    tone = Tone.OK,
                    big = true,
                )
            }
        }

        if (!active) {
            BigButton("START advertising as ${s.role.label}", { controller.start() }, enabled = readiness.ready, color = Green)
        } else {
            BigButton("STOP advertising", { controller.stop() }, color = Red)
        }

        BodyText(
            "Keep this screen open with the device lying still. Do NOT press Stop between or during runs: " +
                "every Start creates a new token, and the scanner would count it as a new device.",
        )
    }
}
