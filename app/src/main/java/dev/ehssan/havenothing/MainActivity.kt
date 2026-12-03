package dev.ehssan.havenothing

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private val cBg = 0xFF0E1116.toInt()
    private val cSurface = 0xFF171B22.toInt()
    private val cSurfaceVariant = 0xFF20262F.toInt()
    private val cOnSurface = 0xFFF2F4F7.toInt()
    private val cOnSurfaceVariant = 0xFFB7BFCB.toInt()
    private val cOnSurfaceMuted = 0xFF7E8795.toInt()
    private val cPrimary = 0xFF5B8DEF.toInt()
    private val cDanger = 0xFFE5584D.toInt()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextColor(color)
        t.textSize = sizeSp
        if (bold) t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
        return t
    }

    private fun rounded(color: Int, radiusDp: Int): android.graphics.drawable.GradientDrawable {
        val d = android.graphics.drawable.GradientDrawable()
        d.setColor(color)
        d.cornerRadius = dp(radiusDp).toFloat()
        return d
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
    }

    override fun onResume() {
        super.onResume()
        render() // permission/accessibility state may have changed while Settings was open
    }

    private fun render() {
        if (!Guard.hasPassword(this)) showCreatePassword() else showMain()
    }

    private fun showCreatePassword() {
        val sv = ScrollView(this)
        sv.setBackgroundColor(cBg)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(24), dp(56), dp(24), dp(24))
        sv.addView(col)

        col.addView(label(getString(R.string.app_name), 24f, cOnSurface, true).also { it.setPadding(0, 0, 0, dp(8)) })
        col.addView(label("أنشئ كلمة سر تُطلب منك عند محاولة حذف أي تطبيق تحميه.", 14f, cOnSurfaceVariant).also {
            it.setPadding(0, 0, 0, dp(24))
        })

        val p1 = EditText(this)
        p1.hint = "كلمة السر"
        p1.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        col.addView(p1, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val p2 = EditText(this)
        p2.hint = "تأكيد كلمة السر"
        p2.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        col.addView(p2, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).also { it.topMargin = dp(10) })

        val btn = primaryButton("حفظ") {
            val a = p1.text.toString()
            val b = p2.text.toString()
            when {
                a.length < 4 -> toast("كلمة السر قصيرة جداً (4 أحرف على الأقل)")
                a != b -> toast("كلمتا السر غير متطابقتين")
                else -> { Guard.setPassword(this, a); render() }
            }
        }
        col.addView(btn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).also { it.topMargin = dp(18) })

        setContentView(sv)
    }

    private fun showMain() {
        val sv = ScrollView(this)
        sv.setBackgroundColor(cBg)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(24), dp(48), dp(24), dp(24))
        sv.addView(col)

        col.addView(label(getString(R.string.app_name), 22f, cOnSurface, true).also { it.setPadding(0, 0, 0, dp(16)) })

        if (!isAccessibilityServiceEnabled()) {
            col.addView(warningCard(
                "خدمة الحماية غير مفعّلة",
                "بدونها، التطبيق ما يقدر يمنع حذف التطبيقات المحمية. فعّلها من إعدادات تسهيلات الاستخدام."
            ) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        } else if (!Settings.canDrawOverlays(this)) {
            col.addView(warningCard(
                "إذن الظهور فوق التطبيقات الأخرى مطلوب",
                "بدونه ما يقدر يعرض شاشة كلمة السر فوق شاشة الحذف. اضغط هنا للسماح به."
            ) {
                val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                startActivity(i)
            })
        } else {
            col.addView(okCard("الحماية مفعّلة وجاهزة"))
        }

        col.addView(label("اختر التطبيقات التي تريد حمايتها من الحذف", 13f, cOnSurfaceMuted, true).also {
            it.setPadding(0, dp(22), 0, dp(10))
        })

        val listCard = FrameLayout(this)
        val listCol = LinearLayout(this)
        listCol.orientation = LinearLayout.VERTICAL
        listCard.background = rounded(cSurface, 14)
        listCard.addView(listCol)

        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }

        val protectedNow = Guard.protectedPackages(this)
        for ((i, app) in apps.withIndex()) {
            val pkg = app.activityInfo.packageName
            val name = app.loadLabel(pm).toString()

            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(14), dp(10), dp(14), dp(10))

            val icon = android.widget.ImageView(this)
            runCatching { icon.setImageDrawable(pm.getApplicationIcon(pkg)) }
            row.addView(icon, LinearLayout.LayoutParams(dp(32), dp(32)).also { it.marginEnd = dp(12) })

            row.addView(label(name, 14f, cOnSurface), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val cb = CheckBox(this)
            cb.isChecked = pkg in protectedNow
            cb.setOnCheckedChangeListener { _, checked -> Guard.setProtected(this, pkg, checked) }
            row.addView(cb)

            listCol.addView(row)
            if (i < apps.size - 1) {
                val div = View(this)
                div.setBackgroundColor(cSurfaceVariant)
                listCol.addView(div, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).also { it.marginStart = dp(14) })
            }
        }
        col.addView(listCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        col.addView(label("تغيير كلمة السر", 13f, cPrimary, true).also {
            it.setPadding(0, dp(22), 0, dp(4))
            it.setOnClickListener { _ -> showChangePassword() }
        })

        setContentView(sv)
    }

    private fun showChangePassword() {
        val old = EditText(this)
        old.hint = "كلمة السر الحالية"
        old.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        AlertDialog.Builder(this)
            .setTitle("تأكيد الهوية")
            .setView(old)
            .setPositiveButton("التالي") { _, _ ->
                if (Guard.verifyPassword(this, old.text.toString())) {
                    val n1 = EditText(this)
                    n1.hint = "كلمة السر الجديدة"
                    n1.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    AlertDialog.Builder(this)
                        .setTitle("كلمة سر جديدة")
                        .setView(n1)
                        .setPositiveButton("حفظ") { _, _ ->
                            val v = n1.text.toString()
                            if (v.length >= 4) { Guard.setPassword(this, v); toast("تم تغيير كلمة السر") }
                            else toast("كلمة السر قصيرة جداً")
                        }
                        .setNegativeButton("إلغاء", null)
                        .show()
                } else {
                    toast("كلمة السر الحالية غير صحيحة")
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val am = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabledServices = am.getEnabledAccessibilityServiceList(
            android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        )
        return enabledServices.any { it.resolveInfo.serviceInfo.packageName == packageName }
    }

    private fun warningCard(title: String, desc: String, onClick: () -> Unit): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = rounded(0xFF3A2A1A.toInt(), 14)
        card.setPadding(dp(14), dp(12), dp(14), dp(12))
        card.addView(label(title, 14f, 0xFFF0B429.toInt(), true))
        card.addView(label(desc, 12.5f, cOnSurfaceVariant).also { it.setPadding(0, dp(4), 0, 0) })
        card.setOnClickListener { onClick() }
        return card
    }

    private fun okCard(text: String): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.background = rounded(0xFF17331F.toInt(), 14)
        card.setPadding(dp(14), dp(12), dp(14), dp(12))
        card.addView(label(text, 13.5f, 0xFF4CD37A.toInt(), true))
        return card
    }

    private fun primaryButton(text: String, onClick: () -> Unit): View {
        val b = label(text, 15f, 0xFFFFFFFF.toInt(), true)
        b.gravity = Gravity.CENTER
        b.background = rounded(cPrimary, 12)
        b.setPadding(dp(14), dp(14), dp(14), dp(14))
        b.setOnClickListener { onClick() }
        return b
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
