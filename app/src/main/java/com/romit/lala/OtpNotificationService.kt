package com.romit.lala

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.regex.Pattern

class OtpNotificationService : NotificationListenerService() {
    companion object {
        var lastOtp: String? = null
        var otpTime: Long = 0L
        var lastNotification: String = "Abhi koi naya notification nahi hai sir."
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val e = sbn?.notification?.extras ?: return
        val title = e.getCharSequence("android.title")?.toString() ?: ""
        val body = e.getCharSequence("android.text")?.toString() ?: ""
        val combined = "$title: $body".trim()
        if (combined.length > 3) {
            lastNotification = combined.take(220)
        }
        if (combined.contains("otp", true) || combined.contains("verification", true) || combined.contains("pin", true)) {
            val m = Pattern.compile("\\b(\\d{4,6})\\b").matcher(combined)
            if (m.find()) { lastOtp = m.group(1); otpTime = System.currentTimeMillis() }
        }
    }

    override fun onListenerDisconnected() {
        if (android.os.Build.VERSION.SDK_INT >= 24) {
            try { requestRebind(android.content.ComponentName(this, OtpNotificationService::class.java)) } catch (_: Exception) {}
        }
    }
}
