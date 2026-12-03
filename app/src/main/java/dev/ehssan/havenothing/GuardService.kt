package dev.ehssan.havenothing

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Watches the system's own uninstall-confirmation dialog (shown by the platform's package
 * installer, whatever its exact package name on this device/OEM) and, the moment it appears
 * for one of the protected apps, cancels it and asks for this app's password instead.
 *
 * Honest limits of this approach (there is no official Android API a normal, non-"device
 * owner" app can use to truly block another app's uninstall): a user who disables this
 * Accessibility permission, or who is fast enough to confirm before the service reacts on a
 * very slow/busy device, can get past it. The only airtight version of this feature needs
 * Device Owner mode (DevicePolicyManager.setUninstallBlocked), which can only be granted via
 * `adb shell dpm set-device-owner` on a freshly reset device with no accounts added yet — a
 * one-time, deliberate setup step, not something a normal install can turn on by itself.
 */
class GuardService : AccessibilityService() {

    private var overlayView: View? = null
    private var labelCache: Map<String, String> = emptyMap()
    private var labelCacheAt = 0L

    private fun installerPackages(pkg: String?): Boolean {
        if (pkg == null) return false
        return pkg == "com.google.android.packageinstaller" ||
            pkg == "com.android.packageinstaller" ||
            pkg.endsWith(".packageinstaller", ignoreCase = true)
    }

    private fun protectedLabels(): Map<String, String> {
        val now = System.currentTimeMillis()
        if (now - labelCacheAt < 60_000L && labelCache.isNotEmpty()) return labelCache
        val pm = packageManager
        val map = mutableMapOf<String, String>()
        for (pkg in Guard.protectedPackages(this)) {
            runCatching {
                val ai = pm.getApplicationInfo(pkg, 0)
                map[pkg] = pm.getApplicationLabel(ai).toString()
            }
        }
        labelCache = map
        labelCacheAt = now
        return map
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int = 0) {
        if (node == null || depth > 40) return
        node.text?.toString()?.let { if (it.isNotBlank()) out.add(it) }
        node.contentDescription?.toString()?.let { if (it.isNotBlank()) out.add(it) }
        for (i in 0 until node.childCount) collectTexts(node.getChild(i), out, depth + 1)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return

        val pkg = event.packageName?.toString()
        if (!installerPackages(pkg)) return

        val labels = protectedLabels()
        if (labels.isEmpty()) return

        val root = rootInActiveWindow ?: return
        val texts = mutableListOf<String>()
        collectTexts(root, texts)
        val joined = texts.joinToString(" | ")

        val matched = labels.entries.firstOrNull { (_, label) -> joined.contains(label) } ?: return
        val targetPkg = matched.key

        if (Guard.isRecentlyUnlocked(this, targetPkg)) {
            // This is the uninstall we just re-launched ourselves after a correct password —
            // let it through without intercepting it again.
            return
        }

        // Cancel the system dialog, then ask for the password ourselves.
        performGlobalAction(GLOBAL_ACTION_BACK)
        showPasswordOverlay(targetPkg)
    }

    override fun onInterrupt() {}

    private fun showPasswordOverlay(pkg: String) {
        if (overlayView != null) return
        if (!android.provider.Settings.canDrawOverlays(this)) return

        val themed = ContextThemeWrapper(this, R.style.Theme_HaveNothing_Overlay)
        val scrim = FrameLayout(themed)
        scrim.setBackgroundColor(0xAA000000.toInt())

        val card = LinearLayout(themed)
        card.orientation = LinearLayout.VERTICAL
        card.setBackgroundColor(0xFF171B22.toInt())
        val pad = (20 * resources.displayMetrics.density).toInt()
        card.setPadding(pad, pad, pad, pad)

        val title = TextView(themed)
        title.text = "هذا التطبيق محمي — أدخل كلمة السر لحذفه"
        title.setTextColor(0xFFF2F4F7.toInt())
        title.textSize = 15f
        card.addView(title)

        val input = EditText(themed)
        input.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        input.setTextColor(0xFFF2F4F7.toInt())
        card.addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).also { it.topMargin = pad / 2 })

        val btnRow = LinearLayout(themed)
        btnRow.orientation = LinearLayout.HORIZONTAL
        btnRow.gravity = Gravity.END
        val cancel = Button(themed)
        cancel.text = "إلغاء"
        cancel.setOnClickListener { removeOverlay() }
        val confirm = Button(themed)
        confirm.text = "تأكيد"
        confirm.setOnClickListener {
            if (Guard.verifyPassword(this, input.text.toString())) {
                Guard.unlockOnce(this, pkg)
                removeOverlay()
                val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            } else {
                input.text.clear()
                title.text = "كلمة السر غير صحيحة — حاول مرة أخرى"
            }
        }
        btnRow.addView(cancel)
        btnRow.addView(confirm, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).also { it.marginStart = pad / 2 })
        card.addView(btnRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).also { it.topMargin = pad })

        scrim.addView(card, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
        ).also {
            it.gravity = Gravity.CENTER
            it.leftMargin = pad; it.rightMargin = pad
        })

        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        wm.addView(scrim, lp)
        overlayView = scrim
    }

    private fun removeOverlay() {
        val v = overlayView ?: return
        runCatching { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(v) }
        overlayView = null
    }
}
