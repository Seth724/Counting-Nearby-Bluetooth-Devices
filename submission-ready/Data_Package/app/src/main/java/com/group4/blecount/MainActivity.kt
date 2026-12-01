package com.group4.blecount

import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.group4.blecount.ui.AdvertiseScreen
import com.group4.blecount.ui.BleCountTheme
import com.group4.blecount.ui.DeviceCheckScreen
import com.group4.blecount.ui.ExportScreen
import com.group4.blecount.ui.HomeScreen
import com.group4.blecount.ui.ScanScreen
import com.group4.blecount.ui.Screen

/** The only Activity. It keeps the screen on and shows one of five screens. */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        // Experiment control: the screen never turns itself off while the app is open
        // (scanner and advertisers alike).
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val app = application as BleCountApp
        setContent {
            BleCountTheme { AppNavigation(app) }
        }
    }

    override fun onStop() {
        super.onStop()
        // The app is no longer visible (home button, power button, another app). A scan run in
        // progress is ended as INTERRUPTED so a background scan never pretends to be a normal run.
        if (!isChangingConfigurations) {
            (application as BleCountApp).runController.onAppLeftForeground()
        }
    }
}

@Composable
private fun AppNavigation(app: BleCountApp) {
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    val goHome = { screen = Screen.HOME }

    BackHandler(enabled = screen != Screen.HOME) { goHome() }

    when (screen) {
        Screen.HOME -> HomeScreen(app, onNavigate = { screen = it })
        Screen.ADVERTISE -> AdvertiseScreen(app, onBack = goHome)
        Screen.SCAN -> ScanScreen(app, onBack = goHome)
        Screen.EXPORT -> ExportScreen(app, onBack = goHome)
        Screen.DEVICE_CHECK -> DeviceCheckScreen(app, onBack = goHome)
    }
}
