package com.romit.lala
import android.animation.ValueAnimator
import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.*
import android.media.*
import android.os.*
import android.speech.*
import android.view.*
import android.widget.*
import androidx.core.app.NotificationCompat
import java.io.File
import kotlin.math.sqrt

class FloatingBubbleService : Service(), SensorEventListener {
    companion object {
        var instance: FloatingBubbleService? = null
        fun updateCard(txt: String) { Handler(Looper.getMainLooper()).post { instance?.showSideCard(txt.isNotEmpty(), txt) } }
        fun moveCursorTo(x: Float, y: Float) { Handler(Looper.getMainLooper()).post { instance?.animateCursor(x, y) } }
        fun refreshAppearance() { Handler(Looper.getMainLooper()).post { instance?.applyCustomAppearance() } }
        fun toggleWakeWord(enable: Boolean) { Handler(Looper.getMainLooper()).post { instance?.setWakeWordState(enable) } }
        fun setAutoScroll(enable: Boolean) { Handler(Looper.getMainLooper()).post { instance?.toggleAutoScrollLoop(enable) } }
        fun setAntiTheft(enable: Boolean) { Handler(Looper.getMainLooper()).post { instance?.toggleTheftAlarm(enable) } }
        fun setLiveTalkMode(enable: Boolean) { Handler(Looper.getMainLooper()).post { instance?.toggleLiveConversation(enable) } }
    }
    private lateinit var wm: WindowManager; private lateinit var bv: View; private lateinit var bubbleParams: WindowManager.LayoutParams
    private lateinit var ev: View; private lateinit var cursorView: TextView; private lateinit var cursorParams: WindowManager.LayoutParams
    private lateinit var flContainer: FrameLayout; private lateinit var ivPhoto: ImageView; private lateinit var btn: TextView; private lateinit var card: TextView
    private var sr: SpeechRecognizer? = null; private var isActiveCommandMode = false; private var isDocked = false; private var anim: ValueAnimator? = null
    private var sm: SensorManager? = null; private var lastShake = 0L; private var lastFlip = 0L; private var hasAlertedFullCharge = false
    private var autoScrollActive = false; private var antiTheftArmed = false; private var liveTalkActive = false
    private val mainHandler = Handler(Looper.getMainLooper()); private val autoDockRunnable = Runnable { dockToEdge() }
    private val heartbeatTask = object : Runnable { override fun run() { try { wm.updateViewLayout(bv, bubbleParams) } catch (_: Exception) {}; mainHandler.postDelayed(this, 900000L) } }
    private val autoScrollTask = object : Runnable { override fun run() { if (autoScrollActive) { AgentAccessibilityService.instance?.scrollDown(); mainHandler.postDelayed(this, 12000L) } } }
    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, i: Intent?) {
            when (i?.action) {
                Intent.ACTION_POWER_CONNECTED -> VoiceSpeaker.speak(this@FloatingBubbleService, "Charging connected sir.")
                Intent.ACTION_POWER_DISCONNECTED -> { hasAlertedFullCharge = false; VoiceSpeaker.speak(this@FloatingBubbleService, "Charger nikal gaya hai sir.") }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    if ((st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL) && lvl >= 95 && !hasAlertedFullCharge) { hasAlertedFullCharge = true; VoiceSpeaker.speak(this@FloatingBubbleService, "Sir, battery $lvl percent ho gayi hai!") }
                }
                Intent.ACTION_BATTERY_LOW -> { setWakeWordState(false); VoiceSpeaker.speak(this@FloatingBubbleService, "Battery kam hai sir, eco saver on.") }
            }
        }
    }
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY
    override fun onCreate() {
        super.onCreate(); instance = this; startForegroundNotification(); VoiceSpeaker.init(this)
        try { val f = IntentFilter().apply { addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED); addAction(Intent.ACTION_BATTERY_CHANGED); addAction(Intent.ACTION_BATTERY_LOW) }; if (Build.VERSION.SDK_INT >= 33) registerReceiver(powerReceiver, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(powerReceiver, f) } catch (_: Exception) {}
        wm = getSystemService(WINDOW_SERVICE) as WindowManager; sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        val flag = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        ev = View(this); val bd = GradientDrawable().apply { setColor(Color.TRANSPARENT); setStroke(14, Color.parseColor("#0A84FF")); cornerRadius = 65f }
        ev.background = bd; ev.visibility = View.GONE
        wm.addView(ev, WindowManager.LayoutParams(-1, -1, flag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT))
        anim = ValueAnimator.ofArgb(Color.parseColor("#0A84FF"), Color.parseColor("#BF5AF2"), Color.parseColor("#FF375F"), Color.parseColor("#30D158"), Color.parseColor("#0A84FF")).apply { duration = 2200; repeatCount = ValueAnimator.INFINITE; addUpdateListener { bd.setStroke(14, it.animatedValue as Int) } }
        cursorView = TextView(this).apply { text = "↖️"; textSize = 24f; visibility = View.GONE }
        cursorParams = WindowManager.LayoutParams(-2, -2, flag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = 500; y = 900 }
        wm.addView(cursorView, cursorParams)
        bv = LayoutInflater.from(this).inflate(R.layout.layout_floating_bubble, null)
        flContainer = bv.findViewById(R.id.flBubbleContainer); ivPhoto = bv.findViewById(R.id.ivBubblePhoto); btn = bv.findViewById(R.id.tvBubbleBtn); card = bv.findViewById(R.id.tvStatusCard)
        applyCustomAppearance()
        bubbleParams = WindowManager.LayoutParams(-2, -2, flag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.END; x = 12 }
        wm.addView(bv, bubbleParams); setupSR()
        bv.setOnTouchListener(object : View.OnTouchListener {
            var ix = 0; var iy = 0; var tx = 0f; var ty = 0f; var dt = 0L
            override fun onTouch(v: View?, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { mainHandler.removeCallbacks(autoDockRunnable); ix = bubbleParams.x; iy = bubbleParams.y; tx = e.rawX; ty = e.rawY; dt = System.currentTimeMillis(); return true }
                    MotionEvent.ACTION_MOVE -> { bubbleParams.x = ix - (e.rawX - tx).toInt(); bubbleParams.y = (iy + (e.rawY - ty).toInt()).coerceIn(-850, 850); try { wm.updateViewLayout(bv, bubbleParams) } catch (_: Exception) {}; return true }
                    MotionEvent.ACTION_UP -> {
                        if (Math.abs(e.rawX - tx) < 15 && Math.abs(e.rawY - ty) < 15) {
                            if (System.currentTimeMillis() - dt > 650) { undockFromEdge(); startActivity(Intent(this@FloatingBubbleService, VoiceBridgeActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK) }) }
                            else { try { sr?.cancel() } catch (_: Exception) {}; startActivity(Intent(this@FloatingBubbleService, VoiceBridgeActivity::class.java) }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK) })
                        } else scheduleAutoDock(); return true
                    }
                }; return false
            }
        })
        VoiceSpeaker.speak(this, "Kem cho bhai! Taro dost Lala ready che."); scheduleAutoDock(); mainHandler.postDelayed(heartbeatTask, 900000L)
        if (isWakeWordEnabled()) startPassiveWakeWordLoop()
    }
    private fun isWakeWordEnabled(): Boolean = getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE).getBoolean("wake_word_on", false)
    fun setWakeWordState(enable: Boolean) { getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE).edit().putBoolean("wake_word_on", enable).apply(); if (enable) startPassiveWakeWordLoop() else { isActiveCommandMode = false; try { sr?.cancel() } catch (_: Exception) {} } }
    fun toggleAutoScrollLoop(enable: Boolean) { autoScrollActive = enable; mainHandler.removeCallbacks(autoScrollTask); if (enable) mainHandler.postDelayed(autoScrollTask, 12000L) }
    fun toggleTheftAlarm(enable: Boolean) { antiTheftArmed = enable }
    fun toggleLiveConversation(enable: Boolean) { liveTalkActive = enable; if (enable) mainHandler.postDelayed({ activateBubbleForCommand(false) }, 1200) }
    private fun activateBubbleForCommand(speak: Boolean) { undockFromEdge(); isActiveCommandMode = true; showSideCard(true, "🎙️ Bolo sir..."); if (speak) { VoiceSpeaker.speak(this, "Ha bhai bol, shu kaam che?"); mainHandler.postDelayed({ restartRecognizer() }, 950) } else restartRecognizer() }
    private fun startPassiveWakeWordLoop() { if (isWakeWordEnabled()) { isActiveCommandMode = false; mainHandler.postDelayed({ restartRecognizer() }, 450) } }
    private fun restartRecognizer() { mainHandler.post { try { sr?.cancel(); mainHandler.postDelayed({ try { sr?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply { putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN"); putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true); putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true) }) } catch (_: Exception) {} }, 150) } catch (_: Exception) {} } }
    private fun startForegroundNotification() {
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("lala_ai", "Lala AI", NotificationManager.IMPORTANCE_LOW))
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        try { val n1 = NotificationCompat.Builder(this, "lala_ai").setContentTitle("Lala AI Pro Active").setSmallIcon(R.drawable.ic_lala_launcher).setContentIntent(pi).setOngoing(true).build(); val hasMic = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED; if (Build.VERSION.SDK_INT >= 30 && hasMic) startForeground(1001, n1, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(1001, n1) } catch (_: Exception) {}
    }
    private fun scheduleAutoDock() { mainHandler.removeCallbacks(autoDockRunnable); if (!isActiveCommandMode) mainHandler.postDelayed(autoDockRunnable, 3000) }
    private fun dockToEdge() { if (isActiveCommandMode || isDocked) return; isDocked = true; anim?.cancel(); card.visibility = View.GONE; val dp = getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE).getInt("bubble_size", 58); bubbleParams.x = -(dp * resources.displayMetrics.density * 0.48f).toInt(); flContainer.alpha = 0.55f; try { wm.updateViewLayout(bv, bubbleParams) } catch (_: Exception) {} }
    private fun undockFromEdge() { mainHandler.removeCallbacks(autoDockRunnable); isDocked = false; flContainer.alpha = 1.0f; bubbleParams.x = 14; try { wm.updateViewLayout(bv, bubbleParams) } catch (_: Exception) {} }
    fun applyCustomAppearance() {
        val prefs = getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE); val style = prefs.getInt("bubble_style", 4); val sizeDp = prefs.getInt("bubble_size", 58)
        val px = (sizeDp * resources.displayMetrics.density).toInt(); flContainer.layoutParams = flContainer.layoutParams.apply { width = px; height = px }
        btn.textSize = sizeDp * 0.44f; ivPhoto.visibility = View.GONE; btn.visibility = View.VISIBLE
        when (style) {
            1 -> { flContainer.setBackgroundResource(R.drawable.bg_bubble_1); btn.text = "🤖" }
            2 -> { flContainer.setBackgroundResource(R.drawable.bg_bubble_2); btn.text = "🎧" }
            3 -> { flContainer.setBackgroundResource(R.drawable.bg_bubble_3); btn.text = "🔮" }
            5 -> { flContainer.setBackgroundResource(R.drawable.bg_bubble_4); prefs.getString("bubble_photo", null)?.let { p -> if (File(p).exists()) BitmapFactory.decodeFile(p, BitmapFactory.Options().apply { inSampleSize = 8 })?.let { ivPhoto.setImageBitmap(it); ivPhoto.visibility = View.VISIBLE; btn.visibility = View.GONE } } }
            else -> { flContainer.setBackgroundResource(R.drawable.bg_bubble_4); btn.text = "🥟" }
        }
    }
    fun animateCursor(tx: Float, ty: Float) { cursorView.visibility = View.VISIBLE; cursorParams.x = tx.toInt(); cursorParams.y = ty.toInt(); try { wm.updateViewLayout(cursorView, cursorParams) } catch (_: Exception) {}; mainHandler.postDelayed({ cursorView.visibility = View.GONE }, 1000) }
    override fun onSensorChanged(e: SensorEvent?) {
        if (e?.sensor?.type == Sensor.TYPE_ACCELEROMETER && e.values.size >= 3) {
            if (e.values[2] < -8.8f && !isActiveCommandMode && System.currentTimeMillis() - lastFlip > 5000) { lastFlip = System.currentTimeMillis(); try { (getSystemService(Context.AUDIO_SERVICE) as AudioManager).ringerMode = AudioManager.RINGER_MODE_SILENT } catch (_: Exception) {} }
            val g = sqrt(((e.values[0]/9.81f)*(e.values[0]/9.81f) + (e.values[1]/9.81f)*(e.values[1]/9.81f) + (e.values[2]/9.81f)*(e.values[2]/9.81f)).toDouble()).toFloat()
            if (antiTheftArmed && g > 1.45f) { try { val tg = ToneGenerator(AudioManager.STREAM_ALARM, 100); tg.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 2500); mainHandler.postDelayed({ try { tg.release() } catch (_: Exception) {} }, 2600); VoiceSpeaker.speak(this, "Alert! Chor!") } catch (_: Exception) {}; return }
            if (g > 2.75f && System.currentTimeMillis() - lastShake > 2000 && !isActiveCommandMode) { lastShake = System.currentTimeMillis(); activateBubbleForCommand(true) }
        }
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    private fun showSideCard(on: Boolean, txt: String = "") { if (on) { flContainer.animate().scaleX(1.15f).scaleY(1.15f).rotation(6f).setDuration(260).withEndAction { flContainer.animate().rotation(-6f).setDuration(260).start() }.start(); ev.visibility = View.VISIBLE; if (anim?.isStarted == false) anim?.start(); if (txt.isNotEmpty()) { card.text = txt; card.visibility = View.VISIBLE } } else { flContainer.animate().scaleX(1.0f).scaleY(1.0f).rotation(0f).setDuration(200).start(); ev.visibility = View.GONE; anim?.cancel(); card.visibility = View.GONE; scheduleAutoDock() } }
    private fun getBotName(): String = (getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE).getString("custom_bot_name", "lala") ?: "lala").lowercase()
    private fun hasWake(t: String): Boolean = t.lowercase().let { it.contains("lala") || it.contains("la la") || it.contains(getBotName()) }
    private fun stripWake(t: String): String = t.replace(Regex("hey\\s*lala|lala|la\\s*la|" + Regex.escape(getBotName()), RegexOption.IGNORE_CASE), "").trim()
    private fun setupSR() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        sr = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(b: Bundle?) { if (isActiveCommandMode) showSideCard(true, "🎙️ Bolo sir...") }
                override fun onBeginningOfSpeech() {}; override fun onRmsChanged(f: Float) {}; override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() { if (isActiveCommandMode) showSideCard(true, "⏳ Thinking...") }
                override fun onError(e: Int) { if (isActiveCommandMode) { isActiveCommandMode = false; showSideCard(false) }; if (isWakeWordEnabled()) mainHandler.postDelayed({ restartRecognizer() }, 600) }
                override fun onResults(r: Bundle?) {
                    val s = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                    if (!isActiveCommandMode) { if (hasWake(s)) { val ex = stripWake(s); if (ex.isNotEmpty()) { undockFromEdge(); showSideCard(true, ex); runCmd(ex) } else { try { sr?.cancel() } catch (_: Exception) {}; startActivity(Intent(this@FloatingBubbleService, VoiceBridgeActivity::class.java) }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK) }) } else if (isWakeWordEnabled()) mainHandler.postDelayed({ restartRecognizer() }, 300) }
                    else { isActiveCommandMode = false; val c = stripWake(s); if (c.isNotEmpty()) { showSideCard(true, c); runCmd(c) } else { showSideCard(false); startPassiveWakeWordLoop() } }
                }
                override fun onPartialResults(b: Bundle?) { val p = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""; if (isActiveCommandMode && p.isNotEmpty()) card.text = "🎙️ $p" }
                override fun onEvent(t: Int, b: Bundle?) {}
            })
        }
    }
    private fun runCmd(cmd: String) {
        animateCursor(540f, 850f)
        AgentBrain.executeGoal(this, cmd, { st ->
            mainHandler.post { card.text = st }
            if (st.startsWith("Done") || st.startsWith("Error") || st.startsWith("Safety")) mainHandler.postDelayed({ if (liveTalkActive) activateBubbleForCommand(false) else { showSideCard(false); startPassiveWakeWordLoop() } }, 1800)
        })
    }
    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); bubbleParams.x = 12; bubbleParams.y = 0; try { wm.updateViewLayout(bv, bubbleParams) } catch (_: Exception) {} }
    override fun onTaskRemoved(rootIntent: Intent?) { val pi = PendingIntent.getService(applicationContext, 1, Intent(applicationContext, FloatingBubbleService::class.java), PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE); (getSystemService(Context.ALARM_SERVICE) as AlarmManager).set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 1000, pi); super.onTaskRemoved(rootIntent) }
    override fun onDestroy() { super.onDestroy(); instance = null; mainHandler.removeCallbacksAndMessages(null); try { unregisterReceiver(powerReceiver) } catch (_: Exception) {}; sm?.unregisterListener(this); sr?.destroy(); anim?.cancel(); VoiceSpeaker.shutdown(); if (::bv.isInitialized) wm.removeView(bv); if (::ev.isInitialized) wm.removeView(ev); if (::cursorView.isInitialized) wm.removeView(cursorView) }
}
