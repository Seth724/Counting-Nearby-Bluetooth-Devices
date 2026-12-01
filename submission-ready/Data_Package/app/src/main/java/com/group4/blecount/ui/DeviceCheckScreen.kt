package com.group4.blecount.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.group4.blecount.BleCountApp
import com.group4.blecount.ble.DeviceRole

/**
 * Answers "which role can this device play?". Every BLE device can scan, but many budget phones
 * cannot advertise. The only reliable test is to try, so this screen has a test button.
 */
@Composable
fun DeviceCheckScreen(app: BleCountApp, onBack: () -> Unit) {
    val test by app.advertiseController.testState.collectAsState()
    val tick = rememberTicker(1_000)
    val report = remember(tick) { app.support.capabilityReport() }

    ScreenColumn(title = "Check this device", onBack = onBack) {
        StatusCard(
            "Scanner role",
            if (app.support.hasBle()) "Yes - every device with Bluetooth LE can scan." else "No - this device has no Bluetooth LE.",
            if (app.support.hasBle()) Tone.OK else Tone.ERROR,
        )
        StatusCard(
            title = "Advertiser role (A or B)",
            body = test.message ?: "Not tested yet. Press TEST ADVERTISING below.",
            tone = when (test.success) {
                true -> Tone.OK
                false -> Tone.ERROR
                null -> Tone.NEUTRAL
            },
        )

        val readiness = rememberBleReadiness(app.support, DeviceRole.ADVERTISER)
        ReadinessPanel(readiness)
        BigButton(
            "TEST ADVERTISING (2 seconds)",
            { app.advertiseController.runAdvertisingTest() },
            enabled = readiness.ready && !test.running,
        )

        SectionTitle("Details - copy these into your report")
        for ((key, value) in report) KeyValueRow(key, value)
        BodyText(
            "\"Multi-advertising support\" is only Android's hint. The TEST ADVERTISING result above is what counts.",
            Grey,
        )
    }
}
