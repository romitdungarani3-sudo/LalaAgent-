package com.romit.lala
import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.*
import android.net.*
import android.os.*
import android.provider.*
import androidx.core.app.ActivityCompat
import kotlinx.coroutines.*
import org.json.*
import java.net.*
import java.text.SimpleDateFormat
import java.util.*

object AgentBrain {
    private var activeJob: Job? = null
    private val blocked = listOf("com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp", "in.gov.uidai.mAadhaarPlus", "com.mobikwik_new")

    fun executeGoal(context: Context, goal: String, onUpdate: (String) -> Unit, depth: Int = 0) {
        if (depth > 3) return
        VoiceSpeaker.init(context)
        val cleanGoal = goal.trim().take(600)
        // === v32.0: GUJARATI DIALECT MAPPER & WHATSAPP CLOUD BACKUP ===
        val gujGoal = cleanGoal
            .replace("ફોન લગાવ", "call").replace("ફોન કર", "call")
            .replace("સમય", "time").replace("તારીખ", "date")
            .replace("હિસાબ બતાવ", "total kharcha").replace("પૈસા લખ", "kharcha likh")
            .replace("ચાલુ કર", "on").replace("બંધ કર", "off")
        val lowerGuj = gujGoal.lowercase()

        // 1-Tap WhatsApp / Cloud Backup Share ("Cloud backup bhej" / "Hisab share kar")
        if (lowerGuj.contains("cloud backup") || lowerGuj.contains("hisab share") || lowerGuj.contains("backup bhej")) {
            val backupTxt = "=== LALA AI PRO CLOUD BACKUP ===\n" +
                "Total Expense: Rs. " + prefs.getInt("total_expense", 0) + "\n" +
                "Daily Budget: Rs. " + prefs.getInt("daily_budget", 0) + "\n" +
                "Shop Stock: " + prefs.getInt("shop_stock", 0) + " units\n" +
                "Memory: " + (prefs.getString("user_memory", "None") ?: "None")
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Lala AI Pro Backup")
                putExtra(Intent.EXTRA_TEXT, backupTxt)
            }
            safeStart(context, Intent.createChooser(shareIntent, "Save Backup to WhatsApp / Drive"))
            VoiceSpeaker.speak(context, "Ji sir, cloud backup share karne ke liye khol diya hai.")
            onUpdate("☁️ Cloud Backup Ready")
            return
        }

        val lower = cleanGoal.lowercase()
        val srv = AgentAccessibilityService.instance
        val prefs = context.getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
        prefs.edit().putInt("cmd_count", prefs.getInt("cmd_count", 0) + 1).apply()

        val masterCode = prefs.getString("master_code", "") ?: ""
        val isUnlocked = prefs.getBoolean("bot_unlocked", true)
        if (masterCode.isNotEmpty()) {
            if (lower.contains("lock ho ja") || lower.contains("bot lock") || (lower.contains("lock kar") && !lower.contains("screen"))) {
                prefs.edit().putBoolean("bot_unlocked", false).apply(); VoiceSpeaker.speak(context, "Ji malik, lock ho gaya."); onUpdate("🔒 Locked"); return
            }
            if (!isUnlocked) {
                if (lower.contains(masterCode.lowercase())) { prefs.edit().putBoolean("bot_unlocked", true).apply(); VoiceSpeaker.speak(context, "Swagat hai malik!"); onUpdate("🔓 Unlocked"); return }
                else { VoiceSpeaker.speak(context, "Access denied! Secret code boliye."); onUpdate("🔒 Locked"); return }
            }
        }

        val customShortcuts = prefs.getString("custom_aliases", "") ?: ""
        for (entry in customShortcuts.split(";")) {
            val kv = entry.split("=", limit = 2)
            if (kv.size == 2 && kv[0].trim().isNotEmpty() && lower == kv[0].trim().lowercase()) { executeGoal(context, kv[1].trim(), onUpdate, depth + 1); return }
        }
        if (lower.startsWith("shortcut bana") && (cleanGoal.contains("=") || lower.contains("matlab"))) {
            val raw = cleanGoal.replace(Regex("shortcut bana", RegexOption.IGNORE_CASE), "").replace(Regex("\\s+matlab\\s+", RegexOption.IGNORE_CASE), "=").trim()
            prefs.edit().putString("custom_aliases", "$customShortcuts;$raw").apply(); VoiceSpeaker.speak(context, "Shortcut saved sir."); onUpdate("⚡ Saved"); return
        }
        if (lower.contains("tera naam") || lower.contains("naam rakh")) {
            val nm = cleanGoal.replace(Regex("ab se|tera naam|naam rakh|hai|kar de", RegexOption.IGNORE_CASE), "").trim()
            if (nm.length in 2..15) { prefs.edit().putString("custom_bot_name", nm.lowercase()).apply(); VoiceSpeaker.speak(context, "Ab se mera naam $nm hai."); onUpdate("🤖 $nm"); return }
        }
        if (lower.contains("wake word")) { val on = !lower.contains("off") && !lower.contains("band"); FloatingBubbleService.toggleWakeWord(on); onUpdate(if (on) "🎙️ Wake ON" else "🔇 Wake OFF"); return }
        if (lower.contains("so ja") || lower.contains("sleep assistant")) { FloatingBubbleService.toggleWakeWord(false); FloatingBubbleService.setAutoScroll(false); srv?.goHome(); VoiceSpeaker.speak(context, "Shubh ratri sir!"); onUpdate("😴 Sleeping"); return }
        if (lower.contains("awaz patli") || lower.contains("awaz bhari") || lower.contains("fast bol") || lower.contains("slow bol") || lower.contains("normal awaz")) {
            when { lower.contains("patli") -> VoiceSpeaker.setVoiceStyle(context, 1.45f, 1.1f); lower.contains("bhari") -> VoiceSpeaker.setVoiceStyle(context, 0.72f, 0.98f); lower.contains("fast") -> VoiceSpeaker.setVoiceStyle(context, 1.0f, 1.45f); lower.contains("slow") -> VoiceSpeaker.setVoiceStyle(context, 1.0f, 0.80f); else -> VoiceSpeaker.setVoiceStyle(context, 1.0f, 1.08f) }
            VoiceSpeaker.speak(context, "Awaz set kar di hai sir."); onUpdate("🎙️ Voice Set"); return
        }
        if (lower.contains("dhire bol") || lower.contains("whisper mode")) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager; am.setStreamVolume(AudioManager.STREAM_MUSIC, (am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 0.2).toInt().coerceAtLeast(1), 0)
            VoiceSpeaker.setVoiceStyle(context, 0.95f, 0.90f); VoiceSpeaker.speak(context, "Whisper mode on."); onUpdate("🤫 Whisper"); return
        }
        if (lower.contains("jarvis mode") || lower.contains("gujarati mode") || lower.contains("boss mode") || lower.contains("grok mode") || lower.contains("expert ban")) {
            prefs.edit().putString("voice_persona", cleanGoal).apply(); VoiceSpeaker.speak(context, "$cleanGoal activate."); onUpdate("🎭 $cleanGoal"); return
        }
        if ((lower.contains("india") || lower.contains("dubai") || lower.contains("london") || lower.contains("ghana") || lower.contains("america")) && lower.contains("time")) {
            val tz = when { lower.contains("india") -> "Asia/Kolkata"; lower.contains("dubai") -> "Asia/Dubai"; lower.contains("london") -> "Europe/London"; lower.contains("america") -> "America/New_York"; else -> "Africa/Accra" }
            val wt = SimpleDateFormat("hh:mm a, dd MMM", Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone(tz) }.format(Date())
            VoiceSpeaker.speak(context, "Abhi wahan $wt hue hain."); onUpdate("🌍 $wt"); return
        }
        if (lower.contains("speed dial")) {
            val slot = Regex("[1-3]").find(lower)?.value ?: "1"
            if (lower.contains("set")) { val c = cleanGoal.replace(Regex("speed dial|set|par|[1-3]", RegexOption.IGNORE_CASE), "").trim(); prefs.edit().putString("speed_dial_$slot", c).apply(); VoiceSpeaker.speak(context, "Speed dial $slot set."); onUpdate("⚡ SD $slot = $c"); return }
            else { val sv = prefs.getString("speed_dial_$slot", "") ?: ""; if (sv.isNotEmpty() && makeDirectCall(context, sv)) { VoiceSpeaker.speak(context, "$sv ko call."); onUpdate("📞 $sv") }; return }
        }
        if (lower.contains("daily budget") || lower.contains("budget set") || lower.contains("budget bata")) {
            val amt = Regex("[0-9]+").find(lower)?.value?.toIntOrNull() ?: 0
            if (amt > 0) { prefs.edit().putInt("daily_budget", amt).apply(); VoiceSpeaker.speak(context, "Budget $amt set."); onUpdate("💳 ₹$amt") }
            else { val b = prefs.getInt("daily_budget", 0); VoiceSpeaker.speak(context, "Budget $b hai."); onUpdate("💳 ₹$b") }; return
        }
        if (lower.contains("udhar")) {
            val amt = Regex("[0-9]+").find(lower)?.value?.toIntOrNull() ?: 0
            val p = cleanGoal.replace(Regex("ko|ka|ke|udhar|diye|diya|liye|bata|hisab|[0-9]+", RegexOption.IGNORE_CASE), " ").trim().replace(Regex("\\s+"), " ").lowercase()
            if (p.isNotEmpty()) {
                var bal = prefs.getInt("udhar_$p", 0)
                if (amt > 0) { bal = if (lower.contains("liye") || lower.contains("jama")) (bal - amt).coerceAtLeast(0) else bal + amt; prefs.edit().putInt("udhar_$p", bal).apply() }
                VoiceSpeaker.speak(context, "$p ka udhar $bal rupaye hai."); onUpdate("📒 $p: ₹$bal"); return
            }
        }
        if (lower.contains("rupaye") || lower.contains("kharcha likh")) {
            val amt = Regex("[0-9]+").findAll(lower).lastOrNull()?.value?.toIntOrNull() ?: 0
            if (amt > 0) {
                val tot = prefs.getInt("total_expense", 0) + amt; prefs.edit().putInt("total_expense", tot).apply()
                val lim = prefs.getInt("daily_budget", 0); val warn = if (lim > 0 && tot > lim) " Alert! Budget cross!" else ""
                VoiceSpeaker.speak(context, "$amt likh liye. Total $tot rupaye.$warn"); onUpdate("💰 ₹$tot"); return
            }
        }
        if (lower.contains("total kharcha") || lower.contains("kharcha bata")) { val tot = prefs.getInt("total_expense", 0); VoiceSpeaker.speak(context, "Total $tot rupaye."); onUpdate("💰 ₹$tot"); return }
        if (lower.contains("stock")) {
            var cur = prefs.getInt("shop_stock", 0); val n = Regex("[0-9]+").find(lower)?.value?.toIntOrNull() ?: 0
            if (lower.contains("add") || lower.contains("jod")) cur += n else if (lower.contains("minus") || lower.contains("kam")) cur = (cur - n).coerceAtLeast(0)
            prefs.edit().putInt("shop_stock", cur).apply(); VoiceSpeaker.speak(context, "Stock $cur unit hai."); onUpdate("📦 $cur"); return
        }
        if (lower.contains("gst") || lower.contains("discount")) {
            val nums = Regex("[0-9]+(\\.[0-9]+)?").findAll(lower).map { it.value.toDouble() }.toList()
            if (nums.size >= 2) { val tax = (nums[0] * nums[1]) / 100.0; val tot = if (lower.contains("discount")) nums[0] - tax else nums[0] + tax; VoiceSpeaker.speak(context, "Final $tot rupaye."); onUpdate("🧾 ₹$tot"); return }
        }
        if (lower.contains("emi")) {
            val nums = Regex("[0-9]+(\\.[0-9]+)?").findAll(lower).map { it.value.toDouble() }.toList()
            if (nums.size >= 3 && nums[2] > 0) { val p = nums[0]; val r = nums[1]/1200.0; val m = nums[2]; val emi = if (r > 0) (p*r*Math.pow(1+r,m))/(Math.pow(1+r,m)-1) else p/m; VoiceSpeaker.speak(context, "EMI ${emi.toInt()} rupaye."); onUpdate("🏦 ₹${emi.toInt()}"); return }
        }
        if (lower.contains("byaj") || lower.contains("interest")) {
            val nums = Regex("[0-9]+(\\.[0-9]+)?").findAll(lower).map { it.value.toDouble() }.toList()
            if (nums.size >= 3) { val b = (nums[0]*nums[1]*nums[2])/100.0; VoiceSpeaker.speak(context, "Byaj $b rupaye."); onUpdate("💰 ₹$b"); return }
        }
        if (lower.contains("average") || lower.contains("mileage")) {
            val nums = Regex("[0-9]+(\\.[0-9]+)?").findAll(lower).map { it.value.toDouble() }.toList()
            if (nums.size >= 2 && nums[1] > 0) { val avg = String.format(Locale.ENGLISH, "%.2f", nums[0]/nums[1]); VoiceSpeaker.speak(context, "Average $avg km per liter."); onUpdate("⛽ $avg km/L"); return }
        }
        if (lower.contains("bmi")) {
            val nums = Regex("[0-9]+(\\.[0-9]+)?").findAll(lower).map { it.value.toDouble() }.toList()
            if (nums.size >= 2 && nums[0] > 50) { val h = nums[0]/100.0; val bmi = String.format(Locale.ENGLISH, "%.1f", nums[1]/(h*h)); VoiceSpeaker.speak(context, "BMI $bmi hai."); onUpdate("🩺 BMI: $bmi"); return }
        }
        val calcM = Regex("([0-9]+)\\s*([+*/-])\\s*([0-9]+)").find(lower)
        if (calcM != null) {
            val a = calcM.groupValues[1].toDouble(); val b = calcM.groupValues[3].toDouble()
            val ans = when (calcM.groupValues[2]) { "+" -> a+b; "-" -> a-b; "*" -> a*b; "/" -> if (b != 0.0) a/b else 0.0; else -> 0.0 }
            VoiceSpeaker.speak(context, "Jawab $ans hai."); onUpdate("Done: $ans"); return
        }

}
}