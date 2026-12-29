package com.romit.lala

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object AgentBrain {

    private val blocked = listOf("com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp")

    fun executeGoal(context: Context, goal: String, onUpdate: (String) -> Unit) {
        VoiceSpeaker.init(context)
        val lower = goal.lowercase()
        val srv = AgentAccessibilityService.instance

        if (lower.contains("otp")) {
            val otp = OtpNotificationService.lastOtp
            if (!otp.isNullOrEmpty() && srv != null) {
                VoiceSpeaker.speak(context, "Ji sir, OTP $otp dal raha hoon.")
                srv.typeText(otp)
                onUpdate("Done: OTP $otp")
                return
            }
        }

        if (lower.contains("youtube") && (lower.contains("search") || lower.contains("sarch") || lower.contains("charch") || lower.contains("chalao") || lower.contains("lagao"))) {
            val q = goal.replace(Regex("youtube|open|kholo|khol|search|sarch|charch|chalao|lagao|kar|aur", RegexOption.IGNORE_CASE), "").trim()
            if (q.isNotEmpty()) {
                VoiceSpeaker.speak(context, "Ji sir, $q search kar raha hoon.")
                searchYT(context, q)
                onUpdate("Done: $q")
                return
            }
        }

        if (lower.contains("open") || lower.contains("khol")) {
            val app = goal.replace(Regex("open|kholo|khol|karo|kar", RegexOption.IGNORE_CASE), "").trim()
            if (app.isNotEmpty() && openApp(context, app)) {
                VoiceSpeaker.speak(context, "Ji sir, $app open kar raha hoon.")
                onUpdate("Done: $app")
                return
            }
        }


        if (lower.contains("search") || lower.contains("sarch") || lower.contains("charch")) {
            val q = goal.replace(Regex("search|sarch|charch|karo|kar|mein|me|par", RegexOption.IGNORE_CASE), "").trim()
            if (q.isNotEmpty() && srv != null) {
                VoiceSpeaker.speak(context, "Ji sir, $q search kar raha hoon.")
                if (!srv.typeText(q)) {
                    srv.clickByText("Search")
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ srv.typeText(q) }, 500)
                }
                onUpdate("Done: $q")
                return
            }
        }

        if (srv != null) {
            if (lower.contains("scroll") || lower.contains("niche")) { srv.scrollDown(); onUpdate("Done: Scroll"); return }
            if (lower.contains("home")) { srv.goHome(); onUpdate("Done: Home"); return }
            if (lower.contains("back") || lower.contains("piche")) { srv.goBack(); onUpdate("Done: Back"); return }
        }

        val prefs = context.getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
        val prov = prefs.getString("provider", "GEMINI") ?: "GEMINI"
        val key = prefs.getString("api_key", "") ?: ""
        if (key.isEmpty()) { onUpdate("Error: Save API Key"); return }

        CoroutineScope(Dispatchers.IO).launch {
            for (step in 1..6) {
                val s = AgentAccessibilityService.instance ?: break
                val pkg = s.getCurrentPackage()
                if (blocked.any { pkg.contains(it, true) }) {
                    withContext(Dispatchers.Main) { onUpdate("Safety Lock") }
                    break
                }
                val scr = s.getScreenElements().take(1200)
                val prompt = "Hinglish Android Agent. Goal: $goal. App: $pkg. Screen: $scr. Reply raw JSON: {\"action\":\"OPEN_APP|CLICK|TYPE|SCROLL|BACK|HOME|DONE\",\"value\":\"target\",\"say\":\"Ji sir...\"}"
                try {
                    val res = if (prov == "OPENROUTER") callOR(key, prompt) else callGem(key, prompt)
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

    private fun searchYT(ctx: Context, q: String) {
        val u = Uri.parse("https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8"))
        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, u).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); setPackage("com.google.android.youtube") }) }
        catch (e: Exception) { ctx.startActivity(Intent(Intent.ACTION_VIEW, u).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }) }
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

    private fun callOR(k: String, pr: String): JSONObject {
        val c = (URL("https://openrouter.ai/api/v1/chat/completions").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; setRequestProperty("Content-Type", "application/json"); setRequestProperty("Authorization", "Bearer $k"); doOutput = true
        }
        val b = JSONObject().put("model", "openrouter/free").put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", pr)))
        c.outputStream.use { it.write(b.toString().toByteArray()) }
        val code = c.responseCode
        val res = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
        if (code !in 200..299) throw Exception("HTTP $code: $res")
        return extJson(JSONObject(res).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content"))
    }
}
