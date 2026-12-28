package com.webseitenblockierer.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan
import kotlin.random.Random

/**
 * Back extensions: "Kurvenflug". A glider seen from behind follows a course of
 * rings; the phone is the steering wheel ([setWheel]): wheel left = the glider
 * flies left, wheel right = right. The horizon stays level while the phone
 * turns, so the glider banks like the phone.
 *
 * Holding is the exercise: the course is made of long curves that need the wheel
 * held to one side until they end. They come in pairs, left and right equally
 * strong and long, so both sides of the body work the same. With the stages
 * they go up to full lock and get longer, and the rings get smaller.
 *
 * Through a ring: points, a streak raises them (up to ×5). A whole curve without
 * a miss: bonus. Missing a ring ends the streak, nothing more. With photos on
 * ([enablePhotos]) every 10th ring is a marked photo ring. Leaning a little
 * forward or back changes the speed ([setSteer]). The course waits until the
 * posture is calibrated and while the phone lies flat ([setReady]).
 *
 * After every pair of curves comes a straight for aiming ([aiming], [setAim]):
 * balloons float left and right, turning the phone sideways turns the nose of the
 * glider, and holding it on a balloon for a moment collects it. A balloon that
 * gets away costs nothing.
 *
 * The whole width is used: in curves the glider slides to the side it flies to,
 * and the edges show instruments ([setPosture]): left a level for the lean with
 * the speed, right the angle of the wheel with the best one held so far
 * ([bestAngle]) and how much of the curve was held. With the camera measuring
 * ([setArms]) also how far away the face is, i.e. whether the arms are stretched.
 * They only inform.
 *
 * Units: 1 = radius of the widest ring; distances run along the course.
 */
class FlyGame(context: Context) : GameView(context) {

    /** A piece of the course; [bend] -1 = needs full left .. +1 = full right, 0 = straight. */
    private class Piece(val start: Float, val end: Float, val bend: Float) {
        var missed = false
        var rings = 0
        /** Distance and time the wheel was held to the right side, for the display. */
        var heldDistance = 0f
        var heldSeconds = 0f
        /** Side of the first balloon on a straight for aiming, 0 = none. */
        var balloonSide = 0f
    }

    /** [number] counts from 1; every [PHOTO_EVERY]th ring can be a photo ring. */
    private class Ring(
        val at: Float, val x: Float, val radius: Float, val piece: Piece, val number: Int
    ) {
        var done = false
        var hit = false
    }

    companion object {
        private const val SPEED = 6f           // units/s at normal speed
        private const val VIEW = 46f           // how far ahead the course is drawn
        private const val RAMP = 6f            // a curve builds up and ends over this distance
        private const val LEAD_IN = 14f        // straight without rings at the start
        /**
         * Steering: the glider settles DRIFT × (wheel − bend) beside the course, so
         * the wheel has to match the curve, with room for a trembling arm.
         */
        private const val DRIFT = 2.1f
        private const val SETTLE = 0.7f        // s
        private const val MAX_OFFSET = 2.6f
        private const val WHEEL_EASE = 0.10f   // s
        private const val HINT_BEND = 0.35f
        private const val CURVE_BONUS = 5
        private const val PHOTO_EVERY = 10
        private const val PHOTO_HINT = 3f      // s before the photo ring

        /** The best angle must be held this long; in steps of a tenth of it. */
        private const val BEST_SECONDS = 1f
        private const val BEST_STEPS = 10

        // Aiming, degrees sideways. Recorded: held at 25–35°, up to 14° while only
        // steering, so a balloon never starts below that (AIM_FIRST - AIM_ROOM).
        private const val AIM_FIRST = 24f
        private const val AIM_STEP = 1.5f      // further out per stage
        private const val AIM_ROOM = 9f
        private const val AIM_EASE = 0.08f     // s
        private const val AIM_LEAD = 1.6f      // s before the first balloon
        private const val AIM_WINDOW = 3f      // s to turn to a balloon, plus the holding
        private const val AIM_REST = 1.2f      // s after the last one
        private const val BALLOON_POINTS = 5
        private const val AIM_HEIGHT = 0.42f   // view heights

        // Camera
        private const val BANK = 34f           // degrees at full lock, like the phone itself
        private const val HORIZON = 0.44f      // view heights
        private const val FOCAL = 1.1f
        private const val PLANE_Z = 1.8f
        private const val CAMERA_UP = 0.3f
        private const val CAMERA_FOLLOW = 0.85f
        // In a curve the glider slides this far to the side (view heights), less if
        // the view is narrow: SLIDE_ROOM is kept for wings and instruments.
        private const val SLIDE = 0.45f
        private const val SLIDE_ROOM = 0.67f
        private const val SLIDE_EASE = 0.35f   // s
        private const val GROUND = -3.2f
        private const val CURVE = 0.055f       // sideways bend of the drawn course
        private const val TURN_RATE = 0.32f    // rad/s of the view at full bend
        private const val RING_WIDTH = 0.09f   // thickness of a ring

        // Instruments at the edges (view heights)
        private const val BAR_TOP = 0.34f
        private const val BAR_BOTTOM = 0.80f
        private const val BAR_HALF = 0.032f    // half width
        private const val BAR_EDGE = 0.15f     // middle of the outer bar from the edge
        private const val BAR_GAP = 0.19f      // to the second bar
        private const val LEVEL_RANGE = 45f    // degrees up and down
        private const val ANGLE_RANGE = 50f    // degrees
        // Distance to the face compared with the start of the round
        private const val ARMS_LOW = 0.5f
        private const val ARMS_HIGH = 1.1f

        private val SKY_TOP = Color.rgb(28, 60, 120)
        private val SKY_LOW = Color.rgb(250, 190, 140)
        private val GROUND_FAR = Color.rgb(90, 130, 110)
        private val GROUND_NEAR = Color.rgb(28, 70, 55)
        private val RING = Color.rgb(255, 214, 90)
        private val RING_NEXT = Color.rgb(255, 245, 190)
        private val RING_GOOD = Color.rgb(130, 240, 150)
        private val RING_BAD = Color.rgb(225, 95, 85)
        private val RING_PHOTO = Color.rgb(255, 120, 215)
        private val RING_PHOTO_NEXT = Color.rgb(255, 175, 235)
        private val BAR_BACK = Color.argb(150, 10, 20, 40)
        private val BAR_GOOD = Color.rgb(130, 240, 150)
        private val ARMS_GOOD = Color.argb(220, 25, 110, 60)
        private val ARMS_CLOSE = Color.argb(235, 200, 90, 10)
        private val ARMS_HIDDEN = Color.argb(235, 170, 40, 60)
        private val BAR_EDGE_COLOR = Color.rgb(255, 150, 60)
    }

    private var ready = false
    private var wheelTarget = 0f
    private var wheel = 0f
    private var dist = 0f
    private var scroll = 0f        // ground, also moves while waiting
    private var heading = 0f       // for the mountains and clouds
    private var offset = 0f        // glider beside the course
    private var slide = 0f         // follows the wheel, moves the glider sideways
    // Posture for the instruments, see FlyControl.
    private var lean = 0f
    private var leanFront = 0f
    private var leanBack = 0f
    private var angle = 0f
    /** Steepest angle held in a curve for [BEST_SECONDS], in degrees; set before the start. */
    var bestAngle = 0f
    /** The same for this round only. */
    var roundAngle = 0f
        private set
    /** The phone can measure turning sideways; set before the start. */
    var aiming = false
    private var aimTarget = 0f
    private var aim = 0f
    private var balloonPiece: Piece? = null
    private var balloon = 0        // 0 = first, 1 = second, 2 = both done
    private var balloonHeld = 0f   // s
    private var popUntil = 0f
    private var popAt = 0f         // degrees

    /** Null = the camera does not measure. */
    private var arms: ArmPosture.State? = null
    private var armsDistance = Float.NaN

    private val angleSteps = FloatArray(BEST_STEPS)
    private var angleStep = 0
    private var stepTime = 0f
    private var stepLow = Float.MAX_VALUE
    private var streak = 0
    private var missUntil = 0f
    private var bonusUntil = 0f
    private var ringCount = 0
    /** Takes a photo at a photo ring; null = no photo rings. */
    private var takePhoto: ((Int) -> Unit)? = null
    private var photosSaved = 0
    private var photoShownUntil = 0f

    private val pieces = ArrayList<Piece>()
    private val rings = ArrayList<Ring>()
    private var courseEnd = 0f
    private var nextRingAt = 0f
    // The second curve of a pair mirrors the first.
    private var mirrorBend = 0f
    private var mirrorLength = 0f

    // Sideways position of the drawn course, one value per unit ahead.
    private val curveX = FloatArray(VIEW.toInt() + 2)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sky = Paint()
    private val ground = Paint()
    private var shaderHeight = 0f
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER
        setShadowLayer(6f, 0f, 0f, Color.BLACK)
    }
    private val path = Path()

    override fun reset() {
        wheelTarget = 0f
        wheel = 0f
        dist = 0f
        scroll = 0f
        heading = 0f
        offset = 0f
        slide = 0f
        aimTarget = 0f
        aim = 0f
        balloonPiece = null
        balloon = 0
        balloonHeld = 0f
        popUntil = 0f
        roundAngle = 0f
        clearAngleSteps()
        streak = 0
        missUntil = 0f
        bonusUntil = 0f
        ringCount = 0
        photosSaved = 0
        photoShownUntil = 0f
        rings.clear()
        pieces.clear()
        pieces.add(Piece(0f, LEAD_IN, 0f))
        courseEnd = LEAD_IN
        nextRingAt = LEAD_IN
        mirrorLength = 0f
        extendCourse()
    }

    override fun setWheel(value: Float) {
        wheelTarget = value.coerceIn(-1f, 1f)
    }

    override fun setReady(ready: Boolean) {
        this.ready = ready
    }

    /**
     * For the instruments, in degrees: [lean] from the neutral posture (+ = forward),
     * [front] and [back] = where it gets too far, [angle] of the wheel (- = left).
     */
    fun setPosture(lean: Float, front: Float, back: Float, angle: Float) {
        this.lean = lean
        leanFront = front
        leanBack = back
        this.angle = angle
    }

    /** From the camera, see [ArmPosture]: [distance] to the face, 1 = as at the start. */
    fun setArms(state: ArmPosture.State, distance: Float) {
        arms = state
        armsDistance = distance
    }

    /** Phone turned sideways in degrees, - = nose left, + = nose right. */
    fun setAim(degrees: Float) {
        aimTarget = degrees.coerceIn(-60f, 60f)
    }

    /** The camera is ready: mark the photo rings and call [take] with the ring's number there. */
    fun enablePhotos(take: (Int) -> Unit) {
        takePhoto = take
    }

    /** A picture was stored. */
    fun onPhotoSaved() {
        photosSaved++
        photoShownUntil = time + 1.6f
    }

    private fun isPhotoRing(r: Ring) = takePhoto != null && r.number % PHOTO_EVERY == 0

    // --- Course -------------------------------------------------------------

    /** Radius of the rings: 1.0 .. 0.72. */
    private fun ringRadius() = 1f - 0.07f * (stage - 1)

    /** Seconds between rings: 1.5 .. 1.1. */
    private fun ringSpacing() = SPEED * (1.5f - 0.1f * (stage - 1))

    /** Adds straights and curves until the course reaches beyond the view. */
    private fun extendCourse() {
        while (courseEnd < dist + VIEW + 10f) {
            if (pieces.last().bend != 0f) {
                // After the second curve of a pair: aiming.
                if (aiming && mirrorLength == 0f) {
                    addPiece(SPEED * (AIM_LEAD + 2 * (AIM_WINDOW + balloonSeconds()) + AIM_REST), 0f,
                        if (Random.nextBoolean()) 1f else -1f)
                } else addPiece(SPEED * (2.4f - 0.2f * (stage - 1)), 0f)
            } else if (mirrorLength > 0f) {
                addPiece(mirrorLength, mirrorBend)
                mirrorLength = 0f
            } else {
                // Stage 1: 3–4 s at half to two thirds; stage 5: 8–11 s, often full lock.
                val low = minOf(0.9f, 0.5f + 0.1f * (stage - 1))
                val high = minOf(1f, 0.65f + 0.15f * (stage - 1))
                val bend = (low + Random.nextFloat() * (high - low)) *
                    (if (Random.nextBoolean()) 1f else -1f)
                val seconds = 3f + 1.25f * (stage - 1) + Random.nextFloat() * (1f + 0.5f * (stage - 1))
                val length = 2 * RAMP + SPEED * seconds
                mirrorBend = -bend
                mirrorLength = length
                addPiece(length, bend)
            }
        }
    }

    /** Holding time for a balloon: 0.8 .. 1.6 s. */
    private fun balloonSeconds() = 0.8f + 0.2f * (stage - 1)

    private fun addPiece(length: Float, bend: Float, balloonSide: Float = 0f) {
        val piece = Piece(courseEnd, courseEnd + length, bend)
        piece.balloonSide = balloonSide
        pieces.add(piece)
        courseEnd = piece.end
        while (nextRingAt < courseEnd) {
            // In a curve the ring sits on the course (just hold); on a straight it
            // may be a little to the side from stage 2 on, but not while aiming.
            val side = if (bend == 0f && balloonSide == 0f && stage >= 2) (Random.nextFloat() - 0.5f) * 0.9f else 0f
            rings.add(Ring(nextRingAt, side, ringRadius(), piece, ++ringCount))
            piece.rings++
            nextRingAt += ringSpacing()
        }
    }

    private fun bendIn(p: Piece, at: Float): Float {
        if (p.bend == 0f) return 0f
        val t = (minOf(at - p.start, p.end - at) / RAMP).coerceIn(0f, 1f)
        return p.bend * t * t * (3f - 2f * t)
    }

    private fun pieceAt(at: Float) = pieces.firstOrNull { at < it.end } ?: pieces.last()

    override fun update(dt: Float, w: Float, h: Float) {
        wheel += (wheelTarget - wheel) * (dt / (WHEEL_EASE + dt))
        aim += (aimTarget - aim) * (dt / (AIM_EASE + dt))
        slide += (wheel - slide) * (dt / (SLIDE_EASE + dt))
        val step = SPEED * speedFactor * dt
        scroll += step
        if (!ready) {
            offset -= offset * (dt / (SETTLE + dt))
            clearAngleSteps()
            return
        }
        val before = pieceAt(dist)
        dist += step
        val bend = bendIn(before, dist)
        heading += bend * TURN_RATE * speedFactor * dt
        trackHold(before, bend, step, dt)
        updateBalloon(before, dt)
        val goal = (DRIFT * (wheel - bend)).coerceIn(-MAX_OFFSET, MAX_OFFSET)
        // Faster flight also reacts faster: the same distance settles the glider.
        val k = dt * speedFactor
        offset += (goal - offset) * (k / (SETTLE + k))

        for (r in rings) {
            if (r.done || r.at > dist) continue
            r.done = true
            r.hit = abs(offset - r.x) < r.radius
            if (r.hit) {
                streak += 1
                score += minOf(1 + streak / 5, 5) * pointsFactor
                flash()
                if (streak % 5 == 0) soundGreat() else soundGood()
            } else {
                streak = 0
                r.piece.missed = true
                missUntil = time + 0.4f
                soundBad()
            }
            // Also after a miss: the picture shows the posture.
            if (isPhotoRing(r)) takePhoto?.invoke(r.number)
        }
        if (dist >= before.end && before.bend != 0f && before.rings > 0 && !before.missed) {
            // The whole curve held.
            score += CURVE_BONUS * pointsFactor
            bonusUntil = time + 1.6f
            soundGreat(0.15f)
        }
        rings.removeAll { it.at < dist - PLANE_Z }
        while (pieces.size > 1 && pieces[0].end + SPEED < dist) pieces.removeAt(0)
        extendCourse()
    }

    /** Direction of the balloon on show in degrees, 0 = none. */
    private fun balloonAt(): Float {
        val p = balloonPiece ?: return 0f
        if (balloon > 1) return 0f
        return p.balloonSide * (if (balloon == 0) 1f else -1f) * (AIM_FIRST + AIM_STEP * (stage - 1))
    }

    /** A balloon is waiting to be aimed at. */
    val balloonShown: Boolean get() = balloonAt() != 0f

    private fun updateBalloon(p: Piece, dt: Float) {
        val first = p.start + SPEED * AIM_LEAD
        val last = p.end - SPEED * AIM_REST
        if (p.balloonSide == 0f || dist < first || dist > last) {
            balloonPiece = null
            return
        }
        if (balloonPiece !== p) {
            balloonPiece = p
            balloon = 0
            balloonHeld = 0f
        }
        // The first one leaves after half the way, so both sides get their turn.
        if (balloon == 0 && dist > (first + last) / 2f) {
            balloon = 1
            balloonHeld = 0f
        }
        val at = balloonAt()
        if (at == 0f) return
        // Slipping off for a moment only lets the time run back.
        balloonHeld = if (abs(aim - at) < AIM_ROOM) balloonHeld + dt else maxOf(0f, balloonHeld - dt)
        if (balloonHeld < balloonSeconds()) return
        score += BALLOON_POINTS * pointsFactor
        popAt = at
        popUntil = time + 0.6f
        balloon++
        balloonHeld = 0f
        soundGreat()
    }

    /** For the display: how much of the curve is held, and the best angle. */
    private fun trackHold(p: Piece, bend: Float, step: Float, dt: Float) {
        // Held = the wheel matches the curve well enough for the rings.
        if (p.bend != 0f && abs(DRIFT * (wheel - bend)) < ringRadius()) {
            p.heldDistance += step
            p.heldSeconds += dt
        }
        // The best angle counts only in a curve and to its side, so turning the
        // phone away at the end of a round is no record.
        if (abs(bend) < HINT_BEND || angle * bend <= 0f) {
            clearAngleSteps()
            return
        }
        stepLow = minOf(stepLow, abs(angle))
        stepTime += dt
        if (stepTime < BEST_SECONDS / BEST_STEPS) return
        angleSteps[angleStep] = stepLow
        angleStep = (angleStep + 1) % BEST_STEPS
        stepTime = 0f
        stepLow = Float.MAX_VALUE
        // The lowest of the last second: that much was really held.
        roundAngle = maxOf(roundAngle, angleSteps.min())
        bestAngle = maxOf(bestAngle, roundAngle)
    }

    private fun clearAngleSteps() {
        angleSteps.fill(0f)
        stepTime = 0f
        stepLow = Float.MAX_VALUE
    }

    // --- Drawing ------------------------------------------------------------

    override fun drawGame(canvas: Canvas, w: Float, h: Float) {
        val cx = w / 2f
        val horizon = h * HORIZON
        // The camera stays behind in curves, so the glider and the rings next to it
        // move to the side; how they lie to each other does not change.
        val side = slide * (w / 2f - SLIDE_ROOM * h).coerceIn(0f, SLIDE * h)
        val camX = offset * CAMERA_FOLLOW - side * PLANE_Z / (FOCAL * h)

        canvas.save()
        // The phone is turned like the wheel; turning the world back by the same
        // angle keeps the horizon level and lets the glider bank.
        canvas.rotate(-wheel * BANK, cx, h * 0.55f)
        drawWorld(canvas, w, h, cx, horizon, camX)

        // Course ahead: position of its middle at every unit of distance.
        var x = 0f
        var dx = 0f
        var piece = 0
        for (i in curveX.indices) {
            curveX[i] = x
            val at = dist + i
            while (piece < pieces.size - 1 && at >= pieces[piece].end) piece++
            dx += bendIn(pieces[piece], at) * CURVE
            x += dx
        }

        val next = rings.firstOrNull { !it.done }
        for (i in rings.indices.reversed()) {
            val r = rings[i]
            val ahead = r.at - dist
            // Rings behind the glider are drawn after it.
            if (ahead < 0f || ahead > VIEW) continue
            drawRing(canvas, r, ahead, h, cx, horizon, camX, r === next)
        }
        // The place turns with the world, the glider itself banks with the phone.
        canvas.save()
        canvas.translate(cx + (offset - camX) * FOCAL * h / PLANE_Z,
            horizon + CAMERA_UP * FOCAL * h / PLANE_Z)
        canvas.rotate(wheel * BANK)
        drawGlider(canvas, h)
        canvas.restore()

        for (r in rings) {
            val ahead = r.at - dist
            if (ahead < 0f && ahead > -PLANE_Z * 0.7f) {
                drawRing(canvas, r, ahead, h, cx, horizon, camX, false)
            }
        }
        canvas.restore()

        drawBalloon(canvas, w, h)
        drawLevel(canvas, h)
        drawAngle(canvas, w, h)
        arms?.let { drawArms(canvas, w, h, it) }
        drawTexts(canvas, w, h)
    }

    /** Sky, mountains, clouds and ground, larger than the view because it is turned. */
    private fun drawWorld(canvas: Canvas, w: Float, h: Float, cx: Float, horizon: Float, camX: Float) {
        val reach = hypot(w, h)
        if (shaderHeight != h) {
            shaderHeight = h
            sky.shader = LinearGradient(0f, horizon - h * 0.7f, 0f, horizon,
                SKY_TOP, SKY_LOW, Shader.TileMode.CLAMP)
            ground.shader = LinearGradient(0f, horizon, 0f, horizon + h * 0.6f,
                GROUND_FAR, GROUND_NEAR, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(cx - reach, horizon - reach, cx + reach, horizon, sky)

        // Clouds and mountains move sideways with the heading: this shows the turn.
        val shift = heading * FOCAL * h
        fill.color = Color.argb(110, 255, 255, 255)
        repeatAcross(shift * 0.8f, h * 0.9f, cx, reach) { px, n ->
            val y = horizon - h * (0.20f + 0.09f * (n % 3))
            canvas.drawOval(px - h * 0.13f, y - h * 0.020f, px + h * 0.13f, y + h * 0.020f, fill)
            canvas.drawOval(px - h * 0.05f, y - h * 0.045f, px + h * 0.08f, y + h * 0.015f, fill)
        }
        fill.color = Color.rgb(96, 104, 150)
        repeatAcross(shift, h * 0.38f, cx, reach) { px, n ->
            val top = h * (0.07f + 0.035f * ((n * 7) % 4))
            path.reset()
            path.moveTo(px - h * 0.30f, horizon)
            path.lineTo(px, horizon - top)
            path.lineTo(px + h * 0.30f, horizon)
            path.close()
            canvas.drawPath(path, fill)
        }
        canvas.drawRect(cx - reach, horizon, cx + reach, horizon + reach, ground)

        // Fields passing below show the speed.
        fill.color = Color.argb(38, 255, 255, 255)
        val band = 5f
        var z = band - scroll % band
        while (z < 60f) {
            val top = horizon - GROUND * FOCAL * h / (z + band * 0.5f)
            val bottom = horizon - GROUND * FOCAL * h / z
            canvas.drawRect(cx - reach, top, cx + reach, minOf(bottom, horizon + reach), fill)
            z += band
        }
        line.color = Color.argb(45, 255, 255, 255)
        line.strokeWidth = h * 0.004f
        for (i in -6..6) {
            val near = cx + (i * 6f - camX) * FOCAL * h / 1.5f
            canvas.drawLine(cx, horizon, near, horizon - GROUND * FOCAL * h / 1.5f, line)
        }
    }

    /** Calls [draw] with the x and a stable number of every item of an endless row. */
    private inline fun repeatAcross(
        shift: Float, gap: Float, cx: Float, reach: Float, draw: (Float, Int) -> Unit
    ) {
        val first = floor((shift - reach) / gap).toInt()
        val last = ceil((shift + reach) / gap).toInt()
        for (n in first..last) draw(cx + n * gap - shift, Math.floorMod(n, 12))
    }

    private fun drawRing(
        canvas: Canvas, r: Ring, ahead: Float, h: Float,
        cx: Float, horizon: Float, camX: Float, next: Boolean
    ) {
        val i = ahead.coerceAtLeast(0f)
        val a = i.toInt().coerceAtMost(curveX.size - 2)
        val course = curveX[a] + (curveX[a + 1] - curveX[a]) * (i - a)
        val scale = FOCAL * h / (ahead + PLANE_Z)
        val photo = isPhotoRing(r)
        val color = when {
            r.done && r.hit -> RING_GOOD
            r.done -> RING_BAD
            photo -> if (next) RING_PHOTO_NEXT else RING_PHOTO
            next -> RING_NEXT
            else -> RING
        }
        // Far rings fade in, passed ones fade out.
        val alpha = if (ahead < 0f) 1f + ahead / (PLANE_Z * 0.7f)
        else ((VIEW - ahead) / 12f).coerceAtMost(1f)
        line.color = color
        line.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
        line.strokeWidth = maxOf(RING_WIDTH * scale, h * 0.004f)
        canvas.drawCircle(cx + (course + r.x - camX) * scale, horizon + CAMERA_UP * scale,
            r.radius * scale, line)
        if (photo && !r.done) {
            drawCameraSign(canvas, cx + (course + r.x - camX) * scale,
                horizon + (CAMERA_UP - r.radius) * scale, maxOf(0.42f * scale, h * 0.022f), line.alpha)
        }
    }

    /** A small camera standing on top of a photo ring; [s] = half its width. */
    private fun drawCameraSign(canvas: Canvas, x: Float, bottom: Float, s: Float, alpha: Int) {
        val y = bottom - s * 0.95f
        fill.color = Color.WHITE
        fill.alpha = alpha
        canvas.drawRoundRect(x - s * 0.4f, y - s * 0.95f, x + s * 0.4f, y, s * 0.15f, s * 0.15f, fill)
        canvas.drawRoundRect(x - s, y - s * 0.7f, x + s, y + s * 0.7f, s * 0.2f, s * 0.2f, fill)
        fill.color = Color.rgb(150, 40, 115)
        fill.alpha = alpha
        canvas.drawCircle(x, y, s * 0.45f, fill)
    }

    /**
     * The glider from behind; it leans a little more than the phone. Its nose turns
     * sideways exactly like the phone ([aim]): points are given in 3D (x right,
     * y down, z forward), turned about the vertical and drawn with some depth.
     */
    private fun drawGlider(canvas: Canvas, h: Float) {
        val s = h * 0.25f * (if (flashing) 1.08f else 1f)
        val miss = time < missUntil
        val turn = Math.toRadians(aim.toDouble())
        val c = cos(turn).toFloat()
        val n = sin(turn).toFloat()
        fun depth(x: Float, z: Float) = s / (1f + 0.25f * (z * c - x * n))
        fun px(x: Float, z: Float) = (x * c + z * n) * depth(x, z)
        // Seen a little from above, so the nose stands out above the wings.
        fun py(x: Float, y: Float, z: Float) = (y - 0.24f * (z * c - x * n)) * depth(x, z)
        // Corners as x, y, z.
        fun shape(color: Int, vararg p: Float) {
            path.reset()
            for (i in p.indices step 3) {
                val x = px(p[i], p[i + 2])
                val y = py(p[i], p[i + 1], p[i + 2])
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            fill.color = color
            canvas.drawPath(path, fill)
        }
        fun ball(color: Int, x: Float, y: Float, z: Float, r: Float) {
            fill.color = color
            canvas.drawCircle(px(x, z), py(x, y, z), r * depth(x, z), fill)
        }
        val body = Color.rgb(60, 120, 150)
        canvas.save()
        canvas.translate(0f, steer * h * 0.02f)
        canvas.rotate(wheel * 9f)
        // The front of the body with the nose, ahead of the wings.
        shape(body, -0.15f, 0f, 0f, -0.07f, 0f, 1.5f, 0.07f, 0f, 1.5f, 0.15f, 0f, 0f)
        ball(Color.rgb(255, 214, 90), 0f, 0f, 1.5f, 0.10f)
        // Wings
        shape(if (miss) RING_BAD else Color.rgb(225, 250, 250),
            0f, -0.10f, 0.15f, -1.25f, -0.30f, 0.05f, -1.25f, -0.22f, -0.05f,
            0f, 0.12f, -0.10f, 1.25f, -0.22f, -0.05f, 1.25f, -0.30f, 0.05f)
        // Wing tips: red = left, green = right, as on real aircraft.
        ball(Color.rgb(240, 70, 70), -1.25f, -0.26f, 0f, 0.07f)
        ball(Color.rgb(70, 220, 110), 1.25f, -0.26f, 0f, 0.07f)
        ball(body, 0f, 0.01f, 0f, 0.17f)
        // Tail plane and fin, closest to the viewer
        shape(body, -0.13f, 0f, 0f, -0.04f, 0f, -0.6f, 0.04f, 0f, -0.6f, 0.13f, 0f, 0f)
        val tail = Color.rgb(120, 190, 205)
        shape(tail, -0.40f, 0.02f, -0.5f, 0.40f, 0.02f, -0.5f, 0.40f, 0.08f, -0.6f, -0.40f, 0.08f, -0.6f)
        shape(tail, -0.04f, 0.02f, -0.5f, 0f, -0.42f, -0.65f, 0.04f, 0.02f, -0.5f)
        canvas.restore()
    }

    /** The balloon to aim at, and the cross that shows where the nose points. */
    private fun drawBalloon(canvas: Canvas, w: Float, h: Float) {
        fun at(degrees: Float) = w / 2f + tan(Math.toRadians(degrees.toDouble())).toFloat() * h
        val y = h * AIM_HEIGHT
        val r = h * 0.075f
        if (time < popUntil) {
            // Collected: a growing ring and the points.
            val t = 1f - (popUntil - time) / 0.6f
            line.color = BAR_GOOD
            line.alpha = (255 * (1f - t)).toInt().coerceIn(0, 255)
            line.strokeWidth = h * 0.015f
            canvas.drawCircle(at(popAt), y, r * (1f + t), line)
            drawLabel(canvas, "+$BALLOON_POINTS", at(popAt), y + h * 0.02f, h * 0.07f)
        }
        val target = balloonAt()
        if (!ready || target == 0f) return
        val x = at(target)
        val sway = sin(time * 2f) * h * 0.008f
        line.color = Color.argb(200, 255, 255, 255)
        line.strokeWidth = h * 0.004f
        canvas.drawLine(x, y + sway + r, x, y + sway + r * 2.1f, line)
        fill.color = Color.rgb(235, 80, 95)
        canvas.drawOval(x - r * 0.85f, y + sway - r, x + r * 0.85f, y + sway + r, fill)
        fill.color = Color.argb(120, 255, 255, 255)
        canvas.drawOval(x - r * 0.5f, y + sway - r * 0.7f, x - r * 0.1f, y + sway - r * 0.1f, fill)
        // Holding time runs around it.
        if (balloonHeld > 0f) {
            line.color = BAR_GOOD
            line.strokeWidth = h * 0.016f
            val a = r * 1.3f
            canvas.drawArc(x - a, y - a, x + a, y + a, -90f,
                360f * (balloonHeld / balloonSeconds()).coerceAtMost(1f), false, line)
        }
        val on = abs(aim - target) < AIM_ROOM
        val cross = at(aim.coerceIn(-42f, 42f))
        line.color = if (on) BAR_GOOD else Color.WHITE
        line.strokeWidth = h * 0.008f
        canvas.drawCircle(cross, y, h * 0.03f, line)
        canvas.drawLine(cross - h * 0.055f, y, cross + h * 0.055f, y, line)
        canvas.drawLine(cross, y - h * 0.055f, cross, y + h * 0.055f, line)
    }

    private fun drawBar(canvas: Canvas, x: Float, top: Float, bottom: Float, h: Float, color: Int) {
        fill.color = color
        canvas.drawRect(x - h * BAR_HALF, h * top, x + h * BAR_HALF, h * bottom, fill)
    }

    private fun drawLabel(canvas: Canvas, label: String, x: Float, y: Float, size: Float) {
        text.textSize = size
        canvas.drawText(label, x, y, text)
    }

    /** Left edge: how far the phone leans forward (up) or back (down), and the speed. */
    private fun drawLevel(canvas: Canvas, h: Float) {
        val x = h * BAR_EDGE
        val middle = (BAR_TOP + BAR_BOTTOM) / 2f
        val perDegree = (BAR_BOTTOM - BAR_TOP) / 2f / LEVEL_RANGE
        fun at(degrees: Float) = middle - degrees.coerceIn(-LEVEL_RANGE, LEVEL_RANGE) * perDegree
        drawBar(canvas, x, BAR_TOP, BAR_BOTTOM, h, BAR_BACK)
        if (ready) {
            // Too far for clean steering: only a hint.
            drawBar(canvas, x, BAR_TOP, at(leanFront), h, BAR_EDGE_COLOR)
            drawBar(canvas, x, at(leanBack), BAR_BOTTOM, h, BAR_EDGE_COLOR)
        }
        // Within this band the speed stays normal.
        drawBar(canvas, x, at(FlyControl.LEAN_DEAD), at(-FlyControl.LEAN_DEAD), h, BAR_GOOD)
        if (ready) {
            val far = lean > leanFront || lean < leanBack
            fill.color = if (far) BAR_EDGE_COLOR else Color.WHITE
            line.color = Color.rgb(20, 40, 70)
            line.strokeWidth = h * 0.007f
            canvas.drawCircle(x, h * at(lean), h * 0.042f, fill)
            canvas.drawCircle(x, h * at(lean), h * 0.042f, line)
        }
        drawLabel(canvas, context.getString(R.string.game_speed_label), x, h * (BAR_TOP - 0.03f), h * 0.036f)
        drawLabel(canvas, context.getString(R.string.game_speed, speedFactor), x, h * (BAR_BOTTOM + 0.08f), h * 0.06f)
    }

    /** Right edge: angle of the wheel with the best mark, and how much of the curve is held. */
    private fun drawAngle(canvas: Canvas, w: Float, h: Float) {
        val x = w - h * BAR_EDGE
        fun at(degrees: Float) =
            BAR_BOTTOM - (BAR_BOTTOM - BAR_TOP) * (degrees / ANGLE_RANGE).coerceIn(0f, 1f)
        val now = abs(angle)
        drawBar(canvas, x, BAR_TOP, BAR_BOTTOM, h, BAR_BACK)
        drawBar(canvas, x, at(now), BAR_BOTTOM, h, RING_NEXT)
        line.color = Color.argb(120, 255, 255, 255)
        line.strokeWidth = h * 0.003f
        for (d in 10..40 step 10) {
            canvas.drawLine(x - h * BAR_HALF, h * at(d.toFloat()), x, h * at(d.toFloat()), line)
        }
        if (bestAngle > 0f) {
            line.color = RING_PHOTO
            line.strokeWidth = h * 0.010f
            canvas.drawLine(x - h * 0.05f, h * at(bestAngle), x + h * 0.05f, h * at(bestAngle), line)
        }
        val best = if (bestAngle > 0f) context.getString(R.string.game_angle_best, bestAngle.roundToInt())
        else context.getString(R.string.game_angle_label)
        drawLabel(canvas, best, x, h * (BAR_TOP - 0.03f), h * 0.036f)
        drawLabel(canvas, context.getString(R.string.game_angle, now.roundToInt()), x, h * (BAR_BOTTOM + 0.08f), h * 0.06f)

        // The curve stays on show for a moment after its end.
        val shown = pieces.firstOrNull { it.bend != 0f && dist >= it.start && dist < it.end + SPEED }
        val hx = x - h * BAR_GAP
        drawBar(canvas, hx, BAR_TOP, BAR_BOTTOM, h, BAR_BACK)
        if (shown != null) {
            val part = (shown.heldDistance / (shown.end - shown.start)).coerceIn(0f, 1f)
            drawBar(canvas, hx, BAR_BOTTOM - (BAR_BOTTOM - BAR_TOP) * part, BAR_BOTTOM, h,
                if (shown.missed) RING else BAR_GOOD)
        }
        drawLabel(canvas, context.getString(R.string.game_held_label), hx, h * (BAR_TOP - 0.03f), h * 0.036f)
        drawLabel(canvas, context.getString(R.string.game_held, shown?.heldSeconds?.toInt() ?: 0),
            hx, h * (BAR_BOTTOM + 0.08f), h * 0.06f)
    }

    /**
     * Next to the level: distance to the face (up = far), green = arms stretched.
     * The verdict in words at the top right, below the closing button.
     */
    private fun drawArms(canvas: Canvas, w: Float, h: Float, state: ArmPosture.State) {
        val x = h * (BAR_EDGE + BAR_GAP)
        fun at(distance: Float) = BAR_BOTTOM - (BAR_BOTTOM - BAR_TOP) *
            ((distance - ARMS_LOW) / (ARMS_HIGH - ARMS_LOW)).coerceIn(0f, 1f)
        val known = !armsDistance.isNaN() &&
            (state == ArmPosture.State.STRETCHED || state == ArmPosture.State.CLOSE)
        drawBar(canvas, x, BAR_TOP, BAR_BOTTOM, h, BAR_BACK)
        drawBar(canvas, x, BAR_TOP, at(ArmPosture.STRETCHED), h, BAR_GOOD)
        drawBar(canvas, x, at(ArmPosture.CLOSE), BAR_BOTTOM, h, BAR_EDGE_COLOR)
        if (known) {
            fill.color = if (state == ArmPosture.State.CLOSE) BAR_EDGE_COLOR else Color.WHITE
            line.color = Color.rgb(20, 40, 70)
            line.strokeWidth = h * 0.007f
            canvas.drawCircle(x, h * at(armsDistance), h * 0.042f, fill)
            canvas.drawCircle(x, h * at(armsDistance), h * 0.042f, line)
        }
        drawLabel(canvas, context.getString(R.string.game_arms_label), x, h * (BAR_TOP - 0.03f), h * 0.036f)
        drawLabel(canvas, if (known) context.getString(R.string.game_arms, (armsDistance * 100).roundToInt()) else "–",
            x, h * (BAR_BOTTOM + 0.08f), h * 0.06f)

        if (!ready) return
        val label = context.getString(when (state) {
            ArmPosture.State.MEASURING -> R.string.game_arms_measuring
            ArmPosture.State.STRETCHED -> R.string.game_arms_stretched
            ArmPosture.State.CLOSE -> R.string.game_arms_close
            ArmPosture.State.HIDDEN -> R.string.game_arms_hidden
        })
        text.textSize = h * 0.05f
        val half = text.measureText(label) / 2f + h * 0.03f
        val middle = w - h * 0.05f - half
        fill.color = when (state) {
            ArmPosture.State.MEASURING -> BAR_BACK
            ArmPosture.State.STRETCHED -> ARMS_GOOD
            ArmPosture.State.CLOSE -> ARMS_CLOSE
            ArmPosture.State.HIDDEN -> ARMS_HIDDEN
        }
        canvas.drawRoundRect(middle - half, h * 0.175f, middle + half, h * 0.255f, h * 0.04f, h * 0.04f, fill)
        canvas.drawText(label, middle, h * 0.232f, text)
    }

    private fun drawTexts(canvas: Canvas, w: Float, h: Float) {
        val y = h * 0.37f
        // Beside the bars at the left edge; at the right there are always two.
        val leftHint = h * (if (arms == null) 0.47f else 0.66f)
        var hint = 0f              // side of the hold hint
        if (!ready) {
            text.textSize = h * 0.06f
            canvas.drawText(context.getString(R.string.game_fly_wait), w / 2f, y, text)
            return
        }
        if (time < bonusUntil) {
            text.textSize = h * 0.07f
            canvas.drawText(context.getString(R.string.game_curve_bonus, CURVE_BONUS), w / 2f, y, text)
        } else {
            // What to hold and how much longer, from just before the curve.
            val p = pieceAt(dist + SPEED * 0.8f)
            val left = p.end - RAMP / 2f - dist
            if (abs(p.bend) > HINT_BEND && left > 0f) {
                val seconds = ceil(left / (SPEED * speedFactor)).toInt()
                // At the edge of that side, below the glider that slides there.
                val toLeft = p.bend < 0f
                hint = if (toLeft) -1f else 1f
                val x = if (toLeft) leftHint else w - h * 0.66f
                drawLabel(canvas, if (toLeft) "← $seconds" else "$seconds →", x, h * 0.74f, h * 0.15f)
                drawLabel(canvas, context.getString(
                    if (toLeft) R.string.game_hold_left else R.string.game_hold_right
                ), x, h * 0.82f, h * 0.06f)
            }
        }
        val target = balloonAt()
        if (target != 0f) {
            hint = if (target < 0f) -1f else 1f
            drawLabel(canvas, context.getString(
                if (target < 0f) R.string.game_aim_left else R.string.game_aim_right
            ), if (target < 0f) leftHint else w - h * 0.66f, h * 0.82f, h * 0.05f)
        }
        // Beside the hint, not over it.
        drawPhotoText(canvas, w / 2f - hint * h * 0.3f, h)
        if (streak >= 2) {
            text.textAlign = Paint.Align.LEFT
            text.textSize = h * 0.045f
            canvas.drawText(
                context.getString(R.string.game_streak, streak, minOf(1 + streak / 5, 5)),
                h * 0.05f, h * 0.24f, text
            )
            text.textAlign = Paint.Align.CENTER
        }
    }

    /** Below the glider: the photo ring is coming, then that the picture was stored. */
    private fun drawPhotoText(canvas: Canvas, x: Float, h: Float) {
        val label = if (time < photoShownUntil) {
            context.getString(R.string.game_photo_saved, photosSaved)
        } else {
            val r = rings.firstOrNull { !it.done && isPhotoRing(it) } ?: return
            val seconds = (r.at - dist) / (SPEED * speedFactor)
            if (seconds > PHOTO_HINT) return
            context.getString(R.string.game_photo_soon, ceil(seconds).toInt().coerceAtLeast(1))
        }
        text.textSize = h * 0.055f
        canvas.drawText(label, x, h * 0.72f, text)
    }
}
