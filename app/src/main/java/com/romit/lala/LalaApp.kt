package com.romit.lala

import android.app.Application
import android.content.Context
import java.io.PrintWriter
import java.io.StringWriter

class LalaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
                    .edit()
                    .putString("last_crash_log", sw.toString().take(1500))
                    .apply()
            } catch (_: Exception) {}
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }
}
