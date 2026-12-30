package com.romit.lala
import android.app.*
import android.content.*
import android.graphics.*
import android.media.AudioManager
import android.os.*
import android.view.KeyEvent
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.*
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizer
import kotlinx.coroutines.*
import java.io.File
import java.net.URL
import java.util.concurrent.Executors
import kotlin.math.hypot

class AirGestureService : Service(), LifecycleOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    private val camExecutor = Executors.newSingleThreadExecutor()
    private var recognizer: GestureRecognizer? = null
    private var lastActionTime = 0L; private var prevWristY = -1f
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate(); lifecycleRegistry.currentState = Lifecycle.State.CREATED
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("lala_air", "Air Gesture", NotificationManager.IMPORTANCE_LOW))
        try { val n2 = NotificationCompat.Builder(this, "lala_air").setContentTitle("Lala 7-Gesture AI").setSmallIcon(R.drawable.ic_lala_launcher).build(); if (checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) { stopSelf(); return }; if (Build.VERSION.SDK_INT >= 30) startForeground(1002, n2, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA) else startForeground(1002, n2) } catch (_: Exception) {}
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val mf = File(filesDir, "gesture_recognizer.task")
                if (!mf.exists()) URL("https://storage.googleapis.com/mediapipe-models/gesture_recognizer/gesture_recognizer/float16/1/gesture_recognizer.task").openStream().use { i -> mf.outputStream().use { o -> i.copyTo(o) } }
                val opts = GestureRecognizer.GestureRecognizerOptions.builder().setBaseOptions(BaseOptions.builder().setModelAssetPath(mf.absolutePath).build()).setNumHands(1).setRunningMode(RunningMode.IMAGE).build()
                recognizer = GestureRecognizer.createFromOptions(this@AirGestureService, opts)
                withContext(Dispatchers.Main) { lifecycleRegistry.currentState = Lifecycle.State.STARTED; startCam(); VoiceSpeaker.speak(this@AirGestureService, "7 gesture hand control active sir!") }
            } catch (_: Exception) {}
        }
    }
    private fun startCam() {
        val f = ProcessCameraProvider.getInstance(this)
        f.addListener({ try { val p = f.get(); val a = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build().also { it.setAnalyzer(camExecutor) { px -> runFrame(px) } }; p.unbindAll(); p.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, a) } catch (_: Exception) {} }, ContextCompat.getMainExecutor(this))
    }
    private fun runFrame(proxy: ImageProxy) {
        try {
        val ib = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tempC = (ib?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300) ?: 300) / 10.0
        if (tempC > 41.0) { VoiceSpeaker.speak(this, "Phone garam ho gaya hai sir, camera band kar raha hoon."); stopSelf(); return }
            val bmp = proxy.toBitmap()
            val m = Matrix().apply { postRotate(proxy.imageInfo.rotationDegrees.toFloat()); postScale(-1f, 1f) }
            val rot = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (rot != bmp) bmp.recycle()
            val res = recognizer?.recognize(BitmapImageBuilder(rot).build()) ?: return
            if (res.landmarks().isNotEmpty()) {
                val lm = res.landmarks()[0]; val wrist = lm[0]; val thumb = lm[4]; val idx = lm[8]
                val cx = (idx.x() * 1080f).coerceIn(50f, 1030f); val cy = (idx.y() * 2200f).coerceIn(100f, 2100f)
                FloatingBubbleService.moveCursorTo(cx, cy)
                val g = if (res.gestures().isNotEmpty() && res.gestures()[0].isNotEmpty()) res.gestures()[0][0].categoryName() else "None"
                val now = System.currentTimeMillis(); val srv = AgentAccessibilityService.instance
                if (srv != null && now - lastActionTime > 1200L) {
                    val pinch = hypot((thumb.x() - idx.x()).toDouble(), (thumb.y() - idx.y()).toDouble())
                    when {
                        pinch < 0.045 -> { lastActionTime = now; srv.tapXY(cx, cy) }
                        g == "Thumb_Up" -> { lastActionTime = now; srv.doubleTapCenter() }
                        g == "Thumb_Down" -> { lastActionTime = now; srv.goBack() }
                        g == "Victory" -> { lastActionTime = now; srv.takeScreenshot() }
                        g == "Closed_Fist" -> { lastActionTime = now; srv.goHome() }
                        g == "Open_Palm" -> { lastActionTime = now; val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager; am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) }
                        prevWristY > 0f && (prevWristY - wrist.y()) > 0.18f -> { lastActionTime = now; srv.scrollDown() }
                        prevWristY > 0f && (wrist.y() - prevWristY) > 0.18f -> { lastActionTime = now; srv.scrollUp() }
                    }
                }
                prevWristY = wrist.y()
            }
        } catch (_: Exception) {} finally { proxy.close() }
    }
    override fun onDestroy() { super.onDestroy(); lifecycleRegistry.currentState = Lifecycle.State.DESTROYED; try { recognizer?.close() } catch (_: Exception) {}; camExecutor.shutdown() }
}
