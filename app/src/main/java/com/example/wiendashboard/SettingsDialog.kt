package com.example.wiendashboard

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

object SettingsDialog {
    fun show(context: Context, onSaved: (String) -> Unit) {
        val prefs = context.getSharedPreferences("DashboardPrefs", Context.MODE_PRIVATE)
        val defaultUrl = "https://hasis-abfahrten." + "ai.studio/"

        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 40, 50, 10)
        }

        val urlInput = EditText(context).apply {
            setText(prefs.getString("url", defaultUrl))
            inputType = InputType.TYPE_TEXT_VARIATION_URI
        }
        val timeoutInput = EditText(context).apply {
            setText(prefs.getInt("timeout", 45).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val sensInput = EditText(context).apply {
            setText(prefs.getInt("sensitivity", 25).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }

        layout.addView(TextView(context).apply { text = "Webseiten-URL:" })
        layout.addView(urlInput)
        layout.addView(TextView(context).apply { text = "Ausschalten nach (Sekunden):"; setPadding(0, 20, 0, 0) })
        layout.addView(timeoutInput)
        layout.addView(TextView(context).apply { text = "Empfindlichkeit (10 = hoch, 50 = niedrig):"; setPadding(0, 20, 0, 0) })
        layout.addView(sensInput)

        AlertDialog.Builder(context)
            .setTitle("Dashboard Einstellungen")
            .setView(layout)
            .setPositiveButton("Speichern") { _, _ ->
                val newUrl = urlInput.text.toString().trim()
                val newTimeout = timeoutInput.text.toString().toIntOrNull()?.coerceAtLeast(5) ?: 45
                val newSens = sensInput.text.toString().toIntOrNull()?.coerceIn(5, 100) ?: 25
                prefs.edit().putString("url", newUrl).putInt("timeout", newTimeout).putInt("sensitivity", newSens).apply()
                Toast.makeText(context, "Gespeichert", Toast.LENGTH_SHORT).show()
                onSaved(newUrl)
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }
}
