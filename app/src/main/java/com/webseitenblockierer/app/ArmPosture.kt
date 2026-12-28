package com.webseitenblockierer.app

import kotlin.math.abs
import kotlin.math.cos

/**
 * Back-extension game: are the arms stretched? Judged by how large the face is
 * in the front camera, measured as the distance between the eyes ([FaceMeter]):
 * half the distance to the phone shows it twice as large. Everything is relative
 * to the start of the round ([distance] 1 = as far away as then), so the player
 * starts with stretched arms.
 *
 * An experiment: the limits rest on only three pictures of one round (28.12.,
 * read by hand: 235, then 375 and 330 pixels, i.e. 63–71 % of the distance).
 *
 * No Android classes here, so recordings can be played through it.
 */
class ArmPosture {

    enum class State { MEASURING, STRETCHED, CLOSE, HIDDEN }

    companion object {
        /** Too close below CLOSE, stretched again above STRETCHED; no flicker in between. */
        const val CLOSE = 0.82f
        const val STRETCHED = 0.88f
        /** Faces needed for the starting posture, ~1 s. */
        private const val START_FACES = 10
        /** The median of this many faces is shown, ~0.5 s: a single wrong one does not matter. */
        private const val RECENT_FACES = 5
        /** Seconds without a face until the hint; a blurred moment is no reason. */
        private const val HIDDEN_AFTER = 1.5f
        /** Beyond this turn of the head (degrees) the eyes cannot be measured well. */
        private const val YAW_MAX = 40f
    }

    var state = State.MEASURING
        private set
    /** Distance to the face compared with the start, 1 = the same; NaN until measured. */
    var distance = Float.NaN
        private set

    private var start = Float.NaN
    private val faces = ArrayList<Float>()
    private var lastFace = 0L

    /** Take the next posture as the starting one. */
    fun reset() {
        state = State.MEASURING
        distance = Float.NaN
        start = Float.NaN
        faces.clear()
        lastFace = 0L
    }

    /**
     * One camera picture: [eyes] = distance of the eyes in pixels, 0 = no face;
     * [yaw] = head turned sideways in degrees, which brings the eyes closer together
     * in the picture. [holding] = the phone is held ready to play, see [FlyControl].
     */
    fun onPicture(eyes: Float, yaw: Float, holding: Boolean, nanos: Long) {
        if (!holding) {
            // Laid down or not yet up: neither a posture nor a covered camera.
            faces.clear()
            lastFace = 0L
            return
        }
        if (lastFace == 0L) lastFace = nanos
        if (eyes <= 0f || abs(yaw) > YAW_MAX) {
            if ((nanos - lastFace) / 1e9f > HIDDEN_AFTER) {
                state = State.HIDDEN
                faces.clear()
            }
            return
        }
        lastFace = nanos
        faces.add(eyes / cos(Math.toRadians(yaw.toDouble())).toFloat())
        if (start.isNaN()) {
            state = State.MEASURING
            if (faces.size < START_FACES) return
            start = median()
        }
        while (faces.size > RECENT_FACES) faces.removeAt(0)
        // After a gap wait until there is enough again.
        if (faces.size < RECENT_FACES) return
        distance = start / median()
        state = when {
            distance < CLOSE -> State.CLOSE
            distance > STRETCHED -> State.STRETCHED
            state == State.CLOSE -> State.CLOSE
            else -> State.STRETCHED
        }
    }

    private fun median() = faces.sorted()[faces.size / 2]
}
