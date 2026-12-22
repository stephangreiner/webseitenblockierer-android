package com.webseitenblockierer.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * "Spiel" view of the training: a ball runs to the right and collects stars.
 *
 *  - [Mode.JUMP] (squats, push-ups, pull-ups): every rep is a jump, a stronger
 *    movement jumps higher ([jump]).
 *  - [Mode.FLY] (back extensions): the tilt of the phone sets the height
 *    directly ([setFlyLevel]).
 *
 * First version: no obstacles and no game over, only stars to collect. Sizes
 * and speeds are relative to the view height, so it works in portrait and
 * landscape. Values are meant to be tuned with the movement recordings.
 */
class GameView(context: Context) : View(context) {

    enum class Mode { JUMP, FLY }

    private class Star(var x: Float, val height: Float, var taken: Boolean = false)

    var mode = Mode.JUMP
        private set
    var score = 0
        private set
    private var record = 0

    private var running = false
    private var lastNanos = 0L
    private var time = 0f

    // Player: height of the ball's centre above the ground, in units of the view height.
    private var py = 0f
    private var vy = 0f
    private var flyTarget = 0.4f

    private val stars = ArrayList<Star>()
    private var nextStarIn = 0f
    private var flyPathPhase = 0f
    private var flashUntil = 0f
    /** Typical time between reps; star arcs come at this rhythm. */
    private var repInterval = 1.2f

    private val bg = Paint()
    private val ground = Paint().apply { color = Color.rgb(46, 125, 50) }
    private val ball = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(240, 255, 105) }
    private val eye = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val star = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 196, 0) }
    private val starRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 236, 140); style = Paint.Style.STROKE
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER
        setShadowLayer(6f, 0f, 0f, Color.BLACK)
    }

    companion object {
        private const val GROUND = 0.18f     // ground height (fraction of view height)
        private const val BALL_R = 0.05f
        private const val STAR_R = 0.035f
        private const val SPEED = 0.42f      // world speed in view heights per second
        private const val GRAVITY = 2.4f     // view heights per s²
        private const val JUMP_MIN = 0.22f   // jump height at strength 0
        private const val JUMP_EXTRA = 0.30f // added at strength 1
        private const val FLY_MIN = 0.08f
        private const val FLY_MAX = 0.70f
        private const val FLY_EASE = 0.12f   // s, how quickly the ball follows the tilt
    }

    fun start(mode: Mode, record: Int) {
        this.mode = mode
        this.record = record
        score = 0
        time = 0f
        py = if (mode == Mode.FLY) 0.4f else BALL_R
        vy = 0f
        flyTarget = 0.4f
        stars.clear()
        nextStarIn = 0.5f
        flyPathPhase = Random.nextFloat() * 6f
        repInterval = 1.2f
        running = true
        lastNanos = 0L
        postInvalidateOnAnimation()
    }

    fun stop() {
        running = false
    }

    /** Jump mode: one rep. [strength] 0..1 makes the jump higher. */
    fun jump(strength: Float) {
        if (mode != Mode.JUMP) return
        val height = JUMP_MIN + JUMP_EXTRA * strength.coerceIn(0f, 1f)
        val v0 = sqrt(2f * GRAVITY * height)
        // A new rep while still in the air boosts the ball again.
        vy = maxOf(vy, v0)
    }

    /** Time between the last two reps; pauses (> 3 s) are ignored. */
    fun onRepInterval(seconds: Float) {
        if (seconds <= 0f || seconds > 3f) return
        repInterval += (seconds - repInterval) * 0.3f
    }

    /** Fly mode: 0 = lowest, 1 = highest position. */
    fun setFlyLevel(level: Float) {
        flyTarget = FLY_MIN + (FLY_MAX - FLY_MIN) * level.coerceIn(0f, 1f)
    }

    override fun onDetachedFromWindow() {
        running = false
        super.onDetachedFromWindow()
    }

    private fun update(dt: Float, aspect: Float) {
        time += dt
        when (mode) {
            Mode.JUMP -> {
                vy -= GRAVITY * dt
                py += vy * dt
                if (py <= BALL_R) {
                    py = BALL_R
                    vy = 0f
                }
            }
            Mode.FLY -> py += (flyTarget - py) * (dt / (FLY_EASE + dt))
        }

        // Move stars to the left (x in view heights), spawn new ones at the right edge.
        val dx = SPEED * dt
        stars.forEach { it.x -= dx }
        stars.removeAll { it.x < -STAR_R }
        nextStarIn -= dt
        if (nextStarIn <= 0f) spawn(aspect)

        // Collect.
        val playerX = aspect * 0.3f
        for (s in stars) {
            if (!s.taken && hypot(s.x - playerX, s.height - py) < BALL_R + STAR_R) {
                s.taken = true
                score += 1
                flashUntil = time + 0.15f
            }
        }
    }

    private fun spawn(aspect: Float) {
        val x = aspect + STAR_R
        when (mode) {
            Mode.JUMP -> {
                // An arc of stars at jump height, sometimes a row on the ground.
                if (Random.nextFloat() < 0.25f) {
                    repeat(3) { stars.add(Star(x + it * 0.09f, BALL_R)) }
                } else {
                    val top = BALL_R + JUMP_MIN * 0.6f + Random.nextFloat() * JUMP_EXTRA * 0.9f
                    for (i in -2..2) {
                        val drop = 0.035f * i * i
                        stars.add(Star(x + (i + 2) * 0.08f, top - drop))
                    }
                }
                // One arc per rep at the user's own tempo (recorded: ~1 s per squat).
                nextStarIn = repInterval.coerceIn(0.8f, 2.5f) * (0.9f + Random.nextFloat() * 0.3f)
            }
            Mode.FLY -> {
                // A smooth wavy path between the lowest and highest position.
                flyPathPhase += 0.55f
                val level = 0.5f + 0.45f * sin(flyPathPhase) * (0.6f + 0.4f * sin(flyPathPhase * 0.37f))
                stars.add(Star(x, FLY_MIN + (FLY_MAX - FLY_MIN) * level))
                nextStarIn = 0.35f
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val aspect = w / h

        if (running) {
            val now = System.nanoTime()
            val dt = if (lastNanos == 0L) 0f else ((now - lastNanos) / 1e9f).coerceAtMost(0.05f)
            lastNanos = now
            update(dt, aspect)
        }

        // Scene: everything is measured in view heights; y is height above ground.
        val groundY = h * (1f - GROUND)
        fun sx(x: Float) = x * h
        fun sy(level: Float) = groundY - level * h

        bg.shader = LinearGradient(0f, 0f, 0f, groundY,
            Color.rgb(20, 30, 70), Color.rgb(60, 90, 160), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, groundY, bg)
        canvas.drawRect(0f, groundY, w, h, ground)

        starRing.strokeWidth = h * 0.006f
        for (s in stars) {
            if (s.taken) continue
            canvas.drawCircle(sx(s.x), sy(s.height), STAR_R * h, star)
            canvas.drawCircle(sx(s.x), sy(s.height), STAR_R * h * 0.6f, starRing)
        }

        val px = sx(aspect * 0.3f)
        val pyPx = sy(py)
        val r = BALL_R * h * (if (time < flashUntil) 1.15f else 1f)
        canvas.drawCircle(px, pyPx, r, ball)
        canvas.drawCircle(px + r * 0.35f, pyPx - r * 0.25f, r * 0.15f, eye)

        // Score, below the rep count at the top.
        text.textSize = h * 0.05f
        canvas.drawText("★ $score", w / 2f, h * 0.2f, text)
        text.textSize = h * 0.03f
        canvas.drawText(
            context.getString(R.string.game_record, maxOf(record, score)),
            w / 2f, h * 0.2f + h * 0.045f, text
        )

        if (running) postInvalidateOnAnimation()
    }
}
