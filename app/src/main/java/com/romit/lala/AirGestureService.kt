package com.romit.lala

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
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
    private var lastActionTime = 0L
    private var prevWristY = -1f
    private var curX = 540f
    private var curY = 1000f

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel("lala_air", "Air Gesture AI", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notif = NotificationCompat.Builder(this, "lala_air")
            .setContentTitle("Lala 7-Gesture AI Active")
            .setContentText("👍Like | ✌️Shot | ✊Home | ✋Pause | 🤏Click")
            .setSmallIcon(R.drawable.ic_lala_launcher).build()
        try { startForeground(1002, notif) } catch (_: Exception) {}

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val modelFile = File(filesDir, "gesture_recognizer.task")
                if (!modelFile.exists()) {
                    VoiceSpeaker.speak(this@AirGestureService, "Downloading advanced 7-gesture AI model sir...")
                    URL("https://storage.googleapis.com/mediapipe-models/gesture_recognizer/gesture_recognizer/float16/1/gesture_recognizer.task").openStream().use { inp -> modelFile.outputStream().use { out -> inp.copyTo(out) } }
                }
                val baseOpts = BaseOptions.builder().setModelAssetPath(modelFile.absolutePath).build()
                val opts = GestureRecognizer.GestureRecognizerOptions.builder()
                    .setBaseOptions(baseOpts).setNumHands(1).setRunningMode(RunningMode.IMAGE).build()
                recognizer = GestureRecognizer.createFromOptions(this@AirGestureService, opts)
                withContext(Dispatchers.Main) {
                    lifecycleRegistry.currentState = Lifecycle.State.STARTED
                    startFrontCamera()
                    VoiceSpeaker.speak(this@AirGestureService, "Updated 7-gesture hand control active sir!")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { VoiceSpeaker.speak(this@AirGestureService, "Gesture model error: ${e.message}") }
            }
        }
    }

    private fun startFrontCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                val analyzer = ImageAnalysis.Builder().setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build().also { it.setAnalyzer(camExecutor) { proxy -> processFrame(proxy) } }
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analyzer)
            } catch (_: Exception) {}
        }, ContextCompat.getMainExecutor(this))
    }

    private fun processFrame(proxy: ImageProxy) {
        try {
            val bmp = proxy.toBitmap()
            val matrix = Matrix().apply { postRotate(proxy.imageInfo.rotationDegrees.toFloat()); postScale(-1f, 1f) }
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            if (rotated != bmp) bmp.recycle()
            val mpImg = BitmapImageBuilder(rotated).build()
            val res = recognizer?.recognize(mpImg) ?: return

            if (res.landmarks().isNotEmpty()) {
                val lm = res.landmarks()[0]
                val wrist = lm[0]; val thumbTip = lm[4]; val indexTip = lm[8]
                curX = (indexTip.x() * 1080f).coerceIn(50f, 1030f)
                curY = (indexTip.y() * 2200f).coerceIn(100f, 2100f)
                FloatingBubbleService.moveCursorTo(curX, curY)

                val gesture = if (res.gestures().isNotEmpty() && res.gestures()[0].isNotEmpty()) res.gestures()[0][0].categoryName() else "None"
                val now = System.currentTimeMillis()
                val srv = AgentAccessibilityService.instance

                if (srv != null && now - lastActionTime > 1200L) {
                    val pinchDist = hypot((thumbTip.x() - indexTip.x()).toDouble(), (thumbTip.y() - indexTip.y()).toDouble())
                    when {
                        pinchDist < 0.045 -> { lastActionTime = now; srv.tapXY(curX, curY) }
                        gesture == "Thumb_Up" -> { lastActionTime = now; srv.doubleTapCenter() }
                        gesture == "Thumb_Down" -> { lastActionTime = now; srv.goBack() }
                        gesture == "Victory" -> { lastActionTime = now; srv.takeScreenshot() }
                        gesture == "Closed_Fist" -> { lastActionTime = now; srv.goHome() }
                        gesture == "Open_Palm" -> {
                            lastActionTime = now
                            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                        }
                        prevWristY > 0f && (prevWristY - wrist.y()) > 0.18f -> { lastActionTime = now; srv.scrollDown() }
                        prevWristY > 0f && (wrist.y() - prevWristY) > 0.18f -> { lastActionTime = now; srv.scrollUp() }
                    }
                }
                prevWristY = wrist.y()
            }
        } catch (_: Exception) {} finally { proxy.close() }
    }

    override fun onDestroy() {
        super.onDestroy()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        try { recognizer?.close() } catch (_: Exception) {}
        camExecutor.shutdown()
    }
}
