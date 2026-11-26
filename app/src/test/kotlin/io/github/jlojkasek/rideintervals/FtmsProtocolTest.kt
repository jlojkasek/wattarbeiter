package io.github.jlojkasek.rideintervals

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FtmsProtocolTest {
    @Test
    fun ftmsCommandsAndResponsesDistinguishAcceptanceAndRefusal() {
        assertArrayEquals(bytes(5, 44, 1), Ftms.powerCommand(300))
        assertEquals(1, Ftms.response(bytes(0x80, 5, 1), Ftms.TARGET_POWER))
        assertEquals(5, Ftms.response(bytes(0x80, 0, 5), Ftms.REQUEST_CONTROL))
        assertNull(Ftms.response(bytes(0x80, 5, 1), Ftms.STOP))
        assertNull(Ftms.response(bytes(0x80, 5), Ftms.TARGET_POWER))
        assertTrue(Ftms.supportsPower(bytes(0, 0, 0, 0, 8, 0, 0, 0)))
        assertFalse(Ftms.supportsPower(bytes(0, 0, 0, 0, 2, 0, 0, 0)))
    }

    @Test
    fun indoorPowerAccountsForOptionalFieldsAndSplitPackets() {
        assertEquals(300, Ftms.indoorPower(bytes(0x44, 0, 0, 0, 40, 0, 44, 1)))
        assertEquals(125, Ftms.indoorPower(bytes(0x51, 0, 1, 0, 0, 125, 0)))
        assertNull(Ftms.indoorPower(bytes(0x44, 0, 0, 0, 40, 0, 44)))
        assertNull(Ftms.indoorPower(bytes(0x04, 0, 0, 0, 40, 0)))
    }

    @Test
    fun indoorCadenceReadsTheCurrentHalfRpmField() {
        assertEquals(90, Ftms.indoorCadence(bytes(0x44, 0, 0, 0, 180, 0, 44, 1)))
        assertEquals(88, Ftms.indoorCadence(bytes(0x07, 0, 25, 0, 176, 0)))
        assertEquals(0, Ftms.indoorCadence(bytes(0x05, 0, 0, 0)))
        assertNull(Ftms.indoorCadence(bytes(0x40, 0, 0, 0, 44, 1)))
        assertNull(Ftms.indoorCadence(bytes(0x04, 0, 0, 0, 180)))
    }

    @Test
    fun targetsRespectThePresetCorridorAndTheTrainersRangeAndIncrement() {
        val range = Ftms.readPowerRange(bytes(10, 0, 0x20, 0x03, 5, 0))
        assertEquals(TrainerPowerRange(10, 800, 5), range)
        assertEquals(220, range?.targetWithin(213..227))
        assertNull(range?.targetWithin(12..14))
        assertNull(range?.targetWithin(805..900))
        assertNull(Ftms.readPowerRange(bytes(10, 0, 0x20, 0x03, 0, 0)))
    }

    @Test
    fun longIntervalsShiftToRecoveryPowerWhileMicroIntervalsStayFree() {
        val engine = IntervalEngine(markLap = {}, signalPhaseChange = {})
        engine.start(Preset.FOUR, IntervalSettings.defaults(Preset.FOUR), 0)
        assertEquals(212..240, trainerTarget(engine.run, 200))
        assertNull(trainerTarget(engine.run, null))
        engine.advance(300_000)
        assertEquals(80..100, trainerTarget(engine.run, 200))
        engine.advance(800_000)
        assertEquals(80..100, trainerTarget(engine.run, 200))
        engine.stop()
        engine.start(Preset.MICRO, IntervalSettings.defaults(Preset.MICRO), 900_000)
        assertNull(trainerTarget(engine.run, 200))
        engine.stop()
        engine.start(Preset.SPRINT, IntervalSettings.defaults(Preset.SPRINT), 950_000)
        assertNull(trainerTarget(engine.run, 200))
    }

    private fun bytes(vararg values: Int) = values.map(Int::toByte).toByteArray()
}
