package com.webseitenblockierer.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader

/**
 * Pull-ups: "Tonleiter-Gipfel" – mainly by ear, because the screen is not in
 * view while hanging on the bar. Every pull-up climbs one step and plays the
 * next note of a rising major scale; the 8th step is the summit: a chord, and
 * the next mountain starts a whole tone higher.
 *  - A rep at the usual tempo ("im Takt", ±25 %) gets a second, higher note on
 *    top and a bonus point – so a steady rhythm sounds fuller.
 *  - Summit: +3 points.
 * The screen shows the mountain and the climber for a glance between sets.
 */
class ClimbGame(context: Context) : GameView(context) {

    companion object {
        private val SCALE = intArrayOf(0, 2, 4, 5, 7, 9, 11, 12)
        private const val BASE = 60          // C4
        private const val MAX_KEY = 10       // highest start: up to A#4
        private const val STEPS = 8
    }

    override val ownsRepSound: Boolean = true

    private var step = 0          // 0..STEPS on the current mountain
    private var key = 0           // semitones above C4
    private var summits = 0
    private var shownStep = 0f

    private val sky = Paint()
    private val mountain = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(90, 110, 140) }
    private val stair = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(166, 255, 142) }
    private val stairDone = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 196, 0) }
    private val climber = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(240, 255, 105) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER
        setShadowLayer(6f, 0f, 0f, Color.BLACK)
    }

    override fun reset() {
        step = 0
        key = 0
        summits = 0
        shownStep = 0f
    }

    override fun onRep(strength: Float) {
        step += 1
        val note = BASE + key + SCALE[step - 1]
        score += 1
        if (steadyRep) {
            // In rhythm: the note with its fifth on top, plus a bonus.
            score += 1
            soundNote(note, 0.45f)
            postDelayed({ soundNote(note + 7, 0.35f) }, 70)
        } else {
            soundNote(note, 0.45f)
        }
        flash(0.2f)
        if (step >= STEPS) {
            // Summit: chord, bonus, next mountain a whole tone higher.
            score += 3
            summits += 1
            val root = BASE + key + 12
            postDelayed({
                soundNote(root, 0.8f)
                soundNote(root + 4, 0.8f)
                soundNote(root + 7, 0.8f)
            }, 250)
            step = 0
            key = (key + 2) % (MAX_KEY + 2)
            shownStep = 0f
        }
    }

    override fun update(dt: Float, w: Float, h: Float) {
        shownStep += (step - shownStep) * (dt / (0.15f + dt))
    }

    override fun drawGame(canvas: Canvas, w: Float, h: Float) {
        sky.shader = LinearGradient(0f, 0f, 0f, h,
            Color.rgb(20, 25, 60), Color.rgb(70, 60, 120), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, sky)

        // A staircase from bottom left to top right: one step per pull-up.
        val left = w * 0.12f
        val right = w * 0.88f
        val bottom = h * 0.92f
        val top = h * 0.30f
        val sw = (right - left) / STEPS
        val sh = (bottom - top) / STEPS
        val path = android.graphics.Path().apply {
            moveTo(left - sw, bottom)
            lineTo(right - sw / 2, top - sh)
            lineTo(right + sw, bottom)
            close()
        }
        canvas.drawPath(path, mountain)
        for (i in 0 until STEPS) {
            val x0 = left + i * sw
            val y0 = bottom - (i + 1) * sh
            canvas.drawRect(x0, y0, x0 + sw * 0.92f, y0 + sh * 0.35f, if (i < step) stairDone else stair)
        }

        // Climber on the current step.
        val cx = left + (shownStep - 0.5f).coerceAtLeast(0f) * sw + sw * 0.46f
        val cy = bottom - shownStep * sh - sw * 0.25f
        val r = minOf(sw, sh) * 0.35f * (if (flashing) 1.2f else 1f)
        canvas.drawCircle(cx, cy, r, climber)

        if (summits > 0) {
            text.textSize = minOf(w, h) * 0.05f
            canvas.drawText(context.getString(R.string.game_summits, summits), w / 2f, h * 0.27f, text)
        }
    }
}
