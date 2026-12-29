package com.romit.lala

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import kotlin.math.sqrt

class FloatingBubbleService : Service(), SensorEventListener {

    private lateinit var wm: WindowManager
    private lateinit var bubbleView: View
    private lateinit var edgeView: View
    private lateinit var listenOverlay: View
    private lateinit var tvBubbleBtn: TextView
    private lateinit var tvStatusCard: TextView
    private lateinit var tvLiveTranscript: TextView
    private var sr: SpeechRecognizer? = null
    private var listening = false
    private var glowAnim: ValueAnimator? = null
    private var sensorManager: SensorManager? = null
    private var lastShakeTime = 0L

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        VoiceSpeaker.init(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }

        val flag = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE

        edgeView = View(this)
        val bd = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            setStroke(16, Color.parseColor("#0A84FF"))
            cornerRadius = 65f
        }
        edgeView.background = bd
        edgeView.visibility = View.GONE
        wm.addView(edgeView, WindowManager.LayoutParams(-1, -1, flag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT))

        glowAnim = ValueAnimator.ofArgb(
            Color.parseColor("#0A84FF"),
            Color.parseColor("#BF5AF2"),
            Color.parseColor("#FF375F"),
            Color.parseColor("#30D158"),
            Color.parseColor("#0A84FF")
        ).apply {
            duration = 2200
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { bd.setStroke(16, it.animatedValue as Int) }
        }

        listenOverlay = LayoutInflater.from(this).inflate(R.layout.layout_listening_overlay, null)
        tvLiveTranscript = listenOverlay.findViewById(R.id.tvLiveTranscript)
        listenOverlay.findViewById<Button>(R.id.btnDoneListen).setOnClickListener {
            sr?.stopListening()
        }
        listenOverlay.findViewById<TextView>(R.id.btnCancelListen).setOnClickListener {
            sr?.cancel()
            listening = false
            listenOverlay.visibility = View.GONE
            setActiveEffect(false)
        }
        listenOverlay.visibility = View.GONE
        wm.addView(listenOverlay, WindowManager.LayoutParams(-1, -1, flag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT))

        bubbleView = LayoutInflater.from(this).inflate(R.layout.layout_floating_bubble, null)
        tvBubbleBtn = bubbleView.findViewById(R.id.tvBubbleBtn)
        tvStatusCard = bubbleView.findViewById(R.id.tvStatusCard)

        ObjectAnimator.ofFloat(tvBubbleBtn, "translationY", -8f, 8f).apply {
            duration = 1100
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            start()
        }

        val p = WindowManager.LayoutParams(-2, -2, flag, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            x = 20
        }
        wm.addView(bubbleView, p)
        setupSR()

        bubbleView.setOnTouchListener(object : View.OnTouchListener {
            var ix = 0; var iy = 0; var tx = 0f; var ty = 0f; var downTime = 0L
            override fun onTouch(v: View?, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        ix = p.x; iy = p.y; tx = e.rawX; ty = e.rawY; downTime = System.currentTimeMillis()
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        p.x = ix - (e.rawX - tx).toInt()
                        p.y = iy + (e.rawY - ty).toInt()
                        wm.updateViewLayout(bubbleView, p)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        val moved = Math.abs(e.rawX - tx) > 15 || Math.abs(e.rawY - ty) > 15
                        if (!moved) {
                            if (System.currentTimeMillis() - downTime > 600) {
                                val i = Intent(this@FloatingBubbleService, MainActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                startActivity(i)
                            } else {
                                startListeningNow()
                            }
                        }
                        return true
                    }
                }
                return false
            }
        })
        VoiceSpeaker.speak(this, "જી સર, લાલા એઆઈ તૈયાર છે. ફોન હલાવો અથવા મને દબાવો.")
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_ACCELEROMETER) {
            val x = event.values[0] / SensorManager.GRAVITY_EARTH
            val y = event.values[1] / SensorManager.GRAVITY_EARTH
            val z = event.values[2] / SensorManager.GRAVITY_EARTH
            val gForce = sqrt((x * x + y * y + z * z).toDouble()).toFloat()
            if (gForce > 2.3f) {
                val now = System.currentTimeMillis()
                if (now - lastShakeTime > 2000 && !listening) {
                    lastShakeTime = now
                    startListeningNow()
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun setActiveEffect(on: Boolean, txt: String = "") {
        if (on) {
            edgeView.visibility = View.VISIBLE
            if (glowAnim?.isStarted == false) glowAnim?.start()
            if (txt.isNotEmpty()) {
                tvStatusCard.text = txt
                tvStatusCard.visibility = View.VISIBLE
            }
        } else {
            edgeView.visibility = View.GONE
            glowAnim?.cancel()
            tvStatusCard.visibility = View.GONE
        }
    }

    private fun setupSR() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        sr = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(b: Bundle?) {
                    listening = true
                    tvLiveTranscript.text = "બોલો સર..."
                    listenOverlay.visibility = View.VISIBLE
                    setActiveEffect(true)
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(f: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {
                    listening = false
                    listenOverlay.visibility = View.GONE
                    setActiveEffect(true, "વિચારી રહ્યું છું...")
                }
                override fun onError(e: Int) {
                    listening = false
                    listenOverlay.visibility = View.GONE
                    setActiveEffect(false)
                }
                override fun onResults(r: Bundle?) {
                    listening = false
                    listenOverlay.visibility = View.GONE
                    val cmd = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                    if (cmd.isNotEmpty()) {
                        setActiveEffect(true, cmd)
                        AgentBrain.executeGoal(this@FloatingBubbleService, cmd) { st ->
                            tvStatusCard.text = st
                            if (st.startsWith("Done") || st.startsWith("Error") || st.startsWith("Safety")) {
                                Handler(Looper.getMainLooper()).postDelayed({ setActiveEffect(false) }, 2500)
                            }
                        }
                    } else {
                        setActiveEffect(false)
                    }
                }
                override fun onPartialResults(b: Bundle?) {
                    b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let {
                        if (it.isNotEmpty()) tvLiveTranscript.text = it
                    }
                }
                override fun onEvent(t: Int, b: Bundle?) {}
            })
        }
    }

    private fun startListeningNow() {
        if (sr == null) setupSR()
        if (listening) return
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "gu-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        try {
            sr?.startListening(i)
        } catch (e: Exception) {
            Toast.makeText(this, "Mic પરવાનગી Lala AI એપમાંથી આપો", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        sensorManager?.unregisterListener(this)
        sr?.destroy()
        glowAnim?.cancel()
        if (::bubbleView.isInitialized) wm.removeView(bubbleView)
        if (::edgeView.isInitialized) wm.removeView(edgeView)
        if (::listenOverlay.isInitialized) wm.removeView(listenOverlay)
    }
}
