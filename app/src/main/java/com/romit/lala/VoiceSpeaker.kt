package com.romit.lala

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

object VoiceSpeaker {
    private var tts: TextToSpeech? = null
    private var isReady = false
    private var pendingText: String? = null

    fun init(context: Context) {
        if (tts != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale("gu", "IN"))
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale("hi", "IN"))
                }
                tts?.setSpeechRate(1.0f)
                isReady = true
                pendingText?.let {
                    tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "lala_tts")
                    pendingText = null
                }
            }
        }
    }

    fun speak(context: Context, text: String) {
        if (tts == null) {
            pendingText = text
            init(context)
            return
        }
        if (isReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "lala_tts")
        } else {
            pendingText = text
        }
    }
}
