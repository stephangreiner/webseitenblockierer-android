package com.webseitenblockierer.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Push-ups: "Schlange". Every push-up is a nose tap on the screen; the snake
 * moves one step from its head towards the tapped spot. Food appears at random
 * places; eating it makes the snake longer and scores. If the head runs into
 * its own body, the snake loses the tail from there — no game over. With
 * every stage a rock appears; a step onto a rock is blocked.
 *
 * The recordings show a steady tap every ~0.65 s; one step per tap keeps the
 * snake moving at the user's own push-up tempo. Positions are in pixels.
 */
class SnakeGame(context: Context) : GameView(context) {

    companion object {
        private const val STEP = 0.10f     // of the shorter side
        private const val START_LEN = 3
        private const val FIELD_TOP = 0.24f
        private const val FIELD_BOTTOM = 0.86f
        private const val ANIM = 0.18f     // s for one step
    }

    // Segment centres, head first. The head glides from prevHead to segments[0].
    private val xs = ArrayList<Float>()
    private val ys = ArrayList<Float>()
    private var prevHeadX = 0f
    private var prevHeadY = 0f
    private var stepAt = -10f
    private var foodX = Float.NaN
    private var foodY = Float.NaN
    private var tapX = Float.NaN
    private var tapY = Float.NaN
    private var tapAt = -10f
    private var grow = 0
    private val rocksX = ArrayList<Float>()
    private val rocksY = ArrayList<Float>()
    private val rock = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(120, 110, 100) }
    private var cutUntil = 0f

    private val bg = Paint().apply { color = Color.rgb(25, 40, 30) }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(80, 255, 255, 255); style = Paint.Style.STROKE
    }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(240, 255, 105) }
    private val bodyCut = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(230, 90, 60) }
    private val link = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val eye = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val food = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 120, 160) }
    private val tapMark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE
    }

    override fun reset() {
        xs.clear()
        ys.clear()
        foodX = Float.NaN
        tapX = Float.NaN
        grow = 0
        rocksX.clear()
        rocksY.clear()
        stepAt = -10f
        cutUntil = 0f
    }

    private fun ensureStarted(w: Float, h: Float) {
        if (xs.isNotEmpty() || w <= 0f) return
        val step = minOf(w, h) * STEP
        val cy = h * (FIELD_TOP + FIELD_BOTTOM) / 2f
        for (i in 0 until START_LEN) {
            xs.add(w / 2f - i * step)
            ys.add(cy)
        }
        prevHeadX = xs[0]
        prevHeadY = ys[0]
        placeFood(w, h)
    }

    /** A free spot: not on the snake, rocks or food, not next to the head. */
    private fun freeSpot(w: Float, h: Float): Pair<Float, Float>? {
        val step = minOf(w, h) * STEP
        repeat(30) {
            val x = step + Random.nextFloat() * (w - 2 * step)
            val y = h * FIELD_TOP + step / 2 + Random.nextFloat() * (h * (FIELD_BOTTOM - FIELD_TOP) - step)
            if (xs.indices.none { hypot(xs[it] - x, ys[it] - y) < step * 1.2f } &&
                rocksX.indices.none { hypot(rocksX[it] - x, rocksY[it] - y) < step * 1.5f } &&
                (foodX.isNaN() || hypot(foodX - x, foodY - y) > step * 1.5f) &&
                (xs.isEmpty() || hypot(xs[0] - x, ys[0] - y) > step * 3f)
            ) return x to y
        }
        return null
    }

    private fun placeFood(w: Float, h: Float) {
        foodX = Float.NaN
        val spot = freeSpot(w, h)
        if (spot != null) {
            foodX = spot.first
            foodY = spot.second
        } else {
            foodX = w / 2f
            foodY = h * FIELD_TOP + minOf(w, h) * STEP
        }
    }

    override fun onStage(stage: Int) {
        val spot = freeSpot(width.toFloat(), height.toFloat()) ?: return
        rocksX.add(spot.first)
        rocksY.add(spot.second)
    }

    override fun onTap(x: Float, y: Float) {
        val w = width.toFloat()
        val h = height.toFloat()
        ensureStarted(w, h)
        if (xs.isEmpty()) return
        tapX = x
        tapY = y
        tapAt = time
        val step = minOf(w, h) * STEP

        // One step from the head towards the tap (or onto it, if closer).
        val dx = x - xs[0]
        val dy = y - ys[0]
        val dist = hypot(dx, dy)
        if (dist < step * 0.15f) return
        val k = minOf(1f, step / dist)
        val nx = (xs[0] + dx * k).coerceIn(step / 2, w - step / 2)
        val ny = (ys[0] + dy * k).coerceIn(h * FIELD_TOP + step / 2, h * FIELD_BOTTOM - step / 2)
        if (rocksX.indices.any { hypot(rocksX[it] - nx, rocksY[it] - ny) < step * 0.8f }) {
            // Blocked by a rock: the snake stays, a dull sound.
            cutUntil = time + 0.25f
            soundBad()
            return
        }

        prevHeadX = xs[0]
        prevHeadY = ys[0]
        stepAt = time
        xs.add(0, nx)
        ys.add(0, ny)
        if (grow > 0) grow-- else {
            xs.removeAt(xs.size - 1)
            ys.removeAt(ys.size - 1)
        }

        // Bit its own body (skip the neck): lose the tail from there.
        for (i in 3 until xs.size) {
            if (hypot(xs[i] - nx, ys[i] - ny) < step * 0.6f) {
                while (xs.size > i) {
                    xs.removeAt(xs.size - 1)
                    ys.removeAt(ys.size - 1)
                }
                cutUntil = time + 0.4f
                soundBad()
                break
            }
        }

        if (!foodX.isNaN() && hypot(foodX - nx, foodY - ny) < step * 0.75f) {
            score += 1
            grow += 1
            flash(0.25f)
            soundGreat()
            placeFood(w, h)
        }
    }

    override fun update(dt: Float, w: Float, h: Float) {
        ensureStarted(w, h)
    }

    override fun drawGame(canvas: Canvas, w: Float, h: Float) {
        canvas.drawRect(0f, 0f, w, h, bg)
        val step = minOf(w, h) * STEP
        border.strokeWidth = step * 0.05f
        canvas.drawRect(step * 0.1f, h * FIELD_TOP, w - step * 0.1f, h * FIELD_BOTTOM, border)
        if (xs.isEmpty()) return

        for (i in rocksX.indices) canvas.drawCircle(rocksX[i], rocksY[i], step * 0.42f, rock)

        if (!foodX.isNaN()) {
            val pulse = 1f + 0.1f * kotlin.math.sin(time * 6f)
            canvas.drawCircle(foodX, foodY, step * 0.3f * pulse, food)
        }

        // Tap marker fades out.
        val sinceTap = time - tapAt
        if (!tapX.isNaN() && sinceTap < 0.5f) {
            tapMark.alpha = ((1f - sinceTap / 0.5f) * 200).toInt()
            tapMark.strokeWidth = step * 0.06f
            canvas.drawCircle(tapX, tapY, step * (0.3f + sinceTap), tapMark)
        }

        val paint = if (time < cutUntil) bodyCut else body
        val t = ((time - stepAt) / ANIM).coerceIn(0f, 1f)
        val headX = prevHeadX + (xs[0] - prevHeadX) * t
        val headY = prevHeadY + (ys[0] - prevHeadY) * t
        // Body as a thick line through the segments, then round segments on top.
        link.color = paint.color
        link.strokeWidth = step * 0.6f
        for (i in xs.size - 1 downTo 1) {
            val x0 = if (i - 1 == 0) headX else xs[i - 1]
            val y0 = if (i - 1 == 0) headY else ys[i - 1]
            canvas.drawLine(xs[i], ys[i], x0, y0, link)
        }
        for (i in xs.indices.reversed()) {
            val x = if (i == 0) headX else xs[i]
            val y = if (i == 0) headY else ys[i]
            val r = step * (if (i == 0) 0.45f else 0.38f) * (if (i == 0 && flashing) 1.15f else 1f)
            canvas.drawCircle(x, y, r, paint)
        }
        canvas.drawCircle(headX, headY - step * 0.12f, step * 0.08f, eye)
    }
}
