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
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var tvLog: TextView
    private lateinit var etApiKey: EditText
    private lateinit var etCommand: EditText

    private val voiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK && res.data != null) {
            val txt = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: ""
            etCommand.setText(txt)
            runAgent(txt)
        }
    }

    private val photoPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            try {
                val dest = File(filesDir, "custom_bubble.jpg")
                contentResolver.openInputStream(uri)?.use { inp ->
                    FileOutputStream(dest).use { out -> inp.copyTo(out) }
                }
                getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE).edit()
                    .putInt("bubble_style", 5)
                    .putString("bubble_photo", dest.absolutePath)
                    .apply()
                FloatingBubbleService.refreshAppearance()
                Toast.makeText(this, "Custom Photo Set!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        VoiceSpeaker.init(this)

        etApiKey = findViewById(R.id.etApiKey)
        etCommand = findViewById(R.id.etCommand)
        tvLog = findViewById(R.id.tvLog)

        val prefs = getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
        etApiKey.setText(prefs.getString("api_key", ""))


        findViewById<TextView>(R.id.btnHelpList).setOnClickListener {
            tvLog.text = "=== 38 LALA AI COMMANDS ===\n" +
                "• Macros: Good morning | Good night | Driving mode\n" +
                "• Search: YouTube par [song] search kar | Google par [topic] bata | Search kar [name]\n" +
                "• Calls & OTP: Call kar [Name] | OTP dal | Clipboard paste kar\n" +
                "• Hardware: Torch on/off | Awaz badha/kam kar | Silent kar | Battery kitni hai | Time kya hua\n" +
                "• Tools: 5 min ka timer laga | 7 baje ka alarm | Hisab kar 25*12 | Coin toss\n" +
                "• Screen: Screenshot le | Screen lock kar | Split screen | Double tap | Swipe left | Screen samjha\n" +
                "• Memory: Yaad rakh [info] | Memory bata | Memory clear"
        }

        findViewById<Button>(R.id.btnSaveKey).setOnClickListener {
            prefs.edit().putString("provider", "GEMINI").putString("api_key", etApiKey.text.toString().trim()).apply()
            Toast.makeText(this, "Gemini Key Saved!", Toast.LENGTH_SHORT).show()
        }

        val setStyle = { style: Int ->
            prefs.edit().putInt("bubble_style", style).apply()
            FloatingBubbleService.refreshAppearance()
            Toast.makeText(this, "Design $style Applied!", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnStyle1).setOnClickListener { setStyle(1) }
        findViewById<Button>(R.id.btnStyle2).setOnClickListener { setStyle(2) }
        findViewById<Button>(R.id.btnStyle3).setOnClickListener { setStyle(3) }
        findViewById<Button>(R.id.btnStyle4).setOnClickListener { setStyle(4) }

        val tvSize = findViewById<TextView>(R.id.tvSizeLabel)
        val sbSize = findViewById<SeekBar>(R.id.sbBubbleSize)
        val savedSize = prefs.getInt("bubble_size", 58)
        sbSize.progress = (savedSize - 40).coerceIn(0, 55)
        tvSize.text = "Size: ${savedSize}dp"

        sbSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val dp = 40 + p
                tvSize.text = "Size: ${dp}dp"
                prefs.edit().putInt("bubble_size", dp).apply()
                FloatingBubbleService.refreshAppearance()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        findViewById<Button>(R.id.btnPickPhoto).setOnClickListener {
            photoPicker.launch("image/*")
        }

        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnOverlay).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else {
                if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(Intent(this, FloatingBubbleService::class.java)) else startService(Intent(this, FloatingBubbleService::class.java))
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
