package com.example.core

import android.accessibilityservice.AccessibilityService
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Optional, user-enabled helper. It only searches for a clearly labelled Play control
 * in a supported media app after VANI has received an explicit play command.
 */
class VaniPlaybackAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val requestedPackage = pendingPackage ?: return
        if (System.currentTimeMillis() > pendingUntilMs) {
            clearRequest()
            return
        }
        val currentPackage = event?.packageName?.toString() ?: return
        if (currentPackage != requestedPackage) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_VIEW_FOCUSED
        ) return

        val root = rootInActiveWindow ?: return
        val clicked = findAndClickPlay(root)
        if (clicked) clearRequest()
    }

    private fun findAndClickPlay(root: AccessibilityNodeInfo): Boolean {
        val labels = listOf("play", "play video", "watch", "resume", "चलाएं", "चलाओ", "वीडियो चलाएं")
        for (label in labels) {
            val matches = runCatching { root.findAccessibilityNodeInfosByText(label) }.getOrNull().orEmpty()
            for (node in matches) {
                val clickable = generateSequence(node) { it.parent }.take(5).firstOrNull { it.isClickable }
                if (clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
            }
        }
        return false
    }

    override fun onInterrupt() = Unit

    companion object {
        @Volatile private var pendingPackage: String? = null
        @Volatile private var pendingUntilMs: Long = 0L

        fun requestPlayAttempt(packageName: String) {
            pendingPackage = packageName
            pendingUntilMs = System.currentTimeMillis() + 12_000L
        }

        fun clearRequest() {
            pendingPackage = null
            pendingUntilMs = 0L
        }

        fun isEnabled(service: VaniPlaybackAccessibilityService? = null): Boolean {
            val context = service ?: return false
            val expected = "${context.packageName}/${VaniPlaybackAccessibilityService::class.java.name}"
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            return TextUtils.SimpleStringSplitter(':').run {
                setString(enabled)
                any { it.equals(expected, ignoreCase = true) }
            }
        }
    }
}
