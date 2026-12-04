package dev.ehssan.havenothing

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/**
 * Keeps one small draggable bubble on top of every other app. Tapping it reads every visible
 * text on the current screen (via CopyAccessibilityService) and shows it in a panel where each
 * line is natively selectable, so the person can long-press and copy from apps that normally
 * don't allow it, or just hit "copy all".
 */
class BubbleService : Service() {

    companion object {
        const val ACTION_STOP = "dev.ehssan.havenothing.STOP_BUBBLE"
        var isRunning = false
            private set
        private const val CHANNEL_ID = "bubble_channel"
        private const val NOTIF_ID = 1
    }

    private lateinit var wm: WindowManager
    private var bubbleView: View? = null
    private var panelView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        isRunning = true
        startForeground(NOTIF_ID, buildNotification())
        addBubble()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        removePanel()
        bubbleView?.let { runCatching { wm.removeView(it) } }
        bubbleView = null
    }

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                mgr.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "الفقاعة العائمة", NotificationManager.IMPORTANCE_LOW)
                )
            }
        }
        val stopIntent = PendingIntent.getService(
            this, 0, Intent(this, BubbleService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("الفقاعة شغالة — اضغط عليها فوق أي تطبيق لنسخ النصوص")
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .addAction(Notification.Action.Builder(null, "إيقاف", stopIntent).build())
            .setOngoing(true)
            .build()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun addBubble() {
        val size = dp(56)
        val circle = View(this)
        circle.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#5B8DEF"))
        }

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

        val params = WindowManager.LayoutParams(
            size, size, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = dp(16)
        params.y = dp(160)
        bubbleParams = params

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        circle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    params.x = startX + dx.toInt()
                    params.y = startY + dy.toInt()
                    runCatching { wm.updateViewLayout(circle, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) togglePanel()
                    true
                }
                else -> false
            }
        }

        wm.addView(circle, params)
        bubbleView = circle
    }

    private fun togglePanel() {
        if (panelView != null) { removePanel(); return }
        val svc = CopyAccessibilityService.instance
        if (svc == null) {
            Toast.makeText(this, "فعّل خدمة الوصول (Accessibility) أولاً من التطبيق", Toast.LENGTH_LONG).show()
            return
        }
        val texts = svc.captureScreenTexts()
        showPanel(texts)
    }

    private fun showPanel(texts: List<String>) {
        val scrim = FrameLayout(this)
        scrim.setBackgroundColor(0xCC0E1116.toInt())

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val pad = dp(16)
        col.setPadding(pad, dp(40), pad, pad)

        val headerRow = LinearLayout(this)
        headerRow.orientation = LinearLayout.HORIZONTAL
        headerRow.gravity = Gravity.CENTER_VERTICAL

        val title = TextView(this)
        title.text = "النصوص الموجودة بالشاشة"
        title.setTextColor(Color.WHITE)
        title.textSize = 16f
        headerRow.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val closeBtn = TextView(this)
        closeBtn.text = "✕"
        closeBtn.setTextColor(Color.WHITE)
        closeBtn.textSize = 18f
        closeBtn.setPadding(dp(12), dp(6), dp(12), dp(6))
        closeBtn.setOnClickListener { removePanel() }
        headerRow.addView(closeBtn)

        col.addView(headerRow)

        val copyAllBtn = Button(this)
        copyAllBtn.text = "نسخ الكل"
        copyAllBtn.setOnClickListener {
            copyToClipboard(texts.joinToString("\n"))
            Toast.makeText(this, "تم نسخ كل النصوص", Toast.LENGTH_SHORT).show()
        }
        col.addView(copyAllBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).also { it.topMargin = dp(10) })

        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        if (texts.isEmpty()) {
            val empty = TextView(this)
            empty.text = "ما لقيت أي نص بالشاشة الحالية"
            empty.setTextColor(0xFFB7BFCB.toInt())
            empty.setPadding(0, dp(20), 0, 0)
            list.addView(empty)
        } else {
            for (t in texts) {
                val card = TextView(this)
                card.text = t
                card.setTextColor(Color.WHITE)
                card.setTextIsSelectable(true)
                card.setBackgroundColor(0xFF171B22.toInt())
                card.setPadding(dp(12), dp(10), dp(12), dp(10))
                list.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).also { it.topMargin = dp(6) })
            }
        }

        val scroll = ScrollView(this)
        scroll.addView(list)
        col.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).also { it.topMargin = dp(12) })

        scrim.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        wm.addView(scrim, params)
        panelView = scrim
    }

    private fun removePanel() {
        panelView?.let { runCatching { wm.removeView(it) } }
        panelView = null
    }

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("copied text", text))
    }
}
