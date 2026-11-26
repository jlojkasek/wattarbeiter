package io.github.jlojkasek.rideintervals

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldTapGuardTest {
    @Test
    fun aRenderedMenuAcceptsOnlyOneTapEvenAfterTheCooldown() {
        val guard = FieldTapGuard()
        val menu = guard.generation
        assertTrue(guard.accept(menu, 1000))
        assertFalse(guard.accept(menu, 1100))
        assertFalse(guard.accept(menu, 2000))
        assertTrue(guard.accept(guard.generation, 2000))
    }

    @Test
    fun aNewlyDrawnScreenStillIgnoresAnImmediateSecondTap() {
        val guard = FieldTapGuard()
        assertTrue(guard.accept(guard.generation, 1000))
        val next = guard.generation
        assertFalse(guard.accept(next, 1599))
        assertTrue(guard.accept(next, 1600))
    }

    @Test
    fun aPhaseChangeInvalidatesThePreviousControlsWithoutStartingACooldown() {
        val guard = FieldTapGuard()
        val work = guard.generation
        guard.invalidate()
        assertFalse(guard.accept(work, 1000))
        assertTrue(guard.accept(guard.generation, 1000))
    }
}
