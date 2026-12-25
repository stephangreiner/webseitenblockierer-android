package com.webseitenblockierer.app

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Process

/**
 * Plays rep and game sounds. All notes go through one continuous stereo stream
 * in the phone's own sample rate ([ToneEngine] makes the sound), so they
 * overlap, ring out and are timed exactly – also on Bluetooth headphones, where
 * a separate track per note used to be cut off. The stream runs only while
 * something sounds, plus a few seconds.
 */
class SynthPlayer {

    /** Play [midi] for [durationSeconds] (then it rings out), after [delaySeconds]. */
    fun playMidi(
        midi: Int, durationSeconds: Float, volume: Float = 1f, delaySeconds: Float = 0f
    ) = Stream.play {
        it.note(Melody.frequency(midi), durationSeconds, volume, delaySeconds)
    }

    /** A short, soft wooden knock (missed something). */
    fun playKnock(volume: Float = 0.6f, delaySeconds: Float = 0f) =
        Stream.play { it.knock(volume, delaySeconds) }

    /** The one audio stream of the app, shared by all players. */
    private object Stream {
        private const val FRAMES = 256
        private const val IDLE_SECONDS = 8

        private val rate = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC)
            .takeIf { it in 22050..96000 } ?: 48000
        private val engine = ToneEngine(rate)
        private val lock = Any()
        private var running = false

        fun play(add: (ToneEngine) -> Unit) {
            synchronized(lock) {
                add(engine)
                if (running) return
                running = true
            }
            Thread({ run() }, "Toene").start()
        }

        private fun run() {
            var track: AudioTrack? = null
            var ended = false
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
                val t = open()
                track = t
                t.play()
                val block = FloatArray(FRAMES * 2)
                do {
                    engine.render(block, FRAMES)
                    val written = t.write(block, 0, block.size, AudioTrack.WRITE_BLOCKING)
                    if (written >= 0) ended = finished()
                } while (written >= 0 && !ended)
            } catch (_: Exception) {
                // Audio is optional — never let a playback problem break counting.
            } finally {
                try {
                    track?.release()
                } catch (_: Exception) {
                }
                // After an error; when finished normally it is already false and a
                // new thread may be running.
                if (!ended) synchronized(lock) { running = false }
            }
        }

        /** Long enough silent? Decided under the lock, so no note slips through. */
        private fun finished(): Boolean = synchronized(lock) {
            val end = engine.quietFrames > rate.toLong() * IDLE_SECONDS && !engine.hasIncoming()
            if (end) running = false
            end
        }

        private fun open(): AudioTrack {
            val min = AudioTrack.getMinBufferSize(
                rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT
            )
            return AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .setBufferSizeInBytes(maxOf(min, FRAMES * 2 * 4 * 4))
                .build()
        }
    }
}
