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
                val prompt = "You are Lala AI, an Android phone agent. Goal: \"$goal\". Step: $step/6. App: \"$currentPkg\". Screen: \"$screenData\". Reply ONLY valid JSON: {\"action\": \"OPEN_APP|CLICK|TYPE|SCROLL|BACK|HOME|DONE\", \"value\": \"target or reply\"}"

                try {
                    val responseJson = if (provider == "OPENROUTER") {
                        callOpenRouter(apiKey, prompt)
                    } else {
                        callGemini(apiKey, prompt)
                    }

                    val action = responseJson.getString("action")
                    val value = responseJson.optString("value", "")

                    withContext(Dispatchers.Main) {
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
                    delay(2200)
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { onUpdate("Error: ${e.message}") }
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

    private fun callGemini(apiKey: String, prompt: String): JSONObject {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=$apiKey")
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
        val res = conn.inputStream.bufferedReader().readText()
        val raw = JSONObject(res)
            .getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
            .getJSONObject(0).getString("text")
            .replace("```json", "").replace("```", "").trim()
        return JSONObject(raw)
    }

    private fun callOpenRouter(apiKey: String, prompt: String): JSONObject {
        val url = URL("https://openrouter.ai/api/v1/chat/completions")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("Authorization", "Bearer $apiKey")
        conn.doOutput = true

        val body = JSONObject().apply {
            put("model", "meta-llama/llama-3.3-70b-instruct:free")
            put("messages", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("content", prompt)
            }))
        }

        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val res = conn.inputStream.bufferedReader().readText()
        val raw = JSONObject(res)
            .getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").getString("content")
            .replace("```json", "").replace("```", "").trim()
        return JSONObject(raw)
    }
}
