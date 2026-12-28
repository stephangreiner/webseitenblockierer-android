package com.webseitenblockierer.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

/**
 * Training photos with the front camera: at every 10th push-up in the top
 * position, and at the photo rings of the back-extension game ([FlyGame]). The
 * pictures stay in the app and can be shared from the start screen ("Fotos"
 * dropdown). No preview is shown; the camera is only bound while a session with
 * photos runs.
 *
 * [widest]: use the smallest zoom the camera offers, so that face and arms fit in.
 */
class TrainingPhotos(private val activity: AppCompatActivity, private val widest: Boolean = false) {

    companion object {
        private const val DIR = "fotos"

        fun dir(context: Context) = File(context.filesDir, DIR)

        fun files(context: Context): List<File> =
            dir(context).listFiles { f -> f.name.endsWith(".jpg") }?.sortedBy { it.name }
                ?: emptyList()

        fun deleteAll(context: Context) {
            files(context).forEach { it.delete() }
        }

        /** Open the share menu with all photos. False if there are none. */
        fun share(context: Context): Boolean {
            val files = files(context)
            if (files.isEmpty()) return false
            val uris = ArrayList<Uri>(files.map {
                FileProvider.getUriForFile(context, "${context.packageName}.files", it)
            })
            val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/jpeg"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, null))
            return true
        }
    }

    private var provider: ProcessCameraProvider? = null
    private var capture: ImageCapture? = null
    private var closed = false

    /** Start the camera; [onReady] is called once pictures can be taken. */
    fun open(onReady: () -> Unit = {}) {
        val future = try {
            ProcessCameraProvider.getInstance(activity)
        } catch (_: Exception) {
            return
        }
        future.addListener({
            try {
                val p = future.get()
                // The session may have ended before the camera was ready.
                if (closed) return@addListener
                val ic = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                p.unbindAll()
                val camera = p.bindToLifecycle(activity, CameraSelector.DEFAULT_FRONT_CAMERA, ic)
                if (widest) {
                    camera.cameraInfo.zoomState.value?.let {
                        camera.cameraControl.setZoomRatio(it.minZoomRatio)
                    }
                }
                provider = p
                capture = ic
                onReady()
            } catch (_: Exception) {
                capture = null
            }
        }, ContextCompat.getMainExecutor(activity))
    }

    /** Take a picture now and store it as [name].jpg; [onSaved] follows only on success. */
    fun take(name: String, onSaved: () -> Unit = {}) {
        val ic = capture ?: return
        // The screen may have turned to landscape since the camera was started.
        activity.window.decorView.display?.let { ic.targetRotation = it.rotation }
        val file = File(dir(activity).apply { mkdirs() }, "$name.jpg")
        ic.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(activity),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    if (!closed) onSaved()
                }

                override fun onError(exception: ImageCaptureException) {
                    file.delete()
                }
            }
        )
    }

    fun close() {
        closed = true
        try {
            provider?.unbindAll()
        } catch (_: Exception) {
        }
        capture = null
    }
}
