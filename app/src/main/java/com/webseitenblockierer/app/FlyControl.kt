package com.webseitenblockierer.app

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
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
 *  - [lean], [edgeFront], [edgeBack]: the same lean in degrees for the level on
 *    the screen, and where it gets too far. [angle]: the turn of the wheel in
 *    degrees. Both are only shown, they change nothing.
 *  - [aim]: turning the phone sideways, one edge closer to the face, like the
 *    rudder of an aircraft; relative to the direction at the start.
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
        /**
         * Lean from upright in degrees beyond which steering gets poor: the wheel
         * only sees the part of gravity in the screen plane, 18 % less here. Full
         * lock then already needs 43° instead of 34°.
         */
        const val LEAN_POOR = 35f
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
        /**
         * s, the direction "straight ahead" follows the phone while no balloon is
         * there to aim at ([aiming]). In one recording the first direction was 100°
         * off the later one; steering also turns the phone up to ~14° sideways.
         */
        private const val AHEAD_TAU = 2f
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
    /** Degrees from the neutral posture, + = forward; 0 while not [holding]. */
    var lean = 0f
        private set
    /** Turn in the screen plane in degrees, - = left, + = right; 0 while flat. */
    var angle = 0f
        private set
    /** Degrees sideways from straight ahead, - = nose left, + = nose right; 0 while not [holding]. */
    var aim = 0f
        private set
    /** Something to aim at is on show: "straight ahead" stays where it is. */
    var aiming = false
    private var ahead = Float.NaN
    private var lastRotationNanos = 0L

    /**
     * Leaning beyond these (relative like [lean]) is too far: steering gets poor
     * ([LEAN_POOR]). Never before full speed, which is allowed.
     */
    val edgeFront: Float get() = maxOf(LEAN_FULL, LEAN_POOR - (if (neutral.isNaN()) 0f else neutral))
    val edgeBack: Float get() = minOf(-LEAN_FULL, -LEAN_POOR - (if (neutral.isNaN()) 0f else neutral))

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
        val tilt = Math.toDegrees(asin((z / norm).toDouble())).toFloat()
        flat = abs(tilt) > (if (flat) UPRIGHT else FLAT)

        // x points up or down, depending on the landscape side. Kept while the
        // wheel is turned so far that x is almost horizontal.
        if (side == 0f || abs(x) > SIDE_MIN) side = if (x < 0f) -1f else 1f
        wheel = if (flat) 0f else (y * side / WHEEL_FULL).coerceIn(-1f, 1f)
        angle = if (flat) 0f else Math.toDegrees(atan2(y * side, x * side).toDouble()).toFloat()

        if (neutral.isNaN()) calibrate(tilt, dt)
        holding = !flat && !neutral.isNaN()
        if (holding) {
            heldSeconds += dt
            neutral = (neutral + (tilt - neutral) * (dt / (FOLLOW_TAU + dt)))
                .coerceIn(-NEUTRAL_MAX, NEUTRAL_MAX)
        }

        val d = if (holding) tilt - neutral else 0f
        lean = d
        speed = if (abs(d) <= LEAN_DEAD) 0f
        else sign(d) * ((abs(d) - LEAN_DEAD) / (LEAN_FULL - LEAN_DEAD)).coerceAtMost(1f)
    }

    /**
     * Game rotation vector (quaternion). It has no compass: that one drifted away
     * in the first seconds of a recording, this one came back to 0 ± 2°.
     */
    fun onRotation(x: Float, y: Float, z: Float, w: Float, nanos: Long) {
        val dt = if (lastRotationNanos == 0L) 0f
        else ((nanos - lastRotationNanos) / 1e9f).coerceIn(0f, 0.2f)
        lastRotationNanos = nanos
        if (!holding) {
            ahead = Float.NaN
            aim = 0f
            return
        }
        // Where the back of the screen points, seen from above; clockwise = right.
        val direction = -Math.toDegrees(atan2(2 * (y * z - w * x), 2 * (x * z + w * y)).toDouble()).toFloat()
        if (ahead.isNaN()) ahead = direction
        val d = turn(direction - ahead)
        if (!aiming) ahead = turn(ahead + d * (dt / (AHEAD_TAU + dt)))
        aim = turn(direction - ahead)
    }

    /** Into -180 .. 180. */
    private fun turn(degrees: Float): Float {
        var d = degrees % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return d
    }

    private fun calibrate(tilt: Float, dt: Float) {
        if (flat) {
            steady = 0f
            waiting = 0f
            return
        }
        waiting += dt
        if (steady == 0f) {
            steadyMin = tilt
            steadyMax = tilt
        }
        steadyMin = minOf(steadyMin, tilt)
        steadyMax = maxOf(steadyMax, tilt)
        steady += dt
        if (steadyMax - steadyMin > 2 * CALIB_RANGE) steady = 0f
        if (steady >= CALIB_SECONDS) neutral = (steadyMin + steadyMax) / 2f
        else if (waiting >= CALIB_MAX) neutral = tilt
        if (!neutral.isNaN()) neutral = neutral.coerceIn(-NEUTRAL_MAX, NEUTRAL_MAX)
    }
}

/**
 * How much the phone trembles while it is held, as degrees of wobble: the fast
 * part (above ~2 Hz) of the rotation, so steering does not count. Measured per
 * second; [degrees] is the median of all seconds, so picking up the phone or a
 * single jolt does not matter. Recorded holds: 0.2–0.7°.
 */
class Tremor {

    companion object {
        private const val TAU = 0.08f          // s, ~2 Hz
        private const val MIN_SECONDS = 10
    }

    private val slow = FloatArray(3)
    private val wobble = FloatArray(3)
    private val seconds = ArrayList<Float>()
    private var sum = 0f
    private var elapsed = 0f

    /** Rotation in rad/s; [holding] = ready to play, everything else is left out. */
    fun onGyro(x: Float, y: Float, z: Float, dt: Float, holding: Boolean) {
        var square = 0f
        for (i in 0..2) {
            val v = if (i == 0) x else if (i == 1) y else z
            slow[i] += (v - slow[i]) * (dt / (TAU + dt))
            wobble[i] = (wobble[i] + (v - slow[i]) * dt) * (TAU / (TAU + dt))
            square += wobble[i] * wobble[i]
        }
        if (!holding) {
            sum = 0f
            elapsed = 0f
            return
        }
        sum += square * dt
        elapsed += dt
        if (elapsed >= 1f) {
            seconds.add(Math.toDegrees(sqrt(sum / elapsed).toDouble()).toFloat())
            sum = 0f
            elapsed = 0f
        }
    }

    /** NaN if the phone was held too briefly. */
    fun degrees(): Float =
        if (seconds.size < MIN_SECONDS) Float.NaN else seconds.sorted()[seconds.size / 2]
}
