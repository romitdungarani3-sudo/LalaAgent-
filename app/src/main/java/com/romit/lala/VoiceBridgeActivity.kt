package com.romit.lala
import android.app.Activity
import android.content.Intent
import android.os.*
import android.speech.*

class VoiceBridgeActivity : Activity() {
    private var sr: SpeechRecognizer? = null
    private val h = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawableResource(android.R.color.transparent)
        startListeningCycle()
    }

    private fun startListeningCycle() {
        try { sr?.destroy() } catch (_: Exception) {}
        sr = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(b: Bundle?) { FloatingBubbleService.updateCard("🎙️ Bolo bhai... (ya 'bas')") }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(f: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() { FloatingBubbleService.updateCard("⚡ Processing...") }
                override fun onError(e: Int) { FloatingBubbleService.updateCard(""); finishAndRemoveTask() }
                override fun onResults(r: Bundle?) {
                    val cmd = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim() ?: ""
                    if (cmd.isEmpty() || cmd.equals("bas", true) || cmd.equals("bus", true) || cmd.equals("stop", true)) {
                        VoiceSpeaker.speak(applicationContext, "Thik che bhai!")
                        FloatingBubbleService.updateCard("")
                        finishAndRemoveTask()
                        return
                    }
                    FloatingBubbleService.updateCard(cmd)
                    AgentBrain.executeGoal(applicationContext, cmd, { st ->
                        FloatingBubbleService.updateCard(st)
                        if (st.startsWith("Done") || st.startsWith("▶️") || st.startsWith("💬") || st.startsWith("📄") || st.startsWith("🗑️")) {
                            h.postDelayed({ startListeningCycle() }, 1600L)
                        }
                    })
                }
                override fun onPartialResults(b: Bundle?) {
                    val p = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                    if (p.isNotEmpty()) FloatingBubbleService.updateCard("🎙️ $p")
                }
                override fun onEvent(t: Int, b: Bundle?) {}
            })
        }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        try { sr?.startListening(i) } catch (_: Exception) { finishAndRemoveTask() }
    }

    override fun onDestroy() { super.onDestroy(); h.removeCallbacksAndMessages(null); try { sr?.destroy() } catch (_: Exception) {} }
}
