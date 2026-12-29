package com.romit.lala

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class AgentAccessibilityService : AccessibilityService() {

    companion object {
        var instance: AgentAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    fun getCurrentPackage(): String = rootInActiveWindow?.packageName?.toString() ?: ""

    fun getScreenElements(): String {
        val root = rootInActiveWindow ?: return "Empty screen"
        val sb = StringBuilder()
        traverseNode(root, sb)
        return sb.toString().take(1200)
    }

    private fun traverseNode(node: AccessibilityNodeInfo?, sb: StringBuilder) {
        if (node == null) return
        val text = node.text?.toString() ?: ""
        val desc = node.contentDescription?.toString() ?: ""
        if (text.isNotEmpty() || desc.isNotEmpty()) {
            val tag = if (node.isEditable) "[INPUT]" else if (node.isClickable) "[BTN]" else "[TXT]"
            sb.append("$tag ${text.ifEmpty { desc }} | ")
        }
        for (i in 0 until node.childCount) {
            traverseNode(node.getChild(i), sb)
        }
    }

    fun clickByText(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val nodes = root.findAccessibilityNodeInfosByText(query)
        for (node in nodes) {
            if (clickNodeWithCursor(node)) return true
        }
        return findAndClickByDesc(root, query)
    }

    private fun findAndClickByDesc(node: AccessibilityNodeInfo?, query: String): Boolean {
        if (node == null) return false
        val desc = node.contentDescription?.toString() ?: ""
        if (desc.contains(query, ignoreCase = true)) {
            if (clickNodeWithCursor(node)) return true
        }
        for (i in 0 until node.childCount) {
            if (findAndClickByDesc(node.getChild(i), query)) return true
        }
        return false
    }

    private fun clickNodeWithCursor(node: AccessibilityNodeInfo?): Boolean {
        var curr = node
        while (curr != null) {
            if (curr.isClickable) {
                val rect = Rect()
                curr.getBoundsInScreen(rect)
                FloatingBubbleService.moveCursorTo(rect.centerX().toFloat(), rect.centerY().toFloat())
                return curr.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            curr = curr.parent
        }
        return false
    }

    fun typeText(textToType: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val inputNode = findEditableNode(root) ?: return false
        val rect = Rect()
        inputNode.getBoundsInScreen(rect)
        FloatingBubbleService.moveCursorTo(rect.centerX().toFloat(), rect.centerY().toFloat())
        inputNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, textToType)
        }
        return inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findEditableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val found = findEditableNode(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    fun scrollDown() {
        FloatingBubbleService.moveCursorTo(540f, 1200f)
        val path = Path().apply {
            moveTo(500f, 1500f)
            lineTo(500f, 500f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 250))
            .build()
        dispatchGesture(gesture, null, null)
    }


    fun scrollUp() {
        FloatingBubbleService.moveCursorTo(540f, 700f)
        val path = Path().apply { moveTo(500f, 500f); lineTo(500f, 1500f) }
        dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 250)).build(), null, null)
    }
    fun openRecents() = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun openNotifications() = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

    fun goHome() = performGlobalAction(GLOBAL_ACTION_HOME)
    fun goBack() = performGlobalAction(GLOBAL_ACTION_BACK)
}
