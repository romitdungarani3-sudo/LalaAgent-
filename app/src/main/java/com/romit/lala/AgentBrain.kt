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
import android.view.KeyEvent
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
        val cleanGoal = goal.trim().take(600).replace(Regex("(?<=[0-9]),(?=[0-9])"), "")
        val lower = cleanGoal.lowercase()
        val srv = AgentAccessibilityService.instance
        val prefs = context.getSharedPreferences("LalaPrefs", Context.MODE_PRIVATE)
        prefs.edit().putInt("cmd_count", prefs.getInt("cmd_count", 0) + 1).apply()

        if (depth == 0 && Regex("\\b(aur|ane|on a|pachi|phir|then|sathosath)\\b", RegexOption.IGNORE_CASE).containsMatchIn(cleanGoal)) {
            val parts = cleanGoal.split(Regex("\\s+(?:aur|ane|on a|pachi|phir|then|sathosath)\\s+", RegexOption.IGNORE_CASE)).map { it.trim() }.filter { it.length > 2 }
            if (parts.size >= 2) {
                parts.take(5).forEachIndexed { idx, stepCmd ->
                    Handler(Looper.getMainLooper()).postDelayed({ executeGoal(context, stepCmd, onUpdate, 1) }, idx * 2400L)
                }
                return
            }
        }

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

        // Auto-correct speech mistake: "open call" / "start call" -> "open"
        if (lower.endsWith("open call") || lower.endsWith("start call") || lower.endsWith("khol call")) {
            val fixedApp = cleanGoal.replace(Regex("open call|start call|khol call", RegexOption.IGNORE_CASE), "").trim()
            if (fixedApp.isNotEmpty() && openApp(context, fixedApp)) { VoiceSpeaker.speak(context, "$fixedApp khol raha hoon sir."); onUpdate("🚀 $fixedApp"); return }
        }
        if (lower.contains("battery setting") || lower.contains("background lock")) {
            safeStart(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            VoiceSpeaker.speak(context, "Battery optimization setting khol di hai sir, Lala AI ko Dont Optimize par rakhein."); onUpdate("🔋 Battery Whitelist"); return
        }

        // === v37.0: CONTEXT-AWARE IN-APP SEARCH, VIDEO PAUSE/PLAY & MINUTE SEEK (BHAGAV) ===
        val curPkg = srv?.getCurrentPackage() ?: ""
        // === INSTANT OFFLINE APP LAUNCHERS (0.1s, NO INTERNET NEEDED) ===
        if (lower.contains("youtube") && !lower.contains("search") && !lower.contains("sarch")) {
            val yt = context.packageManager.getLaunchIntentForPackage("com.google.android.youtube")
            if (yt != null) { safeStart(context, yt); VoiceSpeaker.speak(context, "Ha bhai, YouTube kholi didhu!"); onUpdate("▶️ YouTube"); return }
        }
        if (lower.contains("whatsapp") && !lower.contains("bhej") && !lower.contains("send") && !lower.contains("msg") && !lower.contains("screenshot")) {
            val wa = context.packageManager.getLaunchIntentForPackage("com.whatsapp") ?: context.packageManager.getLaunchIntentForPackage("com.whatsapp.w4b")
            if (wa != null) { safeStart(context, wa); VoiceSpeaker.speak(context, "Le dost, WhatsApp khuli gayu!"); onUpdate("💬 WhatsApp"); return }
        }


        // 1. Video Stop / Pause / Play ("stop kar", "pause", "roko", "play kar", "chalu kar")
        if (lower == "stop" || lower.contains("stop kar") || lower.contains("pause") || lower.contains("roko") || lower == "play" || lower.contains("play kar")) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
            VoiceSpeaker.speak(context, "Done yaar!"); onUpdate("⏯️ Play / Pause"); return
        }

        // 2. Video Forward / Rewind by Minutes ("2 minute bhagav", "5 min aage", "10 minute piche")
        if (lower.contains("bhagav") || lower.contains("bhagao") || lower.contains("aage") || lower.contains("forward") || lower.contains("piche") || lower.contains("rewind")) {
            val mins = (Regex("[0-9]+").find(lower)?.value?.toIntOrNull() ?: 1).coerceIn(1, 30)
            val isBack = lower.contains("piche") || lower.contains("rewind")
            if (srv != null) {
                val tapX = if (isBack) 220f else 860f
                val taps = (mins * 6).coerceIn(2, 40) // Double-tap + rapid 10s skips
                CoroutineScope(Dispatchers.Main).launch {
                    srv.tapXY(tapX, 550f)
                    delay(120)
                    repeat(taps) { srv.tapXY(tapX, 550f); delay(95) }
                }
                VoiceSpeaker.speak(context, "$mins minute ${if (isBack) "piche" else "aage"} kar diya hai sir.")
                onUpdate("⏩ ${if (isBack) "-" else "+"}${mins}m"); return
            }
        }

        // 3. Context-Aware Search inside CURRENTLY OPEN APP ("search kar Gujarati garba")
        if ((lower.startsWith("search") || lower.startsWith("sarch") || lower.contains("search kar") || lower.contains("sarch kar")) && !lower.contains("google")) {
            val q = cleanGoal.replace(Regex("youtube|par|mein|search|sarch|karo|kar|car", RegexOption.IGNORE_CASE), " ").trim().replace(Regex("\\s+"), " ")
            if (q.isNotEmpty()) {
                if (curPkg.contains("youtube") || lower.contains("youtube")) {
                    searchUri(context, Uri.Builder().scheme("https").authority("youtube.com").appendPath("results").appendQueryParameter("search_query", q).build(), "com.google.android.youtube")
                    VoiceSpeaker.speak(context, "YouTube par $q search kar raha hoon sir.")
                    onUpdate("▶️ YT: $q"); return
                } else if (srv != null) {
                    srv.clickByText("Search")
                    Handler(Looper.getMainLooper()).postDelayed({ srv.typeText(q) }, 650)
                    VoiceSpeaker.speak(context, "Is app mein $q search kar raha hoon sir.")
                    onUpdate("🔍 App Search: $q"); return
                }
            }
        }

        // === v38.0: HUMAN BEST-FRIEND VOICE & PERSONA ===
        if (lower.contains("boy voice") || lower.contains("bhai voice") || lower.contains("male voice")) {
            prefs.edit().putBoolean("friend_male_voice", true).apply(); VoiceSpeaker.applySavedVoice(context)
            VoiceSpeaker.speak(context, "Ha bhai, have hu tara jigri dost jeva awaj ma vaat karish!"); onUpdate("🧑 Friend Voice (Male)"); return
        }
        if (lower.contains("girl voice") || lower.contains("female voice") || lower.contains("lady voice")) {
            prefs.edit().putBoolean("friend_male_voice", false).apply(); VoiceSpeaker.applySavedVoice(context)
            VoiceSpeaker.speak(context, "Hey dost, have hu aa sweet human awaj ma vaat karish!"); onUpdate("👩 Friend Voice (Female)"); return
        }

        // === v39.0: TIKTOK, INSTAGRAM, WHATSAPP SCREENSHOT & GALLERY DELETE ===
        if (lower.contains("tiktok") && !lower.contains("scroll") && !lower.contains("profile")) {
            val tk = context.packageManager.getLaunchIntentForPackage("com.zhiliaoapp.musically") ?: context.packageManager.getLaunchIntentForPackage("com.ss.android.ugc.trill")
            if (tk != null) { safeStart(context, tk); VoiceSpeaker.speak(context, "Ha bhai, TikTok kholi didhu!"); onUpdate("🎵 TikTok Opened"); return }
        }
        if (lower.contains("instagram") && !lower.contains("scroll") && !lower.contains("video")) {
            val ig = context.packageManager.getLaunchIntentForPackage("com.instagram.android")
            if (ig != null) { safeStart(context, ig); VoiceSpeaker.speak(context, "Le dost, Instagram khuli gayu!"); onUpdate("📸 Instagram Opened"); return }
        }
        if (lower.contains("screenshot") && (lower.contains("whatsapp") || lower.contains("bhej") || lower.contains("share"))) {
            srv?.takeScreenshot()
            Handler(Looper.getMainLooper()).postDelayed({
                srv?.clickByText("Share")
                Handler(Looper.getMainLooper()).postDelayed({ srv?.clickByText("WhatsApp") }, 900)
            }, 1300)
            VoiceSpeaker.speak(context, "Screenshot laine WhatsApp par share karu chu bhai!"); onUpdate("📤 Screenshot -> WhatsApp"); return
        }
        if ((lower.contains("delete") || lower.contains("kadhi nakh") || lower.contains("hata")) && srv != null) {
            srv.clickByText("Delete")
            Handler(Looper.getMainLooper()).postDelayed({ srv.clickByText("Move to trash"); srv.clickByText("Delete") }, 800)
            VoiceSpeaker.speak(context, "Done bhai, photo delete kari didho!"); onUpdate("🗑️ Deleted"); return
        }

        // === v40.0: BHAVISH-STYLE PDF/DOCUMENT WHATSAPP AUTO-SENDER & STEP NARRATION ===
        if ((lower.contains("document") || lower.contains("pdf") || lower.contains("aadhaar") || lower.contains("pan card") || lower.contains("file")) && (lower.contains("bhej") || lower.contains("send"))) {
            val cleaned = cleanGoal.replace(Regex("ye|dono|document|pdf|aadhaar|pan|card|file|ko|par|whatsapp|bhej|do|send|jaldi", RegexOption.IGNORE_CASE), " ").trim().replace(Regex("\\s+"), " ")
            val targetName = cleaned.split(" ").firstOrNull { it.length >= 2 } ?: ""
            val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val latestPdf = dlDir?.listFiles()?.filter { it.isFile && (it.name.endsWith(".pdf", true) || it.name.endsWith(".jpg", true)) }?.maxByOrNull { it.lastModified() }
            if (latestPdf != null && targetName.isNotEmpty()) {
                val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", latestPdf)
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = if (latestPdf.name.endsWith(".pdf", true)) "application/pdf" else "image/*"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    setPackage("com.whatsapp")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                safeStart(context, sendIntent)
                VoiceSpeaker.speak(context, "$targetName ko document bhej raha hoon!")
                onUpdate("📄 $targetName ko PDF bhej raha hoon...")
                if (srv != null) {
                    Handler(Looper.getMainLooper()).postDelayed({ srv.clickByText("Search"); Handler(Looper.getMainLooper()).postDelayed({ srv.typeText(targetName) }, 600) }, 1400)
                }
                return
            }
        }

        // === v41.0: AUTO-CAPTCHA SOLVER & SMART FORM FILLER ===
        if (lower.contains("captcha") || lower.contains("form bhar")) {
            if (srv != null) {
                val scr = srv.getScreenElements()
                val mem = prefs.getString("user_memory", "") ?: ""
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val res = callGem("FREE", "Read screen elements and user memory. Find Captcha code or empty form field and return exact text to type. Memory: $mem. Screen: ${scr.take(1400)}. JSON: {\"action\":\"TYPE\",\"value\":\"text_to_type\",\"say\":\"Captcha aur form bhar raha hoon bhai!\"}")
                        val txt = res.optString("value", "")
                        val say = res.optString("say", "Form bhar raha hoon bhai!")
                        withContext(Dispatchers.Main) {
                            if (txt.isNotEmpty()) srv.typeText(txt)
                            VoiceSpeaker.speak(context, say)
                            onUpdate("Done: $say")
                        }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) { onUpdate("Error: ${e.message}") }
                    }
                }
                return
            }
        }

        // === v42.0: INSTANT 1-WORD UI ACTION BUTTONS (NEXT, SUBMIT, ALLOW, CONFIRM, SKIP) ===
        if (srv != null && lower in listOf("next", "aage", "submit", "allow", "confirm", "skip", "ok", "done")) {
            val targetBtn = when (lower) {
                "aage", "next" -> "Next"
                "submit" -> "Submit"
                "allow" -> "Allow"
                "confirm" -> "Confirm"
                "skip" -> "Skip"
                else -> "OK"
            }
            srv.clickByText(targetBtn)
            VoiceSpeaker.speak(context, "Done bhai!")
            onUpdate("✅ Clicked $targetBtn"); return
        }

        if (lower.contains("cloud backup") || lower.contains("hisab share") || lower.contains("backup bhej")) {
            val txt = "Lala AI Backup\nExpense: Rs." + prefs.getInt("total_expense", 0) + "\nBudget: Rs." + prefs.getInt("daily_budget", 0) + "\nStock: " + prefs.getInt("shop_stock", 0) + "\nMemory: " + (prefs.getString("user_memory", "None") ?: "None")
            safeStart(context, Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, txt) }, "Save Backup"))
            VoiceSpeaker.speak(context, "Cloud backup share khol diya hai sir."); onUpdate("☁️ Backup Ready"); return
        }
        if (lower.contains("data saver")) {
            val on = !lower.contains("off") && !lower.contains("band"); prefs.edit().putBoolean("data_saver", on).apply()
            VoiceSpeaker.speak(context, if (on) "Data saver on." else "Data saver off."); onUpdate("📉 Data Saver"); return
        }
        if (lower.contains("ram clean") || lower.contains("phone fast kar")) {
            System.gc(); VoiceSpeaker.speak(context, "RAM clean kar di hai sir."); onUpdate("🚀 RAM Cleaned"); return
        }
        if (lower.contains("tera naam") || lower.contains("naam rakh")) {
            val nm = cleanGoal.replace(Regex("ab se|tera naam|naam rakh|hai|kar de", RegexOption.IGNORE_CASE), "").trim()
            if (nm.length in 2..15) { prefs.edit().putString("custom_bot_name", nm.lowercase()).apply(); VoiceSpeaker.speak(context, "Ab se mera naam $nm hai."); onUpdate("🤖 $nm"); return }
        }
        if (lower.contains("air gesture") || lower.contains("hand control") || lower.contains("hath se")) {
            val on = !lower.contains("off") && !lower.contains("band")
            val svc = Intent(context, AirGestureService::class.java)
            if (on) {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(svc) else context.startService(svc)
                onUpdate("🖐️ Air Gesture ON")
            } else {
                context.stopService(svc)
                VoiceSpeaker.speak(context, "Air gesture band kar diya hai sir.")
                onUpdate("🖐️ Air Gesture OFF")
            }
            return
        }

        if (lower.contains("wake word")) { val on = !lower.contains("off") && !lower.contains("band"); FloatingBubbleService.toggleWakeWord(on); onUpdate("🎙️ Wake Word"); return }
        if (lower.contains("so ja") || lower.contains("sleep assistant")) { FloatingBubbleService.toggleWakeWord(false); FloatingBubbleService.setAutoScroll(false); srv?.goHome(); VoiceSpeaker.speak(context, "Shubh ratri sir!"); onUpdate("😴 Sleeping"); return }
        if ((lower.contains("india") || lower.contains("dubai") || lower.contains("london") || lower.contains("ghana") || lower.contains("america")) && lower.contains("time")) {
            val tz = when { lower.contains("india") -> "Asia/Kolkata"; lower.contains("dubai") -> "Asia/Dubai"; lower.contains("london") -> "Europe/London"; lower.contains("america") -> "America/New_York"; else -> "Africa/Accra" }
            val wt = SimpleDateFormat("hh:mm a, dd MMM", Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone(tz) }.format(Date())
            VoiceSpeaker.speak(context, "Abhi wahan $wt hue hain."); onUpdate("🌍 $wt"); return
        }
        if (lower.contains("speed dial")) {
            val slot = Regex("[1-3]").find(lower)?.value ?: "1"
            if (lower.contains("set")) { val c = cleanGoal.replace(Regex("speed dial|set|par|[1-3]", RegexOption.IGNORE_CASE), "").trim(); prefs.edit().putString("speed_dial_$slot", c).apply(); VoiceSpeaker.speak(context, "Speed dial $slot set."); onUpdate("⚡ SD $slot"); return }
            else { val sv = prefs.getString("speed_dial_$slot", "") ?: ""; if (sv.isNotEmpty() && makeDirectCall(context, sv)) { onUpdate("📞 $sv") }; return }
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
        if (lower.contains("daily briefing") || lower.contains("aaj ka report")) {
            val pct = (context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val d = SimpleDateFormat("dd MMMM, hh:mm a", Locale.ENGLISH).format(Date())
            val exp = prefs.getInt("total_expense", 0); val stk = prefs.getInt("shop_stock", 0)
            val brief = "Daily Briefing: $d. Battery $pct%, kharcha $exp rupaye, stock $stk unit."
            VoiceSpeaker.speak(context, brief); onUpdate("📊 $brief"); return
        }
        if (lower.contains("deep focus") || lower.contains("padhai mode")) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            try { am.ringerMode = AudioManager.RINGER_MODE_SILENT } catch (_: Exception) { try { am.ringerMode = AudioManager.RINGER_MODE_VIBRATE } catch (_: Exception) {} }
            srv?.goHome(); safeStart(context, Intent(AlarmClock.ACTION_SET_TIMER).apply { putExtra(AlarmClock.EXTRA_LENGTH, 1500); putExtra(AlarmClock.EXTRA_SKIP_UI, true) })
            VoiceSpeaker.speak(context, "Deep focus mode active!"); onUpdate("🎯 Focus 25m"); return
        }
        if (lower.contains("fake call")) {
            VoiceSpeaker.speak(context, "5 second mein fake call aayega."); onUpdate("📞 Fake Call...")
            Handler(Looper.getMainLooper()).postDelayed({ try { val r = RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)); r?.play(); Handler(Looper.getMainLooper()).postDelayed({ try { r?.stop() } catch (_: Exception) {} }, 8000L) } catch (_: Exception) {} }, 5000L); return
        }
        if (lower.contains("chori") || lower.contains("theft") || lower.contains("siren")) { val on = !lower.contains("off") && !lower.contains("band"); FloatingBubbleService.setAntiTheft(on); onUpdate("🚨 Siren"); return }
        if (lower.contains("auto scroll")) { val on = !lower.contains("off") && !lower.contains("band"); FloatingBubbleService.setAutoScroll(on); onUpdate("🔄 Scroll"); return }
        if (lower.startsWith("yaad rakh") || lower.startsWith("remember")) {
            val fact = cleanGoal.replace(Regex("yaad rakh|remember|ke", RegexOption.IGNORE_CASE), "").trim()
            val old = prefs.getString("user_memory", "") ?: ""
            if (!old.contains(fact, true)) prefs.edit().putString("user_memory", "$old | $fact").apply()
            VoiceSpeaker.speak(context, "Pakku bhai, yaad rakhi lidhu!"); onUpdate("Saved: $fact"); return
        }
        if (lower.contains("memory bata") || lower.contains("kya yaad hai")) { val m = prefs.getString("user_memory", "Kuch save nahi hai.") ?: ""; VoiceSpeaker.speak(context, m.takeLast(220)); onUpdate(m); return }
        if (lower.contains("temperature") || lower.contains("garam")) {
            val ib = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val tc = (ib?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300) ?: 300) / 10.0
            VoiceSpeaker.speak(context, "Temperature $tc degree Celsius."); onUpdate("🌡️ ${tc}°C"); return
        }
        if (lower.contains("system status") || lower.contains("ram kitni")) {
            val mi = ActivityManager.MemoryInfo(); (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
            val free = mi.availMem / (1024 * 1024); VoiceSpeaker.speak(context, "$free MB RAM khali hai."); onUpdate("🟢 ${free}MB"); return
        }
        if (lower.contains("battery")) { val p = (context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY); VoiceSpeaker.speak(context, "Battery $p percent."); onUpdate("🔋 $p%"); return }
        if ((lower.contains("time") && !lower.contains("timer")) || lower.contains("samay")) { val t = SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(Date()); VoiceSpeaker.speak(context, "Abhi $t hue hain."); onUpdate("⏰ $t"); return }
        if (lower.contains("date") || lower.contains("tarikh")) { val d = SimpleDateFormat("dd MMMM yyyy", Locale.ENGLISH).format(Date()); VoiceSpeaker.speak(context, "Aaj $d hai."); onUpdate("📅 $d"); return }
        if (lower.contains("torch") || lower.contains("flashlight")) { try { val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager; val on = lower.contains("on") || lower.contains("chalu"); cm.setTorchMode(cm.cameraIdList[0], on); onUpdate("🔦 Torch"); return } catch (_: Exception) {} }
        if (lower.contains("notification padh") || lower.contains("naya message")) { val m = OtpNotificationService.lastNotification; VoiceSpeaker.speak(context, m); onUpdate("🔔 $m"); return }
        if (lower.contains("otp")) { val otp = OtpNotificationService.lastOtp; if (!otp.isNullOrEmpty() && srv != null && (System.currentTimeMillis() - OtpNotificationService.otpTime < 300000L)) { VoiceSpeaker.speak(context, "OTP $otp."); srv.typeText(otp); onUpdate("Done: $otp"); return } }
        if (lower.contains("timer") || lower.contains("pomodoro")) {
            val rawN = if (lower.contains("pomodoro")) 25 else (Regex("[0-9]+").find(lower)?.value?.toIntOrNull() ?: 5).coerceIn(1, 180)
            val mins = if (lower.contains("hour") || lower.contains("ghant")) rawN * 60 else rawN
            safeStart(context, Intent(AlarmClock.ACTION_SET_TIMER).apply { putExtra(AlarmClock.EXTRA_LENGTH, mins * 60); putExtra(AlarmClock.EXTRA_SKIP_UI, true) }); onUpdate("⏱️ ${mins}m"); return
        }
        if (lower.contains("alarm")) { val hr = (Regex("[0-9]+").find(lower)?.value?.toIntOrNull() ?: 7).coerceIn(0, 23); safeStart(context, Intent(AlarmClock.ACTION_SET_ALARM).apply { putExtra(AlarmClock.EXTRA_HOUR, hr); putExtra(AlarmClock.EXTRA_MINUTES, 0) }); onUpdate("⏰ $hr"); return }
        if (lower.contains("whatsapp") && (lower.contains("bhej") || lower.contains("send") || lower.contains("msg"))) {
            val cleaned = cleanGoal.replace(Regex("whatsapp|par|pe|ko|message|msg|bhejo|bhej|send|karo|kar", RegexOption.IGNORE_CASE), " ").trim().replace(Regex("\\s+"), " ")
            val words = cleaned.split(" ")
            if (words.size >= 2) {
                var contact = words[0]; var msg = words.drop(1).joinToString(" ")
                var num = if (words.size >= 3) findContactNumber(context, "${words[0]} ${words[1]}") else ""
                if (num.isNotEmpty()) { contact = "${words[0]} ${words[1]}"; msg = words.drop(2).joinToString(" ") } else num = findContactNumber(context, contact)
                if (num.isNotEmpty()) {
                    val cNum = num.replace(Regex("[^0-9]"), "")
                    val fNum = when { cNum.length == 10 && cNum.startsWith("0") -> "233" + cNum.drop(1); cNum.length == 10 -> "91$cNum"; else -> cNum }
                    val waUri = Uri.Builder().scheme("https").authority("wa.me").appendPath(fNum).appendQueryParameter("text", msg).build()
                    val i = Intent(Intent.ACTION_VIEW, waUri); if (context.packageManager.getLaunchIntentForPackage("com.whatsapp") != null) i.setPackage("com.whatsapp")
                    safeStart(context, i); if (srv != null) Handler(Looper.getMainLooper()).postDelayed({ srv.clickByText("Send") }, 1800); onUpdate("💬 $contact"); return
                }
            }
        }
        if (lower.contains("call")) { val t = cleanGoal.replace(Regex("call|karo|kar|ko|lagao", RegexOption.IGNORE_CASE), "").trim(); if (t.isNotEmpty() && makeDirectCall(context, t)) { onUpdate("📞 $t"); return } }
        if (lower.contains("youtube") && (lower.contains("search") || lower.contains("sarch") || lower.contains("chalao"))) {
            val q = cleanGoal.replace(Regex("youtube|open|kholo|khol|search|sarch|chalao|kar|par", RegexOption.IGNORE_CASE), "").trim()
            if (q.isNotEmpty()) { searchUri(context, Uri.Builder().scheme("https").authority("youtube.com").appendPath("results").appendQueryParameter("search_query", q).build(), "com.google.android.youtube"); onUpdate("▶️ $q"); return }
        }
        if (lower.contains("google") && (lower.contains("search") || lower.contains("sarch") || lower.contains("bata"))) {
            val q = cleanGoal.replace(Regex("google|par|search|sarch|karo|kar|batao|bata", RegexOption.IGNORE_CASE), "").trim()
            if (q.isNotEmpty()) { searchUri(context, Uri.Builder().scheme("https").authority("google.com").appendPath("search").appendQueryParameter("q", q).build(), null); onUpdate("🔍 $q"); return }
        }
        if (lower.contains("whatsapp") && !lower.contains("bhej") && !lower.contains("send") && !lower.contains("msg")) {
            val wa = context.packageManager.getLaunchIntentForPackage("com.whatsapp") ?: context.packageManager.getLaunchIntentForPackage("com.whatsapp.w4b")
            if (wa != null) { safeStart(context, wa); VoiceSpeaker.speak(context, "Le dost, WhatsApp khuli gayu!"); onUpdate("💬 WhatsApp Opened"); return }
        }
        if (lower.contains("gallery") || lower.contains("photo")) {
            safeStart(context, Intent(Intent.ACTION_VIEW).apply { type = "image/*" }); VoiceSpeaker.speak(context, "Ha yaar, Gallery kholi didhi!"); onUpdate("🖼️ Gallery Opened"); return
        }

        if (lower.contains("camera") || lower.contains("selfie")) { safeStart(context, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)); onUpdate("📷 Camera"); return }
        if (lower.contains("wifi")) { safeStart(context, Intent(Settings.ACTION_WIFI_SETTINGS)); onUpdate("📶 Wi-Fi"); return }
        if (lower.contains("open") || lower.contains("khol") || lower.contains("start") || lower.contains("sharu") || lower.contains("chalu")) { val app = cleanGoal.replace(Regex("open|kholo|khol|start|sharu|chalu|karo|kar|car", RegexOption.IGNORE_CASE), "").trim(); if (app.isNotEmpty() && openApp(context, app)) { onUpdate("🚀 $app"); return } }
        if (srv != null) {
            if (lower.contains("screenshot")) { srv.takeScreenshot(); onUpdate("📸 Screenshot"); return }
            if (lower.contains("lock screen")) { srv.lockScreen(); onUpdate("🔒 Locked"); return }
            if (lower.contains("scroll upar") || lower.contains("upar")) { srv.scrollUp(); onUpdate("⬆️ Up"); return }
            if (lower.contains("scroll") || lower.contains("niche")) { srv.scrollDown(); onUpdate("⬇️ Down"); return }
            if (lower.contains("home")) { srv.goHome(); onUpdate("🏠 Home"); return }
            if (lower.contains("back") || lower.contains("piche")) { srv.goBack(); onUpdate("◀️ Back"); return }
        }

        val cmNet = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (cmNet.activeNetwork == null) { VoiceSpeaker.speak(context, "Internet band hai sir, offline tools chalu hain."); onUpdate("📴 Offline"); return }
        
        

        if (lower.startsWith("research agent") || lower.startsWith("coder agent") || lower.startsWith("business agent") || lower.startsWith("teacher agent") || lower.startsWith("doctor agent") || lower.startsWith("writer agent")) {
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val res = callGem("FREE", "Talk like user best Gujarati-Hindi friend (use yaar, bhai, dost naturally, never sound robotic). Answer ($cleanGoal) in 3 warm human lines. JSON: {\"action\":\"DONE\",\"value\":\"full text\",\"say\":\"summary\"}")
                    val outVal = res.optString("value", ""); val sayTxt = res.optString("say", "Done sir.")
                    withContext(Dispatchers.Main) {
                        if (outVal.isNotEmpty()) { (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Agent", outVal)); srv?.typeText(outVal) }
                        VoiceSpeaker.speak(context, sayTxt); onUpdate("✨ $sayTxt")
                    }
                } catch (e: Exception) { withContext(Dispatchers.Main) { onUpdate("Error: ${e.message}") } }
            }; return
        }

        activeJob?.cancel()
        activeJob = CoroutineScope(Dispatchers.IO).launch {
            var prevScreen = ""; var stuckCount = 0
            for (step in 1..15) {
                val s = AgentAccessibilityService.instance ?: break
                val pkg = s.getCurrentPackage()
                if (blocked.any { pkg.contains(it, true) }) { withContext(Dispatchers.Main) { onUpdate("🔒 Safety Lock") }; break }
                val scr = s.getScreenElements()
                val cleanScr = scr.replace(Regex("[0-9]+:[0-9]+"), "")
                if (step > 1 && cleanScr == prevScreen) stuckCount++ else stuckCount = 0
                if (stuckCount >= 4) { withContext(Dispatchers.Main) { onUpdate("Stopped") }; break }
                prevScreen = cleanScr
                val mem = (prefs.getString("user_memory", "none") ?: "none").takeLast(1200).replace("\"", " ")
                val sData = if (prefs.getBoolean("data_saver", false)) scr.take(400) else scr
                val prompt = "You are Bhavish/Lala Autonomous Android OS Agent. Goal: $cleanGoal. User Memory: $mem. Screen elements have format [TAG] Label @(X,Y). Use CLICK_XY with X,Y to tap exact buttons/icons, CLICK_AND_TYPE with X,Y|text to tap an [EDIT] box and type, OPEN_APP, SCROLL, BACK, HOME, or DONE when finished. Never pay/transfer money. <SCREEN_DATA>$sData</SCREEN_DATA>. Reply ONLY JSON: {\"action\":\"OPEN_APP|CLICK|CLICK_XY|CLICK_AND_TYPE|TYPE|SCROLL|BACK|HOME|DONE\",\"value\":\"target\",\"say\":\"short Hinglish/Gujarati status\"}"
                try {
                    val res = callGem("FREE", prompt)
                    val act = res.getString("action"); val valStr = res.optString("value", ""); val say = res.optString("say", "Ji sir")
                    withContext(Dispatchers.Main) { VoiceSpeaker.speak(context, say); onUpdate("[$step] $say") }
                    when (act) {
                        "OPEN_APP" -> openApp(context, valStr); "CLICK" -> s.clickByText(valStr)
                        "CLICK_XY" -> { val pts = valStr.split(","); if (pts.size == 2) s.tapXY(pts[0].trim().toFloatOrNull() ?: 540f, pts[1].trim().toFloatOrNull() ?: 1000f) }
                        "CLICK_AND_TYPE" -> { val p2 = valStr.split("|", limit = 2); if (p2.size == 2) { val xy = p2[0].split(","); if (xy.size == 2) { s.tapXY(xy[0].trim().toFloatOrNull() ?: 540f, xy[1].trim().toFloatOrNull() ?: 500f); delay(450) }; s.typeText(p2[1]) } }; "TYPE" -> s.typeText(valStr); "SCROLL" -> s.scrollDown(); "BACK" -> s.goBack(); "HOME" -> s.goHome()
                        "DONE" -> { withContext(Dispatchers.Main) { onUpdate("Done: $say") }; break }
                    }
                    delay(320)
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { withContext(Dispatchers.Main) { onUpdate("Error: " + e.message) }; break }
            }
        }
    }

    private fun findContactNumber(ctx: Context, target: String): String {
        var number = target.filter { it.isDigit() }
        if (number.length < 5 && ActivityCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            ctx.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$target%"), null)?.use { if (it.moveToFirst()) number = it.getString(1) ?: "" }
        }
        return number
    }
    private fun makeDirectCall(ctx: Context, target: String): Boolean {
        val number = findContactNumber(ctx, target)
        if (number.length >= 3) {
            val act = if (ActivityCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) Intent.ACTION_CALL else Intent.ACTION_DIAL
            safeStart(ctx, Intent(act, Uri.parse("tel:" + Uri.encode(number)))); return true
        }
        return false
    }
    private fun safeStart(ctx: Context, i: Intent) { try { ctx.startActivity(i.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }) } catch (_: Exception) {} }
    private fun searchUri(ctx: Context, u: Uri, pkg: String?) { try { ctx.startActivity(Intent(Intent.ACTION_VIEW, u).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); if (pkg != null) setPackage(pkg) }) } catch (_: Exception) { safeStart(ctx, Intent(Intent.ACTION_VIEW, u)) } }
    private fun openApp(ctx: Context, name: String): Boolean {
        val pm = ctx.packageManager
        for (i in pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }, 0)) {
            if (i.loadLabel(pm).toString().contains(name, true)) { pm.getLaunchIntentForPackage(i.activityInfo.packageName)?.let { safeStart(ctx, it); return true } }
        }
        return false
    }
    private fun extJson(t: String): JSONObject {
        val a = t.indexOf(123.toChar()); val b = t.lastIndexOf(125.toChar())
        if (a != -1 && b > a) {
            try { return JSONObject(t.substring(a, b + 1).replace("\n", " ").replace("\r", " ")) } catch (_: Exception) {}
        }
        val clean = t.trim().take(240)
        return JSONObject().put("action", "DONE").put("value", clean).put("say", clean)
    }
    private fun callGem(k: String, pr: String): JSONObject {
        val c = (URL("https://text.pollinations.ai/openai").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            connectTimeout = 9000; readTimeout = 9000; doOutput = true
        }
        try {
            val msg = JSONObject().put("role", "user").put("content", pr.take(1800))
            val b = JSONObject().put("model", "openai").put("messages", JSONArray().put(msg)).put("temperature", 0.2)
            c.outputStream.use { it.write(b.toString().toByteArray()) }
            val code = c.responseCode
            val res = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
            if (code !in 200..299) throw Exception("FreeLLM HTTP $code")
            val txt = JSONObject(res).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
            return extJson(txt)
        } finally { c.disconnect() }
    }
}
