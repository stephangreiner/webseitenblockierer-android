package com.webseitenblockierer.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/**
 * Base of the training games ("Ansicht: Spiel"): runs the frame loop, keeps
 * score and record and draws them at the top. Each exercise has its own game:
 * [JumpGame] (squats), [FlyGame] (back extensions), [GlowGame] (push-ups),
 * [ClimbGame] (pull-ups, mainly by ear). Difficulty rises in stages. The
 * training screen feeds the inputs it has: reps ([onRep]), real jumps ([onJump]), turns ([onTurn]), the steering wheel ([setWheel])
 * and taps ([onTap]).
 */
abstract class GameView(context: Context) : View(context) {

    companion object {
        const val STAGE_SECONDS = 30f
        const val MAX_STAGE = 5
        /** G4 A4 C5 D5 E5 and back. */
        private val GOOD_NOTES = intArrayOf(67, 69, 72, 74, 76, 74, 72, 69)
    }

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
    /** The last rep came at the usual tempo (within ±25 %). */
    protected var steadyRep = false
        private set
    private var intervals = 0

    /**
     * Difficulty rises every [STAGE_SECONDS]: stage 1..[MAX_STAGE]. Games use
     * [difficulty] (1.0 .. 1.6) for speed, density or narrower gaps.
     */
    protected var stage = 1
        private set
    protected val difficulty: Float get() = 1f + 0.15f * (stage - 1)
    private var stageShownUntil = 0f

    /** Game sounds: short synth notes, independent of the rep sound setting. */
    private val sfx = SynthPlayer()

    /** True if the game plays its own note per rep (the rep sound is then skipped). */
    open val ownsRepSound: Boolean = false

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
        steadyRep = false
        intervals = 0
        stage = 1
        stageShownUntil = 0f
        running = true
        lastNanos = 0L
        goodStep = 0
        lastGoodAt = -10f
        reset()
        postInvalidateOnAnimation()
    }

    fun stop() {
        running = false
    }

    /** Time between the last two reps; pauses (> 3 s) are ignored. */
    fun onRepInterval(seconds: Float) {
        steadyRep = false
        if (seconds <= 0f || seconds > 3f) return
        steadyRep = intervals >= 2 && kotlin.math.abs(seconds - repInterval) < repInterval * 0.25f
        intervals++
        repInterval += (seconds - repInterval) * 0.3f
    }

    // --- Sounds -----------------------------------------------------------

    // Success sounds are warm and in the middle register; the miss sound is a
    // short, quiet wooden knock – it should not sound nicer than a success.

    private var goodStep = 0
    private var lastGoodAt = -10f

    /**
     * Collected something: a soft, round note. Several in a row walk up and down
     * a pentatonic scale instead of repeating the same note.
     */
    protected fun soundGood() {
        goodStep = if (time - lastGoodAt > 2.5f) 0 else (goodStep + 1) % GOOD_NOTES.size
        lastGoodAt = time
        sfx.playMidi(GOOD_NOTES[goodStep], 0.4f, 0.75f)
    }

    /** Something bigger (hurdle cleared, streak): a soft rising chord. */
    protected fun soundGreat(delay: Float = 0f) {
        sfx.playMidi(72, 0.6f, 0.75f, delay)                        // C5
        sfx.playMidi(76, 0.6f, 0.75f, delay + 0.09f)                // E5
        sfx.playMidi(79, 0.9f, 0.75f, delay + 0.18f)                // G5
    }

    /** Missed / hit an obstacle. */
    protected fun soundBad() = sfx.playKnock()

    /** A note of the game's own melody, after [delay] seconds. */
    protected fun soundNote(midi: Int, seconds: Float = 0.4f, delay: Float = 0f) =
        sfx.playMidi(midi, seconds, 0.9f, delay)

    /** A soft count-down tick (e.g. "3, 2, 1" before a hurdle). */
    protected fun soundTick(last: Boolean) =
        sfx.playMidi(if (last) 79 else 67, if (last) 0.3f else 0.15f, 0.65f)

    /** New stage: a short, soft rising arpeggio. */
    private fun soundStage() {
        intArrayOf(67, 72, 76, 79).forEachIndexed { i, midi ->
            sfx.playMidi(midi, if (i == 3) 0.8f else 0.4f, 0.6f, i * 0.14f)
        }
    }

    /** A counted rep; [strength] 0..1 from the size of the movement. */
    open fun onRep(strength: Float) {}

    /** A real jump (squats): [flightSeconds] in the air. */
    open fun onJump(flightSeconds: Float) {}

    /** Landed after a jump reported by [onJump]: [flightSeconds] is the whole flight. */
    open fun onLanded(flightSeconds: Float) {}

    /** Steering wheel (back extensions), -1 = full left .. +1 = full right. */
    open fun setWheel(value: Float) {}

    /** The phone is held ready to play (back extensions); until then the game waits. */
    open fun setReady(ready: Boolean) {}

    /** Sideways tilt, -1 (left: brake) .. +1 (right: turbo); 0 = straight. */
    fun setSteer(value: Float) {
        steerTarget = value.coerceIn(-1f, 1f)
    }

    /** A tap at view coordinates. */
    open fun onTap(x: Float, y: Float) {}

    /** A new difficulty stage started. */
    protected open fun onStage(stage: Int) {}

    /** A turn about the vertical (squats: turn jump); + = counter-clockwise. */
    open fun onTurn(degrees: Float) {}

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
            val newStage = minOf(MAX_STAGE, 1 + (time / STAGE_SECONDS).toInt())
            if (newStage != stage) {
                stage = newStage
                stageShownUntil = time + 2f
                onStage(stage)
                soundStage()
            }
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
        if (time < stageShownUntil) {
            scoreText.textSize = unit * 0.09f
            canvas.drawText(context.getString(R.string.game_stage, stage), w / 2f, h * 0.5f, scoreText)
            scoreText.textSize = unit * 0.04f
        }
        if (steer > 0.5f || steer < -0.5f) {
            canvas.drawText(
                context.getString(if (steer > 0f) R.string.game_turbo else R.string.game_brake),
                w / 2f, h * 0.17f + unit * 0.11f, scoreText
            )
        }

        if (running) postInvalidateOnAnimation()
    }
}
