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

    private val blockedPackages = listOf(
        "com.google.android.apps.nbu.paisa.user",
        "com.phonepe.app",
        "net.one97.paytm",
        "in.org.npci.upiapp"
    )

    fun executeGoal(context: Context, goal: String, onUpdate: (String) -> Unit) {
        VoiceSpeaker.init(context)
        val lower = goal.lowercase()
        val srv = AgentAccessibilityService.instance

        if (lower.contains("otp") || lower.contains("ઓટીપી")) {
            val otp = OtpNotificationService.lastOtp
            if (!otp.isNullOrEmpty() && srv != null) {
                VoiceSpeaker.speak(context, "જી સર, OTP $otp નાખું છું.")
                srv.typeText(otp)
                onUpdate("Done: OTP $otp ભરી દીધો.")
                return
            }
        }

        if (lower.contains("search") || lower.contains("sarch") || lower.contains("charch") || lower.contains("lagao") || lower.contains("chalao")) {
            val cleanQuery = goal
                .replace(Regex("youtube", RegexOption.IGNORE_CASE), "")
                .replace("યુટ્યુબ", "")
                .replace("ઓપન કરો અને", "")
                .replace("ઓપન કર અને", "")
                .replace("ઓપન", "")
                .replace("ખોલ", "")
                .replace("સર્ચ કરો", "")
                .replace("સર્ચ કર", "")
                .replace("સર્ચ", "").replace("ચર્ચ", "")
                .replace(Regex("search", RegexOption.IGNORE_CASE), "")
                .trim()
            if (cleanQuery.isNotEmpty()) {
                VoiceSpeaker.speak(context, "જી સર, $cleanQuery સર્ચ કરું છું.")
                searchYouTubeDirect(context, cleanQuery)
                onUpdate("Done: $cleanQuery સર્ચ કર્યું")
                return
            }
        }

        if (lower.contains("open") || lower.contains("khol") || lower.contains("kholo")) {
            val appTarget = goal
                .replace("ઓપન કરો", "")
                .replace("ઓપન કર", "")
                .replace("ઓપન", "")
                .replace("ખોલો", "")
                .replace("ખોલ", "")
                .replace(Regex("open", RegexOption.IGNORE_CASE), "")
                .trim()
            if (appTarget.isNotEmpty() && openAppByName(context, appTarget)) {
                VoiceSpeaker.speak(context, "જી સર, $appTarget ઓપન કરું છું.")
                onUpdate("Done: $appTarget ખોલ્યું")
                return
            }
        }

        if (srv != null) {
            if (lower.contains("scroll") || lower.contains("niche") || lower.contains("upar")) {
                VoiceSpeaker.speak(context, "જી સર, નીચે સ્ક્રોલ કરું છું.")
                srv.scrollDown()
                onUpdate("Done: સ્ક્રોલ કર્યું")
                return
            }
            if (lower.contains("home")) {
                VoiceSpeaker.speak(context, "જી સર, હોમ પર જાઉં છું.")
                srv.goHome()
                onUpdate("Done: હોમ")
                return
            }
            if (lower.contains("back") || lower.contains("piche") || lower.contains("pachhal")) {
                VoiceSpeaker.speak(context, "જી સર, પાછળ જાઉં છું.")
                srv.goBack()
                onUpdate("Done: બેક")
                return
            }
        }

        val prefs = context.getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
        val provider = prefs.getString("provider", "GEMINI") ?: "GEMINI"
        val apiKey = prefs.getString("api_key", "") ?: ""

        if (apiKey.isEmpty()) {
            VoiceSpeaker.speak(context, "સર, પહેલા API Key સેવ કરો.")
            onUpdate("Error: Save API Key first!")
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            for (step in 1..6) {
                val service = AgentAccessibilityService.instance ?: break
                val currentPkg = service.getCurrentPackage()
                if (blockedPackages.any { currentPkg.contains(it, ignoreCase = true) }) {
                    withContext(Dispatchers.Main) {
                        VoiceSpeaker.speak(context, "સુરક્ષા માટે પેમેન્ટ એપ બ્લોક છે સર.")
                        onUpdate("Safety Lock: Payment app blocked.")
                    }
                    break
                }

                val screenData = service.getScreenElements()
                val recentOtp = OtpNotificationService.lastOtp ?: "none"
                val prompt = "You are Momo/Lala AI, Romit autonomous Android agent. Goal: $goal. Step: $step/6. App: $currentPkg. Recent OTP: $recentOtp. Screen: $screenData. Reply ONLY raw JSON: {\"action\": \"OPEN_APP|CLICK|TYPE|SCROLL|BACK|HOME|DONE\", \"value\": \"target\", \"say\": \"જી સર, ...\"}"

                try {
                    val responseJson = if (provider == "OPENROUTER") callOpenRouter(apiKey, prompt) else callGemini(apiKey, prompt)
                    val action = responseJson.getString("action")
                    val value = responseJson.optString("value", "")
                    val sayText = responseJson.optString("say", "જી સર, કરું છું.")

                    withContext(Dispatchers.Main) {
                        VoiceSpeaker.speak(context, sayText)
                        onUpdate(sayText)
                    }

                    when (action) {
                        "OPEN_APP" -> openAppByName(context, value)
                        "CLICK" -> service.clickByText(value)
                        "TYPE" -> service.typeText(value)
                        "SCROLL" -> service.scrollDown()
                        "BACK" -> service.goBack()
                        "HOME" -> service.goHome()
                        "DONE" -> {
                            withContext(Dispatchers.Main) { onUpdate("Done: $sayText") }
                            break
                        }
                    }
                    delay(1400)
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        VoiceSpeaker.speak(context, "માફ કરશો સર, કંઈક ભૂલ આવી.")
                        onUpdate("Error: " + e.message)
                    }
                    break
                }
            }
        }
    }

    private fun searchYouTubeDirect(context: Context, query: String) {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + encoded)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setPackage("com.google.android.youtube")
        }
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + encoded)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
    }

    private fun openAppByName(context: Context, appName: String): Boolean {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = pm.queryIntentActivities(intent, 0)
        for (info in apps) {
            val label = info.loadLabel(pm).toString()
            if (label.contains(appName, ignoreCase = true)) {
                val launchIntent = pm.getLaunchIntentForPackage(info.activityInfo.packageName)
                launchIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (launchIntent != null) {
                    context.startActivity(launchIntent)
                    return true
                }
            }
        }
        return false
    }

    private fun extractJson(text: String): JSONObject {
        val start = text.indexOf("{")
        val end = text.lastIndexOf("}")
        if (start != -1 && end != -1 && end > start) return JSONObject(text.substring(start, end + 1))
        throw Exception("Invalid AI reply")
    }

    private fun callGemini(apiKey: String, prompt: String): JSONObject {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=" + apiKey)
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.doOutput = true
        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            }))
        }
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = conn.responseCode
        val res = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText() ?: "HTTP $code"
        if (code !in 200..299) throw Exception("Gemini HTTP $code: $res")
        val raw = JSONObject(res).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
        return extractJson(raw)
    }

    private fun callOpenRouter(apiKey: String, prompt: String): JSONObject {
        val url = URL("https://openrouter.ai/api/v1/chat/completions")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("Authorization", "Bearer " + apiKey)
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.doOutput = true
        val body = JSONObject().apply {
            put("model", "openrouter/free")
            put("messages", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("content", prompt)
            }))
        }
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = conn.responseCode
        val res = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText() ?: "HTTP $code"
        if (code !in 200..299) throw Exception("OpenRouter HTTP $code: $res")
        val raw = JSONObject(res).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
        return extractJson(raw)
    }
}
