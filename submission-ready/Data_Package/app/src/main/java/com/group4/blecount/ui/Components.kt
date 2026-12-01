package com.group4.blecount.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.group4.blecount.ble.BleProblem
import com.group4.blecount.ble.BleSupport
import com.group4.blecount.ble.DeviceRole
import kotlinx.coroutines.delay

// ---------- colours ----------

val Blue = Color(0xFF1565C0)
val Green = Color(0xFF2E7D32)
val Red = Color(0xFFC62828)
val Grey = Color(0xFF546E7A)

/** Colour pairs for status cards: light background + dark text (readable in sunlight). */
enum class Tone(val background: Color, val text: Color) {
    OK(Color(0xFFE8F5E9), Color(0xFF1B5E20)),
    WARN(Color(0xFFFFF4D6), Color(0xFF6D4C00)),
    ERROR(Color(0xFFFFEBEE), Color(0xFFB71C1C)),
    INFO(Color(0xFFE3F2FD), Color(0xFF0D47A1)),
    NEUTRAL(Color(0xFFF1F3F4), Color(0xFF202124)),
}

@Composable
fun BleCountTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(primary = Blue, secondary = Grey, background = Color.White, surface = Color.White),
        content = content,
    )
}

// ---------- layout ----------

/** Scrollable full-screen column with a title and an optional Back button. */
@Composable
fun ScreenColumn(title: String, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = Color.White) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    TextButton(onClick = onBack) { Text("< Back", fontSize = 18.sp) }
                    Spacer(Modifier.width(4.dp))
                }
                Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
            content()
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
}

@Composable
fun BodyText(text: String, color: Color = Color(0xFF37474F)) {
    Text(text, fontSize = 16.sp, color = color)
}

// ---------- buttons ----------

@Composable
fun BigButton(text: String, onClick: () -> Unit, enabled: Boolean = true, color: Color = Blue) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color),
    ) {
        Text(text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

@Composable
fun BigOutlinedButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
        shape = RoundedCornerShape(14.dp),
    ) {
        Text(text, fontSize = 18.sp, textAlign = TextAlign.Center)
    }
}

/** A row of buttons where exactly one is selected (filled) and the others are outlined. */
@Composable
fun <T> ChoiceRow(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            for (option in options) {
                val mod = Modifier.weight(1f).heightIn(min = 54.dp)
                if (option == selected) {
                    Button(onClick = { onSelect(option) }, enabled = enabled, modifier = mod, shape = RoundedCornerShape(12.dp)) {
                        Text(label(option), fontSize = 17.sp, textAlign = TextAlign.Center)
                    }
                } else {
                    OutlinedButton(onClick = { onSelect(option) }, enabled = enabled, modifier = mod, shape = RoundedCornerShape(12.dp)) {
                        Text(label(option), fontSize = 17.sp, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
fun CheckRow(checked: Boolean, onChange: (Boolean) -> Unit, text: String, enabled: Boolean = true) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.width(10.dp))
        Text(text, fontSize = 17.sp)
    }
}

// ---------- status ----------

@Composable
fun StatusCard(title: String, body: String? = null, tone: Tone = Tone.NEUTRAL, big: Boolean = false) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = tone.background),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = tone.text, fontSize = if (big) 30.sp else 19.sp, fontWeight = FontWeight.Bold)
            if (!body.isNullOrBlank()) Text(body, color = tone.text, fontSize = 16.sp)
        }
    }
}

@Composable
fun KeyValueRow(key: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(key, fontSize = 15.sp, color = Grey, modifier = Modifier.weight(1.2f))
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

/** A number that increases every [periodMs]; reading it makes a screen refresh regularly. */
@Composable
fun rememberTicker(periodMs: Long): Int {
    val tick by produceState(initialValue = 0, periodMs) {
        while (true) {
            delay(periodMs)
            value += 1
        }
    }
    return tick
}

// ---------- readiness (permissions, Bluetooth, Location) ----------

/** Current problems for one role, plus a way to re-check immediately after a dialog closes. */
class BleReadiness(val support: BleSupport, val role: DeviceRole, val problems: List<BleProblem>, val recheck: () -> Unit) {
    val ready: Boolean get() = problems.isEmpty()
}

/**
 * Re-checks permissions and the Bluetooth/Location switches once per second, so the screen
 * updates by itself when the user comes back from Settings.
 */
@Composable
fun rememberBleReadiness(support: BleSupport, role: DeviceRole): BleReadiness {
    val tick = rememberTicker(1_000)
    var refresh by remember { mutableIntStateOf(0) }
    val problems = remember(tick, refresh) { support.problems(role) }
    return BleReadiness(support, role, problems) { refresh++ }
}

/** Shows every problem that blocks scanning/advertising, each with a button that fixes it. */
@Composable
fun ReadinessPanel(readiness: BleReadiness) {
    val context = LocalContext.current
    val support = readiness.support
    val role = readiness.role
    val problems = readiness.problems

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { readiness.recheck() }
    val enableLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { readiness.recheck() }

    fun openSettings(action: String, uri: Uri? = null) {
        try {
            context.startActivity(Intent(action).apply { if (uri != null) data = uri })
        } catch (e: Exception) {
            context.startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    for (problem in problems) {
        StatusCard(problem.title, problem.explanation, if (problem == BleProblem.NO_BLE) Tone.ERROR else Tone.WARN)
        when (problem) {
            BleProblem.PERMISSION_MISSING -> {
                BigButton("Allow permission", { permissionLauncher.launch(support.requiredPermissions(role)) })
                TextButton(onClick = {
                    openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                }) { Text("Button does nothing? Open app settings > Permissions", fontSize = 15.sp) }
            }
            BleProblem.BLUETOOTH_OFF -> BigButton("Turn on Bluetooth", {
                try {
                    if (support.canRequestEnable()) {
                        enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                    } else {
                        openSettings(Settings.ACTION_BLUETOOTH_SETTINGS)
                    }
                } catch (e: Exception) {
                    openSettings(Settings.ACTION_BLUETOOTH_SETTINGS)
                }
            })
            BleProblem.LOCATION_OFF -> BigButton("Open Location settings", { openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS) })
            BleProblem.NO_BLE -> Unit
        }
    }
}
