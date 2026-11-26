package io.github.jlojkasek.rideintervals

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.roundToInt

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
internal class FtmsTrainer(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var control: BluetoothGattCharacteristic? = null
    private var bikeData: BluetoothGattCharacteristic? = null
    private var range: TrainerPowerRange? = null
    private var ready = false
    private var controlled = false
    private var started = false
    private var touchedPower = false
    private var closing = false
    private var desired: IntRange? = null
    private var applied: Int? = null
    private var pending: ByteArray? = null
    private var error: Int? = null
    private val samples = ArrayDeque<TimedReading>()
    private var latestCadence: TimedReading? = null
    private val timeout = Runnable { fail(R.string.trainer_timeout) }

    val connected: Boolean get() = gatt != null && !closing

    fun status(displayContext: Context): String {
        val appliedWatts = applied
        val fault = error
        if (fault != null) return displayContext.getString(fault)
        if (started && pending == null && appliedWatts != null) {
            return displayContext.getString(R.string.erg_watts, appliedWatts)
        }
        return displayContext.getString(when {
            closing -> R.string.erg_disconnecting
            gatt == null -> R.string.erg_off
            !ready -> R.string.trainer_connecting
            pending != null -> R.string.erg_setting
            desired?.let { range?.targetWithin(it) == null } == true -> R.string.erg_out_of_range
            else -> R.string.trainer_connected
        })
    }

    fun power(now: Long): Int? {
        while (samples.firstOrNull()?.freshAt(now) == false) samples.removeFirst()
        return if (connected && samples.isNotEmpty()) samples.map { it.value }.average().roundToInt() else null
    }

    fun latestPower(now: Long): TimedReading? = samples.lastOrNull()?.takeIf { connected && it.freshAt(now) }
    fun cadence(now: Long): Int? = latestCadence?.takeIf { connected && it.freshAt(now) }?.value

    fun connect(address: String) {
        if (gatt != null) return
        error = null
        if (!context.hasTrainerBluetoothPermissions()) {
            error = R.string.bluetooth_permission_missing
            return
        }
        try {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            gatt = adapter?.getRemoteDevice(address)?.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            if (gatt != null) armTimeout(12_000) else error = R.string.trainer_unreachable
        } catch (_: IllegalArgumentException) {
            error = R.string.reselect_trainer
        } catch (_: SecurityException) {
            error = R.string.bluetooth_permission_missing
        }
    }

    fun setTarget(target: IntRange?) {
        if (gatt == null || closing || desired == target) return
        desired = target
        pump()
    }

    fun disconnect() {
        if (gatt == null || closing) return
        desired = null
        closing = true
        if (!ready) clear() else pump()
    }

    private fun pump() {
        if (!ready || pending != null) return
        val watts = if (closing) null else desired?.let { range?.targetWithin(it) }
        when {
            watts == null && touchedPower -> send(byteArrayOf(Ftms.STOP.toByte(), 1))
            watts == null && closing -> clear()
            watts == null -> Unit
            !controlled -> send(byteArrayOf(Ftms.REQUEST_CONTROL.toByte()))
            watts != applied -> send(Ftms.powerCommand(watts))
            !started -> send(byteArrayOf(Ftms.START.toByte()))
        }
    }

    private fun send(command: ByteArray) {
        val characteristic = control ?: return fail(R.string.trainer_control_missing)
        val connection = gatt ?: return
        pending = command
        if (command[0].toInt() == Ftms.TARGET_POWER) touchedPower = true
        if (writeControl(connection, characteristic, command)) armTimeout()
        else fail(R.string.trainer_command_failed)
    }

    private fun writeControl(
        connection: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        command: ByteArray,
    ): Boolean = runCatching {
        val type = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            connection.writeCharacteristic(characteristic, command, type) == BluetoothStatusCodes.SUCCESS
        } else {
            characteristic.writeType = type
            characteristic.value = command
            connection.writeCharacteristic(characteristic)
        }
    }.getOrDefault(false)

    private fun controlResponse(value: ByteArray) {
        val command = pending ?: return
        val opcode = command[0].toInt()
        val result = Ftms.response(value, opcode) ?: return
        if (result != 1) return fail(if (result == 5) R.string.trainer_control_unavailable else R.string.trainer_command_declined)
        main.removeCallbacks(timeout)
        pending = null
        when (opcode) {
            Ftms.REQUEST_CONTROL -> controlled = true
            Ftms.TARGET_POWER -> applied = (command[1].toInt() and 0xff) or ((command[2].toInt() and 0xff) shl 8)
            Ftms.START -> started = true
            Ftms.STOP -> {
                started = false
                touchedPower = false
                applied = null
            }
        }
        pump()
    }

    private fun on(connection: BluetoothGatt, event: () -> Unit) {
        main.post { if (connection === gatt && error == null) event() }
    }

    private fun read(connection: BluetoothGatt, characteristic: BluetoothGattCharacteristic?) {
        if (characteristic != null && runCatching { connection.readCharacteristic(characteristic) }.getOrDefault(false)) armTimeout()
        else fail(R.string.ftms_data_missing)
    }

    private fun subscribe(
        connection: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic?,
        enableValue: ByteArray,
    ) {
        val descriptor = characteristic?.getDescriptor(Ftms.cccd)
        val success = descriptor != null && runCatching {
            if (!connection.setCharacteristicNotification(characteristic, true)) false
            else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                connection.writeDescriptor(descriptor, enableValue) == BluetoothStatusCodes.SUCCESS
            } else {
                descriptor.value = enableValue
                connection.writeDescriptor(descriptor)
            }
        }.getOrDefault(false)
        if (success) armTimeout() else fail(R.string.ftms_notifications_missing)
    }

    private fun armTimeout(ms: Long = 4500) {
        main.removeCallbacks(timeout)
        main.postDelayed(timeout, ms)
    }

    private fun fail(message: Int, bestEffortStop: Boolean = true) {
        error = message
        main.removeCallbacks(timeout)
        val connection = gatt
        val characteristic = control
        if (bestEffortStop && touchedPower && controlled && connection != null && characteristic != null &&
            pending?.firstOrNull()?.toInt() != Ftms.STOP) {
            if (writeControl(connection, characteristic, byteArrayOf(Ftms.STOP.toByte(), 1))) {
                closing = true
                main.postDelayed({ if (gatt === connection) clear() }, 600)
                return
            }
        }
        clear()
    }

    private fun clear() {
        main.removeCallbacks(timeout)
        val connection = gatt
        gatt = null
        control = null
        bikeData = null
        range = null
        desired = null
        applied = null
        pending = null
        samples.clear()
        latestCadence = null
        ready = false
        controlled = false
        started = false
        touchedPower = false
        closing = false
        runCatching { connection?.disconnect() }
        runCatching { connection?.close() }
    }

    private fun characteristicRead(connection: BluetoothGatt, id: java.util.UUID, value: ByteArray, status: Int) = on(connection) {
        if (status != BluetoothGatt.GATT_SUCCESS) return@on fail(R.string.trainer_read_failed)
        when (id) {
            Ftms.feature -> {
                if (!Ftms.supportsPower(value)) return@on fail(R.string.trainer_erg_not_supported)
                read(connection, connection.getService(Ftms.service)?.getCharacteristic(Ftms.powerRange))
            }
            Ftms.powerRange -> {
                range = Ftms.readPowerRange(value) ?: return@on fail(R.string.trainer_invalid_watt_range)
                subscribe(connection, control, BluetoothGattDescriptor.ENABLE_INDICATION_VALUE)
            }
        }
    }

    private fun characteristicChanged(connection: BluetoothGatt, id: java.util.UUID, value: ByteArray) = on(connection) {
        when (id) {
            Ftms.control -> controlResponse(value)
            Ftms.bikeData -> {
                val now = SystemClock.elapsedRealtime()
                Ftms.indoorPower(value)?.let {
                    if (samples.size >= 60) samples.removeFirst()
                    samples.addLast(TimedReading(it, now))
                }
                Ftms.indoorCadence(value)?.let { latestCadence = TimedReading(it, now) }
            }
            Ftms.machineStatus -> if (value.firstOrNull() == Ftms.CONTROL_LOST.toByte()) {
                fail(R.string.trainer_control_lost, bestEffortStop = false)
            }
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(connection: BluetoothGatt, status: Int, newState: Int) = on(connection) {
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                if (runCatching { connection.discoverServices() }.getOrDefault(false)) armTimeout()
                else fail(R.string.ftms_discovery_failed)
            } else if (status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED) {
                fail(R.string.trainer_connection_lost, bestEffortStop = false)
            }
        }

        override fun onServicesDiscovered(connection: BluetoothGatt, status: Int) = on(connection) {
            val service = connection.getService(Ftms.service)
            if (status != BluetoothGatt.GATT_SUCCESS || service == null) return@on fail(R.string.ftms_control_missing)
            control = service.getCharacteristic(Ftms.control)
            bikeData = service.getCharacteristic(Ftms.bikeData)
            if (control == null) return@on fail(R.string.ftms_control_missing)
            read(connection, service.getCharacteristic(Ftms.feature))
        }

        override fun onCharacteristicRead(connection: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                characteristicRead(connection, characteristic.uuid, characteristic.value?.copyOf() ?: byteArrayOf(), status)
            }
        }

        override fun onCharacteristicRead(connection: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) =
            characteristicRead(connection, characteristic.uuid, value, status)

        override fun onCharacteristicChanged(connection: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                characteristicChanged(connection, characteristic.uuid, characteristic.value?.copyOf() ?: byteArrayOf())
            }
        }

        override fun onCharacteristicChanged(connection: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) =
            characteristicChanged(connection, characteristic.uuid, value)

        override fun onDescriptorWrite(connection: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) = on(connection) {
            val id = descriptor.characteristic.uuid
            val machineStatus = connection.getService(Ftms.service)?.getCharacteristic(Ftms.machineStatus)
            if (id == Ftms.control && status != BluetoothGatt.GATT_SUCCESS) return@on fail(R.string.ftms_control_timeout)
            if (id == Ftms.control && bikeData?.getDescriptor(Ftms.cccd) != null) {
                subscribe(connection, bikeData, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else if (id != Ftms.machineStatus && machineStatus?.getDescriptor(Ftms.cccd) != null) {
                subscribe(connection, machineStatus, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                main.removeCallbacks(timeout)
                ready = true
                pump()
            }
        }

        override fun onCharacteristicWrite(connection: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) = on(connection) {
            if (characteristic.uuid == Ftms.control && status != BluetoothGatt.GATT_SUCCESS) fail(R.string.trainer_command_failed)
        }
    }
}
