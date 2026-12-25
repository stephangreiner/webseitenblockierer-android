package com.webseitenblockierer.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * The sound itself, free of Android classes so it can be rendered and measured
 * on a computer: a small polyphonic instrument (between felt piano and
 * marimba) with a quiet stereo room around it.
 *  - Each note has a few overtones that fade faster the higher they are, and
 *    a second, quieter fundamental, very slightly detuned, so it breathes
 *    (unequal on purpose: equal ones would cancel out on a mono speaker).
 *  - Notes ring out softly after their length instead of being cut off.
 *  - All notes share one room (reverb) and a soft limiter, so chords and fast
 *    runs neither click nor distort.
 *
 * [note] and [knock] may be called from any thread, [render] only from one.
 */
class ToneEngine(private val rate: Int) {

    private class Partial(freq: Double, tau: Double, amp: Double, pan: Double, rate: Int) {
        private val decay = exp(-1.0 / (tau * rate))
        private val a = (cos(2 * PI * freq / rate) * decay).toFloat()
        private val b = (sin(2 * PI * freq / rate) * decay).toFloat()
        private var re = amp.toFloat()
        private var im = 0f
        val left = sqrt(1.0 - pan).toFloat()
        val right = sqrt(pan).toFloat()

        /** Next sample of a decaying sine (a rotating, shrinking pointer). */
        fun next(): Float {
            val r = re * a - im * b
            im = re * b + im * a
            re = r
            return im
        }

        val size: Float get() = abs(re) + abs(im)
    }

    private class Voice(
        val partials: List<Partial>,
        var delay: Int,
        val attack: Int,
        val hold: Int,
        val release: Float,
        /** Level and decay of the soft felt noise at the very start. */
        var noise: Float,
        val noiseDecay: Float
    ) {
        var pos = 0
        var gain = 1f
        var noiseLow = 0f
    }

    private class Comb(size: Int, private val feedback: Float) {
        private val buffer = FloatArray(size)
        private var i = 0
        private var low = 0f
        fun next(x: Float): Float {
            val y = buffer[i]
            low = y * (1f - DAMP) + low * DAMP
            buffer[i] = x + low * feedback
            if (++i == buffer.size) i = 0
            return y
        }
    }

    private class AllPass(size: Int) {
        private val buffer = FloatArray(size)
        private var i = 0
        fun next(x: Float): Float {
            val y = buffer[i]
            buffer[i] = x + y * 0.5f
            if (++i == buffer.size) i = 0
            return y - x
        }
    }

    companion object {
        private const val LEVEL = 0.20
        private const val WET = 0.025f
        private const val DAMP = 0.38f
        private const val ROOM_SECONDS = 1.0     // reverb time (-60 dB)
        private const val SILENT = 0.00006f
        private const val MAX_VOICES = 24
        // Mutually prime-ish delays (seconds) as in Freeverb.
        private val COMBS = doubleArrayOf(0.02531, 0.02694, 0.02896, 0.03075, 0.03224, 0.03381)
        private val ALLPASSES = doubleArrayOf(0.01261, 0.01000, 0.00773)
        private const val SPREAD = 0.00052       // right channel slightly longer
    }

    private val lock = Any()
    private val incoming = ArrayList<Voice>()
    private val voices = ArrayList<Voice>()
    private var random = 22222

    private fun combs(offset: Double) = COMBS.map {
        val size = ((it + offset) * rate).toInt()
        Comb(size, 10.0.pow(-3.0 * size / rate / ROOM_SECONDS).toFloat())
    }.toTypedArray()

    private fun allPasses(offset: Double) =
        ALLPASSES.map { AllPass(((it + offset) * rate).toInt()) }.toTypedArray()

    private val combsL = combs(0.0)
    private val combsR = combs(SPREAD)
    private val passL = allPasses(0.0)
    private val passR = allPasses(SPREAD)

    /** Frames since the last voice ended. */
    var quietFrames = 0L
        private set

    /** Play [freq] Hz for [seconds] (then it rings out), starting after [delay] s. */
    fun note(freq: Double, seconds: Float, volume: Float, delay: Float = 0f) {
        // The ear is more sensitive above ~700 Hz, high notes sound shrill.
        val tilt = (1.0 - 0.25 * ln(freq / 700.0) / ln(2.0)).coerceIn(0.45, 1.0)
        val amp = LEVEL * tilt * volume.coerceIn(0f, 1f)
        val tau = (0.75 * sqrt(440.0 / freq)).coerceIn(0.3, 1.3)
        val partials = ArrayList<Partial>()
        fun add(ratio: Double, a: Double, t: Double, pan: Double) {
            if (freq * ratio < 9000.0) partials.add(Partial(freq * ratio, t, amp * a, pan, rate))
        }
        add(1.0, 0.85, tau, 0.42)
        add(1.0012, 0.25, tau, 0.85)
        add(2.001, 0.26, tau * 0.50, 0.42)
        add(3.003, 0.085, tau * 0.28, 0.60)
        add(4.01, 0.07, tau * 0.12, 0.50)
        push(Voice(
            partials, (delay * rate).toInt(),
            attack = (0.007 * rate).toInt(),
            hold = (seconds * rate).toInt(),
            release = exp(-1.0 / (0.16 * rate)).toFloat(),
            noise = (amp * 0.10).toFloat(),
            noiseDecay = exp(-1.0 / (0.010 * rate)).toFloat()
        ))
    }

    /** A short, soft, wooden knock – for a miss. */
    fun knock(volume: Float, delay: Float = 0f) {
        val amp = LEVEL * volume.coerceIn(0f, 1f)
        push(Voice(
            listOf(
                Partial(174.0, 0.060, amp * 0.9, 0.45, rate),
                Partial(392.0, 0.030, amp * 0.5, 0.55, rate)
            ),
            (delay * rate).toInt(),
            attack = (0.003 * rate).toInt(),
            hold = (0.12 * rate).toInt(),
            release = exp(-1.0 / (0.03 * rate)).toFloat(),
            noise = (amp * 0.25).toFloat(),
            noiseDecay = exp(-1.0 / (0.012 * rate)).toFloat()
        ))
    }

    private fun push(voice: Voice) {
        synchronized(lock) { incoming.add(voice) }
    }

    /** Notes added that [render] has not picked up yet. */
    fun hasIncoming(): Boolean = synchronized(lock) { incoming.isNotEmpty() }

    /** Fill [out] with [frames] stereo frames (left, right, left, …). */
    fun render(out: FloatArray, frames: Int) {
        synchronized(lock) {
            voices.addAll(incoming)
            incoming.clear()
        }
        while (voices.size > MAX_VOICES) voices.removeAt(0)
        java.util.Arrays.fill(out, 0, frames * 2, 0f)
        for (v in voices) mix(v, out, frames)
        voices.removeAll { v ->
            v.delay == 0 && v.pos > v.attack && v.gain * v.partials.sumOf { it.size.toDouble() } < SILENT
        }
        quietFrames = if (voices.isEmpty()) quietFrames + frames else 0L

        for (i in 0 until frames) {
            val l = out[2 * i]
            val r = out[2 * i + 1]
            // The tiny constant keeps the fading room out of very slow number ranges.
            val x = l + r + 1e-9f
            var wl = 0f
            var wr = 0f
            for (c in combsL) wl += c.next(x)
            for (c in combsR) wr += c.next(x)
            for (p in passL) wl = p.next(wl)
            for (p in passR) wr = p.next(wr)
            out[2 * i] = limit(l + wl * WET)
            out[2 * i + 1] = limit(r + wr * WET)
        }
    }

    private fun mix(v: Voice, out: FloatArray, frames: Int) {
        var i = minOf(v.delay, frames)
        v.delay -= i
        while (i < frames) {
            val attack = if (v.pos < v.attack) {
                (0.5 - 0.5 * cos(PI * v.pos / v.attack)).toFloat()
            } else 1f
            if (v.pos > v.hold) v.gain *= v.release
            val g = attack * v.gain
            var l = 0f
            var r = 0f
            for (p in v.partials) {
                val s = p.next()
                l += s * p.left
                r += s * p.right
            }
            if (v.noise > 1e-6f) {
                random = random * 1103515245 + 12345
                val white = (random shr 16) / 32768f
                v.noiseLow += (white - v.noiseLow) * 0.12f
                l += v.noiseLow * v.noise * 3f
                r += v.noiseLow * v.noise * 3f
                v.noise *= v.noiseDecay
            }
            out[2 * i] += l * g
            out[2 * i + 1] += r * g
            v.pos++
            i++
        }
    }

    /** Untouched up to 0.6, above that rounded off instead of clipped. */
    private fun limit(x: Float): Float {
        val a = abs(x)
        if (a <= 0.6f) return x
        val y = 0.6f + 0.35f * tanh((a - 0.6f) / 0.35f)
        return if (x < 0f) -y else y
    }
}
