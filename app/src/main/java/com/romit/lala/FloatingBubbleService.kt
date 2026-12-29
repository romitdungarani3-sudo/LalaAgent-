package com.romit.lala

import android.animation.ValueAnimator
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
import android.os.PowerManager
import android.speech.*
import android.view.*
import android.widget.*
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
    private val mainHandler = Handler(Looper.getMainLooper())
    private val autoDockRunnable = Runnable { dockToEdge() }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        VoiceSpeaker.init(this)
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
                        mainHandler.removeCallbacks(autoDockRunnable)
                        ix = bubbleParams.x; iy = bubbleParams.y; tx = e.rawX; ty = e.rawY; dt = System.currentTimeMillis()
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        bubbleParams.x = ix - (e.rawX - tx).toInt()
                        bubbleParams.y = iy + (e.rawY - ty).toInt()
                        try { wm.updateViewLayout(bv, bubbleParams) } catch (_: Exception) {}
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (Math.abs(e.rawX - tx) < 15 && Math.abs(e.rawY - ty) < 15) {
                            if (System.currentTimeMillis() - dt > 650) {
                                undockFromEdge()
                                startActivity(Intent(this@FloatingBubbleService, MainActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                            } else {
                                wakeUpScreen(); activateBubbleForCommand(true)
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
        VoiceSpeaker.speak(this, "Ji sir, Hey Lala boliye.")
        scheduleAutoDock()
        startPassiveWakeWordLoop()
    }

    private fun activateBubbleForCommand(speakGreeting: Boolean) {
        undockFromEdge()
        isActiveCommandMode = true
        showSideCard(true, "🎙️ Bolo sir...")
        if (speakGreeting) {
            VoiceSpeaker.speak(this, "Ji sir, boliye.")
        }
        restartRecognizer()
    }

    private fun startPassiveWakeWordLoop() {
        isActiveCommandMode = false
        mainHandler.postDelayed({ restartRecognizer() }, 400)
    }

    private fun restartRecognizer() {
        try {
            sr?.cancel()
            sr?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            })
        } catch (_: Exception) {}
    }

    private fun scheduleAutoDock() {
        mainHandler.removeCallbacks(autoDockRunnable)
        if (!isActiveCommandMode) {
            mainHandler.postDelayed(autoDockRunnable, 3000)
        }
    }

    private fun dockToEdge() {
        if (isActiveCommandMode || isDocked) return
        isDocked = true
        card.visibility = View.GONE
        val prefs = getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
        val sizeDp = prefs.getInt("bubble_size", 58)
        val halfPx = -(sizeDp * resources.displayMetrics.density * 0.48f).toInt()

        flContainer.animate().alpha(0.55f).setDuration(250).start()
        val startX = bubbleParams.x
        ValueAnimator.ofInt(startX, halfPx).apply {
            duration = 260
            addUpdateListener { a ->
                bubbleParams.x = a.animatedValue as Int
                try { wm.updateViewLayout(bv, bubbleParams) } catch (_: Exception) {}
            }
            start()
        }
    }

    private fun undockFromEdge() {
        mainHandler.removeCallbacks(autoDockRunnable)
        isDocked = false
        flContainer.animate().alpha(1.0f).setDuration(180).start()
        val startX = bubbleParams.x
        ValueAnimator.ofInt(startX, 14).apply {
            duration = 200
            addUpdateListener { a ->
                bubbleParams.x = a.animatedValue as Int
                try { wm.updateViewLayout(bv, bubbleParams) } catch (_: Exception) {}
            }
            start()
        }
    }

    fun applyCustomAppearance() {
        val prefs = getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
        val style = prefs.getInt("bubble_style", 4)
        val sizeDp = prefs.getInt("bubble_size", 58)
        val px = (sizeDp * resources.displayMetrics.density).toInt()

        val lp = flContainer.layoutParams
        lp.width = px
        lp.height = px
        flContainer.layoutParams = lp

        btn.textSize = (sizeDp * 0.44f)
        ivPhoto.visibility = View.GONE
        btn.visibility = View.VISIBLE

        when (style) {
            1 -> { flContainer.setBackgroundResource(R.drawable.bg_bubble_1); btn.text = "🤖" }
            2 -> { flContainer.setBackgroundResource(R.drawable.bg_bubble_2); btn.text = "🎧" }
            3 -> { flContainer.setBackgroundResource(R.drawable.bg_bubble_3); btn.text = "🔮" }
            5 -> {
                flContainer.setBackgroundResource(R.drawable.bg_bubble_4)
                val path = prefs.getString("bubble_photo", null)
                if (path != null && File(path).exists()) {
                    val rawBmp = BitmapFactory.decodeFile(path)
                    if (rawBmp != null) {
                        ivPhoto.setImageBitmap(getCircularBitmap(rawBmp))
                        ivPhoto.visibility = View.VISIBLE
                        btn.visibility = View.GONE
                    }
                }
            }
            else -> { flContainer.setBackgroundResource(R.drawable.bg_bubble_4); btn.text = "L"; btn.setTextColor(Color.parseColor("#F59E0B")) }
        }
    }

    private fun getCircularBitmap(bmp: Bitmap): Bitmap {
        val size = Math.min(bmp.width, bmp.height)
        val squared = Bitmap.createBitmap(bmp, (bmp.width - size) / 2, (bmp.height - size) / 2, size, size)
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = size / 2f
        canvas.drawCircle(r, r, r, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(squared, 0f, 0f, paint)
        return output
    }

    fun animateCursor(targetX: Float, targetY: Float) {
        cursorView.visibility = View.VISIBLE
        val startX = cursorParams.x.toFloat()
        val startY = cursorParams.y.toFloat()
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
        cursorView.animate().scaleX(1.35f).scaleY(1.35f).setDuration(160).withEndAction {
            cursorView.animate().scaleX(1.0f).scaleY(1.0f).setDuration(160).start()
        }.start()
        mainHandler.postDelayed({ cursorView.visibility = View.GONE }, 1400)
    }


    private fun wakeUpScreen() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isInteractive) {
                @Suppress("DEPRECATION")
                val wl = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                    "LalaAI:ShakeWakeLock"
                )
                wl.acquire(4000L)
            }
        } catch (_: Exception) {}
    }

    override fun onSensorChanged(e: SensorEvent?) {
        if (e?.sensor?.type == Sensor.TYPE_ACCELEROMETER) {
            val g = sqrt(((e.values[0]/9.81f)*(e.values[0]/9.81f) + (e.values[1]/9.81f)*(e.values[1]/9.81f) + (e.values[2]/9.81f)*(e.values[2]/9.81f)).toDouble()).toFloat()
            if (g > 2.3f && System.currentTimeMillis() - lastShake > 2000 && !isActiveCommandMode) {
                lastShake = System.currentTimeMillis()
                wakeUpScreen(); activateBubbleForCommand(true)
            }
        }
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    private fun showSideCard(on: Boolean, txt: String = "") {
        if (on) {
            ev.visibility = View.VISIBLE
            if (anim?.isStarted == false) anim?.start()
            if (txt.isNotEmpty()) {
                card.text = txt
                card.visibility = View.VISIBLE
            }
        } else {
            ev.visibility = View.GONE
            anim?.cancel()
            card.visibility = View.GONE
            scheduleAutoDock()
        }
    }

    private fun containsWakeWord(text: String): Boolean {
        val low = text.lowercase()
        return low.contains("lala") || low.contains("લાલા") || low.contains("लाला") || low.contains("la la")
    }

    private fun stripWakeWord(text: String): String {
        return text
            .replace(Regex("hey\s*lala", RegexOption.IGNORE_CASE), "")
            .replace(Regex("lala", RegexOption.IGNORE_CASE), "")
            .replace(Regex("la\s*la", RegexOption.IGNORE_CASE), "")
            .replace("લાલા", "")
            .replace("લाला", "")
            .trim()
    }

    private fun setupSR() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        sr = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(b: Bundle?) {
                    if (isActiveCommandMode) showSideCard(true, "🎙️ Bolo sir...")
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(f: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {
                    if (isActiveCommandMode) showSideCard(true, "⏳ Thinking...")
                }
                override fun onError(e: Int) {
                    if (isActiveCommandMode) {
                        isActiveCommandMode = false
                        showSideCard(false)
                    }
                    mainHandler.postDelayed({ restartRecognizer() }, 600)
                }
                override fun onResults(r: Bundle?) {
                    val spoken = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                    if (!isActiveCommandMode) {
                        if (containsWakeWord(spoken)) {
                            val extraCmd = stripWakeWord(spoken)
                            if (extraCmd.isNotEmpty()) {
                                undockFromEdge()
                                showSideCard(true, extraCmd)
                                runFinalCommand(extraCmd)
                            } else {
                                wakeUpScreen(); activateBubbleForCommand(true)
                            }
                        } else {
                            mainHandler.postDelayed({ restartRecognizer() }, 300)
                        }
                    } else {
                        isActiveCommandMode = false
                        val cmd = stripWakeWord(spoken)
                        if (cmd.isNotEmpty()) {
                            showSideCard(true, cmd)
                            runFinalCommand(cmd)
                        } else {
                            showSideCard(false)
                            startPassiveWakeWordLoop()
                        }
                    }
                }
                override fun onPartialResults(b: Bundle?) {
                    val partial = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                    if (!isActiveCommandMode && containsWakeWord(partial)) {
                        undockFromEdge()
                        showSideCard(true, "🎙️ Ji sir...")
                    } else if (isActiveCommandMode && partial.isNotEmpty()) {
                        card.text = "🎙️ $partial"
                    }
                }
                override fun onEvent(t: Int, b: Bundle?) {}
            })
        }
    }

    private fun runFinalCommand(cmd: String) {
        animateCursor(540f, 850f)
        AgentBrain.executeGoal(this, cmd) { st ->
            card.text = st
            if (st.startsWith("Done") || st.startsWith("Error") || st.startsWith("Safety")) {
                mainHandler.postDelayed({
                    showSideCard(false)
                    startPassiveWakeWordLoop()
                }, 1800)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy(); instance = null; mainHandler.removeCallbacks(autoDockRunnable)
        sm?.unregisterListener(this); sr?.destroy(); anim?.cancel()
        if (::bv.isInitialized) wm.removeView(bv); if (::ev.isInitialized) wm.removeView(ev); if (::cursorView.isInitialized) wm.removeView(cursorView)
    }
}
