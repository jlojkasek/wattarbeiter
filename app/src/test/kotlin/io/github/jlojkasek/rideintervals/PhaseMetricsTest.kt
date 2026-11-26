package io.github.jlojkasek.rideintervals

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhaseMetricsTest {
    private val engine = IntervalEngine(markLap = {}, signalPhaseChange = {})
    private val average = PhasePowerAverage()
    private val settings = IntervalSettings.defaults(Preset.FOUR)

    @Test
    fun averageUsesOneReadingPerSecondAndIncludesCoasting() {
        engine.start(Preset.FOUR, settings, 10_000)
        val run = requireNotNull(engine.run)
        average.update(run, TimedReading(600, 9_999))
        assertNull(average.forPhase(run.phase))
        average.update(run, TimedReading(300, 10_100))
        average.update(run, TimedReading(900, 10_900))
        average.update(run, TimedReading(0, 11_100))
        average.update(run, null)
        assertEquals(150, average.forPhase(run.phase))
    }

    @Test
    fun pauseRetainsAverageAndEachNewPhaseStartsFresh() {
        engine.start(Preset.FOUR, settings, 10_000)
        average.update(engine.run, TimedReading(300, 11_000))
        engine.pause(12_000)
        average.update(engine.run, null)
        engine.resume(22_000)
        assertEquals(300, average.forPhase(requireNotNull(engine.run).phase))
        average.update(engine.run, TimedReading(320, 23_000))
        assertEquals(310, average.forPhase(requireNotNull(engine.run).phase))

        engine.recover(null, 23_100)
        val recovery = requireNotNull(engine.run)
        average.update(recovery, TimedReading(320, 23_000))
        assertNull(average.forPhase(recovery.phase))
        average.update(recovery, TimedReading(120, 24_000))
        assertEquals(120, average.forPhase(recovery.phase))
    }
}
