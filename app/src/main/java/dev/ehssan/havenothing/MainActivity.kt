package dev.ehssan.havenothing

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private val cBg = 0xFF0E1116.toInt()
    private val cSurface = 0xFF171B22.toInt()
    private val cOnSurface = 0xFFF2F4F7.toInt()
    private val cOnSurfaceVariant = 0xFFB7BFCB.toInt()
    private val cPrimary = 0xFF5B8DEF.toInt()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextColor(color)
        t.textSize = sizeSp
        if (bold) t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
        return t
    }

    private fun rounded(color: Int, radiusDp: Int) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val sv = ScrollView(this)
        sv.setBackgroundColor(cBg)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(24), dp(48), dp(24), dp(24))
        sv.addView(col)

        col.addView(label(getString(R.string.app_name), 22f, cOnSurface, true).also { it.setPadding(0, 0, 0, dp(6)) })
        col.addView(label("فقاعة صغيرة تقدر تحطها فوق أي تطبيق، وتضغط عليها عشان تخلي كل نص بالشاشة قابل للتحديد والنسخ.", 13f, cOnSurfaceVariant).also {
            it.setPadding(0, 0, 0, dp(22))
        })

        val accessibilityOn = isAccessibilityServiceEnabled()
        val overlayOn = Settings.canDrawOverlays(this)

        col.addView(permissionCard(
            "خدمة الوصول (Accessibility)",
            if (accessibilityOn) "مفعّلة" else "غير مفعّلة — فعّلها عشان التطبيق يقدر يقرأ النصوص بالشاشة",
            accessibilityOn
        ) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })

        col.addView(permissionCard(
            "الظهور فوق التطبيقات الأخرى",
            if (overlayOn) "مفعّل" else "غير مفعّل — فعّله عشان تظهر الفقاعة",
            overlayOn,
            topMargin = dp(10)
        ) { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) })

        val ready = accessibilityOn && overlayOn
        val toggleBtn = label(
            if (BubbleService.isRunning) "إيقاف الفقاعة" else "تشغيل الفقاعة",
            15f, 0xFFFFFFFF.toInt(), true
        )
        toggleBtn.gravity = Gravity.CENTER
        toggleBtn.background = rounded(if (BubbleService.isRunning) 0xFFE5584D.toInt() else cPrimary, 12)
        toggleBtn.setPadding(dp(14), dp(14), dp(14), dp(14))
        toggleBtn.alpha = if (ready) 1f else 0.5f
        toggleBtn.setOnClickListener {
            if (!ready) return@setOnClickListener
            if (BubbleService.isRunning) {
                startService(Intent(this, BubbleService::class.java).setAction(BubbleService.ACTION_STOP))
            } else {
                androidx.core.content.ContextCompat.startForegroundService(this, Intent(this, BubbleService::class.java))
            }
            toggleBtn.postDelayed({ render() }, 300)
        }
        col.addView(toggleBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).also { it.topMargin = dp(22) })

        if (!ready) {
            col.addView(label("فعّل الإذنين فوق الأول عشان تقدر تشغّل الفقاعة", 12.5f, cOnSurfaceVariant).also { it.setPadding(0, dp(8), 0, 0) })
        }

        setContentView(sv)
    }

    private fun permissionCard(title: String, desc: String, ok: Boolean, topMargin: Int = 0, onClick: () -> Unit): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = rounded(if (ok) 0xFF17331F.toInt() else cSurface, 14)
        card.setPadding(dp(14), dp(12), dp(14), dp(12))
        card.addView(label(title, 14f, cOnSurface, true))
        card.addView(label(desc, 12.5f, if (ok) 0xFF4CD37A.toInt() else cOnSurfaceVariant).also { it.setPadding(0, dp(4), 0, 0) })
        if (!ok) card.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = topMargin
        card.layoutParams = lp
        return card
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val am = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabled = am.getEnabledAccessibilityServiceList(
            android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        )
        return enabled.any { it.resolveInfo.serviceInfo.packageName == packageName }
    }
}
