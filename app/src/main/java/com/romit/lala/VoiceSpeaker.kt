package com.romit.lala
import android.content.Context
import android.content.Intent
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
                tts?.language = Locale("gu", "IN")
                applySavedVoice(ctx)
                ready = true
            }
        }
    }

    fun getAllWorldVoices(): List<Voice> {
        val all = tts?.voices ?: emptySet()
        return all.filter { it.locale.language in listOf("gu", "hi", "en") }
            .sortedWith(compareBy({ it.locale.language }, { -it.quality }, { it.name }))
    }

    fun selectAndPreviewVoice(ctx: Context, voice: Voice) {
        try {
            tts?.voice = voice
            ctx.getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
                .edit().putString("selected_voice_name", voice.name).apply()
            val sample = when (voice.locale.language) {
                "gu" -> "Kem cho bhai! Aa maro navo Gujarati AI voice che, tamne pasand aavyo?"
                "hi" -> "Aur bhai kya haal hai! Ye meri nayi Hindi AI voice hai, kaisi lagi?"
                else -> "Hey bro! This is my new English AI voice, ready to run your phone!"
            }
            speak(ctx, sample)
        } catch (_: Exception) {}
    }

    fun applySavedVoice(ctx: Context) {
        try {
            val prefs = ctx.getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
            val savedName = prefs.getString("selected_voice_name", "") ?: ""
            val voices = tts?.voices ?: emptySet()
            val chosen = if (savedName.isNotEmpty()) voices.firstOrNull { it.name == savedName } else null
            if (chosen != null) tts?.voice = chosen
            tts?.setPitch(prefs.getFloat("voice_pitch", 1.0f))
            tts?.setSpeechRate(prefs.getFloat("voice_rate", 0.98f))
        } catch (_: Exception) {}
    }

    fun openVoiceDownloader(ctx: Context) {
        try {
            ctx.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        } catch (_: Exception) {}
    }

    fun speak(ctx: Context, text: String) {
        if (text.isBlank()) return
        if (tts == null) init(ctx)
        if (ready) {
            try { tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "lala_world_voice") } catch (_: Exception) {}
        }
    }

    fun shutdown() { try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}; tts = null; ready = false }
}
