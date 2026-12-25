package com.webseitenblockierer.app

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Small tone generator for rep and game sounds. Tones are rendered once and
 * cached. The timbre is a soft, bell-like piano: mostly the fundamental, a
 * gentle octave, hardly any harsher overtones, a soft attack; high notes are
 * played quieter, because they otherwise sound shrill.
 */
class SynthPlayer {

    companion object {
        private const val SAMPLE_RATE = 44100
    }

    private val cache = HashMap<String, ShortArray>()
    private val handler = Handler(Looper.getMainLooper())

    fun play(note: String, octave: Int = 4, durationSeconds: Float = 0.5f) =
        playMidi(Melody.midi(note, octave), durationSeconds)

    /** Play [midi] for [durationSeconds]; [volume] 0..1 on top of the soft default. */
    fun playMidi(midi: Int, durationSeconds: Float, volume: Float = 1f) {
        val pcm = cache.getOrPut("$midi/$durationSeconds/$volume") {
            render(Melody.frequency(midi), durationSeconds, volume)
        }
        try {
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
            track.write(pcm, 0, pcm.size)
            track.play()
            handler.postDelayed({ track.release() }, (durationSeconds * 1000).toLong() + 200L)
        } catch (_: Exception) {
            // Audio is optional — never let a playback problem break counting.
        }
    }

    private fun render(freq: Double, durationSeconds: Float, volume: Float): ShortArray {
        val count = (SAMPLE_RATE * durationSeconds).toInt()
        // Above ~700 Hz the ear is more sensitive: up to -50 % at 2.8 kHz.
        val tilt = (1.0 - 0.25 * kotlin.math.log2(freq / 700.0)).coerceIn(0.5, 1.0)
        val gain = 0.32 * tilt * volume.coerceIn(0f, 1f)
        return ShortArray(count) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val attack = min(1.0, t / 0.012)
            val release = min(1.0, (count - i).toDouble() / (SAMPLE_RATE * 0.04))
            val w = 2 * PI * freq * t
            val v = sin(w) * exp(-2.6 * t) +
                0.28 * sin(2 * w) * exp(-5.0 * t) +
                0.06 * sin(3 * w) * exp(-9.0 * t)
            (v * attack * release * gain * Short.MAX_VALUE).toInt().toShort()
        }
    }
}
