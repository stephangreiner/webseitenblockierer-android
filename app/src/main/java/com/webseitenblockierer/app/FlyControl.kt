package com.webseitenblockierer.app

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * Turns the gravity sensor into the controls of the back-extension game
 * ([FlyGame]); the phone is held in landscape in front of the head.
 *
 *  - [wheel]: turning the phone in the screen plane like a steering wheel,
 *    -1 (full left) .. +1 (full right). The way to full lock is long on purpose:
 *    holding it is the exercise.
 *  - [speed]: leaning the phone a little forward (+1 = fast) or back (-1 = slow),
 *    relative to the posture at the start ([neutral]), which is measured
 *    silently as soon as the phone is held upright and still.
 *  - [holding]: calibrated and not laid down flat. [heldSeconds] adds up this time.
 *
 * No Android classes here, so recordings can be played through it.
 */
class FlyControl {

    companion object {
        /** Gravity across the screen (m/s²) at full lock, ~34°. Recorded holds: 5.5–8.5. */
        const val WHEEL_FULL = 5.5f
        /** Lean from the neutral posture in degrees: below dead nothing, at full maximal. */
        const val LEAN_DEAD = 6f
        const val LEAN_FULL = 18f
        // Neutral posture: leaning steady within ±CALIB_RANGE° for CALIB_SECONDS;
        // whoever cannot hold still gets the current posture after CALIB_MAX.
        private const val CALIB_SECONDS = 1f
        private const val CALIB_RANGE = 4f
        private const val CALIB_MAX = 8f
        /**
         * s, the neutral posture slowly follows the real one: in a recording the
         * first posture was far off the later one, which would have meant braking
         * for the rest of the round. Leaning for some seconds still works.
         */
        private const val FOLLOW_TAU = 15f
        /** A neutral posture beyond this would push "forward" out of sight. */
        private const val NEUTRAL_MAX = 35f
        // Laid down flat (degrees from upright); picked up again below UPRIGHT.
        private const val FLAT = 60f
        private const val UPRIGHT = 50f
        /** The landscape side only changes while x is clearly on the other side. */
        private const val SIDE_MIN = 4f
    }

    var wheel = 0f
        private set
    var speed = 0f
        private set
    /** Neutral lean in degrees, NaN until measured. */
    var neutral = Float.NaN
        private set
    var holding = false
        private set
    var heldSeconds = 0f
        private set

    private var side = 0f
    private var flat = true
    private var lastNanos = 0L
    private var steady = 0f
    private var waiting = 0f
    private var steadyMin = 0f
    private var steadyMax = 0f

    /** Measure the neutral posture again. */
    fun recalibrate() {
        neutral = Float.NaN
        holding = false
        speed = 0f
        steady = 0f
        waiting = 0f
    }

    fun onGravity(x: Float, y: Float, z: Float, nanos: Long) {
        val dt = if (lastNanos == 0L) 0f else ((nanos - lastNanos) / 1e9f).coerceIn(0f, 0.2f)
        lastNanos = nanos
        val norm = sqrt(x * x + y * y + z * z)
        if (norm < 1f) return
        // 0° = upright, positive = top edge away from the face.
        val lean = Math.toDegrees(asin((z / norm).toDouble())).toFloat()
        flat = abs(lean) > (if (flat) UPRIGHT else FLAT)

        // x points up or down, depending on the landscape side. Kept while the
        // wheel is turned so far that x is almost horizontal.
        if (side == 0f || abs(x) > SIDE_MIN) side = if (x < 0f) -1f else 1f
        wheel = if (flat) 0f else (y * side / WHEEL_FULL).coerceIn(-1f, 1f)

        if (neutral.isNaN()) calibrate(lean, dt)
        holding = !flat && !neutral.isNaN()
        if (holding) {
            heldSeconds += dt
            neutral = (neutral + (lean - neutral) * (dt / (FOLLOW_TAU + dt)))
                .coerceIn(-NEUTRAL_MAX, NEUTRAL_MAX)
        }

        val d = if (holding) lean - neutral else 0f
        speed = if (abs(d) <= LEAN_DEAD) 0f
        else sign(d) * ((abs(d) - LEAN_DEAD) / (LEAN_FULL - LEAN_DEAD)).coerceAtMost(1f)
    }

    private fun calibrate(lean: Float, dt: Float) {
        if (flat) {
            steady = 0f
            waiting = 0f
            return
        }
        waiting += dt
        if (steady == 0f) {
            steadyMin = lean
            steadyMax = lean
        }
        steadyMin = minOf(steadyMin, lean)
        steadyMax = maxOf(steadyMax, lean)
        steady += dt
        if (steadyMax - steadyMin > 2 * CALIB_RANGE) steady = 0f
        if (steady >= CALIB_SECONDS) neutral = (steadyMin + steadyMax) / 2f
        else if (waiting >= CALIB_MAX) neutral = lean
        if (!neutral.isNaN()) neutral = neutral.coerceIn(-NEUTRAL_MAX, NEUTRAL_MAX)
    }
}
