package com.romit.lala

import android.animation.ValueAnimator
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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
        fun moveCursorTo(x: Float, y: Float) {
            Handler(Looper.getMainLooper()).post { instance?.animateCursor(x, y) }
        }
        fun refreshAppearance() {
            Handler(Looper.getMainLooper()).post { instance?.applyCustomAppearance() }
        }

        fun setAutoScroll(enable: Boolean) {
            Handler(Looper.getMainLooper()).post { instance?.toggleAutoScrollLoop(enable) }
        }

        fun setLiveTalkMode(enable: Boolean) {
            Handler(Looper.getMainLooper()).post { instance?.toggleLiveConversation(enable) }
        }

        fun setAntiTheft(enable: Boolean) {
            Handler(Looper.getMainLooper()).post { instance?.toggleTheftAlarm(enable) }
        }

        fun toggleWakeWord(enable: Boolean) {
            Handler(Looper.getMainLooper()).post { instance?.setWakeWordState(enable) }
        }
    }

    private lateinit var wm: WindowManager
    private lateinit var bv: View
    private lateinit var bubbleParams: WindowManager.LayoutParams
    private lateinit var ev: View
    private lateinit var cursorView: TextView
    private lateinit var cursorParams: WindowManager.LayoutParams
    private lateinit var flContainer: FrameLayout
    private lateinit var ivPhoto: ImageView
    private lateinit var btn: TextView
    private lateinit var card: TextView
    private var sr: SpeechRecognizer? = null
    private var isActiveCommandMode = false
    private var isDocked = false
    private var anim: ValueAnimator? = null
    private var sm: SensorManager? = null
    private var lastShake = 0L
    private var lastFlip = 0L
    private var lastChargeAlert = 0L
    private val mainHandler = Handler(Looper.getMainLooper())
    private val autoDockRunnable = Runnable { dockToEdge() }

    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onCreate() {
        super.onCreate()
        instance = this
        startForegroundNotification()
        VoiceSpeaker.init(this)
        try { registerReceiver(powerReceiver, android.content.IntentFilter().apply { addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED); addAction(Intent.ACTION_BATTERY_LOW); addAction(Intent.ACTION_BATTERY_CHANGED) }) } catch (_: Exception) {}
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }

        val flag = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE

        ev = View(this)
        val bd = GradientDrawable().apply { setColor(Color.TRANSPARENT); setStroke(12, Color.parseColor("#0A84FF")); cornerRadius = 65f }
        ev.background = bd; ev.visibility = View.GONE
        wm.addView(ev, WindowManager.LayoutParams(-1, -1, flag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT))

        anim = ValueAnimator.ofArgb(Color.parseColor("#0A84FF"), Color.parseColor("#BF5AF2"), Color.parseColor("#FF375F"), Color.parseColor("#30D158"), Color.parseColor("#0A84FF")).apply {
            duration = 2200; repeatCount = ValueAnimator.INFINITE; addUpdateListener { bd.setStroke(12, it.animatedValue as Int) }
        }

        cursorView = TextView(this).apply { text = "↖️"; textSize = 24f; visibility = View.GONE }
        cursorParams = WindowManager.LayoutParams(-2, -2, flag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START; x = 500; y = 900
        }
        wm.addView(cursorView, cursorParams)

        bv = LayoutInflater.from(this).inflate(R.layout.layout_floating_bubble, null)
        flContainer = bv.findViewById(R.id.flBubbleContainer)
        ivPhoto = bv.findViewById(R.id.ivBubblePhoto)
        btn = bv.findViewById(R.id.tvBubbleBtn)
        card = bv.findViewById(R.id.tvStatusCard)

        applyCustomAppearance()

        bubbleParams = WindowManager.LayoutParams(
            -2, -2, flag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            x = 12
        }
        wm.addView(bv, bubbleParams)
        setupSR()

        bv.setOnTouchListener(object : View.OnTouchListener {
            var ix = 0; var iy = 0; var tx = 0f; var ty = 0f; var dt = 0L
            override fun onTouch(v: View?, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        mainHandler.removeCallbacksAndMessages(null)
                        ix = bubbleParams.x; iy = bubbleParams.y; tx = e.rawX; ty = e.rawY; dt = System.currentTimeMillis()
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        bubbleParams.x = ix - (e.rawX - tx).toInt()
                        bubbleParams.y = (iy + (e.rawY - ty).toInt()).coerceIn(-850, 850)
                        try { wm.updateViewLayout(bv, bubbleParams) } catch (_: Exception) {}
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (Math.abs(e.rawX - tx) < 15 && Math.abs(e.rawY - ty) < 15) {
                            if (System.currentTimeMillis() - dt > 650) {
                                undockFromEdge()
                                startActivity(Intent(this@FloatingBubbleService, MainActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                            } else {
                                activateBubbleForCommand(true)
                            }
                        } else {
                            scheduleAutoDock()
                        }
                        return true
                    }
                }
                return false
            }
        })
        VoiceSpeaker.speak(this, "Ji sir, Lala AI active hai.")
        scheduleAutoDock()
        if (isWakeWordEnabled()) startPassiveWakeWordLoop()
    }

    private fun isWakeWordEnabled(): Boolean =
        getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE).getBoolean("wake_word_on", false)

    fun setWakeWordState(enable: Boolean) {
        getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE).edit().putBoolean("wake_word_on", enable).apply()
        if (enable) {
            VoiceSpeaker.speak(this, "Ji sir, Hey Lala wake word on kar diya hai.")
            startPassiveWakeWordLoop()
        } else {
            isActiveCommandMode = false
            try { sr?.cancel() } catch (_: Exception) {}
            VoiceSpeaker.speak(this, "Ji sir, wake word off kar diya hai.")
        }
    }

    private fun activateBubbleForCommand(speakGreeting: Boolean) {
        undockFromEdge()
        isActiveCommandMode = true
        showSideCard(true, "🎙️ Bolo sir...")
        if (speakGreeting) { VoiceSpeaker.speak(this, "Ji sir, boliye."); mainHandler.postDelayed({ restartRecognizer() }, 950) } else restartRecognizer()
    }

    private fun startPassiveWakeWordLoop() {
        if (!isWakeWordEnabled()) return
        isActiveCommandMode = false
        mainHandler.postDelayed({ if (isWakeWordEnabled()) restartRecognizer() }, 450)
    }

    private fun restartRecognizer() {
        mainHandler.post {
        try {
            sr?.cancel()
            mainHandler.postDelayed({ try { sr?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 450L)
            }) } catch (_: Exception) {} }, 150)
        } catch (_: Exception) {}
        }
    }

    private fun startForegroundNotification() {
        val channelId = "lala_ai_persistent"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(channelId, "Lala AI Active Service", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
        val openIntent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notif = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Lala AI Pro Active")
            .setContentText("Tap bubble, shake phone, or say Hey Lala")
            .setSmallIcon(R.drawable.ic_lala_launcher)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
        try { startForeground(1001, notif) } catch (_: Exception) {}
    }

    private fun wakeUpScreen() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isInteractive) {
                @Suppress("DEPRECATION")
                val wl = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE, "LalaAI:Wake")
                wl.acquire(4000L)
            }
        } catch (_: Exception) {}
        }
    }

    private fun scheduleAutoDock() {
        mainHandler.removeCallbacksAndMessages(null)
        if (!isActiveCommandMode) mainHandler.postDelayed(autoDockRunnable, 3000)
    }

    private fun dockToEdge() {
        if (isActiveCommandMode || isDocked) return
        isDocked = true; anim?.cancel()
        card.visibility = View.GONE
        val sizeDp = getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE).getInt("bubble_size", 58)
        val halfPx = -(sizeDp * resources.displayMetrics.density * 0.48f).toInt()
        flContainer.animate().alpha(0.55f).setDuration(250).start()
        ValueAnimator.ofInt(bubbleParams.x, halfPx).apply {
            duration = 260
            addUpdateListener { a -> bubbleParams.x = a.animatedValue as Int; try { wm.updateViewLayout(bv, bubbleParams) } catch (_: Exception) {} }
            start()
        }
    }

    private fun undockFromEdge() {
        mainHandler.removeCallbacksAndMessages(null)
        isDocked = false
        flContainer.animate().alpha(1.0f).setDuration(180).start()
        ValueAnimator.ofInt(bubbleParams.x, 14).apply {
            duration = 200
            addUpdateListener { a -> bubbleParams.x = a.animatedValue as Int; try { wm.updateViewLayout(bv, bubbleParams) } catch (_: Exception) {} }
            start()
        }
    }

    fun applyCustomAppearance() {
        val prefs = getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
        val style = prefs.getInt("bubble_style", 4)
        val sizeDp = prefs.getInt("bubble_size", 58)
        val px = (sizeDp * resources.displayMetrics.density).toInt()
        val lp = flContainer.layoutParams; lp.width = px; lp.height = px; flContainer.layoutParams = lp
        btn.textSize = (sizeDp * 0.44f); ivPhoto.visibility = View.GONE; btn.visibility = View.VISIBLE
        when (style) {
            1 -> { flContainer.setBackgroundResource(R.drawable.bg_bubble_1); btn.text = "🤖" }
            2 -> { flContainer.setBackgroundResource(R.drawable.bg_bubble_2); btn.text = "🎧" }
            3 -> { flContainer.setBackgroundResource(R.drawable.bg_bubble_3); btn.text = "🔮" }
            5 -> {
                flContainer.setBackgroundResource(R.drawable.bg_bubble_4)
                val path = prefs.getString("bubble_photo", null)
                if (path != null && File(path).exists()) {
                    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = 4 })?.let { ivPhoto.setImageBitmap(getCircularBitmap(it)); ivPhoto.visibility = View.VISIBLE; btn.visibility = View.GONE }
                }
            }
            else -> { flContainer.setBackgroundResource(R.drawable.bg_bubble_4); btn.text = "L"; btn.setTextColor(Color.parseColor("#F59E0B")) }
        }
    }

    private fun getCircularBitmap(bmp: Bitmap): Bitmap {
        val size = Math.min(bmp.width, bmp.height)
        val squared = Bitmap.createBitmap(bmp, (bmp.width - size) / 2, (bmp.height - size) / 2, size, size)
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output); val paint = Paint(Paint.ANTI_ALIAS_FLAG); val r = size / 2f
        canvas.drawCircle(r, r, r, paint); paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN); canvas.drawBitmap(squared, 0f, 0f, paint)
        return output
    }

    fun animateCursor(targetX: Float, targetY: Float) {
        cursorView.visibility = View.VISIBLE
        val startX = cursorParams.x.toFloat(); val startY = cursorParams.y.toFloat()
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 300
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                cursorParams.x = (startX + (targetX - startX) * f).toInt()
                cursorParams.y = (startY + (targetY - startY) * f).toInt()
                try { wm.updateViewLayout(cursorView, cursorParams) } catch (_: Exception) {}
            }
            start()
        }
        mainHandler.postDelayed({ cursorView.visibility = View.GONE }, 1400)
    }



    private var liveTalkActive = false
    private val powerReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(ctx: Context?, i: Intent?) {
            when (i?.action) {
                Intent.ACTION_POWER_CONNECTED -> VoiceSpeaker.speak(this@FloatingBubbleService, "Charging connected sir.")
                Intent.ACTION_POWER_DISCONNECTED -> VoiceSpeaker.speak(this@FloatingBubbleService, "Charger nikal gaya hai sir.")
                
                Intent.ACTION_BATTERY_CHANGED -> {
                    val lvl = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
                    val status = i.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
                    val isCharging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING || status == android.os.BatteryManager.BATTERY_STATUS_FULL
                    val guardOn = getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE).getBoolean("overcharge_guard", true)
                    if (guardOn && isCharging && lvl >= 95 && System.currentTimeMillis() - lastChargeAlert > 180000L) {
                        lastChargeAlert = System.currentTimeMillis()
                        VoiceSpeaker.speak(this@FloatingBubbleService, "Sir, battery $lvl percent ho gayi hai, charger nikal lijiye!")
                    }
                }

                Intent.ACTION_BATTERY_LOW -> VoiceSpeaker.speak(this@FloatingBubbleService, "Warning sir, battery kam hai.")
            }
        }
    }

    fun toggleLiveConversation(enable: Boolean) {
        liveTalkActive = enable
        if (enable) {
            VoiceSpeaker.speak(this, "Ji sir, main sun raha hoon, baat kijiye.")
            mainHandler.postDelayed({ activateBubbleForCommand(false) }, 1500)
        } else {
            VoiceSpeaker.speak(this, "Thik hai sir, phir milenge.")
        }
    }

    private var autoScrollActive = false
    private var antiTheftArmed = false
    private val autoScrollTask = object : Runnable {
        override fun run() {
            if (autoScrollActive) {
                AgentAccessibilityService.instance?.scrollDown()
                mainHandler.postDelayed(this, 12000L)
            }
        }
    }

    fun toggleAutoScrollLoop(enable: Boolean) {
        autoScrollActive = enable
        mainHandler.removeCallbacks(autoScrollTask)
        if (enable) {
            VoiceSpeaker.speak(this, "Ji sir, Reels auto scroll chalu kar diya hai.")
            mainHandler.postDelayed(autoScrollTask, 12000L)
        } else {
            VoiceSpeaker.speak(this, "Ji sir, auto scroll band kar diya hai.")
        }
    }

    fun toggleTheftAlarm(enable: Boolean) {
        antiTheftArmed = enable
        if (enable) {
            VoiceSpeaker.speak(this, "Anti theft siren active hai sir. Phone hilne par alarm bajega.")
        } else {
            VoiceSpeaker.speak(this, "Anti theft siren band kar diya hai sir.")
        }
    }

    override fun onSensorChanged(e: SensorEvent?) {
        if (e?.sensor?.type == Sensor.TYPE_ACCELEROMETER && e.values.size >= 3) {

            if (e.values[2] < -8.8f && !isActiveCommandMode && System.currentTimeMillis() - lastFlip > 5000) {
                lastFlip = System.currentTimeMillis()
                try {
                    val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
                    if (am.ringerMode != android.media.AudioManager.RINGER_MODE_SILENT) {
                        am.ringerMode = android.media.AudioManager.RINGER_MODE_SILENT
                    }
                } catch (_: Exception) {}
            }

            val g = sqrt(((e.values[0]/9.81f)*(e.values[0]/9.81f) + (e.values[1]/9.81f)*(e.values[1]/9.81f) + (e.values[2]/9.81f)*(e.values[2]/9.81f)).toDouble()).toFloat()

            if (antiTheftArmed && g > 1.45f) {
                try {
                    val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
                    am.setStreamVolume(android.media.AudioManager.STREAM_ALARM, am.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM), 0)
                    val tg = android.media.ToneGenerator(android.media.AudioManager.STREAM_ALARM, 100)
                    tg.startTone(android.media.ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 2500); mainHandler.postDelayed({ try { tg.release() } catch (_: Exception) {} }, 2600)
                    VoiceSpeaker.speak(this, "Alert! Chor! Phone mat chhuo!")
                } catch (_: Exception) {}
                return
            }

            if (g > 2.75f && System.currentTimeMillis() - lastShake > 2000 && !isActiveCommandMode) {
                lastShake = System.currentTimeMillis(); wakeUpScreen(); activateBubbleForCommand(true)
            }
        }
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    private fun showSideCard(on: Boolean, txt: String = "") {
        if (on) { ev.visibility = View.VISIBLE; if (anim?.isStarted == false) anim?.start(); if (txt.isNotEmpty()) { card.text = txt; card.visibility = View.VISIBLE } }
        else { ev.visibility = View.GONE; anim?.cancel(); card.visibility = View.GONE; scheduleAutoDock() }
    }

    private fun containsWakeWord(text: String): Boolean {
        val low = text.lowercase()
        return low.contains("lala") || low.contains("la la")
    }

    private fun stripWakeWord(text: String): String =
        text.replace(Regex("hey\s*lala|lala|la\s*la", RegexOption.IGNORE_CASE), "").trim()

    private fun setupSR() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        sr = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(b: Bundle?) { if (isActiveCommandMode) showSideCard(true, "🎙️ Bolo sir...") }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(f: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() { if (isActiveCommandMode) showSideCard(true, "⏳ Thinking...") }
                override fun onError(e: Int) {
                    if (isActiveCommandMode) { isActiveCommandMode = false; showSideCard(false) }
                    if (isWakeWordEnabled()) mainHandler.postDelayed({ restartRecognizer() }, 600)
                }
                override fun onResults(r: Bundle?) {
                    val spoken = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                    if (!isActiveCommandMode) {
                        if (containsWakeWord(spoken)) {
                            val extra = stripWakeWord(spoken)
                            if (extra.isNotEmpty()) { undockFromEdge(); showSideCard(true, extra); runFinalCommand(extra) }
                            else activateBubbleForCommand(true)
                        } else if (isWakeWordEnabled()) {
                            mainHandler.postDelayed({ restartRecognizer() }, 300)
                        }
                    } else {
                        isActiveCommandMode = false
                        val cmd = stripWakeWord(spoken)
                        if (cmd.isNotEmpty()) { showSideCard(true, cmd); runFinalCommand(cmd) }
                        else { showSideCard(false); startPassiveWakeWordLoop() }
                    }
                }
                override fun onPartialResults(b: Bundle?) {
                    val p = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                    if (!isActiveCommandMode && containsWakeWord(p)) { undockFromEdge(); showSideCard(true, "🎙️ Ji sir...") }
                    else if (isActiveCommandMode && p.isNotEmpty()) card.text = "🎙️ $p"
                }
                override fun onEvent(t: Int, b: Bundle?) {}
            })
        }
    }

    private fun runFinalCommand(cmd: String) {
        animateCursor(540f, 850f)
        AgentBrain.executeGoal(this, cmd) { st ->
            mainHandler.post { card.text = st }
            if (st.startsWith("Done") || st.startsWith("Error") || st.startsWith("Safety")) {
                mainHandler.postDelayed({ if (liveTalkActive) activateBubbleForCommand(false) else { showSideCard(false); startPassiveWakeWordLoop() } }, 1800)
            }
        }
    }


    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        bubbleParams.x = 12
        bubbleParams.y = 0
        try { wm.updateViewLayout(bv, bubbleParams) } catch (_: Exception) {}
    }

    override fun onDestroy() {
        super.onDestroy(); instance = null; mainHandler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(powerReceiver) } catch (_: Exception) {}
        sm?.unregisterListener(this); sr?.destroy(); anim?.cancel(); VoiceSpeaker.shutdown()
        if (::bv.isInitialized) wm.removeView(bv); if (::ev.isInitialized) wm.removeView(ev); if (::cursorView.isInitialized) wm.removeView(cursorView)
    }

