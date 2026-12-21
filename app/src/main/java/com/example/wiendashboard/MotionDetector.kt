package com.example.wiendashboard

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.hardware.Camera
import androidx.core.app.ActivityCompat
import kotlin.math.abs

@Suppress("DEPRECATION")
class MotionDetector(
    private val context: Context,
    private val getSensitivity: () -> Int,
    private val onMotionDetected: () -> Unit
) {
    private var camera: Camera? = null
    private var dummyTexture: SurfaceTexture? = null
    private var lastFrame: ByteArray? = null
    private var isStarting = false

    fun start() {
        if (camera != null || isStarting) return
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        isStarting = true

        try {
            var frontId = 0
            val info = Camera.CameraInfo()
            for (i in 0 until Camera.getNumberOfCameras()) {
                Camera.getCameraInfo(i, info)
                if (info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) {
                    frontId = i
                    break
                }
            }

            val cam = Camera.open(frontId)
            val params = cam.parameters
            val smallest = params.supportedPreviewSizes.minByOrNull { it.width * it.height }
            if (smallest != null) {
                params.setPreviewSize(smallest.width, smallest.height)
            }
            cam.parameters = params

            val texture = SurfaceTexture(10)
            cam.setPreviewTexture(texture)

            cam.setPreviewCallback { data, c ->
                if (data == null) return@setPreviewCallback
                val size = c.parameters.previewSize
                val yLength = size.width * size.height
                if (data.size < yLength) return@setPreviewCallback

                val threshold = getSensitivity()
                val step = (yLength / 3000).coerceAtLeast(4)

                lastFrame?.let { prev ->
                    if (prev.size == yLength) {
                        var diff = 0
                        for (i in 0 until yLength step step) {
                            if (abs((data[i].toInt() and 0xFF) - (prev[i].toInt() and 0xFF)) > threshold) diff++
                        }
                        if (diff > 50) onMotionDetected()
                    }
                }
                if (lastFrame == null || lastFrame?.size != yLength) {
                    lastFrame = ByteArray(yLength)
                }
                System.arraycopy(data, 0, lastFrame!!, 0, yLength)
            }

            cam.startPreview()
            camera = cam
            dummyTexture = texture
        } catch (_: Exception) {
            stop()
        } finally {
            isStarting = false
        }
    }

    fun stop() {
        try {
            camera?.setPreviewCallback(null)
            camera?.stopPreview()
            camera?.release()
            dummyTexture?.release()
        } catch (_: Exception) {}
        camera = null
        dummyTexture = null
        isStarting = false
    }
}
