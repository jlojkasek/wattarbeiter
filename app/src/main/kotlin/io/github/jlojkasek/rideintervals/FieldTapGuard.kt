package io.github.jlojkasek.rideintervals

import kotlin.random.Random

internal class FieldTapGuard {
    var generation: Int = Random.nextInt()
        private set
    private var lastAcceptedAt: Long? = null

    fun accept(renderedGeneration: Int, now: Long): Boolean {
        if (renderedGeneration != generation) return false
        val last = lastAcceptedAt
        if (last != null && now - last < 600L) return false
        lastAcceptedAt = now
        invalidate()
        return true
    }

    fun invalidate() {
        generation++
    }
}
