package com.webseitenblockierer.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Squats: "Hürdenlauf". A ball runs to the right.
 *  - Every squat is a small hop: enough for the low stars.
 *  - Hurdles come after a number of squats, not after a time: the last three
 *    squats count down ("3, 2, 1", with a soft tick) and every squat moves the
 *    hurdle one step closer. Then it waits in front of the ball until a real
 *    jump (free fall, see TrainingActivity) carries the ball over it – so the
 *    jump is never too early or too late. Jumping right at "0" is "Perfekt".
 *  - Every third hurdle is a turn hurdle (↻): a turn jump of ~90° over it
 *    gives a bonus.
 *  - After every real jump: how high it was compared to the one before, in percent.
 * The hurdle count gets shorter with the stages.
 *
 * Units: view heights; heights are measured above the ground.
 */
class JumpGame(context: Context) : GameView(context) {

    private class Star(var x: Float, val y: Float, var taken: Boolean = false)
    private class Hurdle(var x: Float, val turn: Boolean) {
        var passing = false
        var done = false
        var hit = false
        var waitingSince = -1f
    }

    companion object {
        private const val GROUND = 0.18f
        private const val BALL_R = 0.045f
        private const val STAR_R = 0.032f
        private const val SPEED = 0.30f        // view heights per second
        private const val GRAVITY = 2.6f
        private const val HOP = 0.16f          // squat hop height
        private const val JUMP_LOW = 0.34f     // real jump, short flight
        private const val JUMP_HIGH = 0.58f    // real jump, long flight (max on screen)
        private const val FLIGHT_SHORT = 0.25f // s of free fall, measured on recordings
        private const val FLIGHT_LONG = 0.52f
        private const val HURDLE_H = 0.24f
        private const val HURDLE_W = 0.05f
        private const val PLAYER_X = 0.22f     // fraction of the width
        private const val COUNTDOWN = 3        // squats announced before a hurdle
        private const val PASS_SPEED = 1.0f    // hurdle speed while jumped over
        private const val PERFECT_WINDOW = 1.5f
        private const val TURN_WINDOW = 2.5f   // s between jump and turn signal
        // Comparing jumps: recorded flights last 0.30–0.62 s up to the landing;
        // shorter or longer ones are measuring errors and are left out.
        private const val COMPARE_MIN = 0.28f
        private const val COMPARE_MAX = 0.8f
        private const val COMPARE_STEP = 5     // percent, finer would be false precision
        private const val COMPARE_SECONDS = 2.5f
    }

    private var py = BALL_R
    private var vy = 0f
    /** Last time the training screen reported the user in the air. */
    private var lastJumpSignal = -10f
    private var lastTurnAt = -10f
    private var spinUntil = 0f
    private var spinDir = 1f
    private val stars = ArrayList<Star>()
    private var hurdle: Hurdle? = null
    private var hurdlesDone = 0
    private var squatsUntilHurdle = 0
    /** Where the hurdle is heading: one step closer with every squat. */
    private var hurdleTarget = 0f
    private var nextArcIn = 0f
    private var pendingTurnBonusUntil = -1f
    private var messageRes = 0
    private var messageUntil = 0f
    /** Flight time of the last jump that could be compared, 0 = none yet. */
    private var lastFlight = 0f
    private var compareText = ""
    private var comparePercent = 0
    private var compareUntil = 0f

    private val sky = Paint()
    private val ground = Paint().apply { color = Color.rgb(46, 125, 50) }
    private val ball = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(240, 255, 105) }
    private val eye = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val star = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 196, 0) }
    private val hurdlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(230, 90, 60) }
    private val turnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(170, 110, 240) }
    private val hurdleHit = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(120, 60, 50) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER
        setShadowLayer(6f, 0f, 0f, Color.BLACK)
    }
    private val higherText = Paint(text).apply { color = Color.rgb(150, 240, 130) }

    override fun reset() {
        py = BALL_R
        vy = 0f
        lastJumpSignal = -10f
        lastTurnAt = -10f
        spinUntil = 0f
        stars.clear()
        hurdle = null
        hurdlesDone = 0
        squatsUntilHurdle = squatsBetweenHurdles()
        nextArcIn = 0.6f
        pendingTurnBonusUntil = -1f
        messageUntil = 0f
        lastFlight = 0f
        compareUntil = 0f
    }

    /** Squats from one hurdle to the next: 8 at stage 1 down to 4. */
    private fun squatsBetweenHurdles() = (9 - stage).coerceAtLeast(4)

    private fun launch(height: Float) {
        if (height > 0f) vy = maxOf(vy, sqrt(2f * GRAVITY * height))
    }

    private fun aspect() = if (height > 0) width.toFloat() / height else 0.5f
    private fun playerX() = aspect() * PLAYER_X
    private fun waitX() = playerX() + BALL_R + 0.04f
    private fun spawnX() = aspect() + 0.1f

    override fun onRep(strength: Float) {
        // The landing of a real jump is also counted as a rep: no hop, no countdown.
        if (time - lastJumpSignal < 0.8f) return
        if (py <= BALL_R + 0.01f) launch(HOP * (0.85f + 0.3f * strength))

        val h = hurdle
        if (h == null) {
            squatsUntilHurdle -= 1
            if (squatsUntilHurdle <= COUNTDOWN) {
                // Countdown starts: the hurdle comes in from the right.
                hurdle = Hurdle(spawnX(), turn = (hurdlesDone + 1) % 3 == 0)
                squatsUntilHurdle = COUNTDOWN
                hurdleTarget = targetFor(COUNTDOWN)
                soundTick(false)
            }
        } else if (!h.passing && squatsUntilHurdle > 0) {
            squatsUntilHurdle -= 1
            hurdleTarget = targetFor(squatsUntilHurdle)
            soundTick(squatsUntilHurdle == 0)
        }
    }

    /** Hurdle position for a countdown value: 0 = waiting in front of the ball. */
    private fun targetFor(left: Int): Float {
        val step = (spawnX() - waitX()) / (COUNTDOWN + 1)
        return waitX() + left * step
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
            // A hurdle that is close (last squat of the countdown or waiting) is
            // carried under the ball now.
            hurdle?.let { if (!it.passing && squatsUntilHurdle <= 1) it.passing = true }
        } else if (vy > 0f && apex > py) {
            vy = maxOf(vy, sqrt(2f * GRAVITY * (apex - py)))
        }
        lastJumpSignal = time
    }

    /** Compares the height with the last jump: it grows with the square of the flight time. */
    override fun onLanded(flightSeconds: Float) {
        if (flightSeconds < COMPARE_MIN || flightSeconds > COMPARE_MAX) return
        val before = lastFlight
        lastFlight = flightSeconds
        if (before == 0f) return
        val ratio = flightSeconds / before
        val percent = ((ratio * ratio - 1f) * 100f / COMPARE_STEP).roundToInt() * COMPARE_STEP
        comparePercent = percent
        compareText = when {
            percent > 0 -> context.getString(R.string.game_jump_higher, percent)
            percent < 0 -> context.getString(R.string.game_jump_lower, -percent)
            else -> context.getString(R.string.game_jump_same)
        }
        compareUntil = time + COMPARE_SECONDS
    }

    override fun onTurn(degrees: Float) {
        lastTurnAt = time
        spinUntil = time + 0.6f
        spinDir = if (degrees > 0f) -1f else 1f
        if (time < pendingTurnBonusUntil) {
            pendingTurnBonusUntil = -1f
            turnBonus()
        }
    }

    private fun turnBonus() {
        score += 5 * pointsFactor
        flash(0.4f)
        soundGreat()
        message(R.string.game_turn_bonus)
    }

    private fun message(res: Int) {
        messageRes = res
        messageUntil = time + 1.5f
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
        stars.removeAll { it.x < -0.1f }

        // Low arcs at hop height, one per squat at the user's own tempo; none
        // while a hurdle is coming, so the jump has the stage.
        nextArcIn -= dt * speedFactor
        if (hurdle == null && nextArcIn <= 0f) {
            val sx = aspect + 0.1f
            for (i in -1..1) stars.add(Star(sx + i * 0.06f, BALL_R + HOP * 0.75f - 0.02f * i * i))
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

        hurdle?.let { updateHurdle(it, dt, px) }
    }

    private fun updateHurdle(hd: Hurdle, dt: Float, px: Float) {
        if (hd.passing) {
            // Only moves while the ball is above it, so a real jump always clears it.
            val overlapX = px + BALL_R > hd.x && px - BALL_R < hd.x + HURDLE_W
            val above = py - BALL_R > HURDLE_H
            if (above || !overlapX || hd.hit) {
                hd.x -= PASS_SPEED * dt
            } else if (vy <= 0f && !hd.hit) {
                // Came down on it (jump too short): knocked over.
                hd.hit = true
                score = maxOf(0, score - 3)
                soundBad()
            }
            if (!hd.done && hd.x + HURDLE_W < px - BALL_R) {
                hd.done = true
                if (!hd.hit) cleared(hd)
            }
            if (hd.x < -0.15f) finishHurdle()
            return
        }
        // Approach: ease towards the countdown target, then wait.
        hd.x += (hurdleTarget - hd.x) * (dt / (0.35f + dt))
        if (squatsUntilHurdle == 0 && hd.waitingSince < 0f) hd.waitingSince = time
    }

    private fun cleared(hd: Hurdle) {
        var points = 2
        val perfect = hd.waitingSince >= 0f && lastJumpSignal - hd.waitingSince <= PERFECT_WINDOW
        if (perfect) points += 1
        score += points * pointsFactor
        flash(0.3f)
        soundGreat()
        message(if (perfect) R.string.game_perfect else 0)
        if (hd.turn) {
            if (time - lastTurnAt < TURN_WINDOW) turnBonus()
            else pendingTurnBonusUntil = time + TURN_WINDOW
        }
    }

    private fun finishHurdle() {
        hurdle = null
        hurdlesDone += 1
        squatsUntilHurdle = squatsBetweenHurdles()
        nextArcIn = 0.8f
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

        hurdle?.let { hd ->
            val paint = when {
                hd.hit -> hurdleHit
                hd.turn -> turnPaint
                else -> hurdlePaint
            }
            canvas.drawRect(sx(hd.x), sy(HURDLE_H), sx(hd.x + HURDLE_W), groundY, paint)
            text.textSize = h * 0.07f
            val cx = sx(hd.x + HURDLE_W / 2)
            if (hd.turn) canvas.drawText("↻", cx, sy(HURDLE_H) - h * 0.10f, text)
            if (!hd.passing) {
                // Countdown above the hurdle, then the call to jump.
                val label = if (squatsUntilHurdle > 0) squatsUntilHurdle.toString()
                else "⇧ " + context.getString(
                    if (hd.turn) R.string.game_turn_jump_hint else R.string.game_jump_hint
                )
                text.textSize = h * (if (squatsUntilHurdle > 0) 0.09f else 0.06f)
                val lx = if (squatsUntilHurdle > 0) cx else w * 0.6f
                canvas.drawText(label, lx, sy(HURDLE_H) - h * 0.03f, text)
            }
        }
        for (s in stars) {
            if (!s.taken) canvas.drawCircle(sx(s.x), sy(s.y), STAR_R * h, star)
        }
        val px = sx(aspect * PLAYER_X)
        val r = BALL_R * h * (if (flashing) 1.15f else 1f)
        canvas.drawCircle(px, sy(py), r, ball)
        // The eye circles round during a turn jump.
        val spin = ((spinUntil - time) / 0.6f).coerceIn(0f, 1f)
        val a = (-0.6f + spinDir * spin * 6.283f)
        canvas.drawCircle(px + r * 0.42f * cos(a), sy(py) + r * 0.42f * sin(a), r * 0.15f, eye)

        if (time < compareUntil) {
            val paint = if (comparePercent > 0) higherText else text
            paint.textSize = h * 0.055f
            canvas.drawText(compareText, w / 2f, h * 0.295f, paint)
            text.textSize = h * 0.025f
            val than = if (comparePercent == 0) R.string.game_jump_as_last else R.string.game_jump_than_last
            canvas.drawText(context.getString(than), w / 2f, h * 0.325f, text)
        }
        if (time < messageUntil && messageRes != 0) {
            text.textSize = h * 0.07f
            canvas.drawText(context.getString(messageRes), w / 2f, h * 0.38f, text)
        }
    }
}
