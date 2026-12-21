package com.example.wiendashboard

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.ImageFormat
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var blackOverlay: View
    private val handler = Handler(Looper.getMainLooper())
    private var lastFrame: ByteArray? = null
    private var isScreenActive = true
    private val TIMEOUT_MS = 45000L // 45 Sekunden bis zum Abdunkeln

    private val sleepRunnable = Runnable { setScreenState(false) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUI()

        val rootLayout = FrameLayout(this)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = WebViewClient()
            loadUrl("https://hasis-abfahrten.ai.studio/")
        }

        // Schwarze Überlagerung, damit das Huawei-Display im Standby komplett schwarz wird
        blackOverlay = View(this).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
            setOnClickListener {
                setScreenState(true)
                resetSleepTimer()
            }
        }

        rootLayout.addView(webView)
        rootLayout.addView(blackOverlay)
        setContentView(rootLayout)

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 100)
        } else {
            startMotionDetection()
        }
        resetSleepTimer()
    }

    private fun setScreenState(active: Boolean) {
        runOnUiThread {
            val params = window.attributes
            params.screenBrightness = if (active) -1.0f else 0.01f
            window.attributes = params
            blackOverlay.visibility = if (active) View.GONE else View.VISIBLE
            isScreenActive = active
        }
    }

    private fun resetSleepTimer() {
        handler.removeCallbacks(sleepRunnable)
        handler.postDelayed(sleepRunnable, TIMEOUT_MS)
    }

    private fun startMotionDetection() {
        val manager = getSystemService(CAMERA_SERVICE) as CameraManager
        val frontCameraId = manager.cameraIdList.firstOrNull {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        } ?: return

        val reader = ImageReader.newInstance(160, 120, ImageFormat.YUV_420_888, 2)
        reader.setOnImageAvailableListener({ r ->
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            val buffer = image.planes[0].buffer
            val currentFrame = ByteArray(buffer.remaining())
            buffer.get(currentFrame)
            image.close()

            lastFrame?.let { prev ->
                var diffPixels = 0
                for (i in currentFrame.indices step 4) {
                    if (abs((currentFrame[i].toInt() and 0xFF) - (prev[i].toInt() and 0xFF)) > 35) {
                        diffPixels++
                    }
                }
                if (diffPixels > 150) {
                    if (!isScreenActive) setScreenState(true)
                    resetSleepTimer()
                }
            }
            lastFrame = currentFrame
        }, handler)

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            manager.openCamera(frontCameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(reader.surface)
                    }
                    camera.createCaptureSession(listOf(reader.surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(session: CameraCaptureSession) {
                            session.setRepeatingRequest(request.build(), null, handler)
                        }
                        override fun onConfigureFailed(session: CameraCaptureSession) {}
                    }, handler)
                }
                override fun onDisconnected(camera: CameraDevice) {}
                override fun onError(camera: CameraDevice, error: Int) {}
            }, handler)
        }
    }

    private fun hideSystemUI() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
    }
}
