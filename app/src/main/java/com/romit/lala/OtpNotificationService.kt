package com.romit.lala
import android.service.notification.*
import java.util.regex.Pattern
class OtpNotificationService : NotificationListenerService() {
 companion object { var lastOtp: String? = null }
 override fun onNotificationPosted(sbn: StatusBarNotification?) {
  val e = sbn?.notification?.extras ?: return
  val t = (e.getCharSequence("android.text")?.toString() ?: "") + " " + (e.getCharSequence("android.title")?.toString() ?: "")
  if (t.contains("otp",true) || t.contains("code",true) || t.contains("aadhaar",true)) {
   val m = Pattern.compile("\\b(\\d{4,6})\\b").matcher(t)
   if (m.find()) lastOtp = m.group(1)
  }
 }
}