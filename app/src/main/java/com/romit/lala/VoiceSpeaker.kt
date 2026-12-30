package com.romit.lala

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

object VoiceSpeaker {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    fun init(ctx: Context) {
        if (tts != null) return
        tts = TextToSpeech(ctx.applicationContext) { st ->
            if (st == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale("hi", "IN")); if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) tts?.setLanguage(Locale.ENGLISH)
                val p = ctx.getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
                tts?.setPitch(p.getFloat("tts_pitch", 1.0f))
                tts?.setSpeechRate(p.getFloat("tts_rate", 1.08f))
                ready = true
                pending?.let { tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "tts"); pending = null }
            }
        }
    }

    fun setVoiceStyle(ctx: Context, pitch: Float, rate: Float) {
        ctx.getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE).edit()
            .putFloat("tts_pitch", pitch).putFloat("tts_rate", rate).apply()
        tts?.setPitch(pitch.coerceIn(0.5f, 2.0f))
        tts?.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
    }

    fun speak(ctx: Context, txt: String) {
        if (txt.isBlank()) return
        val cleanSpoken = txt.replace(Regex("https?://\\S+"), "link").replace(Regex("[^\\p{L}\\p{N}\\s.,!?₹%-]"), " ").replace(Regex("\\s+"), " ").trim()
        if (cleanSpoken.isEmpty()) return
        if (tts == null) { pending = txt; init(ctx); return }
        if (ready) val safeTxt = cleanSpoken.take(3500); tts?.speak(safeTxt, TextToSpeech.QUEUE_FLUSH, null, "tts") else pending = txt
    }

    fun shutdown() { try { tts?.stop(); tts?.shutdown(); tts = null; ready = false } catch (_: Exception) {} }
}