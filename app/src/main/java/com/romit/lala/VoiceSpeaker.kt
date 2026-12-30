package com.romit.lala
import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale

object VoiceSpeaker {
    private var tts: TextToSpeech? = null
    private var ready = false

    fun init(ctx: Context) {
        if (tts != null) return
        tts = TextToSpeech(ctx.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("hi", "IN")
                applyHumanVoice(ctx)
                ready = true
            }
        }
    }

    fun applyHumanVoice(ctx: Context) {
        try {
            val prefs = ctx.getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
            val wantMale = prefs.getBoolean("friend_male_voice", true)
            val voices = tts?.voices ?: emptySet()
            // Pick highest quality network/neural human voice available on device
            val best = voices.filter { it.locale.language in listOf("hi", "en") && !it.isNetworkConnectionRequired }
                .sortedByDescending { it.quality }
                .firstOrNull { v ->
                    val n = v.name.lowercase()
                    if (wantMale) (n.contains("male") || n.contains("-b") || n.contains("-d")) else (n.contains("female") || n.contains("-a") || n.contains("-c"))
                } ?: voices.filter { it.locale.language in listOf("hi", "en") }.maxByOrNull { it.quality }
            if (best != null) tts?.voice = best
            tts?.setPitch(if (wantMale) 0.94f else 1.06f)
            tts?.setSpeechRate(0.97f)
        } catch (_: Exception) {}
    }

    fun speak(ctx: Context, text: String) {
        if (text.isBlank()) return
        if (tts == null) init(ctx)
        if (ready) {
            try { tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "lala_friend") } catch (_: Exception) {}
        }
    }

    fun shutdown() { try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}; tts = null; ready = false }
}
