package com.romit.lala

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat

class MainActivity : AppCompatActivity() {

    private lateinit var tvLog: TextView
    private lateinit var etApiKey: EditText
    private lateinit var etCommand: EditText
    private lateinit var rgProvider: RadioGroup

    private val voiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK && res.data != null) {
            val txt = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: ""
            etCommand.setText(txt)
            runAgent(txt)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        VoiceSpeaker.init(this)

        etApiKey = findViewById(R.id.etApiKey)
        etCommand = findViewById(R.id.etCommand)
        tvLog = findViewById(R.id.tvLog)
        rgProvider = findViewById(R.id.rgProvider)

        val prefs = getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
        etApiKey.setText(prefs.getString("api_key", ""))
        if (prefs.getString("provider", "GEMINI") == "OPENROUTER") {
            findViewById<RadioButton>(R.id.rbOpenRouter).isChecked = true
        }

        findViewById<Button>(R.id.btnSaveKey).setOnClickListener {
            val sel = if (rgProvider.checkedRadioButtonId == R.id.rbOpenRouter) "OPENROUTER" else "GEMINI"
            prefs.edit().putString("provider", sel).putString("api_key", etApiKey.text.toString().trim()).apply()
            Toast.makeText(this, "$sel Saved!", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnOverlay).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else {
                startService(Intent(this, FloatingBubbleService::class.java))
            }
        }

        findViewById<Button>(R.id.btnOtpAccess).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        findViewById<Button>(R.id.btnRunTask).setOnClickListener {
            val cmd = etCommand.text.toString().trim()
            if (cmd.isNotEmpty()) runAgent(cmd) else startVoice()
        }
    }

    private fun startVoice() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            return
        }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Ji sir, boliye...")
        }
        voiceLauncher.launch(i)
    }

    private fun runAgent(goal: String) {
        tvLog.text = "You: $goal\nLala: Working..."
        AgentBrain.executeGoal(this, goal) { st -> tvLog.append("\n$st") }
    }
}
