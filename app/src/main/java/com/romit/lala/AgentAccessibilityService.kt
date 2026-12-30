package com.romit.lala

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class AgentAccessibilityService : AccessibilityService() {

    companion object {
        var instance: AgentAccessibilityService? = null
        private var lastShotTime = 0L
    }

    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        val blockedApp = getSharedPreferences("LalaPrefs", MODE_PRIVATE).getString("detox_blocked_app", "") ?: ""
        if (blockedApp.isNotEmpty() && pkg.contains(blockedApp, ignoreCase = true)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            VoiceSpeaker.speak(this, "Sir, ye app abhi lock hai.")
        }
    }
    override fun onInterrupt() {}
    override fun onDestroy() { super.onDestroy(); instance = null }

    fun getCurrentPackage(): String = rootInActiveWindow?.packageName?.toString() ?: ""

    fun getScreenElements(): String {
        val root = rootInActiveWindow ?: return ""
        val sb = StringBuilder()
        fun traverse(node: android.view.accessibility.AccessibilityNodeInfo?) {
            if (node == null) return
            val txt = (node.text?.toString() ?: "").trim()
            val desc = (node.contentDescription?.toString() ?: "").trim()
            val label = if (txt.isNotEmpty()) txt else desc
            val r = android.graphics.Rect()
            node.getBoundsInScreen(r)
            val cx = r.centerX(); val cy = r.centerY()
            if (cx > 0 && cy > 0 && (label.isNotEmpty() || node.isEditable || node.isClickable)) {
                val tag = when {
                    node.isEditable -> "[EDIT]"
                    node.isClickable -> "[BTN]"
                    else -> "[TXT]"
                }
                if (label.isNotEmpty() || node.isEditable) {
                    sb.append("$tag ${label.take(40)} @($cx,$cy)\n")
                }
            }
            for (i in 0 until node.childCount) traverse(node.getChild(i))
        }
        traverse(root)
        return sb.toString().take(3200)
    }

    private fun traverse(n: AccessibilityNodeInfo?, sb: StringBuilder, depth: Int = 0) {
        if (depth > 22) return
        if (n == null) return
        val t = n.text?.toString() ?: ""
        val d = n.contentDescription?.toString() ?: ""
        if (t.isNotEmpty() || d.isNotEmpty()) {
            val r = Rect(); n.getBoundsInScreen(r)
            val tag = if (n.isEditable) "[IN]" else if (n.isClickable) "[BTN]" else "[TXT]"
            sb.append("$tag ${t.ifEmpty { d }}(${r.centerX()},${r.centerY()}) | ")
        }
        for (i in 0 until n.childCount) traverse(n.getChild(i), sb, depth + 1)
    }

    fun clickByText(q: String): Boolean {
        val root = rootInActiveWindow ?: return false
        for (n in root.findAccessibilityNodeInfosByText(q)) if (clickNode(n)) return true
        return findByDesc(root, q)
    }

    private fun findByDesc(n: AccessibilityNodeInfo?, q: String): Boolean {
        if (n == null) return false
        if ((n.contentDescription?.toString() ?: "").contains(q, true) && clickNode(n)) return true
        for (i in 0 until n.childCount) if (findByDesc(n.getChild(i), q)) return true
        return false
    }

    private fun clickNode(n: AccessibilityNodeInfo?): Boolean {
        var c = n
        while (c != null) {
            if (c.isClickable) {
                val r = Rect(); c.getBoundsInScreen(r)
                FloatingBubbleService.moveCursorTo(r.centerX().toFloat(), r.centerY().toFloat())
                if (c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                tapXY(r.centerX().toFloat(), r.centerY().toFloat())
                return true
            }
            c = c.parent
        }
        return false
    }

    fun tapXY(x: Float, y: Float) {
        if (x <= 0f || y <= 60f || x > screenW() || y > screenH()) return
        FloatingBubbleService.moveCursorTo(x, y)
        val p = Path().apply { moveTo(x, y) }
        dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 80)).build(), null, null)
    }

    fun doubleTapCenter() = doubleTapXY(screenW() * 0.5f, screenH() * 0.5f)
    fun doubleTapXY(x: Float, y: Float) {
        tapXY(x, y)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tapXY(x, y) }, 120)
    }

    fun typeText(txt: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val inp = findEdit(root) ?: return false
        val r = Rect(); inp.getBoundsInScreen(r)
        FloatingBubbleService.moveCursorTo(r.centerX().toFloat(), r.centerY().toFloat())
        inp.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val b = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, txt) }
        val ok = inp.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b); if (Build.VERSION.SDK_INT >= 30) inp.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id); return ok
    }

    private fun findEdit(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isEditable) return n
        for (i in 0 until n.childCount) findEdit(n.getChild(i))?.let { return it }
        return null
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float) {
        FloatingBubbleService.moveCursorTo(x1, y1)
        val p = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 260)).build(), null, null)
    }


    private fun screenW(): Float = resources.displayMetrics.widthPixels.toFloat()
    private fun screenH(): Float = resources.displayMetrics.heightPixels.toFloat()

    fun scrollDown() = swipe(screenW() * 0.5f, screenH() * 0.78f, screenW() * 0.5f, screenH() * 0.25f)
    fun scrollUp() = swipe(screenW() * 0.5f, screenH() * 0.25f, screenW() * 0.5f, screenH() * 0.78f)
    fun swipeLeft() = swipe(screenW() * 0.85f, screenH() * 0.5f, screenW() * 0.15f, screenH() * 0.5f)
    fun swipeRight() = swipe(screenW() * 0.15f, screenH() * 0.5f, screenW() * 0.85f, screenH() * 0.5f)
    fun goHome() = performGlobalAction(GLOBAL_ACTION_HOME)
    fun goBack() = performGlobalAction(GLOBAL_ACTION_BACK)
    fun openRecents() = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun openNotifications() = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    fun takeScreenshot() { if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) }
    fun lockScreen() { if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) }
    fun toggleSplitScreen() = performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)

    fun captureScreenBase64(onReady: (String?) -> Unit) {
        if (Build.VERSION.SDK_INT >= 30 && System.currentTimeMillis() - lastShotTime > 1200) {
            lastShotTime = System.currentTimeMillis()
            takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(res: ScreenshotResult) {
                    try {
                        val bmp = android.graphics.Bitmap.wrapHardwareBuffer(res.hardwareBuffer, res.colorSpace)
                        val soft = bmp?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                        res.hardwareBuffer.close()
                        if (soft != null) {
                            val scaled = android.graphics.Bitmap.createScaledBitmap(soft, 480, 960, true)
                            val baos = java.io.ByteArrayOutputStream()
                            scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 60, baos)
                            val outStr = android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP); bmp.recycle(); soft.recycle(); scaled.recycle(); onReady(outStr)
                        } else onReady(null)
                    } catch (_: Exception) { onReady(null) }
                }
                override fun onFailure(errorCode: Int) { onReady(null) }
            })
        } else onReady(null)
    }

}
