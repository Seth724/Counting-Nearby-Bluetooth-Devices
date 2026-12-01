package com.group4.blecount.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.group4.blecount.BleCountApp
import com.group4.blecount.BuildConfig
import com.group4.blecount.ble.DeviceInfo
import com.group4.blecount.core.FormalSchedule
import com.group4.blecount.experiment.AdvPhase

enum class Screen { HOME, ADVERTISE, SCAN, EXPORT, DEVICE_CHECK }

@Composable
fun HomeScreen(app: BleCountApp, onNavigate: (Screen) -> Unit) {
    val adv by app.advertiseController.state.collectAsState()
    val run by app.runController.state.collectAsState()
    val saveError by app.store.writeError.collectAsState()

    ScreenColumn(title = "BLE Count - Group 4", onBack = null) {
        BodyText("CS4473 - Counting Nearby Bluetooth Devices. Install this same app on all three devices and pick a role.")
        saveError?.let { StatusCard("Storage problem", it, Tone.ERROR) }

        app.runController.recoveryMessage?.let { StatusCard("Note", it, Tone.WARN) }
        if (adv.phase == AdvPhase.ADVERTISING) {
            StatusCard("Advertising as ${adv.role.label}", "Open ADVERTISE to see it or to stop it.", Tone.OK)
        }

        BigButton("ADVERTISE  (this device is A or B)", { onNavigate(Screen.ADVERTISE) }, color = Green)
        BigButton("SCAN  (this device counts)", { onNavigate(Screen.SCAN) })
        BigOutlinedButton("Export data (CSV)", { onNavigate(Screen.EXPORT) })
        BigOutlinedButton("Check this device", { onNavigate(Screen.DEVICE_CHECK) })

        StatusCard(
            "Formal runs done on this device: ${run.completedFormal.size} / ${FormalSchedule.slots.size}",
            "Only counts on the scanner. Practice runs are not included.",
            Tone.INFO,
        )
        BodyText("${DeviceInfo.model} - Android ${DeviceInfo.android} - app ${BuildConfig.VERSION_NAME}", Grey)
    }
}
