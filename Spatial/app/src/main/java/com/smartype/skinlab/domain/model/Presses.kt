package com.smartype.skinlab.domain.model

/** Real input and preview taps occupy different slots: a timer can never release a held device key. */
class Presses(val size: Int) {
    private val physical = BooleanArray(size)
    private val simulatedUntil = LongArray(size)
    private val released = LongArray(size) { -1L }

    fun down(index: Int, pressed: Boolean, now: Long): Boolean {
        if (physical[index] == pressed) return false
        physical[index] = pressed
        if (!pressed) released[index] = now
        return true
    }
    fun tap(index: Int, now: Long, duration: Long) {
        simulatedUntil[index] = now + duration
    }
    fun held(index: Int, now: Long) = physical[index] || now < simulatedUntil[index]
    fun timeout(index:Int,now:Long):Long =
        if (!physical[index] && now<simulatedUntil[index]) simulatedUntil[index] else Long.MAX_VALUE

    fun releasedAt(index: Int, now: Long): Long? {
        if (held(index,now)) return null
        return maxOf(released[index],simulatedUntil[index]).takeIf { it > 0 }
    }
    fun clear() {
        physical.fill(false)
        simulatedUntil.fill(0)
        released.fill(-1L)
    }
}
