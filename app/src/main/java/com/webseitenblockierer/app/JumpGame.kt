package com.webseitenblockierer.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Squats: "Hürdenlauf". A ball runs to the right.
 *  - Every squat is a small hop: enough for the low stars.
 *  - A real jump (detected from the free fall in the air, see TrainingActivity)
 *    is a big jump; its height follows the measured flight time. Only a real
 *    jump clears the hurdles and reaches the high stars.
 * Hitting a hurdle costs 3 stars, nothing more. Heights are capped so the ball
 * always stays on screen.
 *
 * Units: view heights; heights are measured above the ground.
 */
class JumpGame(context: Context) : GameView(context) {

    private class Star(var x: Float, val y: Float, var taken: Boolean = false)
    private class Hurdle(var x: Float, var hit: Boolean = false, var cleared: Boolean = false)

    companion object {
        private const val GROUND = 0.18f
        private const val BALL_R = 0.045f
        private const val STAR_R = 0.032f
        private const val SPEED = 0.30f        // view heights per second
        private const val GRAVITY = 2.6f
        private const val HOP = 0.16f          // squat hop height
        private const val JUMP_LOW = 0.34f     // real jump, short flight
        private const val JUMP_HIGH = 0.58f    // real jump, long flight (max on screen)
        private const val FLIGHT_SHORT = 0.20f // s of free fall, measured on recordings
        private const val FLIGHT_LONG = 0.42f
        private const val HURDLE_H = 0.24f
        private const val HURDLE_W = 0.05f
        private const val PLAYER_X = 0.22f     // fraction of the width
    }

    private var py = BALL_R
    private var vy = 0f
    /** Last time the training screen reported the user in the air. */
    private var lastJumpSignal = -10f
    private val stars = ArrayList<Star>()
    private val hurdles = ArrayList<Hurdle>()
    private var nextArcIn = 0f
    private var nextHurdleIn = 0f

    private val sky = Paint()
    private val ground = Paint().apply { color = Color.rgb(46, 125, 50) }
    private val ball = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(240, 255, 105) }
    private val eye = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val star = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 196, 0) }
    private val hurdle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(230, 90, 60) }
    private val hurdleHit = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(120, 60, 50) }
    private val hint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER
        setShadowLayer(6f, 0f, 0f, Color.BLACK)
    }

    override fun reset() {
        py = BALL_R
        vy = 0f
        lastJumpSignal = -10f
        stars.clear()
        hurdles.clear()
        nextArcIn = 0.6f
        nextHurdleIn = 5f
    }

    private fun launch(height: Float) {
        if (height > 0f) vy = maxOf(vy, sqrt(2f * GRAVITY * height))
    }

    override fun onRep(strength: Float) {
        // The landing of a real jump is also counted as a rep: no extra hop then.
        if (time - lastJumpSignal < 0.8f) return
        if (py <= BALL_R + 0.01f) launch(HOP * (0.85f + 0.3f * strength))
    }

    /**
     * Called repeatedly while the user is in the air, with the flight time so
     * far: the first call launches the ball, later calls raise its apex as the
     * real jump lasts longer — so the ball reacts at take-off, not at landing.
     */
    override fun onJump(flightSeconds: Float) {
        val f = ((flightSeconds - FLIGHT_SHORT) / (FLIGHT_LONG - FLIGHT_SHORT)).coerceIn(0f, 1f)
        val apex = BALL_R + JUMP_LOW + (JUMP_HIGH - JUMP_LOW) * f
        if (time - lastJumpSignal > 0.5f) {
            launch(apex - py)
        } else if (vy > 0f && apex > py) {
            vy = maxOf(vy, sqrt(2f * GRAVITY * (apex - py)))
        }
        lastJumpSignal = time
    }

    override fun update(dt: Float, w: Float, h: Float) {
        val aspect = w / h
        vy -= GRAVITY * dt
        py += vy * dt
        if (py <= BALL_R) {
            py = BALL_R
            vy = 0f
        }
        val maxY = 1f - GROUND - 0.12f   // never above the score
        if (py > maxY) {
            py = maxY
            vy = minOf(vy, 0f)
        }

        val dx = SPEED * speedFactor * difficulty * dt
        stars.forEach { it.x -= dx }
        hurdles.forEach { it.x -= dx }
        stars.removeAll { it.x < -0.1f }
        hurdles.removeAll { it.x < -0.1f }

        // Turbo brings arcs and hurdles sooner, braking later.
        nextArcIn -= dt * speedFactor
        nextHurdleIn -= dt * speedFactor
        val spawnX = aspect + 0.1f
        if (nextHurdleIn <= 0f) {
            // A hurdle with high stars above it, announced ~2 s before it shows;
            // the low arcs pause around it.
            val hx = aspect + 0.6f
            hurdles.add(Hurdle(hx))
            for (i in -2..2) stars.add(Star(hx + HURDLE_W / 2 + i * 0.07f, 0.42f - 0.02f * i * i))
            nextHurdleIn = (6f + Random.nextFloat() * 4f) / difficulty
            nextArcIn = maxOf(nextArcIn, 3.2f)
        } else if (nextArcIn <= 0f) {
            // A low arc at hop height, one per rep at the user's own tempo.
            for (i in -1..1) stars.add(Star(spawnX + i * 0.06f, BALL_R + HOP * 0.75f - 0.02f * i * i))
            nextArcIn = repInterval.coerceIn(0.8f, 2.5f)
        }

        val px = aspect * PLAYER_X
        for (s in stars) {
            if (!s.taken && hypot(s.x - px, s.y - py) < BALL_R + STAR_R) {
                s.taken = true
                score += pointsFactor
                flash()
                soundGood()
            }
        }
        for (hd in hurdles) {
            if (hd.hit || hd.cleared) continue
            val overlapX = px + BALL_R > hd.x && px - BALL_R < hd.x + HURDLE_W
            if (overlapX && py - BALL_R < HURDLE_H) {
                hd.hit = true
                score = maxOf(0, score - 3)
                soundBad()
            } else if (hd.x + HURDLE_W < px - BALL_R) {
                hd.cleared = true
                score += 2 * pointsFactor
                flash(0.3f)
                soundGreat()
            }
        }
    }

    override fun drawGame(canvas: Canvas, w: Float, h: Float) {
        val aspect = w / h
        val groundY = h * (1f - GROUND)
        fun sx(x: Float) = x * h
        fun sy(level: Float) = groundY - level * h

        sky.shader = LinearGradient(0f, 0f, 0f, groundY,
            Color.rgb(20, 30, 70), Color.rgb(60, 90, 160), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, groundY, sky)
        canvas.drawRect(0f, groundY, w, h, ground)

        for (hd in hurdles) {
            canvas.drawRect(sx(hd.x), sy(HURDLE_H), sx(hd.x + HURDLE_W), groundY,
                if (hd.hit) hurdleHit else hurdle)
        }
        // Warn about a hurdle that is about to come in.
        hurdles.firstOrNull { it.x > aspect && !it.hit }?.let {
            hint.textSize = h * 0.06f
            canvas.drawText("⇧ ${context.getString(R.string.game_jump_hint)}", w * 0.75f, h * 0.35f, hint)
        }
        for (s in stars) {
            if (!s.taken) canvas.drawCircle(sx(s.x), sy(s.y), STAR_R * h, star)
        }
        val px = sx(aspect * PLAYER_X)
        val r = BALL_R * h * (if (flashing) 1.15f else 1f)
        canvas.drawCircle(px, sy(py), r, ball)
        canvas.drawCircle(px + r * 0.35f, sy(py) - r * 0.25f, r * 0.15f, eye)
    }
}
