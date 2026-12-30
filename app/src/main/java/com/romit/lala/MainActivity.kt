package com.romit.lala
import android.Manifest
import android.app.KeyguardManager
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.method.ScrollingMovementMethod
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.*

class MainActivity : AppCompatActivity() {
    companion object { var isBioVerified = false }
    private lateinit var btnAcc: Button; private lateinit var btnOvr: Button; private lateinit var btnOtp: Button; private lateinit var tvLog: TextView

    private val voiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: ""
            if (spoken.isNotEmpty()) { tvLog.text = "You: $spoken"; AgentBrain.executeGoal(this, spoken, { st -> runOnUiThread { tvLog.append("\n$st") } }) }
        }
    }
    private val photoPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                val file = File(filesDir, "custom_bubble.jpg")
                contentResolver.openInputStream(uri)?.use { i -> FileOutputStream(file).use { o -> i.copyTo(o) } }
                getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE).edit().putString("bubble_photo", file.absolutePath).putInt("bubble_style", 5).apply()
                FloatingBubbleService.refreshAppearance(); Toast.makeText(this, "Photo Set!", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {}
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (km.isKeyguardSecure && savedInstanceState == null && !isBioVerified) {
            @Suppress("DEPRECATION")
            km.createConfirmDeviceCredentialIntent("Lala AI Owner Lock", "Verify Fingerprint or PIN")?.let { @Suppress("DEPRECATION") startActivityForResult(it, 909) }
        }
        setContentView(R.layout.activity_main); VoiceSpeaker.init(this)
        btnAcc = findViewById(R.id.btnGrantAcc); btnOvr = findViewById(R.id.btnGrantOverlay); btnOtp = findViewById(R.id.btnGrantOtp)
        tvLog = findViewById(R.id.tvLog); tvLog.movementMethod = ScrollingMovementMethod(); tvLog.setTextIsSelectable(true)
        val etApiKey = findViewById<EditText>(R.id.etApiKey); val prefs = getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
        etApiKey.setText(prefs.getString("api_key", ""))
        val swWakeWord = findViewById<Switch>(R.id.swWakeWord); swWakeWord.isChecked = prefs.getBoolean("wake_word_on", false)
        swWakeWord.setOnCheckedChangeListener { _, isChecked -> FloatingBubbleService.toggleWakeWord(isChecked) }
        findViewById<Button>(R.id.btnSetMasterCode).setOnClickListener {
            val code = findViewById<EditText>(R.id.etMasterCode).text.toString().trim()
            if (code.length >= 2) { prefs.edit().putString("master_code", code).putBoolean("bot_unlocked", true).apply(); Toast.makeText(this, "Locked: $code", Toast.LENGTH_SHORT).show() }
            else { prefs.edit().remove("master_code").putBoolean("bot_unlocked", true).apply(); Toast.makeText(this, "Lock Removed", Toast.LENGTH_SHORT).show() }
        }
        findViewById<Button>(R.id.btnStyle1).setOnClickListener { prefs.edit().putInt("bubble_style", 1).apply(); FloatingBubbleService.refreshAppearance() }
        findViewById<Button>(R.id.btnStyle2).setOnClickListener { prefs.edit().putInt("bubble_style", 2).apply(); FloatingBubbleService.refreshAppearance() }
        findViewById<Button>(R.id.btnStyle3).setOnClickListener { prefs.edit().putInt("bubble_style", 3).apply(); FloatingBubbleService.refreshAppearance() }
        findViewById<Button>(R.id.btnStyle4).setOnClickListener { prefs.edit().putInt("bubble_style", 4).apply(); FloatingBubbleService.refreshAppearance() }
        findViewById<Button>(R.id.btnDownloadVoices).setOnClickListener { VoiceSpeaker.openVoiceDownloader(this) }
        findViewById<Button>(R.id.btnChooseVoice).setOnClickListener {
            val vList = VoiceSpeaker.getAllWorldVoices()
            if (vList.isEmpty()) {
                Toast.makeText(this, "Tap Download to get Gujarati/Hindi/English voices", Toast.LENGTH_LONG).show()
                VoiceSpeaker.openVoiceDownloader(this)
                return@setOnClickListener
            }
            val labels = vList.map { v ->
                val lang = when (v.locale.language) { "gu" -> "🇮🇳 Gujarati"; "hi" -> "🇮🇳 Hindi"; else -> "🌍 English (${v.locale.country})" }
                val q = if (v.quality >= 400) "HD Neural" else "Standard"
                "$lang • $q (${v.name.takeLast(12)})"
            }.toTypedArray()
            android.app.AlertDialog.Builder(this)
                .setTitle("🎙️ Select World AI Voice (${vList.size} Free)")
                .setItems(labels) { _, idx ->
                    VoiceSpeaker.selectAndPreviewVoice(this, vList[idx])
                    tvLog.text = "Selected Voice: ${labels[idx]}"
                }
                .setNeutralButton("📥 Download More") { _, _ -> VoiceSpeaker.openVoiceDownloader(this) }
                .show()
        }

        findViewById<Button>(R.id.btnPickPhoto).setOnClickListener { photoPicker.launch("image/*") }
        val sbSize = findViewById<SeekBar>(R.id.sbBubbleSize); sbSize.progress = prefs.getInt("bubble_size", 58)
        sbSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { prefs.edit().putInt("bubble_size", p.coerceAtLeast(42)).apply(); FloatingBubbleService.refreshAppearance() }
            override fun onStartTrackingTouch(s: SeekBar?) {}; override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        findViewById<TextView>(R.id.btnHelpList).setOnClickListener { tvLog.scrollTo(0, 0); tvLog.text = "255+ Commands Active: Air gesture on/off | Cloud backup bhej | Data saver on | RAM clean kar | Research/Coder/Business/Teacher/Doctor/Writer agent | India/Ghana time | Speed dial 1-3 | Udhar | Budget | GST | EMI | Byaj | Mileage | BMI | Call | WhatsApp | OTP" }
        findViewById<Button>(R.id.btnSaveKey).setOnClickListener { val v = etApiKey.text.toString().trim(); prefs.edit().putString("api_key", v).putString("user_memory", v).apply(); Toast.makeText(this, "Profile Saved for Auto-Form!", Toast.LENGTH_SHORT).show() }
        btnAcc.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        btnOvr.setOnClickListener { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
        btnOtp.setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        findViewById<Button>(R.id.btnStartBubble).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))); return@setOnClickListener }
            val svc = Intent(this, FloatingBubbleService::class.java); if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc) else startService(svc); moveTaskToBack(true)
        }
        findViewById<Button>(R.id.btnSpeak).setOnClickListener {
            startActivity(Intent(this, VoiceBridgeActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK) }); return@setOnClickListener
            val sr = android.speech.SpeechRecognizer.createSpeechRecognizer(this)
            sr.setRecognitionListener(object : android.speech.RecognitionListener {
                override fun onReadyForSpeech(b: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(f: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() { tvLog.text = "⏳ Thinking..." }
                override fun onError(e: Int) { tvLog.text = "Tap again to speak"; sr.destroy() }
                override fun onResults(r: Bundle?) {
                    val spoken = r?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                    if (spoken.isNotEmpty()) { tvLog.text = "You: $spoken"; AgentBrain.executeGoal(this@MainActivity, spoken, { st -> runOnUiThread { tvLog.append("\n$st") } }) }
                    sr.destroy()
                }
                override fun onPartialResults(b: Bundle?) {}
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            sr.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply { putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN") })
        }
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA, Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS)
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        val needed = perms.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) ActivityCompat.requestPermissions(this, needed.toTypedArray(), 101)
    }
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 909) { if (resultCode == RESULT_OK) { isBioVerified = true; return }; finish() }
    }
    override fun onResume() {
        super.onResume()
        try {
            val accOn = (Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").contains(ComponentName(this, AgentAccessibilityService::class.java).flattenToString(), true)
            val otpOn = (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "").contains(ComponentName(this, OtpNotificationService::class.java).flattenToString(), true)
            btnAcc.text = if (accOn) "✅ Screen" else "❌ Screen"; btnOvr.text = if (Settings.canDrawOverlays(this)) "✅ Bubble" else "❌ Bubble"; btnOtp.text = if (otpOn) "✅ OTP" else "❌ OTP"
        } catch (_: Exception) {}
    }
}
