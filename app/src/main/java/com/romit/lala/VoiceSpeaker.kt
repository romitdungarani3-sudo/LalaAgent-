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
                tts?.setLanguage(Locale("hi", "IN"))
                tts?.setSpeechRate(1.1f)
                ready = true
                pending?.let { tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "tts"); pending = null }
            }
        }
    }

    fun speak(ctx: Context, txt: String) {
        if (tts == null) { pending = txt; init(ctx); return }
        if (ready) tts?.speak(txt, TextToSpeech.QUEUE_FLUSH, null, "tts") else pending = txt
    }
}
