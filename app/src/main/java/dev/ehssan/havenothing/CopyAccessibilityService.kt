package dev.ehssan.havenothing

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Does nothing on its own — it just stays connected so BubbleService can ask it, on demand,
 * to read every piece of text visible in whatever app is currently in front. That's the whole
 * trick behind "select any text on screen": the Accessibility tree already has the text, even
 * for apps that disable copy/selection in their own UI.
 */
class CopyAccessibilityService : AccessibilityService() {

    companion object {
        var instance: CopyAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {}

    override fun onInterrupt() {}

    /** All distinct, non-blank text found on the current screen, top-to-bottom reading order. */
    fun captureScreenTexts(): List<String> {
        val root = rootInActiveWindow ?: return emptyList()
        val out = LinkedHashSet<String>()
        collect(root, out, 0)
        return out.toList()
    }

    private fun collect(node: AccessibilityNodeInfo?, out: MutableSet<String>, depth: Int) {
        if (node == null || depth > 60) return
        if (node.packageName == packageName) return // skip our own bubble/panel if it ever shows up
        node.text?.toString()?.trim()?.let { if (it.isNotEmpty()) out.add(it) }
        for (i in 0 until node.childCount) collect(node.getChild(i), out, depth + 1)
    }
}
