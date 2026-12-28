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

    private val voiceLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: ""
            etCommand.setText(text)
            runAgent(text)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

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
            val selected = if (rgProvider.checkedRadioButtonId == R.id.rbOpenRouter) "OPENROUTER" else "GEMINI"
            prefs.edit()
                .putString("provider", selected)
                .putString("api_key", etApiKey.text.toString().trim())
                .apply()
            Toast.makeText(this, "$selected API Key સેવ થઈ ગઈ!", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnOverlay).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                startActivity(intent)
            } else {
                startService(Intent(this, FloatingBubbleService::class.java))
            }
        }

        findViewById<Button>(R.id.btnRunTask).setOnClickListener {
            val cmd = etCommand.text.toString().trim()
            if (cmd.isNotEmpty()) {
                runAgent(cmd)
            } else {
                startVoiceInput()
            }
        }

        if (intent.getBooleanExtra("AUTO_VOICE", false)) {
            startVoiceInput()
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.getBooleanExtra("AUTO_VOICE", false) == true) {
            startVoiceInput()
        }
    }

    private fun startVoiceInput() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "gu-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Lala ને ગુજરાતી અથવા અંગ્રેજીમાં કમાન્ડ આપો...")
        }
        voiceLauncher.launch(intent)
    }

    private fun runAgent(goal: String) {
        tvLog.text = "લક્ષ્ય: $goal\nLala વિચારી રહ્યો છે..."
        AgentBrain.executeGoal(this, goal) { status ->
            tvLog.append("\n$status")
        }
    }
}
EOF git config --global user.email "romitdungarani3@gmail.com" && git config --global user.name "romitdungarani3-sudo" && git init && git add . && git commit -m "Lala AI Agent" && git branch -M main && git remote remove origin 2>/dev/null; git remote add origin https://github.com && git push -u origin main 
