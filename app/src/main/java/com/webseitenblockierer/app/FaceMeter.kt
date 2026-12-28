package com.webseitenblockierer.app

import android.os.SystemClock
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import kotlin.math.hypot

/**
 * Measures the largest face in the pictures of the front camera, about ten times
 * a second. The face detection (ML Kit, model inside the app) runs on the phone;
 * the pictures are only looked at in memory, never stored or sent.
 */
class FaceMeter(private val onPicture: (Reading) -> Unit) {

    /**
     * [eyes] = distance of the eyes in pixels, 0 = no face found; [yaw] and [roll]
     * = head turned sideways and tilted against the phone, in degrees;
     * [brightness] of the picture, 0 (black) .. 255; [nanos] = time of the picture.
     */
    class Reading(
        val eyes: Float, val yaw: Float, val roll: Float, val brightness: Float, val nanos: Long
    )

    companion object {
        private const val INTERVAL_MS = 100L
        private const val SAMPLES = 24         // per direction, for the brightness
    }

    private val detector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .build()
    )
    private var last = 0L
    private var closed = false

    /** Takes over [image] and closes it. */
    @ExperimentalGetImage
    fun analyze(image: ImageProxy) {
        val now = SystemClock.elapsedRealtime()
        val picture = image.image
        if (closed || picture == null || now - last < INTERVAL_MS) {
            image.close()
            return
        }
        last = now
        val nanos = SystemClock.elapsedRealtimeNanos()
        val light = brightness(image)
        detector.process(InputImage.fromMediaImage(picture, image.imageInfo.rotationDegrees))
            .addOnSuccessListener { faces ->
                if (closed) return@addOnSuccessListener
                val face = faces.maxByOrNull { it.boundingBox.width() }
                val left = face?.getLandmark(FaceLandmark.LEFT_EYE)?.position
                val right = face?.getLandmark(FaceLandmark.RIGHT_EYE)?.position
                val eyes = if (left == null || right == null) 0f
                else hypot(left.x - right.x, left.y - right.y)
                onPicture(Reading(eyes, face?.headEulerAngleY ?: 0f, face?.headEulerAngleZ ?: 0f, light, nanos))
            }
            .addOnCompleteListener { image.close() }
    }

    /** Mean of a grid of points; the first plane is the brightness. */
    private fun brightness(image: ImageProxy): Float {
        val plane = image.planes[0]
        val bytes = plane.buffer
        var sum = 0L
        for (row in 0 until SAMPLES) {
            val y = (row * 2 + 1) * image.height / (SAMPLES * 2)
            for (column in 0 until SAMPLES) {
                val x = (column * 2 + 1) * image.width / (SAMPLES * 2)
                sum += bytes.get(y * plane.rowStride + x * plane.pixelStride).toInt() and 0xFF
            }
        }
        return sum.toFloat() / (SAMPLES * SAMPLES)
    }

    fun close() {
        closed = true
        detector.close()
    }
}
