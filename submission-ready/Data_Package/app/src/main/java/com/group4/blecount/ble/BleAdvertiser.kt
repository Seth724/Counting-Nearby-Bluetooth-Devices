package com.group4.blecount.ble

import android.annotation.SuppressLint
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.os.ParcelUuid
import com.group4.blecount.core.AdvMode
import com.group4.blecount.core.PacketFormat
import com.group4.blecount.core.TxPower

/**
 * Thin wrapper around Android's BluetoothLeAdvertiser.
 *
 * Android API used: BluetoothLeAdvertiser.startAdvertising(AdvertiseSettings, AdvertiseData, AdvertiseCallback).
 * Android tells us the result later through AdvertiseCallback; only onStartSuccess means the
 * radio is really advertising. Callbacks arrive on the main thread.
 */
class BleAdvertiser(private val support: BleSupport) {

    sealed interface Result {
        /** Android confirmed advertising. Values are what Android actually applied. */
        data class Started(val txPowerInEffect: Int, val modeInEffect: Int) : Result
        data class Failed(val message: String) : Result
    }

    private var activeCallback: AdvertiseCallback? = null

    // Permissions are checked with BleSupport.problems(ADVERTISER) before start() is called,
    // and a SecurityException is caught below in case they were revoked meanwhile.
    @SuppressLint("MissingPermission")
    fun start(payload: ByteArray, mode: AdvMode, txPower: TxPower, onResult: (Result) -> Unit) {
        stop()
        if (!support.isBluetoothOn()) {
            onResult(Result.Failed("Bluetooth is off. Turn it on and try again."))
            return
        }
        val advertiser = support.adapter?.bluetoothLeAdvertiser
        if (advertiser == null) {
            onResult(Result.Failed("Android gives this device no BLE advertiser, so it probably cannot advertise. Use it as the SCANNER."))
            return
        }

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(
                when (mode) {
                    AdvMode.LOW_POWER -> AdvertiseSettings.ADVERTISE_MODE_LOW_POWER
                    AdvMode.BALANCED -> AdvertiseSettings.ADVERTISE_MODE_BALANCED
                    AdvMode.LOW_LATENCY -> AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY
                },
            )
            .setTxPowerLevel(
                when (txPower) {
                    TxPower.ULTRA_LOW -> AdvertiseSettings.ADVERTISE_TX_POWER_ULTRA_LOW
                    TxPower.LOW -> AdvertiseSettings.ADVERTISE_TX_POWER_LOW
                    TxPower.MEDIUM -> AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM
                    TxPower.HIGH -> AdvertiseSettings.ADVERTISE_TX_POWER_HIGH
                },
            )
            .setConnectable(false) // nobody needs to connect; we only broadcast
            .setTimeout(0) // keep advertising until Stop
            .build()

        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false) // privacy: never broadcast the phone's name
            .setIncludeTxPowerLevel(false)
            .addServiceData(ParcelUuid(PacketFormat.PROJECT_UUID), payload)
            .build()

        val callback = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
                if (activeCallback !== this) return // Stop was pressed meanwhile
                onResult(Result.Started(settingsInEffect.txPowerLevel, settingsInEffect.mode))
            }

            override fun onStartFailure(errorCode: Int) {
                if (activeCallback !== this) return
                activeCallback = null
                onResult(Result.Failed(BleErrors.advertiseError(errorCode)))
            }
        }

        activeCallback = callback
        try {
            advertiser.startAdvertising(settings, data, callback)
        } catch (e: SecurityException) {
            activeCallback = null
            onResult(Result.Failed("Permission missing: allow \"Nearby devices\" and try again."))
        } catch (e: IllegalStateException) {
            activeCallback = null
            onResult(Result.Failed("Bluetooth is not ready (${e.message}). Turn it off and on, then try again."))
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        val callback = activeCallback ?: return
        activeCallback = null
        try {
            support.adapter?.bluetoothLeAdvertiser?.stopAdvertising(callback)
        } catch (e: Exception) {
            // Bluetooth already off or permission revoked: advertising has stopped anyway.
        }
    }
}
