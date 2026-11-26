package io.github.jlojkasek.rideintervals

import org.junit.Assert.assertEquals
import org.junit.Test

class PowerScaleTest {
    @Test
    fun targetBoundariesHaveRoomOnEitherSideAndCenterShowsMiddleOfRange() {
        val scale = PowerScale(290, 330)
        assertEquals(0.25f, scale.position(290), 0.001f)
        assertEquals(0.50f, scale.position(310), 0.001f)
        assertEquals(0.75f, scale.position(330), 0.001f)
        assertEquals(0f, scale.position(0), 0.001f)
        assertEquals(1f, scale.position(500), 0.001f)
    }

    @Test
    fun recoveryScaleStartsAtZeroAndKeepsRoomAboveTheCeiling() {
        val scale = PowerScale(0, 150)
        assertEquals(0f, scale.position(0), 0.001f)
        assertEquals(2f / 3f, scale.position(150), 0.001f)
        assertEquals(1f, scale.position(225), 0.001f)
    }

    @Test
    fun equalBoundariesStillPlaceTheTargetAndOutOfRangeValues() {
        val scale = PowerScale(300, 300)
        assertEquals(0f, scale.position(299), 0.001f)
        assertEquals(0.5f, scale.position(300), 0.001f)
        assertEquals(1f, scale.position(301), 0.001f)
    }
}
