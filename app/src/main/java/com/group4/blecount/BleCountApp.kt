package com.group4.blecount

import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.group4.blecount.ble.BleScanner
import com.group4.blecount.ble.BleSupport
import com.group4.blecount.data.CsvExporter
import com.group4.blecount.data.RunStore
import com.group4.blecount.experiment.AdvertiseController
import com.group4.blecount.experiment.RunController

/**
 * Created once when the app process starts. Holds the objects that must survive screen
 * changes (the database, the scanner run and the advertiser), so rotating the tablet or moving
 * between screens never loses a run.
 */
class BleCountApp : Application() {

    lateinit var support: BleSupport
        private set
    lateinit var store: RunStore
        private set
    lateinit var runController: RunController
        private set
    lateinit var advertiseController: AdvertiseController
        private set
    lateinit var exporter: CsvExporter
        private set

    override fun onCreate() {
        super.onCreate()
        support = BleSupport(this)
        store = RunStore(this)
        // Any run still "running" belongs to a previous process that was closed: mark it interrupted.
        val recovered = store.markUnfinishedRunsInterrupted()
        runController = RunController(
            store = store,
            scanner = BleScanner(support),
            prefs = getSharedPreferences("blecount", MODE_PRIVATE),
            support = support,
            recoveredRuns = recovered,
        )
        advertiseController = AdvertiseController(support)
        exporter = CsvExporter(this, store)
        listenForBluetoothSwitch()
    }

    /** If Bluetooth is switched off, end a running scan as interrupted and update the advertiser. */
    private fun listenForBluetoothSwitch() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                if (state == BluetoothAdapter.STATE_TURNING_OFF || state == BluetoothAdapter.STATE_OFF) {
                    runController.onBluetoothOff()
                    advertiseController.onBluetoothOff()
                }
            }
        }
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }
}
