package com.group4.blecount.ble

import android.annotation.SuppressLint
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.os.ParcelUuid
import com.group4.blecount.core.PacketFormat
import com.group4.blecount.core.ScanModeOption

/**
 * What we keep from one Android ScanResult. Note what is NOT here: no Bluetooth address and
 * no device name. We never read them, so they cannot end up in our data.
 */
class RawAdvertisement(
    /** When Android's Bluetooth stack handled the packet, in SystemClock.elapsedRealtimeNanos() time. */
    val timestampNanos: Long,
    val rssiDbm: Int,
    /** Our project's service data bytes, or null if the packet has none. */
    val serviceData: ByteArray?,
)

/**
 * Thin wrapper around Android's BluetoothLeScanner.
 *
 * Android APIs used: BluetoothLeScanner.startScan(List<ScanFilter>, ScanSettings, ScanCallback),
 * stopScan(ScanCallback). Results arrive on the main thread in ScanCallback.onScanResult.
 */
class BleScanner(private val support: BleSupport) {

    private var activeCallback: ScanCallback? = null

    /**
     * Starts one continuous scan. Returns null if Android accepted the request, otherwise an
     * error message. Later failures are reported through [onFailure].
     */
    // Permissions are checked with BleSupport.problems(SCANNER) before start() is called,
    // and a SecurityException is caught below in case they were revoked meanwhile.
    @SuppressLint("MissingPermission")
    fun start(
        mode: ScanModeOption,
        useOsFilter: Boolean,
        onAdvertisement: (RawAdvertisement) -> Unit,
        onFailure: (String) -> Unit,
    ): String? {
        stop()
        if (!support.isBluetoothOn()) return "Bluetooth is off."
        val scanner = support.adapter?.bluetoothLeScanner
            ?: return "Android did not provide a BLE scanner (is Bluetooth on?)."

        val settings = ScanSettings.Builder()
            .setScanMode(
                when (mode) {
                    // Android listens only part of the time (on most devices about 0.5 s every 5 s).
                    ScanModeOption.LOW_POWER -> ScanSettings.SCAN_MODE_LOW_POWER
                    // Android listens continuously.
                    ScanModeOption.LOW_LATENCY -> ScanSettings.SCAN_MODE_LOW_LATENCY
                },
            )
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES) // every packet, not just the first
            .setReportDelay(0) // deliver each result immediately (no batching)
            .build()

        // Normal mode: Android itself drops every packet that is not ours (fewer callbacks, and
        // Samsung devices block unfiltered scans when the screen is off).
        // Troubleshooting mode: an empty filter lets everything through and the app filters alone.
        val filters = listOf(if (useOsFilter) projectFilter() else ScanFilter.Builder().build())

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (activeCallback === this) onAdvertisement(result.toRaw())
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                if (activeCallback === this) results.forEach { onAdvertisement(it.toRaw()) }
            }

            override fun onScanFailed(errorCode: Int) {
                if (activeCallback !== this) return
                activeCallback = null
                onFailure(BleErrors.scanError(errorCode))
            }
        }

        activeCallback = callback
        return try {
            scanner.startScan(filters, settings, callback)
            null
        } catch (e: SecurityException) {
            activeCallback = null
            "Permission missing: allow the scan permission and try again."
        } catch (e: IllegalStateException) {
            activeCallback = null
            "Bluetooth is not ready (${e.message})."
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        val callback = activeCallback ?: return
        activeCallback = null
        try {
            support.adapter?.bluetoothLeScanner?.stopScan(callback)
        } catch (e: Exception) {
            // Bluetooth already off: the scan has stopped anyway.
        }
    }

    companion object {
        private val PROJECT_PARCEL_UUID = ParcelUuid(PacketFormat.PROJECT_UUID)

        /** Matches packets carrying our project UUID whose first data byte is our format version. */
        fun projectFilter(): ScanFilter = ScanFilter.Builder()
            .setServiceData(PROJECT_PARCEL_UUID, byteArrayOf(PacketFormat.VERSION), byteArrayOf(0xFF.toByte()))
            .build()

        private fun ScanResult.toRaw() = RawAdvertisement(
            timestampNanos = timestampNanos,
            rssiDbm = rssi,
            serviceData = scanRecord?.getServiceData(PROJECT_PARCEL_UUID),
        )
    }
}
