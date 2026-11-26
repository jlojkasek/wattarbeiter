package io.github.jlojkasek.rideintervals

import java.util.UUID
import kotlin.math.roundToInt

internal object Ftms {
    private fun uuid(id: String) = UUID.fromString("0000$id-0000-1000-8000-00805f9b34fb")
    val service = uuid("1826")
    val feature = uuid("2acc")
    val powerRange = uuid("2ad8")
    val bikeData = uuid("2ad2")
    val control = uuid("2ad9")
    val machineStatus = uuid("2ada")
    val cccd = uuid("2902")

    const val REQUEST_CONTROL = 0x00
    const val TARGET_POWER = 0x05
    const val START = 0x07
    const val STOP = 0x08
    const val CONTROL_LOST = 0xff

    fun supportsPower(value: ByteArray) = value.size >= 8 && value[4].toInt() and 0x08 != 0

    fun powerCommand(watts: Int) = byteArrayOf(TARGET_POWER.toByte(), watts.toByte(), (watts shr 8).toByte())

    fun response(value: ByteArray, opcode: Int): Int? =
        value.getOrNull(2)?.toInt()?.and(0xff)
            ?.takeIf { value[0] == 0x80.toByte() && value[1].toInt() == opcode }

    fun indoorPower(value: ByteArray): Int? {
        if (value.size < 2) return null
        val flags = u16(value, 0)
        if (flags and 0x40 == 0) return null
        var offset = if (flags and 1 == 0) 4 else 2
        for (bit in 1..5) {
            if (flags and (1 shl bit) != 0) offset += if (bit == 4) 3 else 2
        }
        if (value.size < offset + 2) return null
        return u16(value, offset).toShort().toInt().takeIf { it >= 0 }
    }

    fun indoorCadence(value: ByteArray): Int? {
        if (value.size < 2) return null
        val flags = u16(value, 0)
        if (flags and 0x04 == 0) return null
        var offset = if (flags and 1 == 0) 4 else 2
        if (flags and 2 != 0) offset += 2
        if (value.size < offset + 2) return null
        return (u16(value, offset) * 0.5).roundToInt()
    }

    fun readPowerRange(value: ByteArray): TrainerPowerRange? {
        if (value.size < 6) return null
        val min = u16(value, 0).toShort().toInt().coerceAtLeast(0)
        val max = u16(value, 2).toShort().toInt()
        val step = u16(value, 4)
        return if (max > 0 && min <= max && step > 0) TrainerPowerRange(min, max, step) else null
    }

    private fun u16(value: ByteArray, offset: Int) =
        (value[offset].toInt() and 0xff) or ((value[offset + 1].toInt() and 0xff) shl 8)
}

internal data class TrainerPowerRange(val min: Int, val max: Int, val step: Int) {
    fun targetWithin(target: IntRange): Int? {
        val first = (target.first - min).coerceAtLeast(0)
        val last = minOf(target.last, max) - min
        if (last < first) return null
        val midpoint = (target.first.toDouble() + target.last) / 2
        val desired = (midpoint - min).coerceIn(first.toDouble(), last.toDouble())
        val firstStep = (first + step - 1) / step
        val lastStep = last / step
        if (firstStep > lastStep) return null
        return min + (desired / step).roundToInt().coerceIn(firstStep, lastStep) * step
    }
}

internal fun trainerTarget(run: IntervalRun?, ftp: Int?): IntRange? {
    if (run == null || ftp == null || run.preset == Preset.MICRO || run.preset == Preset.SPRINT) return null
    val target = run.phase.target as? Target.Ftp ?: return null
    val high = (ftp * (target.upper / 100.0)).roundToInt()
    val low = (ftp * (target.lower / 100.0)).roundToInt()
    if (run.phase.kind == PhaseKind.RECOVERY) {
        val easyLow = minOf((high * 0.8).roundToInt(), (ftp * 0.40).roundToInt())
        val easyHigh = minOf(high, (ftp * 0.50).roundToInt())
        return easyLow..easyHigh
    }
    return low..high
}
