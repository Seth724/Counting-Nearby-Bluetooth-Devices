package com.group4.blecount.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

enum class DeviceRole { SCANNER, ADVERTISER }

/** Things that stop the app from scanning/advertising, each with a plain-English explanation. */
enum class BleProblem(val title: String, val explanation: String) {
    NO_BLE(
        "No Bluetooth Low Energy",
        "This device does not have BLE hardware, so it cannot take part.",
    ),
    PERMISSION_MISSING(
        "Permission needed",
        "Allow the \"Nearby devices\" permission (Android 12+) or \"Location\" permission (Android 11 and older).",
    ),
    BLUETOOTH_OFF(
        "Bluetooth is off",
        "Turn Bluetooth on.",
    ),
    LOCATION_OFF(
        "Location is off",
        "On Android 11 and older, Android only delivers BLE scan results while the Location switch is on. " +
            "We do not use your location.",
    ),
}

/**
 * Checks for Bluetooth hardware, permissions, and the Bluetooth/Location switches.
 * Every screen that scans or advertises calls [problems] first and shows a fix button for each problem.
 */
class BleSupport(private val context: Context) {

    private val manager: BluetoothManager? = context.getSystemService(BluetoothManager::class.java)
    val adapter: BluetoothAdapter? get() = manager?.adapter

    fun hasBle(): Boolean =
        adapter != null && context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    fun isBluetoothOn(): Boolean = try {
        adapter?.isEnabled == true
    } catch (e: SecurityException) {
        false
    }

    /** Runtime permissions needed for a role. They differ between Android versions. */
    fun requiredPermissions(role: DeviceRole): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Android 12+: "Nearby devices" group. CONNECT is only for the "Turn on Bluetooth?" dialog.
            when (role) {
                DeviceRole.SCANNER -> arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
                DeviceRole.ADVERTISER -> arrayOf(Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT)
            }
        } else {
            // Android 8-11: scanning needs location permission; advertising needs no runtime permission.
            when (role) {
                DeviceRole.SCANNER -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
                DeviceRole.ADVERTISER -> emptyArray()
            }
        }

    fun missingPermissions(role: DeviceRole): List<String> =
        requiredPermissions(role).filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }

    /** Can we show Android's "Turn on Bluetooth?" dialog? (Needs BLUETOOTH_CONNECT on Android 12+.) */
    fun canRequestEnable(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Only Android 11 and older need the Location switch on for BLE scanning. */
    fun locationSwitchNeeded(role: DeviceRole): Boolean =
        role == DeviceRole.SCANNER && Build.VERSION.SDK_INT <= Build.VERSION_CODES.R

    fun isLocationOn(): Boolean {
        val lm = context.getSystemService(LocationManager::class.java) ?: return false
        return LocationManagerCompat.isLocationEnabled(lm)
    }

    fun problems(role: DeviceRole): List<BleProblem> {
        if (!hasBle()) return listOf(BleProblem.NO_BLE)
        val list = mutableListOf<BleProblem>()
        if (missingPermissions(role).isNotEmpty()) list += BleProblem.PERMISSION_MISSING
        if (!isBluetoothOn()) list += BleProblem.BLUETOOTH_OFF
        if (locationSwitchNeeded(role) && !isLocationOn()) list += BleProblem.LOCATION_OFF
        return list
    }

    /** Facts about this device's Bluetooth chip, shown on the Device Check screen (useful for the report). */
    @SuppressLint("MissingPermission") // all calls are wrapped; a SecurityException just shows "Unknown"
    fun capabilityReport(): List<Pair<String, String>> {
        val a = adapter
        val on = isBluetoothOn()
        fun yesNo(b: Boolean) = if (b) "Yes" else "No"
        fun ask(block: () -> Boolean): String =
            if (a == null || !on) "Turn Bluetooth on to check" else try {
                yesNo(block())
            } catch (e: Exception) {
                "Unknown"
            }

        val maxAdvBytes = if (a == null || !on) "Turn Bluetooth on to check" else try {
            a.leMaximumAdvertisingDataLength.toString()
        } catch (e: Exception) {
            "Unknown"
        }
        val location = if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.R) {
            if (isLocationOn()) "Needed for scanning - currently ON" else "Needed for scanning - currently OFF"
        } else {
            "Not needed (Android 12+)"
        }
        return listOf(
            "Device" to DeviceInfo.model,
            "Android version" to DeviceInfo.android,
            "Bluetooth LE hardware" to yesNo(hasBle()),
            "Bluetooth switched on" to yesNo(on),
            "Android reports multi-advertising support" to ask { a!!.isMultipleAdvertisementSupported },
            "Hardware scan filtering" to ask { a!!.isOffloadedFilteringSupported },
            "Hardware scan batching" to ask { a!!.isOffloadedScanBatchingSupported },
            "LE extended advertising" to ask { a!!.isLeExtendedAdvertisingSupported },
            "LE 2M PHY" to ask { a!!.isLe2MPhySupported },
            "Max advertising data (bytes)" to maxAdvBytes,
            "Scanner permissions granted" to yesNo(missingPermissions(DeviceRole.SCANNER).isEmpty()),
            "Advertiser permissions granted" to yesNo(missingPermissions(DeviceRole.ADVERTISER).isEmpty()),
            "Location switch" to location,
        )
    }
}

/** Model and Android version of this device, written into runs.csv for the scanner. */
object DeviceInfo {
    val model: String get() = "${Build.MANUFACTURER} ${Build.MODEL}"
    val android: String get() = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
}

/** Turns Android's numeric error codes into messages a person can act on. */
object BleErrors {
    fun advertiseError(code: Int): String = when (code) {
        AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE ->
            "Error 1 (data too large): the packet does not fit in an advertisement."
        AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS ->
            "Error 2 (too many advertisers): all advertising slots are busy. Close other Bluetooth apps, " +
                "turn Bluetooth off and on, then try again."
        AdvertiseCallback.ADVERTISE_FAILED_ALREADY_STARTED ->
            "Error 3 (already started). Press Stop, wait a few seconds, then Start."
        AdvertiseCallback.ADVERTISE_FAILED_INTERNAL_ERROR ->
            "Error 4 (internal Bluetooth error). Turn Bluetooth off and on, then try again."
        AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED ->
            "Error 5 (feature unsupported): this device cannot send BLE advertisements. Use it as the SCANNER."
        else -> "Advertising failed with error code $code."
    }

    fun scanError(code: Int): String = when (code) {
        1 -> "Scan error 1 (already started). Wait 15 s and try again."
        2 -> "Scan error 2 (registration failed): Android could not register the scan. Turn Bluetooth off and on; " +
            "if it repeats, restart the device. This often means scans were started too often."
        3 -> "Scan error 3 (internal error). Turn Bluetooth off and on, then try again."
        4 -> "Scan error 4 (feature unsupported): this device cannot perform this BLE scan."
        5 -> "Scan error 5 (out of hardware resources). Restart Bluetooth and close other Bluetooth apps."
        6 -> "Scan error 6 (scanning too frequently): Android blocked the scan because scans were started too " +
            "often. Wait 30 s before trying again."
        else -> "Scan failed with error code $code."
    }
}
