package io.github.jlojkasek.rideintervals

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.ArrayAdapter

internal fun Context.hasTrainerBluetoothPermissions(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
        checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

@SuppressLint("MissingPermission")
internal class TrainerPicker(private val activity: Activity) {
    private val handler = Handler(Looper.getMainLooper())
    private var scanner: BluetoothLeScanner? = null
    private var callback: ScanCallback? = null
    private var dialog: AlertDialog? = null

    fun show(onSelected: (String, String) -> Unit) {
        close()
        val scanner = if (activity.hasTrainerBluetoothPermissions()) {
            runCatching { activity.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner }.getOrNull()
        } else null
        if (scanner == null) {
            AlertDialog.Builder(activity).setMessage(activity.getString(R.string.enable_bluetooth))
                .setPositiveButton(R.string.ok, null).show()
            return
        }

        val devices = linkedMapOf<String, String>()
        val labels = ArrayAdapter<String>(activity, android.R.layout.simple_list_item_1)
        val dialog = AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.scanning_for_trainer))
            .setAdapter(labels) { _, position ->
                devices.entries.elementAtOrNull(position)?.let { onSelected(it.key, it.value) }
            }
            .setNegativeButton(R.string.cancel, null)
            .create()
        this.dialog = dialog
        dialog.setOnDismissListener { close() }
        dialog.show()

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: runCatching { result.device.name }.getOrNull()
                val advertisesFtms = result.scanRecord?.serviceUuids.orEmpty().any { it.uuid == Ftms.service }
                if (!advertisesFtms && name?.startsWith("Zwift Hub", ignoreCase = true) != true) return
                val address = result.device.address
                handler.post {
                    if (this@TrainerPicker.callback !== this || address in devices) return@post
                    val label = name ?: activity.getString(R.string.ftms_trainer)
                    devices[address] = label
                    labels.add("$label · ${address.takeLast(5)}")
                }
            }

            override fun onScanFailed(errorCode: Int) {
                handler.post {
                    if (this@TrainerPicker.callback === this) {
                        dialog.setTitle(activity.getString(R.string.bluetooth_scan_failed))
                        stopScan()
                    }
                }
            }
        }
        this.scanner = scanner
        this.callback = callback
        try {
            scanner.startScan(
                emptyList(),
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
                callback,
            )
            handler.postDelayed({
                if (devices.isEmpty()) dialog.setTitle(activity.getString(R.string.no_ftms_trainers))
                else dialog.setTitle(activity.getString(R.string.select_trainer))
                stopScan()
            }, 12_000)
        } catch (_: SecurityException) {
            dialog.setTitle(activity.getString(R.string.bluetooth_permission_missing))
            stopScan()
        }
    }

    fun close() {
        stopScan()
        val active = dialog
        dialog = null
        active?.setOnDismissListener(null)
        active?.dismiss()
    }

    private fun stopScan() {
        handler.removeCallbacksAndMessages(null)
        callback?.let { runCatching { scanner?.stopScan(it) } }
        callback = null
        scanner = null
    }
}
