package com.example.wiendashboard

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.util.Size
import androidx.core.app.ActivityCompat
import kotlin.math.abs

class MotionDetector(
    private val context: Context,
    private val getSensitivity: () -> Int,
    private val onMotionDetected: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var cameraDevice: CameraDevice? = null
    private var imageReader: ImageReader? = null
    private var lastFrame: ByteArray? = null

    fun start() {
        if (cameraDevice != null) return
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return

        try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val frontId = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            } ?: manager.cameraIdList.firstOrNull() ?: return

            val map = manager.getCameraCharacteristics(frontId).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val chosenSize = map?.getOutputSizes(ImageFormat.YUV_420_888)?.minByOrNull { it.width * it.height } ?: Size(640, 480)

            imageReader = ImageReader.newInstance(chosenSize.width, chosenSize.height, ImageFormat.YUV_420_888, 2).apply {
                setOnImageAvailableListener({ reader ->
                    val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                    try {
                        val buffer = image.planes[0].buffer
                        val current = ByteArray(buffer.remaining()).also { buffer.get(it) }
                        val threshold = getSensitivity()
                        val step = (current.size / 4800).coerceAtLeast(4)

                        lastFrame?.let { prev ->
                            if (prev.size == current.size) {
                                var diff = 0
                                for (i in current.indices step step) {
                                    if (abs((current[i].toInt() and 0xFF) - (prev[i].toInt() and 0xFF)) > threshold) diff++
                                }
                                if (diff > 60) onMotionDetected()
                            }
                        }
                        lastFrame = current
                    } finally {
                        image.close()
                    }
                }, handler)
            }

            manager.openCamera(frontId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    val surface = imageReader?.surface ?: return
                    val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply { addTarget(surface) }
                    camera.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(session: CameraCaptureSession) {
                            try { session.setRepeatingRequest(req.build(), null, handler) } catch (_: Exception) {}
                        }
                        override fun onConfigureFailed(session: CameraCaptureSession) {}
                    }, handler)
                }
                override fun onDisconnected(camera: CameraDevice) { camera.close(); cameraDevice = null }
                override fun onError(camera: CameraDevice, error: Int) { camera.close(); cameraDevice = null }
            }, handler)
        } catch (_: Exception) {}
    }
}
