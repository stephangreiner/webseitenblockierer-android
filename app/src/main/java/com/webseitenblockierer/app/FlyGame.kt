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
import kotlin.math.floor
import kotlin.math.hypot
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
 * Units: 1 = radius of the widest ring; distances run along the course.
 */
class FlyGame(context: Context) : GameView(context) {

    /** A piece of the course; [bend] -1 = needs full left .. +1 = full right, 0 = straight. */
    private class Piece(val start: Float, val end: Float, val bend: Float) {
        var missed = false
        var rings = 0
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

        // Camera
        private const val BANK = 34f           // degrees at full lock, like the phone itself
        private const val HORIZON = 0.44f      // view heights
        private const val FOCAL = 0.9f
        private const val PLANE_Z = 3f
        private const val CAMERA_UP = 0.55f
        private const val CAMERA_FOLLOW = 0.7f
        private const val GROUND = -3.2f
        private const val CURVE = 0.055f       // sideways bend of the drawn course
        private const val TURN_RATE = 0.32f    // rad/s of the view at full bend
        private const val RING_WIDTH = 0.13f   // thickness of a ring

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
    }

    private var ready = false
    private var wheelTarget = 0f
    private var wheel = 0f
    private var dist = 0f
    private var scroll = 0f        // ground, also moves while waiting
    private var heading = 0f       // for the mountains and clouds
    private var offset = 0f        // glider beside the course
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
                addPiece(SPEED * (2.4f - 0.2f * (stage - 1)), 0f)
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

    private fun addPiece(length: Float, bend: Float) {
        val piece = Piece(courseEnd, courseEnd + length, bend)
        pieces.add(piece)
        courseEnd = piece.end
        while (nextRingAt < courseEnd) {
            // In a curve the ring sits on the course (just hold); on a straight it
            // may be a little to the side from stage 2 on.
            val side = if (bend == 0f && stage >= 2) (Random.nextFloat() - 0.5f) * 0.9f else 0f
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
        val step = SPEED * speedFactor * dt
        scroll += step
        if (!ready) {
            offset -= offset * (dt / (SETTLE + dt))
            return
        }
        val before = pieceAt(dist)
        dist += step
        val bend = bendIn(before, dist)
        heading += bend * TURN_RATE * speedFactor * dt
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
        while (pieces.size > 1 && pieces[0].end < dist) pieces.removeAt(0)
        extendCourse()
    }

    // --- Drawing ------------------------------------------------------------

    override fun drawGame(canvas: Canvas, w: Float, h: Float) {
        val cx = w / 2f
        val horizon = h * HORIZON
        val camX = offset * CAMERA_FOLLOW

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
        canvas.restore()

        drawGlider(canvas, h, cx + (offset - camX) * FOCAL * h / PLANE_Z,
            horizon + CAMERA_UP * FOCAL * h / PLANE_Z)

        canvas.save()
        canvas.rotate(-wheel * BANK, cx, h * 0.55f)
        for (r in rings) {
            val ahead = r.at - dist
            if (ahead < 0f && ahead > -PLANE_Z * 0.7f) {
                drawRing(canvas, r, ahead, h, cx, horizon, camX, false)
            }
        }
        canvas.restore()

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

    /** The glider from behind; it leans a little more than the phone. */
    private fun drawGlider(canvas: Canvas, h: Float, x: Float, y: Float) {
        val s = h * 0.125f * (if (flashing) 1.08f else 1f)
        val miss = time < missUntil
        canvas.save()
        canvas.translate(x, y + steer * h * 0.02f)
        canvas.rotate(wheel * 9f)
        // Wings
        fill.color = if (miss) RING_BAD else Color.rgb(225, 250, 250)
        path.reset()
        path.moveTo(0f, -s * 0.10f)
        path.lineTo(-s * 1.25f, -s * 0.30f)
        path.lineTo(-s * 1.25f, -s * 0.22f)
        path.lineTo(0f, s * 0.12f)
        path.lineTo(s * 1.25f, -s * 0.22f)
        path.lineTo(s * 1.25f, -s * 0.30f)
        path.close()
        canvas.drawPath(path, fill)
        // Wing tips: red = left, green = right, as on real aircraft.
        fill.color = Color.rgb(240, 70, 70)
        canvas.drawCircle(-s * 1.25f, -s * 0.26f, s * 0.07f, fill)
        fill.color = Color.rgb(70, 220, 110)
        canvas.drawCircle(s * 1.25f, -s * 0.26f, s * 0.07f, fill)
        // Tail plane, fin and body
        fill.color = Color.rgb(120, 190, 205)
        canvas.drawRoundRect(-s * 0.45f, s * 0.02f, s * 0.45f, s * 0.10f, s * 0.04f, s * 0.04f, fill)
        path.reset()
        path.moveTo(-s * 0.05f, 0f)
        path.lineTo(0f, -s * 0.48f)
        path.lineTo(s * 0.05f, 0f)
        path.close()
        canvas.drawPath(path, fill)
        fill.color = Color.rgb(60, 120, 150)
        canvas.drawOval(-s * 0.17f, -s * 0.16f, s * 0.17f, s * 0.18f, fill)
        canvas.restore()
    }

    private fun drawTexts(canvas: Canvas, w: Float, h: Float) {
        val y = h * 0.37f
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
                val res = if (p.bend < 0f) R.string.game_hold_left else R.string.game_hold_right
                text.textSize = h * 0.07f
                canvas.drawText(context.getString(res, seconds), w / 2f, y, text)
            }
        }
        drawPhotoText(canvas, w, h)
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
    private fun drawPhotoText(canvas: Canvas, w: Float, h: Float) {
        val label = if (time < photoShownUntil) {
            context.getString(R.string.game_photo_saved, photosSaved)
        } else {
            val r = rings.firstOrNull { !it.done && isPhotoRing(it) } ?: return
            val seconds = (r.at - dist) / (SPEED * speedFactor)
            if (seconds > PHOTO_HINT) return
            context.getString(R.string.game_photo_soon, ceil(seconds).toInt().coerceAtLeast(1))
        }
        text.textSize = h * 0.055f
        canvas.drawText(label, w / 2f, h * 0.72f, text)
    }
}
