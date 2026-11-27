package io.github.jlojkasek.wattarbeiter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class IntervalEngineTest {
    private var laps = 0
    private var signals = 0
    private val engine = IntervalEngine(markLap = { laps++ }, signalPhaseChange = { signals++ })

    @Test
    fun countdownDefersWorkAndLapUntilTheFullIntervalCanStart() {
        val settings = IntervalSettings.defaults(Preset.FOUR)
        engine.start(Preset.FOUR, settings, 0, countdownSeconds = 5)
        engine.start(Preset.SPRINT, IntervalSettings.defaults(Preset.SPRINT), 100, countdownSeconds = 10)
        engine.advance(4_999)
        assertEquals(1L, engine.countdownSeconds(4_999))
        assertNull(engine.run)
        assertNull(engine.lastPreset)
        assertEquals(0, laps)
        assertEquals(0, signals)

        engine.advance(5_030)
        engine.advance(5_031)
        assertNull(engine.countdown)
        assertEquals(Preset.FOUR, engine.run?.preset)
        assertEquals(1, engine.run?.workNumber)
        assertEquals(IntervalTime(240), engine.time(5_030))
        assertEquals(1, laps)
        assertEquals(1, signals)
    }

    @Test
    fun cancellingARepeatKeepsRecoveryAndTheCountdownFreezesWhilePaused() {
        val settings = IntervalSettings.defaults(Preset.MICRO)
        engine.start(Preset.MICRO, settings, 0)
        engine.advance(570_000)
        val recovery = engine.run
        engine.repeatLast(settings, 571_000, countdownSeconds = 5)
        engine.cancelCountdown()
        engine.advance(576_000)
        assertEquals(recovery, engine.run)
        assertEquals(2, laps)

        engine.repeatLast(settings, 577_000, countdownSeconds = 5)
        engine.pause(579_000)
        engine.advance(589_000)
        assertEquals(3L, engine.countdownSeconds(589_000))
        assertEquals(PhaseKind.RECOVERY, engine.run?.phase?.kind)
        engine.resume(589_000)
        engine.advance(591_999)
        assertEquals(PhaseKind.RECOVERY, engine.run?.phase?.kind)
        engine.advance(592_000)
        assertNull(engine.countdown)
        assertEquals(2, engine.run?.workNumber)
        assertEquals(3, laps)

        engine.advance(622_000)
        assertEquals(PhaseKind.MICRO_RECOVERY, engine.run?.phase?.kind)
        engine.advance(637_000)
        assertEquals(PhaseKind.WORK, engine.run?.phase?.kind)
        assertEquals(2, engine.run?.phase?.repetition)
        assertNull(engine.countdown)
    }

    @Test
    fun endingTheRideClearsAPendingStart() {
        engine.start(Preset.FOUR, IntervalSettings.defaults(Preset.FOUR), 0, countdownSeconds = 5)
        engine.reset()
        engine.advance(5_000)
        assertNull(engine.countdown)
        assertNull(engine.run)
        assertEquals(0, laps)
    }

    @Test
    fun workTransitionsToMatchingRecoveryAndOvertimeAddsNoLap() {
        engine.start(Preset.EIGHT, IntervalSettings.defaults(Preset.EIGHT), 0)
        engine.advance(479_999)
        assertEquals(0, signals)
        engine.advance(480_000)
        assertEquals(1, signals)
        engine.advance(480_000)
        assertEquals(1, signals)
        assertEquals(PhaseKind.RECOVERY, engine.run?.phase?.kind)
        assertEquals(IntervalTime(120), engine.time(480_000))
        assertEquals(2, laps)

        assertEquals(IntervalTime(1), engine.time(599_999))
        engine.advance(600_000)
        assertEquals(1, signals)
        assertEquals(IntervalTime(0, overtime = true), engine.time(600_000))
        assertEquals(Preset.EIGHT, engine.lastPreset)
        engine.advance(900_000)
        assertEquals(PhaseKind.RECOVERY, engine.run?.phase?.kind)
        assertEquals(IntervalTime(300, overtime = true), engine.time(900_000))
        assertEquals(2, laps)

        engine.repeatLast(IntervalSettings.defaults(Preset.EIGHT), 900_000)
        engine.repeatLast(IntervalSettings.defaults(Preset.EIGHT), 900_100)
        assertEquals(2, signals)
        assertEquals(PhaseKind.WORK, engine.run?.phase?.kind)
        assertEquals(2, engine.run?.workNumber)
        assertEquals(IntervalTime(480), engine.time(900_000))
        assertEquals(3, laps)
    }

    @Test
    fun microIntervalsSwitchAutomaticallyAndMarkOnlySeriesAndLongRecoveryBoundaries() {
        engine.start(Preset.MICRO, IntervalSettings.defaults(Preset.MICRO), 0)
        engine.advance(30_000)
        assertEquals(1, signals)
        assertEquals(PhaseKind.MICRO_RECOVERY, engine.run?.phase?.kind)
        assertEquals(IntervalTime(15), engine.time(30_000))
        assertEquals(1, laps)

        engine.advance(45_000)
        assertEquals(2, signals)
        assertEquals(2, engine.run?.phase?.repetition)
        assertEquals(1, engine.run?.workNumber)
        assertEquals(1, laps)

        engine.advance(570_000)
        assertEquals(3, signals)
        assertEquals(PhaseKind.RECOVERY, engine.run?.phase?.kind)
        assertEquals(IntervalTime(180), engine.time(570_000))
        assertEquals(2, laps)
        engine.advance(750_000)
        assertEquals(3, signals)
        assertEquals(IntervalTime(0, overtime = true), engine.time(750_000))
        engine.repeatLast(IntervalSettings.defaults(Preset.MICRO), 751_000)
        assertEquals(4, signals)
        assertEquals(2, engine.run?.workNumber)
        assertEquals(1, engine.run?.phase?.repetition)
        assertEquals(3, laps)
    }

    @Test
    fun recordingPauseFreezesCountdownAndDoesNotAddALap() {
        engine.start(Preset.FOUR, IntervalSettings.defaults(Preset.FOUR), 0)
        engine.pause(100_000)
        engine.advance(500_000)
        assertEquals(0, signals)
        assertEquals(IntervalTime(140), engine.time(500_000))
        engine.resume(500_000)
        engine.advance(639_999)
        assertEquals(PhaseKind.WORK, engine.run?.phase?.kind)
        engine.advance(640_000)
        assertEquals(PhaseKind.RECOVERY, engine.run?.phase?.kind)
        assertEquals(2, laps)
    }

    @Test
    fun duplicateActionsDoNotCreateExtraLapsAndAbbreviatedWorkUsesMatchingRecovery() {
        val settings = IntervalSettings.defaults(Preset.SPRINT).copy(recoverySeconds = 200)
        engine.start(Preset.SPRINT, settings, 0)
        engine.start(Preset.FOUR, IntervalSettings.defaults(Preset.FOUR), 1000)
        assertEquals(Preset.SPRINT, engine.run?.preset)
        engine.recover(null, 10_000)
        engine.recover(null, 11_000)
        assertEquals(IntervalTime(200), engine.time(10_000))
        engine.advance(200_000)
        assertEquals(1, signals)
        assertEquals(2, laps)
        engine.stop()
        engine.stop()
        assertEquals(1, signals)
        assertNull(engine.run)
        assertEquals(3, laps)
        engine.start(Preset.FOUR, IntervalSettings.defaults(Preset.FOUR), 100_000)
        assertNotNull(engine.run)
    }

    @Test
    fun overtimePausesAndRepeatingBeforeTheTargetTimeIsAllowed() {
        val settings = IntervalSettings.defaults(Preset.FOUR)
        engine.start(Preset.FOUR, settings, 0)
        engine.advance(380_000)
        assertEquals(IntervalTime(20, overtime = true), engine.time(380_000))
        engine.pause(380_000)
        assertEquals(IntervalTime(20, overtime = true), engine.time(400_000))
        engine.resume(410_000)
        assertEquals(IntervalTime(22, overtime = true), engine.time(412_000))
        engine.repeatLast(settings, 412_000)
        engine.advance(652_000)
        assertEquals(IntervalTime(120), engine.time(652_000))
        engine.repeatLast(settings, 653_000)
        assertEquals(3, engine.run?.workNumber)
        assertEquals(5, laps)
    }

    @Test
    fun workCountsAreSeparateAndResetWhenTheRideEnds() {
        fun start(preset: Preset, now: Long) = engine.start(preset, IntervalSettings.defaults(preset), now)

        engine.recover(null, 0)
        engine.repeatLast(IntervalSettings.defaults(Preset.FOUR), 200_000)
        assertEquals(PhaseKind.RECOVERY, engine.run?.phase?.kind)
        engine.stop()
        start(Preset.FOUR, 210_000)
        assertEquals(1, engine.run?.workNumber)
        engine.stop()
        start(Preset.EIGHT, 220_000)
        assertEquals(1, engine.run?.workNumber)
        engine.stop()
        start(Preset.FOUR, 230_000)
        assertEquals(2, engine.run?.workNumber)
        engine.reset()
        start(Preset.FOUR, 0)
        assertEquals(1, engine.run?.workNumber)
    }

    @Test
    fun startingAnotherPresetFromRecoveryUsesOneSharedBoundary() {
        engine.start(Preset.FOUR, IntervalSettings.defaults(Preset.FOUR), 0)
        engine.advance(240_000)
        engine.advance(390_000)
        assertEquals(IntervalTime(30, overtime = true), engine.time(390_000))
        assertEquals(2, laps)
        assertEquals(1, signals)

        val settings = IntervalSettings.defaults(Preset.EIGHT)
        engine.start(Preset.EIGHT, settings, 390_000)
        engine.start(Preset.EIGHT, settings, 390_010)
        assertEquals(Preset.EIGHT, engine.run?.preset)
        assertEquals(PhaseKind.WORK, engine.run?.phase?.kind)
        assertEquals(1, engine.run?.workNumber)
        assertEquals(3, laps)
        assertEquals(2, signals)
    }
}
