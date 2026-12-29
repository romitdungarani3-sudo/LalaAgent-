package com.romit.lala

import android.Manifest
import android.content.ClipboardManager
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
import android.view.KeyEvent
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

        // Macros: Good Morning / Good Night / Driving Mode
        if (lower.contains("good morning")) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.ringerMode = AudioManager.RINGER_MODE_NORMAL
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val timeStr = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            VoiceSpeaker.speak(context, "Good morning sir! Abhi $timeStr hue hain aur battery $pct percent hai. News chala raha hoon.")
            searchUrl(context, "https://youtube.com", "com.google.android.youtube")
            onUpdate("Done: Good Morning Routine")
            return
        }
        if (lower.contains("good night")) {
            try { (context.getSystemService(Context.CAMERA_SERVICE) as CameraManager).setTorchMode((context.getSystemService(Context.CAMERA_SERVICE) as CameraManager).cameraIdList[0], false) } catch (_: Exception) {}
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            srv?.goHome()
            VoiceSpeaker.speak(context, "Good night sir! Torch band aur media mute kar diya hai.")
            onUpdate("Done: Good Night Routine")
            return
        }
        if (lower.contains("driving mode")) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=home")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            VoiceSpeaker.speak(context, "Ji sir, Driving mode on aur Maps chalu kar diya hai.")
            onUpdate("Done: Driving Mode")
            return
        }

        // Memory & Notes
        if (lower.startsWith("yaad rakh") || lower.startsWith("remember") || lower.startsWith("note likh")) {
            val fact = goal.replace(Regex("yaad rakh|remember|note likh|ke", RegexOption.IGNORE_CASE), "").trim()
            val old = prefs.getString("user_memory", "") ?: ""
            prefs.edit().putString("user_memory", "$old | $fact").apply()
            VoiceSpeaker.speak(context, "Ji sir, maine save kar liya hai.")
            onUpdate("Saved: $fact")
            return
        }
        if (lower.contains("memory clear") || lower.contains("sab bhul ja")) {
            prefs.edit().remove("user_memory").apply()
            VoiceSpeaker.speak(context, "Ji sir, memory clear kar di.")
            onUpdate("Done: Memory Cleared")
            return
        }
        if (lower.contains("memory bata") || lower.contains("kya yaad hai")) {
            val mem = prefs.getString("user_memory", "Abhi kuch save nahi hai.") ?: ""
            VoiceSpeaker.speak(context, "Ji sir, $mem")
            onUpdate("Memory: $mem")
            return
        }

        // Clipboard Reader & Paster
        if (lower.contains("clipboard")) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
            if (clip.isNotEmpty()) {
                if (lower.contains("paste") && srv != null) srv.typeText(clip)
                VoiceSpeaker.speak(context, "Clipboard mein likha hai: $clip")
                onUpdate("Clipboard: $clip")
            } else {
                VoiceSpeaker.speak(context, "Clipboard khali hai sir.")
            }
            return
        }

        // Media Playback Controls (Play/Pause/Next)
        if (lower.contains("gaana roko") || lower.contains("pause") || lower.contains("play") || lower.contains("next song") || lower.contains("agla gaana")) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val code = if (lower.contains("next") || lower.contains("agla")) KeyEvent.KEYCODE_MEDIA_NEXT else KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            VoiceSpeaker.speak(context, "Ji sir.")
            onUpdate("Done: Media Control")
            return
        }

        // Flashlight, Ringer & Volume
        if (lower.contains("torch") || lower.contains("flashlight")) {
            try {
                val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val on = lower.contains("on") || lower.contains("chalu") || lower.contains("jala")
                cm.setTorchMode(cm.cameraIdList[0], on)
                VoiceSpeaker.speak(context, if (on) "Ji sir, torch on." else "Ji sir, torch off.")
                onUpdate("Done: Torch")
                return
            } catch (_: Exception) {}
        }
        if (lower.contains("silent") || lower.contains("vibrate") || lower.contains("ring mode")) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.ringerMode = when {
                lower.contains("silent") -> AudioManager.RINGER_MODE_SILENT
                lower.contains("vibrate") -> AudioManager.RINGER_MODE_VIBRATE
                else -> AudioManager.RINGER_MODE_NORMAL
            }
            VoiceSpeaker.speak(context, "Ji sir, ringer mode badal diya.")
            onUpdate("Done: Ringer Updated")
            return
        }
        if (lower.contains("volume") || lower.contains("awaz") || lower.contains("mute")) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            when {
                lower.contains("mute") -> am.adjustVolume(AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                lower.contains("up") || lower.contains("badha") -> { am.adjustVolume(AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI); am.adjustVolume(AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI) }
                else -> { am.adjustVolume(AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI); am.adjustVolume(AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) }
            }
            VoiceSpeaker.speak(context, "Ji sir.")
            onUpdate("Done: Volume")
            return
        }

        // Battery, Time, Date, Coin Toss, Calculator
        if (lower.contains("battery")) {
            val pct = (context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            VoiceSpeaker.speak(context, "Sir, battery $pct percent hai."); onUpdate("Done: $pct%"); return
        }
        if (lower.contains("time") || lower.contains("samay")) {
            val t = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            VoiceSpeaker.speak(context, "Sir, abhi $t hue hain."); onUpdate("Done: $t"); return
        }
        if (lower.contains("date") || lower.contains("tarikh")) {
            val d = SimpleDateFormat("dd MMMM yyyy", Locale.getDefault()).format(Date())
            VoiceSpeaker.speak(context, "Sir, aaj $d hai."); onUpdate("Done: $d"); return
        }
        if (lower.contains("coin") || lower.contains("toss")) {
            val res = if (Math.random() < 0.5) "Heads" else "Tails"
            VoiceSpeaker.speak(context, "Sir, $res aaya hai."); onUpdate("Done: $res"); return
        }
        val calcM = Regex("(\\d+)\\s*([+\-*/x])\\s*(\\d+)").find(lower)
        if (calcM != null) {
            val a = calcM.groupValues[1].toDouble(); val b = calcM.groupValues[3].toDouble()
            val ans = when (calcM.groupValues[2]) { "+" -> a + b; "-" -> a - b; "*", "x" -> a * b; "/" -> if (b != 0.0) a / b else 0.0; else -> 0.0 }
            VoiceSpeaker.speak(context, "Sir, jawab $ans hai."); onUpdate("Done: $ans"); return
        }

        // OTP, Screen Reader, Timer, Alarm, Call, Maps, Searches
        if (lower.contains("otp")) {
            val otp = OtpNotificationService.lastOtp
            if (!otp.isNullOrEmpty() && srv != null) { VoiceSpeaker.speak(context, "Ji sir, OTP $otp dal raha hoon."); srv.typeText(otp); onUpdate("Done: OTP $otp"); return }
        }
        if ((lower.contains("screen") || lower.contains("page")) && (lower.contains("padh") || lower.contains("samjha") || lower.contains("bata"))) {
            if (srv != null) { val txt = srv.getScreenElements().replace("|", " ").take(200); VoiceSpeaker.speak(context, "Screen par ye hai: $txt"); onUpdate("Done: $txt"); return }
        }
        if (lower.contains("timer")) {
            val mins = Regex("\\d+").find(lower)?.value?.toIntOrNull() ?: 5
            try { context.startActivity(Intent(AlarmClock.ACTION_SET_TIMER).apply { putExtra(AlarmClock.EXTRA_LENGTH, mins * 60); putExtra(AlarmClock.EXTRA_SKIP_UI, true); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }); VoiceSpeaker.speak(context, "Ji sir, $mins minute ka timer laga diya."); onUpdate("Done: $mins min timer"); return } catch (_: Exception) {}
        }
        if (lower.contains("alarm")) {
            val hr = Regex("\\d+").find(lower)?.value?.toIntOrNull() ?: 7
            try { context.startActivity(Intent(AlarmClock.ACTION_SET_ALARM).apply { putExtra(AlarmClock.EXTRA_HOUR, hr); putExtra(AlarmClock.EXTRA_MINUTES, 0); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }); VoiceSpeaker.speak(context, "Ji sir, $hr baje ka alarm."); onUpdate("Done: Alarm $hr"); return } catch (_: Exception) {}
        }
        if (lower.contains("call")) {
            val target = goal.replace(Regex("call|karo|kar|ko|lagao", RegexOption.IGNORE_CASE), "").trim()
            if (target.isNotEmpty() && makeDirectCall(context, target)) { VoiceSpeaker.speak(context, "Ji sir, $target ko call laga raha hoon."); onUpdate("Done: Call $target"); return }
        }
        if (lower.contains("map") || lower.contains("rasta")) {
            val place = goal.replace(Regex("google|maps|map|par|ka|rasta|dikhao|dikha", RegexOption.IGNORE_CASE), "").trim()
            if (place.isNotEmpty()) { VoiceSpeaker.speak(context, "Ji sir, $place ka rasta."); context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + URLEncoder.encode(place, "UTF-8"))).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }); onUpdate("Done: Maps"); return }
        }
        if (lower.contains("youtube") && (lower.contains("search") || lower.contains("sarch") || lower.contains("charch") || lower.contains("chalao") || lower.contains("lagao"))) {
            val q = goal.replace(Regex("youtube|open|kholo|khol|search|sarch|charch|chalao|lagao|kar|aur|par", RegexOption.IGNORE_CASE), "").trim()
            if (q.isNotEmpty()) { VoiceSpeaker.speak(context, "Ji sir, YouTube par $q."); searchUrl(context, "https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8"), "com.google.android.youtube"); onUpdate("Done: YT"); return }
        }
        if (lower.contains("google") && (lower.contains("search") || lower.contains("sarch") || lower.contains("bata"))) {
            val q = goal.replace(Regex("google|par|search|sarch|karo|kar|batao|bata", RegexOption.IGNORE_CASE), "").trim()
            if (q.isNotEmpty()) { VoiceSpeaker.speak(context, "Ji sir, Google par $q."); searchUrl(context, "https://www.google.com/search?q=" + URLEncoder.encode(q, "UTF-8"), null); onUpdate("Done: Google"); return }
        }
        if (lower.contains("search") || lower.contains("sarch") || lower.contains("charch")) {
            val q = goal.replace(Regex("search|sarch|charch|karo|kar|mein|me|par", RegexOption.IGNORE_CASE), "").trim()
            if (q.isNotEmpty() && srv != null) {
                VoiceSpeaker.speak(context, "Ji sir, $q search kar raha hoon.")
                if (!srv.typeText(q)) { srv.clickByText("Search"); android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ srv.typeText(q) }, 450) }
                onUpdate("Done: $q"); return
            }
        }

        // Hardware Shortcuts & Navigation Gestures
        if (lower.contains("camera") || lower.contains("selfie")) { context.startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }); VoiceSpeaker.speak(context, "Ji sir, camera."); onUpdate("Done: Camera"); return }
        if (lower.contains("wifi")) { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }); VoiceSpeaker.speak(context, "Ji sir, Wi-Fi."); onUpdate("Done: Wi-Fi"); return }
        if (lower.contains("bluetooth")) { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }); VoiceSpeaker.speak(context, "Ji sir, Bluetooth."); onUpdate("Done: Bluetooth"); return }
        if (lower.contains("open") || lower.contains("khol")) {
            val app = goal.replace(Regex("open|kholo|khol|karo|kar", RegexOption.IGNORE_CASE), "").trim()
            if (app.isNotEmpty() && openApp(context, app)) { VoiceSpeaker.speak(context, "Ji sir, $app open kar raha hoon."); onUpdate("Done: $app"); return }
        }
        if (srv != null) {
            if (lower.contains("screenshot")) { srv.takeScreenshot(); VoiceSpeaker.speak(context, "Ji sir, screenshot le liya."); onUpdate("Done: Screenshot"); return }
            if (lower.contains("lock screen") || lower.contains("phone lock")) { srv.lockScreen(); onUpdate("Done: Locked"); return }
            if (lower.contains("split screen")) { srv.toggleSplitScreen(); onUpdate("Done: Split Screen"); return }
            if (lower.contains("double tap") || lower.contains("like kar")) { srv.doubleTapXY(540f, 1000f); VoiceSpeaker.speak(context, "Ji sir, like kar diya."); onUpdate("Done: Liked"); return }
            if (lower.contains("swipe left") || lower.contains("agla photo")) { srv.swipeLeft(); onUpdate("Done: Swipe Left"); return }
            if (lower.contains("swipe right") || lower.contains("pichhla photo")) { srv.swipeRight(); onUpdate("Done: Swipe Right"); return }
            if (lower.contains("scroll upar") || lower.contains("upar")) { srv.scrollUp(); onUpdate("Done: Scroll Up"); return }
            if (lower.contains("scroll") || lower.contains("niche")) { srv.scrollDown(); onUpdate("Done: Scroll Down"); return }
            if (lower.contains("recent")) { srv.openRecents(); onUpdate("Done: Recents"); return }
            if (lower.contains("notification")) { srv.openNotifications(); onUpdate("Done: Notifications"); return }
            if (lower.contains("home")) { srv.goHome(); onUpdate("Done: Home"); return }
            if (lower.contains("back") || lower.contains("piche")) { srv.goBack(); onUpdate("Done: Back"); return }
        }

        // Autonomous Multi-Step AI Agent (Set-of-Mark CLICK_XY + Ad Skipper + WhatsApp Flow)
        val key = prefs.getString("api_key", "") ?: ""
        if (key.isEmpty()) { onUpdate("Error: Save Gemini Key"); return }

        CoroutineScope(Dispatchers.IO).launch {
            var prevScreen = ""
            var lastAction = "NONE"
            var workingNote = ""
            for (step in 1..8) {
                val s = AgentAccessibilityService.instance ?: break
                val pkg = s.getCurrentPackage()
                if (blocked.any { pkg.contains(it, true) }) { withContext(Dispatchers.Main) { onUpdate("Safety Lock") }; break }
                val scr = s.getScreenElements()
                val mem = prefs.getString("user_memory", "none") ?: "none"
                val reflector = if (step > 1 && scr == prevScreen) "WARNING: Previous action ($lastAction) did NOT change screen! Self-correct using CLICK_XY or SCROLL." else "OK"
                val prompt = "Chinese Mobile-Agent-v2 (Operator + Reflector + Cross-App Transfer). Memory: $mem. ExtractedData: $workingNote. Goal: $goal. Step: $step/8. App: $pkg. Reflector: $reflector. Screen(x,y): $scr. Rules: 1) If Reflector has WARNING, self-correct with CLICK_XY. 2) Use SAVE_DATA to copy info from one app, then OPEN_APP and PASTE_DATA in another app. 3) Dismiss popup ads. Reply raw JSON: {\"action\":\"OPEN_APP|CLICK|CLICK_XY|TYPE|SAVE_DATA|PASTE_DATA|SCROLL|BACK|HOME|DONE\",\"value\":\"target or x,y or data\",\"say\":\"Ji sir...\"}"
                try {
                    val res = callGem(key, prompt)
                    val act = res.getString("action")
                    val valStr = res.optString("value", "")
                    val say = res.optString("say", "Ji sir")
                    prevScreen = scr
                    lastAction = "$act($valStr)"
                    withContext(Dispatchers.Main) { VoiceSpeaker.speak(context, say); onUpdate("[$step] $say") }
                    when (act) {
                        "OPEN_APP" -> openApp(context, valStr)
                        "CLICK" -> s.clickByText(valStr)
                        "CLICK_XY" -> {
                            val pts = valStr.split(",")
                            if (pts.size == 2) s.tapXY(pts[0].trim().toFloatOrNull() ?: 540f, pts[1].trim().toFloatOrNull() ?: 1000f)
                        }
                        "TYPE" -> s.typeText(valStr)
                        "SAVE_DATA" -> { workingNote = valStr }
                        "PASTE_DATA" -> { s.typeText(workingNote.ifEmpty { valStr }) }
                        "SCROLL" -> s.scrollDown()
                        "BACK" -> s.goBack()
                        "HOME" -> s.goHome()
                        "DONE" -> { withContext(Dispatchers.Main) { onUpdate("Done: $say") }; break }
                    }
                    delay(320)
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { onUpdate("Error: " + e.message) }; break
                }
            }
        }
    }

    private fun makeDirectCall(ctx: Context, target: String): Boolean {
        var number = target.filter { it.isDigit() || it == '+' }
        if (number.length < 5 && ActivityCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            ctx.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, null, null, null, null)?.use {
                while (it.moveToNext()) {
                    val name = it.getString(it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)) ?: ""
                    if (name.contains(target, true)) { number = it.getString(it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)); break }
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
        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, u).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); if (pkg != null) setPackage(pkg) }) }
        catch (e: Exception) { ctx.startActivity(Intent(Intent.ACTION_VIEW, u).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }) }
    }

    private fun openApp(ctx: Context, name: String): Boolean {
        val pm = ctx.packageManager
        for (i in pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }, 0)) {
            if (i.loadLabel(pm).toString().contains(name, true)) {
                pm.getLaunchIntentForPackage(i.activityInfo.packageName)?.let { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(it); return true }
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
            requestMethod = "POST"; setRequestProperty("Content-Type", "application/json"); connectTimeout = 5000; readTimeout = 5000; doOutput = true
        }
        val cfg = JSONObject().put("temperature", 0.1).put("maxOutputTokens", 120).put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
        val b = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", pr))))).put("generationConfig", cfg)
        c.outputStream.use { it.write(b.toString().toByteArray()) }
        val code = c.responseCode
        val res = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
        if (code !in 200..299) throw Exception("HTTP $code: $res")
        return extJson(JSONObject(res).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text"))
    }
}
