package com.example.wiendashboard

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var blackOverlay: View
    private lateinit var motionDetector: MotionDetector
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("DashboardPrefs", Context.MODE_PRIVATE) }
    private var isScreenActive = true
    private var tapCount = 0
    private var lastTapTime = 0L

    private val sleepRunnable = Runnable { setScreenState(false) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
            runOnUiThread {
                setContentView(TextView(this).apply {
                    text = "Fehler: ${throwable.message}\n${throwable.stackTraceToString().take(400)}"
                    setTextColor(Color.WHITE)
                    setBackgroundColor(Color.RED)
                    setPadding(30, 30, 30, 30)
                })
            }
        }

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUI()

        val defaultUrl = "https://hasis-abfahrten." + "ai.studio/"
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = WebViewClient()
            loadUrl(prefs.getString("url", defaultUrl) ?: defaultUrl)
        }

        val trigger = View(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener {
                val now = System.currentTimeMillis()
                tapCount = if (now - lastTapTime < 1500) tapCount + 1 else 1
                lastTapTime = now
                if (tapCount >= 5) {
                    tapCount = 0
                    SettingsDialog.show(this@MainActivity) { newUrl ->
                        webView.loadUrl(newUrl)
                        resetSleepTimer()
                        hideSystemUI()
                    }
                }
            }
        }

        blackOverlay = View(this).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
            setOnClickListener { setScreenState(true); resetSleepTimer() }
        }

        val root = FrameLayout(this).apply {
            addView(webView)
            addView(trigger, FrameLayout.LayoutParams(180, 180, Gravity.TOP or Gravity.END))
            addView(blackOverlay)
        }
        setContentView(root)

        motionDetector = MotionDetector(this, { prefs.getInt("sensitivity", 25) }) {
            if (!isScreenActive) setScreenState(true)
            resetSleepTimer()
        }

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 100)
        } else {
            handler.postDelayed({ motionDetector.start() }, 500)
        }
        resetSleepTimer()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            handler.postDelayed({ motionDetector.start() }, 500)
        }
    }

    private fun setScreenState(active: Boolean) {
        runOnUiThread {
            window.attributes = window.attributes.apply { screenBrightness = if (active) -1.0f else 0.01f }
            blackOverlay.visibility = if (active) View.GONE else View.VISIBLE
            isScreenActive = active
            hideSystemUI()
        }
    }

    private fun resetSleepTimer() {
        handler.removeCallbacks(sleepRunnable)
        handler.postDelayed(sleepRunnable, prefs.getInt("timeout", 45) * 1000L)
    }

    override fun onResume() {
        super.onResume()
        hideSystemUI()
    }

    private fun hideSystemUI() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
    }
}
