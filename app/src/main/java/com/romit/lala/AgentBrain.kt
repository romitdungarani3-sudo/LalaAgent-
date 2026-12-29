package com.romit.lala

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object AgentBrain {

    private val blockedPackages = listOf(
        "com.google.android.apps.nbu.paisa.user",
        "com.phonepe.app",
        "net.one97.paytm",
        "in.org.npci.upiapp"
    )

    fun executeGoal(context: Context, goal: String, onUpdate: (String) -> Unit) {
        VoiceSpeaker.init(context)
        val prefs = context.getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
        val provider = prefs.getString("provider", "GEMINI") ?: "GEMINI"
        val apiKey = prefs.getString("api_key", "") ?: ""

        if (apiKey.isEmpty()) {
            onUpdate("Error: Save API Key first!")
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            for (step in 1..6) {
                val service = AgentAccessibilityService.instance
                if (service == null) {
                    withContext(Dispatchers.Main) { onUpdate("Error: Enable Accessibility Service first!") }
                    break
                }

                val currentPkg = service.getCurrentPackage()
                if (blockedPackages.any { currentPkg.contains(it, ignoreCase = true) }) {
                    withContext(Dispatchers.Main) { onUpdate("Safety Lock: Payment app blocked.") }
                    break
                }

                val screenData = service.getScreenElements()
                val prompt = "You are Lala AI, an Android phone operator. User Goal: $goal. Step: $step/6. Current App: $currentPkg. Screen Elements: $screenData. Rules: If target app like YouTube is not open yet, use OPEN_APP with English app name (e.g. YouTube). If search icon is visible, CLICK Search. If search input box is visible, TYPE the search query. Reply ONLY raw JSON: {\"action\": \"OPEN_APP|CLICK|TYPE|SCROLL|BACK|HOME|DONE\", \"value\": \"target\"}"

                try {
                    val responseJson = if (provider == "OPENROUTER") {
                        callOpenRouter(apiKey, prompt)
                    } else {
                        callGemini(apiKey, prompt)
                    }

                    val action = responseJson.getString("action")
                    val value = responseJson.optString("value", "")

                    withContext(Dispatchers.Main) {
                        if (step == 1) VoiceSpeaker.speak(context, "જી સર, ઓપન કરું છું")
                        onUpdate("Step $step: $action -> $value")
                    }

                    when (action) {
                        "OPEN_APP" -> openAppByName(context, value)
                        "CLICK" -> service.clickByText(value)
                        "TYPE" -> service.typeText(value)
                        "SCROLL" -> service.scrollDown()
                        "BACK" -> service.goBack()
                        "HOME" -> service.goHome()
                        "DONE" -> {
                            withContext(Dispatchers.Main) { onUpdate("Done: $value") }
                            break
                        }
                    }
                    delay(2500)
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { onUpdate("Error: " + e.message) }
                    break
                }
            }
        }
    }

    private fun openAppByName(context: Context, appName: String) {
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
                    return
                }
            }
        }
    }

    private fun extractJson(text: String): JSONObject {
        val start = text.indexOf("{")
        val end = text.lastIndexOf("}")
        if (start != -1 && end != -1 && end > start) {
            return JSONObject(text.substring(start, end + 1))
        }
        throw Exception("Invalid AI reply: $text")
    }

    private fun callGemini(apiKey: String, prompt: String): JSONObject {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=" + apiKey)
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.doOutput = true

        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            }))
        }

        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val res = stream?.bufferedReader()?.readText() ?: "HTTP $code"
        if (code !in 200..299) throw Exception("Gemini HTTP $code: $res")

        val raw = JSONObject(res)
            .getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
            .getJSONObject(0).getString("text")
        return extractJson(raw)
    }

    private fun callOpenRouter(apiKey: String, prompt: String): JSONObject {
        val url = URL("https://openrouter.ai/api/v1/chat/completions")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("Authorization", "Bearer " + apiKey)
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
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val res = stream?.bufferedReader()?.readText() ?: "HTTP $code"
        if (code !in 200..299) throw Exception("OpenRouter HTTP $code: $res")

        val raw = JSONObject(res)
            .getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").getString("content")
        return extractJson(raw)
    }
}
