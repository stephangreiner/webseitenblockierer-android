package com.webseitenblockierer.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Push-ups: "Glühwürmchen". A calm night scene; one firefly at a time sits
 * somewhere on the screen and glows up slowly, then fades again. A nose tap on
 * it while it glows catches it – it flies into the jar at the bottom and the
 * next one appears elsewhere, dark at first.
 *
 * It is about timing, not speed: a new firefly can be caught after ~1.3 s at
 * the earliest,
 * and a tap while it is dark startles it (it starts its glow again), so fast,
 * sloppy push-ups do not help. Every catch in a row plays the next note of a
 * pentatonic scale. With the stages the glow gets shorter and the target smaller.
 *
 * Positions are in pixels.
 */
class GlowGame(context: Context) : GameView(context) {

    companion object {
        private const val FIELD_TOP = 0.24f
        private const val FIELD_BOTTOM = 0.80f
        private const val PERIOD = 2.6f       // s, one glow cycle
        private const val FIRST_GLOW = 1.8f   // s until a new firefly glows brightest
        private val PENTA = intArrayOf(0, 2, 4, 7, 9)
    }

    private class Spark(var x: Float, var y: Float, val tx: Float, val ty: Float, var t: Float = 0f)

    private var fx = Float.NaN
    private var fy = 0f
    /** Game time at which the current firefly's glow cycle started (dark). */
    private var cycleStart = 0f
    private var streak = 0
    private var caught = 0
    private var tapX = Float.NaN
    private var tapY = 0f
    private var tapAt = -10f
    private var startledAt = -10f
    private val sparks = ArrayList<Spark>()
    private val starsX = FloatArray(40) { Random.nextFloat() }
    private val starsY = FloatArray(40) { Random.nextFloat() * FIELD_TOP * 2.5f }

    private val sky = Paint()
    private val water = Paint()
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(60, 70, 40) }
    private val jarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(140, 200, 230, 255); style = Paint.Style.STROKE
    }
    private val jarLight = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.LEFT
        setShadowLayer(6f, 0f, 0f, Color.BLACK)
    }

    override fun reset() {
        fx = Float.NaN
        streak = 0
        caught = 0
        sparks.clear()
        tapX = Float.NaN
        startledAt = -10f
    }

    /** Fraction of the cycle that counts as glowing: 0.42 .. 0.26. */
    private fun windowNow() = 0.42f - 0.04f * (stage - 1)

    /** Catch radius in units of the shorter side: 0.17 .. 0.11. */
    private fun radiusNow() = 0.17f - 0.015f * (stage - 1)

    /** Glow 0..1 of the current firefly. */
    private fun glowLevel(): Float {
        val t = time - cycleStart - FIRST_GLOW + PERIOD / 2f
        if (t < 0f) return 0f
        val phase = (t % PERIOD) / PERIOD               // 0.5 = brightest
        val half = windowNow() / 2f
        val d = kotlin.math.abs(phase - 0.5f)
        return if (d >= half * 1.6f) 0f else (1f - d / (half * 1.6f)).coerceIn(0f, 1f)
    }

    private fun glowing() = glowLevel() > 0.375f

    private fun placeFirefly(w: Float, h: Float) {
        val unit = minOf(w, h)
        val margin = unit * 0.14f
        var x: Float
        var y: Float
        var tries = 0
        do {
            x = margin + Random.nextFloat() * (w - 2 * margin)
            y = h * FIELD_TOP + margin + Random.nextFloat() * (h * (FIELD_BOTTOM - FIELD_TOP) - 2 * margin)
            tries++
        } while (!fx.isNaN() && hypot(x - fx, y - fy) < unit * 0.35f && tries < 20)
        fx = x
        fy = y
        cycleStart = time
    }

    override fun onTap(x: Float, y: Float) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f) return
        if (fx.isNaN()) placeFirefly(w, h)
        tapX = x
        tapY = y
        tapAt = time
        val unit = minOf(w, h)
        val dist = hypot(x - fx, y - fy)
        val near = dist < unit * radiusNow()
        if (near && glowing()) {
            val level = glowLevel()
            var points = 1
            if (level > 0.8f && dist < unit * radiusNow() * 0.45f) points += 1   // spot on
            streak += 1
            caught += 1
            score += points * pointsFactor
            flash(0.3f)
            val step = streak - 1
            soundNote(67 + PENTA[step % 5] + 12 * ((step / 5) % 2), 0.6f)
            if (streak % 5 == 0) postDelayed({ soundGreat() }, 250)
            sparks.add(Spark(fx, fy, w / 2f, h * 0.92f))
            placeFirefly(w, h)
        } else {
            // Too early, too late or beside it: the firefly is startled and
            // starts its glow again – no hurry pays off.
            if (streak > 0) soundBad()
            streak = 0
            if (near || !glowing()) {
                cycleStart = time
                startledAt = time
            }
        }
    }

    override fun update(dt: Float, w: Float, h: Float) {
        if (fx.isNaN() && w > 0f) placeFirefly(w, h)
        for (s in sparks) {
            s.t += dt / 0.7f
            s.x += (s.tx - s.x) * (dt / (0.15f + dt))
            s.y += (s.ty - s.y) * (dt / (0.15f + dt))
        }
        sparks.removeAll { it.t >= 1f }
    }

    override fun drawGame(canvas: Canvas, w: Float, h: Float) {
        val unit = minOf(w, h)
        sky.shader = LinearGradient(0f, 0f, 0f, h * 0.85f,
            Color.rgb(8, 12, 35), Color.rgb(25, 45, 70), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h * 0.85f, sky)
        water.shader = LinearGradient(0f, h * 0.85f, 0f, h,
            Color.rgb(15, 35, 50), Color.rgb(5, 15, 25), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, h * 0.85f, w, h, water)

        // Twinkling stars.
        for (i in starsX.indices) {
            val a = 0.35f + 0.35f * sin(time * (0.7f + i % 5 * 0.3f) + i)
            starPaint.alpha = (a * 255).toInt()
            canvas.drawCircle(starsX[i] * w, starsY[i] * h, unit * 0.004f, starPaint)
        }

        // Jar at the bottom, lit by the catches.
        val jw = unit * 0.16f
        val jh = unit * 0.13f
        val jx = w / 2f
        val jy = h * 0.92f
        val fill = (caught.coerceAtMost(30) / 30f)
        jarLight.shader = RadialGradient(jx, jy, jw * (0.4f + fill),
            Color.argb((60 + 150 * fill).toInt(), 230, 255, 120), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.drawCircle(jx, jy, jw * (0.4f + fill), jarLight)
        jarPaint.strokeWidth = unit * 0.008f
        canvas.drawRoundRect(jx - jw / 2, jy - jh / 2, jx + jw / 2, jy + jh / 2, jw * 0.2f, jw * 0.2f, jarPaint)

        // The firefly: halo while glowing, small dark body otherwise.
        if (!fx.isNaN()) {
            val level = glowLevel()
            val bob = sin(time * 1.3f) * unit * 0.006f
            val y = fy + bob
            if (level > 0f) {
                val rad = unit * (0.06f + 0.10f * level)
                glow.shader = RadialGradient(fx, y, rad,
                    Color.argb((230 * level).toInt(), 230, 255, 110), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                canvas.drawCircle(fx, y, rad, glow)
            }
            val shake = if (time - startledAt < 0.3f) sin(time * 60f) * unit * 0.01f else 0f
            canvas.drawCircle(fx + shake, y, unit * 0.018f, body)
            // A faint ring shows the catch area.
            ring.alpha = 40
            ring.strokeWidth = unit * 0.004f
            canvas.drawCircle(fx, y, unit * radiusNow(), ring)
        }

        // Caught fireflies flying into the jar.
        for (s in sparks) {
            glow.shader = RadialGradient(s.x, s.y, unit * 0.05f,
                Color.argb((220 * (1f - s.t)).toInt(), 230, 255, 110), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            canvas.drawCircle(s.x, s.y, unit * 0.05f, glow)
        }

        // Ripple where the nose touched.
        val sinceTap = time - tapAt
        if (!tapX.isNaN() && sinceTap < 0.6f) {
            ring.alpha = ((1f - sinceTap / 0.6f) * 180).toInt()
            ring.strokeWidth = unit * 0.006f
            canvas.drawCircle(tapX, tapY, unit * (0.03f + sinceTap * 0.15f), ring)
        }

        if (streak >= 2) {
            text.textSize = h * 0.04f
            canvas.drawText(context.getString(R.string.game_glow_streak, streak), unit * 0.04f, h * 0.24f, text)
        }
    }
}
