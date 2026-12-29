package com.romit.lala
import android.animation.*
import android.app.Service
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.speech.*
import android.view.*
import android.widget.*
class FloatingBubbleService : Service() {
 private lateinit var wm: WindowManager
 private lateinit var bv: View
 private lateinit var ev: View
 private lateinit var btn: TextView
 private lateinit var card: TextView
 private var sr: SpeechRecognizer? = null
 private var listening = false
 private var anim: ValueAnimator? = null
 override fun onBind(i: Intent?): IBinder? = null
 override fun onCreate() {
  super.onCreate(); VoiceSpeaker.init(this); wm = getSystemService(WINDOW_SERVICE) as WindowManager
  val flag = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
  ev = View(this); val bd = GradientDrawable().apply { setColor(Color.TRANSPARENT); setStroke(14, Color.parseColor("#0A84FF")); cornerRadius = 65f }
  ev.background = bd; ev.visibility = View.GONE
  wm.addView(ev, WindowManager.LayoutParams(-1,-1,flag,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT))
  anim = ValueAnimator.ofArgb(Color.parseColor("#0A84FF"),Color.parseColor("#BF5AF2"),Color.parseColor("#FF375F"),Color.parseColor("#30D158"),Color.parseColor("#0A84FF")).apply { duration=2500; repeatCount=ValueAnimator.INFINITE; addUpdateListener { bd.setStroke(14, it.animatedValue as Int) } }
  bv = LayoutInflater.from(this).inflate(R.layout.layout_floating_bubble, null)
  btn = bv.findViewById(R.id.tvBubbleBtn); card = bv.findViewById(R.id.tvStatusCard)
  ObjectAnimator.ofFloat(btn,"translationY",-8f,8f).apply { duration=1200; repeatMode=ValueAnimator.REVERSE; repeatCount=ValueAnimator.INFINITE; start() }
  val p = WindowManager.LayoutParams(-2,-2,flag,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.END; x = 20 }
  wm.addView(bv, p); setupSR()
  bv.setOnTouchListener(object : View.OnTouchListener {
   var ix=0; var iy=0; var tx=0f; var ty=0f
   override fun onTouch(v: View?, e: MotionEvent): Boolean {
    when(e.action) {
     MotionEvent.ACTION_DOWN -> { ix=p.x; iy=p.y; tx=e.rawX; ty=e.rawY; return true }
     MotionEvent.ACTION_MOVE -> { p.x=ix-(e.rawX-tx).toInt(); p.y=iy+(e.rawY-ty).toInt(); wm.updateViewLayout(bv,p); return true }
     MotionEvent.ACTION_UP -> { if(Math.abs(e.rawX-tx)<12 && Math.abs(e.rawY-ty)<12) toggle(); return true }
    }; return false
   }
  })
  VoiceSpeaker.speak(this, "જી સર, લાલા એઆઈ તૈયાર છે.")
 }
 private fun glow(on: Boolean, txt: String = "") {
  if(on) { ev.visibility=View.VISIBLE; if(anim?.isStarted==false) anim?.start(); if(txt.isNotEmpty()){ card.text=txt; card.visibility=View.VISIBLE } }
  else { ev.visibility=View.GONE; anim?.cancel(); card.visibility=View.GONE }
 }
 private fun setupSR() {
  if(!SpeechRecognizer.isRecognitionAvailable(this)) return
  sr = SpeechRecognizer.createSpeechRecognizer(this).apply { setRecognitionListener(object : RecognitionListener {
   override fun onReadyForSpeech(b: Bundle?) { listening=true; btn.text="🎙️"; glow(true,"Listening...") }
   override fun onBeginningOfSpeech() {}; override fun onRmsChanged(f: Float) {}; override fun onBufferReceived(b: ByteArray?) {}
   override fun onEndOfSpeech() { listening=false; btn.text="⏳"; glow(true,"વિચારી રહ્યું છું...") }
   override fun onError(e: Int) { listening=false; btn.text="🤖"; glow(false) }
   override fun onResults(r: Bundle?) {
    listening=false; val cmd = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
    if(cmd.isNotEmpty()) { btn.text="⚡"; glow(true,cmd); AgentBrain.executeGoal(this@FloatingBubbleService,cmd){ st -> card.text=st; if(st.startsWith("Done")||st.startsWith("Error")||st.startsWith("Safety")){ btn.text="🤖"; Handler(Looper.getMainLooper()).postDelayed({glow(false)},2500) } } } else { btn.text="🤖"; glow(false) }
   }
   override fun onPartialResults(b: Bundle?) { b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { if(it.isNotEmpty()) card.text=it } }
   override fun onEvent(t: Int, b: Bundle?) {}
  }) }
 }
 private fun toggle() {
  if(sr==null) setupSR()
  if(listening){ sr?.stopListening(); listening=false; btn.text="🤖"; glow(false); return }
  val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply { putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); putExtra(RecognizerIntent.EXTRA_LANGUAGE,"gu-IN"); putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true) }
  try { sr?.startListening(i) } catch(e: Exception) { Toast.makeText(this,"Mic પરવાનગી Lala AI એપમાંથી આપો",Toast.LENGTH_SHORT).show() }
 }
 override fun onDestroy() { super.onDestroy(); sr?.destroy(); anim?.cancel(); if(::bv.isInitialized) wm.removeView(bv); if(::ev.isInitialized) wm.removeView(ev) }
}