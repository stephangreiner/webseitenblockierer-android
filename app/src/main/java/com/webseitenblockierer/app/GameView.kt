package com.webseitenblockierer.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/**
 * Base of the training games ("Ansicht: Spiel"): runs the frame loop, keeps
 * score and record and draws them at the top. Each exercise has its own game:
 * [JumpGame] (squats, pull-ups), [FlyGame] (back extensions), [SnakeGame]
 * (push-ups). The training screen feeds the inputs it has:
 * reps ([onRep]), real jumps ([onJump]), tilt ([setLevel]) and taps ([onTap]).
 */
abstract class GameView(context: Context) : View(context) {

    var score = 0
        protected set
    private var record = 0
    private var running = false
    private var lastNanos = 0L
    /** Seconds since start, for effects. */
    protected var time = 0f
        private set
    protected var flashUntil = 0f
    // Steering ("Lenkrad", sideways tilt): -1 = brake .. +1 = turbo.
    private var steerTarget = 0f
    protected var steer = 0f
        private set

    /** World speed: 0.5× when braking fully, 1.7× at full turbo. */
    protected val speedFactor: Float
        get() = 1f + (if (steer > 0f) 0.7f else 0.5f) * steer

    /** Turbo doubles the points. */
    protected val pointsFactor: Int get() = if (steer > 0.5f) 2 else 1

    /** Typical time between reps, adapted while playing. */
    protected var repInterval = 1.2f
        private set

    private val scoreText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER
        setShadowLayer(6f, 0f, 0f, Color.BLACK)
    }

    fun start(record: Int) {
        this.record = record
        score = 0
        time = 0f
        flashUntil = 0f
        repInterval = 1.2f
        steer = 0f
        steerTarget = 0f
        running = true
        lastNanos = 0L
        reset()
        postInvalidateOnAnimation()
    }

    fun stop() {
        running = false
    }

    /** Time between the last two reps; pauses (> 3 s) are ignored. */
    fun onRepInterval(seconds: Float) {
        if (seconds <= 0f || seconds > 3f) return
        repInterval += (seconds - repInterval) * 0.3f
    }

    /** A counted rep; [strength] 0..1 from the size of the movement. */
    open fun onRep(strength: Float) {}

    /** A real jump (squats): [flightSeconds] in the air. */
    open fun onJump(flightSeconds: Float) {}

    /** Continuous control 0 (bottom) .. 1 (top), e.g. the tilt. */
    open fun setLevel(level: Float) {}

    /** Sideways tilt, -1 (left: brake) .. +1 (right: turbo); 0 = straight. */
    fun setSteer(value: Float) {
        steerTarget = value.coerceIn(-1f, 1f)
    }

    /** A tap at view coordinates. */
    open fun onTap(x: Float, y: Float) {}

    protected abstract fun reset()
    protected abstract fun update(dt: Float, w: Float, h: Float)
    protected abstract fun drawGame(canvas: Canvas, w: Float, h: Float)

    /** Short highlight, e.g. after collecting something. */
    protected fun flash(seconds: Float = 0.15f) {
        flashUntil = time + seconds
    }

    protected val flashing: Boolean get() = time < flashUntil

    override fun onDetachedFromWindow() {
        running = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (running) {
            val now = System.nanoTime()
            val dt = if (lastNanos == 0L) 0f else ((now - lastNanos) / 1e9f).coerceAtMost(0.05f)
            lastNanos = now
            time += dt
            steer += (steerTarget - steer) * (dt / (0.25f + dt))
            update(dt, w, h)
        }
        drawGame(canvas, w, h)

        // Score below the rep count at the top.
        val unit = minOf(w, h)
        scoreText.textSize = unit * 0.07f
        canvas.drawText("★ $score", w / 2f, h * 0.17f, scoreText)
        scoreText.textSize = unit * 0.04f
        canvas.drawText(
            context.getString(R.string.game_record, maxOf(record, score)),
            w / 2f, h * 0.17f + unit * 0.06f, scoreText
        )
        if (steer > 0.5f || steer < -0.5f) {
            canvas.drawText(
                context.getString(if (steer > 0f) R.string.game_turbo else R.string.game_brake),
                w / 2f, h * 0.17f + unit * 0.11f, scoreText
            )
        }

        if (running) postInvalidateOnAnimation()
    }
}
