package com.romit.lala
import android.Manifest
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.text.method.ScrollingMovementMethod
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.*

class MainActivity : AppCompatActivity() {
    private lateinit var btnAcc: Button; private lateinit var btnOvr: Button; private lateinit var btnOtp: Button; private lateinit var tvLog: TextView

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
        try { setContentView(R.layout.activity_main) } catch (e: Exception) { val tv = TextView(this); tv.text = "UI Error: ${e.message}"; setContentView(tv); return }
        VoiceSpeaker.init(this)
        btnAcc = findViewById(R.id.btnGrantAcc); btnOvr = findViewById(R.id.btnGrantOverlay); btnOtp = findViewById(R.id.btnGrantOtp)
        tvLog = findViewById(R.id.tvLog); tvLog.movementMethod = ScrollingMovementMethod(); tvLog.setTextIsSelectable(true)
        val etApiKey = findViewById<EditText>(R.id.etApiKey); val prefs = getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
        etApiKey.setText(prefs.getString("user_memory", ""))
        val swWakeWord = findViewById<androidx.appcompat.widget.SwitchCompat>(R.id.swWakeWord); swWakeWord.isChecked = prefs.getBoolean("wake_word_on", false)
        swWakeWord.setOnCheckedChangeListener { _, isChecked -> FloatingBubbleService.toggleWakeWord(isChecked) }
        findViewById<Button>(R.id.btnSetMasterCode).setOnClickListener {
            val code = findViewById<EditText>(R.id.etMasterCode).text.toString().trim()
            if (code.length >= 2) { prefs.edit().putString("master_code", code).putBoolean("bot_unlocked", true).apply(); Toast.makeText(this, "Voice Lock Set: $code", Toast.LENGTH_SHORT).show() }
            else { prefs.edit().remove("master_code").putBoolean("bot_unlocked", true).apply(); Toast.makeText(this, "Lock Removed", Toast.LENGTH_SHORT).show() }
        }
        findViewById<Button>(R.id.btnStyle1).setOnClickListener { prefs.edit().putInt("bubble_style", 1).apply(); FloatingBubbleService.refreshAppearance() }
        findViewById<Button>(R.id.btnStyle2).setOnClickListener { prefs.edit().putInt("bubble_style", 2).apply(); FloatingBubbleService.refreshAppearance() }
        findViewById<Button>(R.id.btnStyle3).setOnClickListener { prefs.edit().putInt("bubble_style", 3).apply(); FloatingBubbleService.refreshAppearance() }
        findViewById<Button>(R.id.btnStyle4).setOnClickListener { prefs.edit().putInt("bubble_style", 4).apply(); FloatingBubbleService.refreshAppearance() }
        var airOn = false
        findViewById<Button>(R.id.btnQuickAir).setOnClickListener { airOn = !airOn; AgentBrain.executeGoal(this, if (airOn) "air gesture on" else "air gesture off", { st -> runOnUiThread { tvLog.text = st } }) }
        findViewById<Button>(R.id.btnQuickOppo).setOnClickListener { AgentBrain.executeGoal(this, "battery setting", { st -> runOnUiThread { tvLog.text = st } }) }
        findViewById<Button>(R.id.btnQuickBackup).setOnClickListener { AgentBrain.executeGoal(this, "cloud backup", { st -> runOnUiThread { tvLog.text = st } }) }
        findViewById<Button>(R.id.btnQuickYt).setOnClickListener { AgentBrain.executeGoal(this, "youtube open", { st -> runOnUiThread { tvLog.text = st } }) }
        findViewById<Button>(R.id.btnQuickWa).setOnClickListener { AgentBrain.executeGoal(this, "whatsapp open", { st -> runOnUiThread { tvLog.text = st } }) }
        findViewById<Button>(R.id.btnQuickBrief).setOnClickListener { AgentBrain.executeGoal(this, "daily briefing", { st -> runOnUiThread { tvLog.text = st } }) }

        findViewById<Button>(R.id.btnDownloadVoices).setOnClickListener { VoiceSpeaker.openVoiceDownloader(this) }
        findViewById<Button>(R.id.btnChooseVoice).setOnClickListener {
            val vList = VoiceSpeaker.getAllWorldVoices()
            if (vList.isEmpty()) { Toast.makeText(this, "Download Gujarati/Hindi/English voices", Toast.LENGTH_LONG).show(); VoiceSpeaker.openVoiceDownloader(this); return@setOnClickListener }
            val labels = vList.map { v ->
                val lang = when (v.locale.language) { "gu" -> "Gujarati"; "hi" -> "Hindi"; else -> "English (${v.locale.country})" }
                val q = if (v.quality >= 400) "HD Neural" else "Standard"
                "$lang - $q (${v.name.takeLast(10)})"
            }.toTypedArray()
            AlertDialog.Builder(this).setTitle("Select World AI Voice (${vList.size} Free)").setItems(labels) { _, idx ->
                VoiceSpeaker.selectAndPreviewVoice(this, vList[idx])
                tvLog.text = "Selected Voice: ${labels[idx]}"
            }.setNeutralButton("Download More") { _, _ -> VoiceSpeaker.openVoiceDownloader(this) }.show()
        }
        findViewById<Button>(R.id.btnPickPhoto).setOnClickListener { photoPicker.launch("image/*") }
        val sbSize = findViewById<SeekBar>(R.id.sbBubbleSize); sbSize.progress = prefs.getInt("bubble_size", 64)
        sbSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { prefs.edit().putInt("bubble_size", p.coerceAtLeast(42)).apply(); FloatingBubbleService.refreshAppearance() }
            override fun onStartTrackingTouch(s: SeekBar?) {}; override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        findViewById<TextView>(R.id.btnHelpList).setOnClickListener { tvLog.scrollTo(0, 0); tvLog.text = "1000+ Commands Active: Air gesture on/off | YouTube/TikTok/Instagram/WhatsApp | Search kar | Stop kar | 2 minute bhagav | Form/Captcha bhar | PDF bhej | Udhar | Budget | GST | EMI" }
        findViewById<Button>(R.id.btnSaveKey).setOnClickListener { val v = etApiKey.text.toString().trim(); prefs.edit().putString("api_key", v).putString("user_memory", v).apply(); Toast.makeText(this, "Profile Saved!", Toast.LENGTH_SHORT).show() }
        btnAcc.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        btnOvr.setOnClickListener { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
        btnOtp.setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        findViewById<Button>(R.id.btnStartBubble).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))); return@setOnClickListener }
            val svc = Intent(this, FloatingBubbleService::class.java); if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc) else startService(svc); moveTaskToBack(true)
        }
        findViewById<Button>(R.id.btnSpeak).setOnClickListener {
            startActivity(Intent(this, VoiceBridgeActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK) })
        }
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA, Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS)
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        val needed = perms.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) ActivityCompat.requestPermissions(this, needed.toTypedArray(), 101)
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
