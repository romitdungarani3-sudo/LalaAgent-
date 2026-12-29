package com.romit.lala

import android.animation.ObjectAnimator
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
    private lateinit var ev: View
    private lateinit var lo: View
    private lateinit var cursorView: TextView
    private lateinit var cursorParams: WindowManager.LayoutParams
    private lateinit var flContainer: FrameLayout
    private lateinit var ivPhoto: ImageView
    private lateinit var btn: TextView
    private lateinit var card: TextView
    private lateinit var liveTxt: TextView
    private var sr: SpeechRecognizer? = null
    private var listening = false
    private var anim: ValueAnimator? = null
    private var sm: SensorManager? = null
    private var lastShake = 0L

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
        val bd = GradientDrawable().apply { setColor(Color.TRANSPARENT); setStroke(16, Color.parseColor("#0A84FF")); cornerRadius = 65f }
        ev.background = bd; ev.visibility = View.GONE
        wm.addView(ev, WindowManager.LayoutParams(-1, -1, flag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT))

        anim = ValueAnimator.ofArgb(Color.parseColor("#0A84FF"), Color.parseColor("#BF5AF2"), Color.parseColor("#FF375F"), Color.parseColor("#30D158"), Color.parseColor("#0A84FF")).apply {
            duration = 2200; repeatCount = ValueAnimator.INFINITE; addUpdateListener { bd.setStroke(16, it.animatedValue as Int) }
        }

        cursorView = TextView(this).apply { text = "↖️"; textSize = 26f; visibility = View.GONE }
        cursorParams = WindowManager.LayoutParams(-2, -2, flag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START; x = 500; y = 900
        }
        wm.addView(cursorView, cursorParams)

        lo = LayoutInflater.from(this).inflate(R.layout.layout_listening_overlay, null)
        liveTxt = lo.findViewById(R.id.tvLiveTranscript)
        lo.findViewById<Button>(R.id.btnDoneListen).setOnClickListener { sr?.stopListening() }
        lo.findViewById<TextView>(R.id.btnCancelListen).setOnClickListener { sr?.cancel(); listening = false; lo.visibility = View.GONE; glow(false) }
        lo.visibility = View.GONE
        wm.addView(lo, WindowManager.LayoutParams(-1, -1, flag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT))

        bv = LayoutInflater.from(this).inflate(R.layout.layout_floating_bubble, null)
        flContainer = bv.findViewById(R.id.flBubbleContainer)
        ivPhoto = bv.findViewById(R.id.ivBubblePhoto)
        btn = bv.findViewById(R.id.tvBubbleBtn)
        card = bv.findViewById(R.id.tvStatusCard)

        ObjectAnimator.ofFloat(flContainer, "translationY", -7f, 7f).apply { duration = 1100; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE; start() }
        applyCustomAppearance()

        val p = WindowManager.LayoutParams(-2, -2, flag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.END; x = 20 }
        wm.addView(bv, p); setupSR()

        bv.setOnTouchListener(object : View.OnTouchListener {
            var ix = 0; var iy = 0; var tx = 0f; var ty = 0f; var dt = 0L
            override fun onTouch(v: View?, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { ix = p.x; iy = p.y; tx = e.rawX; ty = e.rawY; dt = System.currentTimeMillis(); return true }
                    MotionEvent.ACTION_MOVE -> { p.x = ix - (e.rawX - tx).toInt(); p.y = iy + (e.rawY - ty).toInt(); wm.updateViewLayout(bv, p); return true }
                    MotionEvent.ACTION_UP -> {
                        if (Math.abs(e.rawX - tx) < 15 && Math.abs(e.rawY - ty) < 15) {
                            if (System.currentTimeMillis() - dt > 600) startActivity(Intent(this@FloatingBubbleService, MainActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                            else startListen()
                        }
                        return true
                    }
                }
                return false
            }
        })
        VoiceSpeaker.speak(this, "Ji sir, Lala AI Pro ready hai.")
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
        val x = (bmp.width - size) / 2
        val y = (bmp.height - size) / 2
        val squared = Bitmap.createBitmap(bmp, x, y, size, size)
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
            duration = 320
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                cursorParams.x = (startX + (targetX - startX) * f).toInt()
                cursorParams.y = (startY + (targetY - startY) * f).toInt()
                try { wm.updateViewLayout(cursorView, cursorParams) } catch (_: Exception) {}
            }
            start()
        }
        cursorView.animate().scaleX(1.35f).scaleY(1.35f).setDuration(180).withEndAction {
            cursorView.animate().scaleX(1.0f).scaleY(1.0f).setDuration(180).start()
        }.start()
        Handler(Looper.getMainLooper()).postDelayed({ cursorView.visibility = View.GONE }, 1500)
    }

    override fun onSensorChanged(e: SensorEvent?) {
        if (e?.sensor?.type == Sensor.TYPE_ACCELEROMETER) {
            val g = sqrt(((e.values[0]/9.81f)*(e.values[0]/9.81f) + (e.values[1]/9.81f)*(e.values[1]/9.81f) + (e.values[2]/9.81f)*(e.values[2]/9.81f)).toDouble()).toFloat()
            if (g > 2.3f && System.currentTimeMillis() - lastShake > 2000 && !listening) { lastShake = System.currentTimeMillis(); startListen() }
        }
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    private fun glow(on: Boolean, txt: String = "") {
        if (on) { ev.visibility = View.VISIBLE; if (anim?.isStarted == false) anim?.start(); if (txt.isNotEmpty()) { card.text = txt; card.visibility = View.VISIBLE } }
        else { ev.visibility = View.GONE; anim?.cancel(); card.visibility = View.GONE }
    }

    private fun setupSR() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        sr = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(b: Bundle?) { listening = true; liveTxt.text = "Bolo sir..."; lo.visibility = View.VISIBLE; glow(true) }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(f: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() { listening = false; lo.visibility = View.GONE; glow(true, "Thinking...") }
                override fun onError(e: Int) { listening = false; lo.visibility = View.GONE; glow(false) }
                override fun onResults(r: Bundle?) {
                    listening = false; lo.visibility = View.GONE
                    val cmd = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                    if (cmd.isNotEmpty()) {
                        glow(true, cmd)
                        animateCursor(540f, 850f)
                        AgentBrain.executeGoal(this@FloatingBubbleService, cmd) { st ->
                            card.text = st
                            if (st.startsWith("Done") || st.startsWith("Error") || st.startsWith("Safety")) Handler(Looper.getMainLooper()).postDelayed({ glow(false) }, 2000)
                        }
                    } else glow(false)
                }
                override fun onPartialResults(b: Bundle?) { b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { if (it.isNotEmpty()) liveTxt.text = it } }
                override fun onEvent(t: Int, b: Bundle?) {}
            })
        }
    }

    private fun startListen() {
        if (sr == null) setupSR()
        if (listening) return
        try { sr?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply { putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN"); putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true) }) }
        catch (e: Exception) { Toast.makeText(this, "Mic permission Lala AI se dein", Toast.LENGTH_SHORT).show() }
    }

    override fun onDestroy() {
        super.onDestroy(); instance = null; sm?.unregisterListener(this); sr?.destroy(); anim?.cancel()
        if (::bv.isInitialized) wm.removeView(bv); if (::ev.isInitialized) wm.removeView(ev); if (::lo.isInitialized) wm.removeView(lo); if (::cursorView.isInitialized) wm.removeView(cursorView)
    }
}
