package com.ninavtoker.swifttranslate

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class TextAccessibilityService : AccessibilityService() {
    companion object { @Volatile var current: TextAccessibilityService? = null }
    override fun onServiceConnected() { super.onServiceConnected(); current = this }
    override fun onDestroy() { if (current === this) current = null; super.onDestroy() }
    fun hasEditableFocus(): Boolean {
        val root = rootInActiveWindow ?: return false
        return root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isEditable == true
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Dịch màn hình dùng MediaProjection + OCR. Accessibility chỉ được dùng
        // khi người dùng chủ động yêu cầu thao tác với ô nhập văn bản.
    }
    override fun onInterrupt() {}

    fun replaceFocusedText(translatedText: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (!focused.isEditable) return false
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, translatedText)
        }
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }
}
