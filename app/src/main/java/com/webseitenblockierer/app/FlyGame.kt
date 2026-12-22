package com.webseitenblockierer.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader

/**
 * Back extensions: "Tore". A glider flies to the right; the forward/back tilt of
 * the phone sets its height directly ([setLevel]). Gates come alternately high
 * and low at the user's own rep tempo, so every lift and every lowering flies
 * through one gate. Flying through: points, a streak raises the points per gate
 * (up to ×5). Touching a gate ends the streak, nothing more.
 *
 * The recordings show the tilt swinging once per rep (~0.7–0.9 s), so one gate
 * comes every half rep.
 */
class FlyGame(context: Context) : GameView(context) {

    private class Gate(
        var x: Float, val center: Float, val gap: Float,
        var done: Boolean = false, var hit: Boolean = false
    )

    /** The gap narrows with the stages: 0.36 .. 0.28 of the fly zone. */
    private fun gapNow() = GAP - 0.02f * (stage - 1)

    companion object {
        private const val TOP = 0.26f      // fly zone below the score
        private const val BOTTOM = 0.94f
        private const val GAP = 0.36f      // fraction of the fly zone
        private const val GATE_W = 0.045f  // view heights
        private const val SPEED = 0.45f
        private const val EASE = 0.10f     // s, how quickly the glider follows the tilt
        private const val PLAYER_X = 0.25f
        private const val RADIUS = 0.035f
    }

    private var level = 0.5f
    private var target = 0.5f
    private var streak = 0
    private var nextGateIn = 0f
    private var nextHigh = true
    private val gates = ArrayList<Gate>()

    private val sky = Paint()
    private val wall = Paint().apply { color = Color.rgb(90, 200, 150) }
    private val wallHit = Paint().apply { color = Color.rgb(200, 80, 80) }
    private val glider = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(179, 255, 250) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.LEFT
        setShadowLayer(6f, 0f, 0f, Color.BLACK)
    }
    private val path = Path()
    private var hitUntil = 0f

    override fun reset() {
        level = 0.5f
        target = 0.5f
        streak = 0
        gates.clear()
        nextGateIn = 1.5f
        nextHigh = true
        hitUntil = 0f
    }

    override fun setLevel(level: Float) {
        target = level.coerceIn(0f, 1f)
    }

    /** Height in view heights of a fly-zone level (0 = bottom, 1 = top). */
    private fun yOf(l: Float) = BOTTOM - (BOTTOM - TOP) * l

    override fun update(dt: Float, w: Float, h: Float) {
        val aspect = w / h
        level += (target - level) * (dt / (EASE + dt))

        gates.forEach { it.x -= SPEED * speedFactor * difficulty * dt }
        gates.removeAll { it.x < -0.1f }
        nextGateIn -= dt * speedFactor
        if (nextGateIn <= 0f) {
            val center = if (nextHigh) 0.78f else 0.22f
            gates.add(Gate(aspect + 0.05f, center, gap = gapNow()))
            nextHigh = !nextHigh
            nextGateIn = (repInterval / 2f).coerceIn(0.45f, 1.5f)
        }

        val px = aspect * PLAYER_X
        for (g in gates) {
            if (g.done) continue
            if (g.x <= px + RADIUS && g.x + GATE_W >= px - RADIUS) {
                // Inside the gate's column: check the gap.
                if (kotlin.math.abs(level - g.center) > g.gap / 2f) {
                    g.done = true
                    g.hit = true
                    streak = 0
                    hitUntil = time + 0.3f
                    soundBad()
                }
            } else if (g.x + GATE_W < px - RADIUS) {
                g.done = true
                streak += 1
                score += minOf(1 + streak / 5, 5) * pointsFactor
                flash()
                if (streak % 5 == 0) soundGreat() else soundGood()
            }
        }
    }

    override fun drawGame(canvas: Canvas, w: Float, h: Float) {
        sky.shader = LinearGradient(0f, 0f, 0f, h,
            Color.rgb(15, 25, 55), Color.rgb(50, 70, 130), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, sky)

        for (g in gates) {
            val left = g.x * h
            val right = (g.x + GATE_W) * h
            val gapTop = yOf(g.center + g.gap / 2f) * h
            val gapBottom = yOf(g.center - g.gap / 2f) * h
            val paint = if (g.hit) wallHit else wall
            canvas.drawRect(left, TOP * h, right, gapTop, paint)
            canvas.drawRect(left, gapBottom, right, BOTTOM * h, paint)
        }

        // Glider: a simple paper-plane triangle.
        val px = (w / h) * PLAYER_X * h
        val py = yOf(level) * h
        val s = RADIUS * h * (if (flashing) 1.2f else 1f)
        path.reset()
        path.moveTo(px + s * 1.4f, py)
        path.lineTo(px - s, py - s * 0.8f)
        path.lineTo(px - s * 0.5f, py)
        path.lineTo(px - s, py + s * 0.8f)
        path.close()
        canvas.drawPath(path, if (time < hitUntil) wallHit else glider)

        if (streak >= 2) {
            text.textSize = h * 0.045f
            canvas.drawText(
                context.getString(R.string.game_streak, streak, minOf(1 + streak / 5, 5)),
                h * 0.03f, h * 0.24f, text
            )
        }
    }
}
