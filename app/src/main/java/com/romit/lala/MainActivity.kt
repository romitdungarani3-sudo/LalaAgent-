package com.romit.lala

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
    companion object { var isBioVerified = false }

    private lateinit var tvLog: TextView
    private lateinit var etApiKey: EditText
    private lateinit var etCommand: EditText
    private lateinit var btnAcc: Button
    private lateinit var btnOvr: Button
    private lateinit var btnOtp: Button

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
                contentResolver.openInputStream(uri)?.use { inp -> FileOutputStream(dest).use { out -> inp.copyTo(out) } }
                getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE).edit()
                    .putInt("bubble_style", 5).putString("bubble_photo", dest.absolutePath).apply()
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

        val km = getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
        if (km.isKeyguardSecure && savedInstanceState == null && !isBioVerified) {
            @Suppress("DEPRECATION")
            val authIntent = km.createConfirmDeviceCredentialIntent("Lala AI Pro Owner Lock", "Verify Fingerprint, Face or PIN to access Lala AI")
            if (authIntent != null) {
                startActivityForResult(authIntent, 909)
            }
        }

        requestAllRuntimePermissions()

        etApiKey = findViewById(R.id.etApiKey)
        etCommand = findViewById(R.id.etCommand)
        tvLog = findViewById(R.id.tvLog)
        tvLog.movementMethod = android.text.method.ScrollingMovementMethod()
        val swWake = findViewById<Switch>(R.id.swWakeWord)
        swWake.isChecked = getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE).getBoolean("wake_word_on", false)
        swWake.setOnCheckedChangeListener { _, isChecked ->
            FloatingBubbleService.toggleWakeWord(isChecked)
        }
        btnAcc = findViewById(R.id.btnAccessibility)
        btnOvr = findViewById(R.id.btnOverlay)
        btnOtp = findViewById(R.id.btnOtpAccess)

        val prefs = getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)



        etApiKey.setText(prefs.getString("api_key", ""))

        val lastCrash = prefs.getString("last_crash_log", null)
        if (!lastCrash.isNullOrEmpty()) {
            tvLog.text = "⚠️ Previous Crash Report Found:\n$lastCrash"
            prefs.edit().remove("last_crash_log").apply()
        }


        findViewById<TextView>(R.id.btnHelpList).setOnClickListener {
            tvLog.text = "=== 38+ LALA AI COMMANDS ===\n" +
                "• Macros: Good morning | Good night | Driving mode\n" +
                "• Search: YouTube par [song] search kar | Google par [topic] bata | Search kar [name]\n" +
                "• Calls & OTP: Call kar [Name] | OTP dal | Clipboard paste kar\n" +
                "• Hardware: Torch on/off | Awaz badha/kam kar | Silent kar | Battery kitni hai | Time kya hua\n" +
                "• Tools: 5 min ka timer laga | 7 baje ka alarm | Hisab kar 25*12 | Coin toss\n" +
                "• Screen: Screenshot le | Screen lock kar | Split screen | Double tap | Swipe left | Screen samjha\n" +
                "• Memory: Yaad rakh [info] | Memory bata | Memory clear"
        }


        val etOwner = findViewById<EditText>(R.id.etOwnerCode)
        etOwner.setText(prefs.getString("master_code", ""))
        findViewById<Button>(R.id.btnSaveOwner).setOnClickListener {
            val code = etOwner.text.toString().trim()
            prefs.edit().putString("master_code", code).putBoolean("bot_unlocked", code.isEmpty()).apply()
            Toast.makeText(this, if (code.isNotEmpty()) "Master Lock Active! Speak code to unlock." else "Master Lock Removed", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnSaveKey).setOnClickListener {
            prefs.edit().putString("provider", "GEMINI").putString("api_key", etApiKey.text.toString().trim()).apply()
            Toast.makeText(this, "Gemini 3.5 Lite Key Saved!", Toast.LENGTH_SHORT).show()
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
                val dp = 40 + p; tvSize.text = "Size: ${dp}dp"
                prefs.edit().putInt("bubble_size", dp).apply()
                FloatingBubbleService.refreshAppearance()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        findViewById<Button>(R.id.btnPickPhoto).setOnClickListener { photoPicker.launch("image/*") }
        btnAcc.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        btnOvr.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else {
                val svc = Intent(this, FloatingBubbleService::class.java)
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc) else startService(svc)
            }
        }
        btnOtp.setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }

        findViewById<Button>(R.id.btnRunTask).setOnClickListener {
            val cmd = etCommand.text.toString().trim()
            if (cmd.isNotEmpty()) runAgent(cmd) else startVoice()
        }
    }


    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 909) { if (resultCode == RESULT_OK) { isBioVerified = true; return }
            Toast.makeText(this, "Owner Authentication Required!", Toast.LENGTH_SHORT).show()
            finish()
        } }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionBadges()
    }

    private fun updatePermissionBadges() {
        try {
        val accOn = AgentAccessibilityService.instance != null
        val ovrOn = Settings.canDrawOverlays(this)
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: ""
        val otpOn = flat.contains(ComponentName(this, OtpNotificationService::class.java).flattenToString())

        btnAcc.text = if (accOn) "✅ Screen" else "❌ Screen"
        btnOvr.text = if (ovrOn) "🚀 Bubble" else "❌ Bubble"
        btnOtp.text = if (otpOn) "✅ OTP" else "❌ OTP"
        } catch (_: Exception) {}
    }

    private fun requestAllRuntimePermissions() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS)
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = perms.filter { ActivityCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
    }

    private fun startVoice() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestAllRuntimePermissions(); return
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

