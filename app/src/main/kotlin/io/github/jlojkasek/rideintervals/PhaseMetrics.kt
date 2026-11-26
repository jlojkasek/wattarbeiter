package io.github.jlojkasek.rideintervals

import kotlin.math.roundToInt

internal data class TimedReading(val value: Int, val sampledAt: Long) {
    fun freshAt(now: Long): Boolean = now - sampledAt in 0L..3000L
}

internal class PhasePowerAverage {
    private var phase: Phase? = null
    private var lastSecond = -1L
    private var total = 0L
    private var samples = 0L

    fun update(run: IntervalRun?, power: TimedReading?) {
        if (phase !== run?.phase) {
            phase = run?.phase
            lastSecond = -1L
            total = 0
            samples = 0
        }
        if (run == null || power == null) return
        val phaseStart = run.deadline - run.phase.seconds * 1000L
        if (power.sampledAt < phaseStart) return
        val second = power.sampledAt / 1000
        if (second <= lastSecond) return
        lastSecond = second
        total += power.value
        samples++
    }

    fun forPhase(current: Phase): Int? =
        if (current === phase && samples > 0) (total.toDouble() / samples).roundToInt() else null
}
