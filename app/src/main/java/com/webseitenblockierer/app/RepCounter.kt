package com.webseitenblockierer.app

/**
 * Rep detection on one sensor value, as a Schmitt trigger: the state only flips
 * to "high" above [high] and to "low" below [low]; jitter in between changes
 * nothing.
 *  - Squats: a flip low → high (standing up) counts the rep.
 *  - Pull-ups / back extensions: a flip high → low counts.
 * Reps closer than [MIN_REP_MS] are ignored.
 *
 * Tuned on recorded sessions: the old zone/debounce logic lost ~10 % of squats
 * and almost half of fast back extensions (the opposite edge came within its
 * 250 ms debounce).
 */
class RepCounter(
    private val squatStyle: Boolean,
    private val onRep: () -> Unit
) {
    companion object {
        const val LOW = 8f
        const val HIGH = 12f
        const val MIN_REP_MS = 300L
    }

    var low = LOW
    var high = HIGH

    /** -1 = low, 0 = not yet known, 1 = high. */
    private var state = 0
    private var lastRepAt = Long.MIN_VALUE / 2

    fun onValue(value: Float, now: Long) {
        if (value > high && state != 1) {
            val wasLow = state == -1
            state = 1
            if (squatStyle && wasLow) rep(now)
        } else if (value < low && state != -1) {
            val wasHigh = state == 1
            state = -1
            if (!squatStyle && wasHigh) rep(now)
        }
    }

    private fun rep(now: Long) {
        if (now - lastRepAt < MIN_REP_MS) return
        lastRepAt = now
        onRep()
    }
}
