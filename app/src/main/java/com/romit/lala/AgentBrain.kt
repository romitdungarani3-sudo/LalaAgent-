package com.romit.lala

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.app.ActivityCompat
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AgentBrain {

    private val blocked = listOf("com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp")

    fun executeGoal(context: Context, goal: String, onUpdate: (String) -> Unit) {
        VoiceSpeaker.init(context)
        val lower = goal.lowercase()
        val srv = AgentAccessibilityService.instance
        val prefs = context.getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)

        // 1 & 2. Long-Term Memory Save / Recall / Clear
        if (lower.startsWith("yaad rakh") || lower.startsWith("remember")) {
            val fact = goal.replace(Regex("yaad rakh|remember|ke", RegexOption.IGNORE_CASE), "").trim()
            val old = prefs.getString("user_memory", "") ?: ""
            prefs.edit().putString("user_memory", "$old | $fact").apply()
            VoiceSpeaker.speak(context, "Ji sir, maine yaad rakh liya hai.")
            onUpdate("Memory Saved: $fact")
            return
        }
        if (lower.contains("memory clear") || lower.contains("sab bhul ja")) {
            prefs.edit().remove("user_memory").apply()
            VoiceSpeaker.speak(context, "Ji sir, memory clear kar di hai.")
            onUpdate("Done: Memory Cleared")
            return
        }
        if (lower.contains("memory bata") || lower.contains("kya yaad hai")) {
            val mem = prefs.getString("user_memory", "Abhi kuch save nahi hai.") ?: ""
            VoiceSpeaker.speak(context, "Ji sir, $mem")
            onUpdate("Memory: $mem")
            return
        }

        // 3. Flashlight Torch Control
        if (lower.contains("torch") || lower.contains("flashlight") || lower.contains("light")) {
            try {
                val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val camId = cm.cameraIdList[0]
                val turnOn = lower.contains("on") || lower.contains("chalu") || lower.contains("jala")
                cm.setTorchMode(camId, turnOn)
                val msg = if (turnOn) "Ji sir, torch on kar di hai." else "Ji sir, torch band kar di hai."
                VoiceSpeaker.speak(context, msg)
                onUpdate("Done: $msg")
                return
            } catch (_: Exception) {}
        }

        // 4. Volume Control
        if (lower.contains("volume") || lower.contains("awaz") || lower.contains("mute")) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            when {
                lower.contains("mute") || lower.contains("band") -> {
                    am.adjustVolume(AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                    VoiceSpeaker.speak(context, "Ji sir, mute kar diya.")
                }
                lower.contains("up") || lower.contains("badha") || lower.contains("full") -> {
                    am.adjustVolume(AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    am.adjustVolume(AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    VoiceSpeaker.speak(context, "Ji sir, awaz badha di hai.")
                }
                else -> {
                    am.adjustVolume(AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    am.adjustVolume(AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    VoiceSpeaker.speak(context, "Ji sir, awaz kam kar di hai.")
                }
            }
            onUpdate("Done: Volume Updated")
            return
        }

        // 5. Battery, Time & Date
        if (lower.contains("battery")) {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            VoiceSpeaker.speak(context, "Sir, phone ki battery $pct percent hai.")
            onUpdate("Done: Battery $pct%")
            return
        }
        if (lower.contains("time") || lower.contains("samay") || lower.contains("baje")) {
            val timeStr = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            VoiceSpeaker.speak(context, "Sir, abhi $timeStr hue hain.")
            onUpdate("Done: Time $timeStr")
            return
        }
        if (lower.contains("date") || lower.contains("tarikh")) {
            val dateStr = SimpleDateFormat("dd MMMM yyyy", Locale.getDefault()).format(Date())
            VoiceSpeaker.speak(context, "Sir, aaj $dateStr hai.")
            onUpdate("Done: Date $dateStr")
            return
        }

        // 6. Voice Calculator
        if (lower.contains("calculate") || lower.contains("hisab") || Regex("\\d+\\s*[+\-*/x]\\s*\\d+").containsMatchIn(lower)) {
            val m = Regex("(\\d+)\\s*([+\-*/x])\\s*(\\d+)").find(lower)
            if (m != null) {
                val a = m.groupValues[1].toDouble()
                val op = m.groupValues[2]
                val b = m.groupValues[3].toDouble()
                val ans = when (op) { "+" -> a + b; "-" -> a - b; "*", "x" -> a * b; "/" -> if (b != 0.0) a / b else 0.0; else -> 0.0 }
                VoiceSpeaker.speak(context, "Sir, jawab $ans hota hai.")
                onUpdate("Done: Result = $ans")
                return
            }
        }

        // 7. Auto OTP Fill
        if (lower.contains("otp")) {
            val otp = OtpNotificationService.lastOtp
            if (!otp.isNullOrEmpty() && srv != null) {
                VoiceSpeaker.speak(context, "Ji sir, OTP $otp dal raha hoon.")
                srv.typeText(otp)
                onUpdate("Done: OTP $otp")
                return
            }
        }

        // 8. Screen Reader & Summarizer
        if ((lower.contains("screen") || lower.contains("page")) && (lower.contains("padh") || lower.contains("samjha") || lower.contains("bata"))) {
            if (srv != null) {
                val txt = srv.getScreenElements().replace("|", " ").take(200)
                VoiceSpeaker.speak(context, "Ji sir, screen par ye hai: $txt")
                onUpdate("Done: $txt")
                return
            }
        }

        // 9. Timer & Alarm
        if (lower.contains("timer")) {
            val mins = Regex("\\d+").find(lower)?.value?.toIntOrNull() ?: 5
            try {
                context.startActivity(Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, mins * 60); putExtra(AlarmClock.EXTRA_SKIP_UI, true); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                VoiceSpeaker.speak(context, "Ji sir, $mins minute ka timer set kar diya.")
                onUpdate("Done: $mins min timer")
                return
            } catch (_: Exception) {}
        }
        if (lower.contains("alarm")) {
            val hr = Regex("\\d+").find(lower)?.value?.toIntOrNull() ?: 7
            try {
                context.startActivity(Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, hr); putExtra(AlarmClock.EXTRA_MINUTES, 0); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                VoiceSpeaker.speak(context, "Ji sir, $hr baje ka alarm khol diya hai.")
                onUpdate("Done: Alarm $hr:00")
                return
            } catch (_: Exception) {}
        }

        // 10. Direct Phone Call by Contact Name or Number
        if (lower.contains("call")) {
            val target = goal.replace(Regex("call|karo|kar|ko|lagao", RegexOption.IGNORE_CASE), "").trim()
            if (target.isNotEmpty() && makeDirectCall(context, target)) {
                VoiceSpeaker.speak(context, "Ji sir, $target ko call laga raha hoon.")
                onUpdate("Done: Calling $target")
                return
            }
        }

        // 11. Google Maps Navigation
        if (lower.contains("map") || lower.contains("rasta") || lower.contains("navigate")) {
            val place = goal.replace(Regex("google|maps|map|par|ka|rasta|dikhao|dikha|navigate|to", RegexOption.IGNORE_CASE), "").trim()
            if (place.isNotEmpty()) {
                VoiceSpeaker.speak(context, "Ji sir, $place ka rasta dikha raha hoon.")
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + URLEncoder.encode(place, "UTF-8"))).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                onUpdate("Done: Maps -> $place")
                return
            }
        }

        // 12. YouTube Direct Search
        if (lower.contains("youtube") && (lower.contains("search") || lower.contains("sarch") || lower.contains("charch") || lower.contains("chalao") || lower.contains("lagao"))) {
            val q = goal.replace(Regex("youtube|open|kholo|khol|search|sarch|charch|chalao|lagao|kar|aur|par", RegexOption.IGNORE_CASE), "").trim()
            if (q.isNotEmpty()) {
                VoiceSpeaker.speak(context, "Ji sir, YouTube par $q search kar raha hoon.")
                searchUrl(context, "https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8"), "com.google.android.youtube")
                onUpdate("Done: YT -> $q")
                return
            }
        }

        // 13. Google Web Search
        if (lower.contains("google") && (lower.contains("search") || lower.contains("sarch") || lower.contains("bata"))) {
            val q = goal.replace(Regex("google|par|search|sarch|karo|kar|batao|bata", RegexOption.IGNORE_CASE), "").trim()
            if (q.isNotEmpty()) {
                VoiceSpeaker.speak(context, "Ji sir, Google par $q search kar raha hoon.")
                searchUrl(context, "https://www.google.com/search?q=" + URLEncoder.encode(q, "UTF-8"), null)
                onUpdate("Done: Google -> $q")
                return
            }
        }

        // 14. In-App Universal Search
        if (lower.contains("search") || lower.contains("sarch") || lower.contains("charch")) {
            val q = goal.replace(Regex("search|sarch|charch|karo|kar|mein|me|par", RegexOption.IGNORE_CASE), "").trim()
            if (q.isNotEmpty() && srv != null) {
                VoiceSpeaker.speak(context, "Ji sir, $q search kar raha hoon.")
                if (!srv.typeText(q)) {
                    srv.clickByText("Search")
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ srv.typeText(q) }, 450)
                }
                onUpdate("Done: $q")
                return
            }
        }

        // 15. System Shortcuts (Camera, Wi-Fi, Bluetooth, Notifications, Recents, Scroll, Home, Back)
        if (lower.contains("camera") || lower.contains("selfie")) {
            context.startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            VoiceSpeaker.speak(context, "Ji sir, camera open kar raha hoon.")
            onUpdate("Done: Camera")
            return
        }
        if (lower.contains("wifi") || lower.contains("wi-fi")) {
            context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            VoiceSpeaker.speak(context, "Ji sir, Wi-Fi settings open kar raha hoon.")
            onUpdate("Done: Wi-Fi")
            return
        }
        if (lower.contains("bluetooth")) {
            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            VoiceSpeaker.speak(context, "Ji sir, Bluetooth settings open kar raha hoon.")
            onUpdate("Done: Bluetooth")
            return
        }
        if (lower.contains("open") || lower.contains("khol")) {
            val app = goal.replace(Regex("open|kholo|khol|karo|kar", RegexOption.IGNORE_CASE), "").trim()
            if (app.isNotEmpty() && openApp(context, app)) {
                VoiceSpeaker.speak(context, "Ji sir, $app open kar raha hoon.")
                onUpdate("Done: $app")
                return
            }
        }
        if (srv != null) {
            if (lower.contains("scroll upar") || lower.contains("upar")) { srv.scrollUp(); onUpdate("Done: Scroll Up"); return }
            if (lower.contains("scroll") || lower.contains("niche")) { srv.scrollDown(); onUpdate("Done: Scroll Down"); return }
            if (lower.contains("recent")) { srv.openRecents(); onUpdate("Done: Recents"); return }
            if (lower.contains("notification")) { srv.openNotifications(); onUpdate("Done: Notifications"); return }
            if (lower.contains("home")) { srv.goHome(); onUpdate("Done: Home"); return }
            if (lower.contains("back") || lower.contains("piche")) { srv.goBack(); onUpdate("Done: Back"); return }
        }

        val key = prefs.getString("api_key", "") ?: ""
        if (key.isEmpty()) { onUpdate("Error: Save Gemini Key"); return }

        CoroutineScope(Dispatchers.IO).launch {
            for (step in 1..6) {
                val s = AgentAccessibilityService.instance ?: break
                val pkg = s.getCurrentPackage()
                if (blocked.any { pkg.contains(it, true) }) {
                    withContext(Dispatchers.Main) { onUpdate("Safety Lock") }
                    break
                }
                val scr = s.getScreenElements().take(1200)
                val mem = prefs.getString("user_memory", "none") ?: "none"
                val prompt = "Hinglish Autonomous Android Agent. Memory: $mem. Goal: $goal. App: $pkg. Screen: $scr. Reply raw JSON: {\"action\":\"OPEN_APP|CLICK|TYPE|SCROLL|BACK|HOME|DONE\",\"value\":\"target\",\"say\":\"Ji sir...\"}"
                try {
                    val res = callGem(key, prompt)
                    val act = res.getString("action")
                    val valStr = res.optString("value", "")
                    val say = res.optString("say", "Ji sir")
                    withContext(Dispatchers.Main) { VoiceSpeaker.speak(context, say); onUpdate(say) }
                    when (act) {
                        "OPEN_APP" -> openApp(context, valStr)
                        "CLICK" -> s.clickByText(valStr)
                        "TYPE" -> s.typeText(valStr)
                        "SCROLL" -> s.scrollDown()
                        "BACK" -> s.goBack()
                        "HOME" -> s.goHome()
                        "DONE" -> { withContext(Dispatchers.Main) { onUpdate("Done: $say") }; break }
                    }
                    delay(550)
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { onUpdate("Error: " + e.message) }
                    break
                }
            }
        }
    }

    private fun makeDirectCall(ctx: Context, target: String): Boolean {
        var number = target.filter { it.isDigit() || it == '+' }
        if (number.length < 5 && ActivityCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            val cursor = ctx.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, null, null, null, null)
            cursor?.use {
                while (it.moveToNext()) {
                    val name = it.getString(it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)) ?: ""
                    if (name.contains(target, true)) {
                        number = it.getString(it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER))
                        break
                    }
                }
            }
        }
        if (number.length >= 5) {
            val act = if (ActivityCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) Intent.ACTION_CALL else Intent.ACTION_DIAL
            ctx.startActivity(Intent(act, Uri.parse("tel:$number")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            return true
        }
        return false
    }

    private fun searchUrl(ctx: Context, fullUrl: String, pkg: String?) {
        val u = Uri.parse(fullUrl)
        try {
            val i = Intent(Intent.ACTION_VIEW, u).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); if (pkg != null) setPackage(pkg) }
            ctx.startActivity(i)
        } catch (e: Exception) {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, u).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        }
    }

    private fun openApp(ctx: Context, name: String): Boolean {
        val pm = ctx.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }, 0)
        for (i in apps) {
            if (i.loadLabel(pm).toString().contains(name, true)) {
                pm.getLaunchIntentForPackage(i.activityInfo.packageName)?.let {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(it); return true
                }
            }
        }
        return false
    }

    private fun extJson(t: String): JSONObject {
        val a = t.indexOf("{"); val b = t.lastIndexOf("}")
        if (a != -1 && b > a) return JSONObject(t.substring(a, b + 1))
        throw Exception("Bad JSON")
    }

    private fun callGem(k: String, pr: String): JSONObject {
        val c = (URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=" + k).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; setRequestProperty("Content-Type", "application/json"); doOutput = true
        }
        val b = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", pr)))))
        c.outputStream.use { it.write(b.toString().toByteArray()) }
        val code = c.responseCode
        val res = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
        if (code !in 200..299) throw Exception("HTTP $code: $res")
        return extJson(JSONObject(res).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text"))
    }
}
