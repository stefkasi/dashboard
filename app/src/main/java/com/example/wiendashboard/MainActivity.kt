package com.example.wiendashboard

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.ImageFormat
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var blackOverlay: View
    private val handler = Handler(Looper.getMainLooper())
    private var lastFrame: ByteArray? = null
    private var isScreenActive = true

    private var cameraDevice: CameraDevice? = null
    private var imageReader: ImageReader? = null

    private val prefs by lazy { getSharedPreferences("DashboardPrefs", Context.MODE_PRIVATE) }
    private var tapCount = 0
    private var lastTapTime = 0L

    private val sleepRunnable = Runnable { setScreenState(false) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUI()

        val rootLayout = FrameLayout(this)

        val defaultUrl = "https://hasis-abfahrten." + "ai.studio/"
        val savedUrl = prefs.getString("url", defaultUrl) ?: defaultUrl

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = WebViewClient()
            loadUrl(savedUrl)
        }

        val settingsTrigger = View(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener {
                val now = System.currentTimeMillis()
                if (now - lastTapTime < 1500) {
                    tapCount++
                } else {
                    tapCount = 1
                }
                lastTapTime = now
                if (tapCount >= 5) {
                    tapCount = 0
                    showSettingsDialog()
                }
            }
        }
        val triggerParams = FrameLayout.LayoutParams(180, 180, Gravity.TOP or Gravity.END)

        blackOverlay = View(this).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
            setOnClickListener {
                setScreenState(true)
                resetSleepTimer()
            }
        }

        rootLayout.addView(webView)
        rootLayout.addView(settingsTrigger, triggerParams)
        rootLayout.addView(blackOverlay)
        setContentView(rootLayout)

        checkCameraAndStart()
        resetSleepTimer()
    }

    private fun checkCameraAndStart() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 100)
        } else {
            startMotionDetection()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startMotionDetection()
        } else {
            Toast.makeText(this, "Kamera-Berechtigung fehlt!", Toast.LENGTH_LONG).show()
        }
    }

    private fun showSettingsDialog() {
        val defaultUrl = "https://hasis-abfahrten." + "ai.studio/"
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 40, 50, 10)
        }

        val urlLabel = TextView(this).apply { text = "Webseiten-URL:" }
        val urlInput = EditText(this).apply {
            setText(prefs.getString("url", defaultUrl))
            inputType = InputType.TYPE_TEXT_VARIATION_URI
        }

        val timeoutLabel = TextView(this).apply {
            text = "Bildschirm ausschalten nach (Sekunden):"
            setPadding(0, 25, 0, 0)
        }
        val timeoutInput = EditText(this).apply {
            setText(prefs.getInt("timeout", 45).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }

        val sensLabel = TextView(this).apply {
            text = "Empfindlichkeit (10 = sehr empfindlich, 50 = normal):"
            setPadding(0, 25, 0, 0)
        }
        val sensInput = EditText(this).apply {
            setText(prefs.getInt("sensitivity", 25).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }

        layout.addView(urlLabel)
        layout.addView(urlInput)
        layout.addView(timeoutLabel)
        layout.addView(timeoutInput)
        layout.addView(sensLabel)
        layout.addView(sensInput)

        AlertDialog.Builder(this)
            .setTitle("Dashboard Einstellungen")
            .setView(layout)
            .setPositiveButton("Speichern") { _, _ ->
                val newUrl = urlInput.text.toString().trim()
                val newTimeout = timeoutInput.text.toString().toIntOrNull()?.coerceAtLeast(5) ?: 45
                val newSens = sensInput.text.toString().toIntOrNull()?.coerceIn(5, 100) ?: 25

                prefs.edit()
                    .putString("url", newUrl)
                    .putInt("timeout", newTimeout)
                    .putInt("sensitivity", newSens)
                    .apply()

                webView.loadUrl(newUrl)
                resetSleepTimer()
                hideSystemUI()
                Toast.makeText(this, "Einstellungen gespeichert", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Abbrechen") { _, _ -> hideSystemUI() }
            .show()
    }

    private fun setScreenState(active: Boolean) {
        runOnUiThread {
            val params = window.attributes
            params.screenBrightness = if (active) -1.0f else 0.01f
            window.attributes = params
            blackOverlay.visibility = if (active) View.GONE else View.VISIBLE
            isScreenActive = active
            hideSystemUI()
        }
    }

    private fun resetSleepTimer() {
        val timeoutMs = (prefs.getInt("timeout", 45) * 1000L)
        handler.removeCallbacks(sleepRunnable)
        handler.postDelayed(sleepRunnable, timeoutMs)
    }

    private fun startMotionDetection() {
        if (cameraDevice != null) return
        val manager = getSystemService(CAMERA_SERVICE) as CameraManager
        val frontCameraId = manager.cameraIdList.firstOrNull {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        } ?: manager.cameraIdList.firstOrNull() ?: return

        imageReader = ImageReader.newInstance(160, 120, ImageFormat.YUV_420_888, 2)
        imageReader?.setOnImageAvailableListener({ r ->
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            val buffer = image.planes[0].buffer
            val currentFrame = ByteArray(buffer.remaining())
            buffer.get(currentFrame)
            image.close()

            val threshold = prefs.getInt("sensitivity", 25)

            lastFrame?.let { prev ->
                if (prev.size == currentFrame.size) {
                    var diffPixels = 0
                    for (i in currentFrame.indices step 4) {
                        if (abs((currentFrame[i].toInt() and 0xFF) - (prev[i].toInt() and 0xFF)) > threshold) {
                            diffPixels++
                        }
                    }
                    if (diffPixels > 60) {
                        if (!isScreenActive) setScreenState(true)
                        resetSleepTimer()
                    }
                }
            }
            lastFrame = currentFrame
        }, handler)

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            manager.openCamera(frontCameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    val surface = imageReader?.surface ?: return
                    val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(surface)
                    }
                    camera.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(session: CameraCaptureSession) {
                            session.setRepeatingRequest(request.build(), null, handler)
                        }
                        override fun onConfigureFailed(session: CameraCaptureSession) {}
                    }, handler)
                }
                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    cameraDevice = null
                }
                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    cameraDevice = null
                }
            }, handler)
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemUI()
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startMotionDetection()
        }
    }
private fun hideSystemUI() {
@Suppress("DEPRECATION")
window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
}
}
