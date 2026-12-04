package com.bydbtnotify.car

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.bydbtnotify.shared.NotifPacket

class HeadsUpOverlayManager(
    context: Context,
    private val onSpeakRequested: (NotifPacket) -> Unit
) {
    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var currentView: View? = null
    private var burstCount = 0
    private var lastShownMs = 0L
    private val dismissRunnable = Runnable { dismissInternal() }

    fun show(packet: NotifPacket, privacyMode: Boolean) {
        if (!Settings.canDrawOverlays(appContext)) return
        mainHandler.post {
            val now = System.currentTimeMillis()
            if (currentView != null && (now - lastShownMs) < BURST_WINDOW_MS) {
                burstCount++
            } else {
                burstCount = 0
            }
            lastShownMs = now

            dismissViewOnly()
            val view = buildBannerView(packet, privacyMode, burstCount)
            val widthPx = (appContext.resources.displayMetrics.widthPixels * 0.80f).toInt()
                .coerceAtMost(dp(780))
                .coerceAtLeast(dp(340))

            val params = WindowManager.LayoutParams(
                widthPx,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(24)
            }

            try {
                windowManager.addView(view, params)
                currentView = view
                mainHandler.postDelayed(dismissRunnable, AUTO_DISMISS_MS)
            } catch (_: Exception) {
                currentView = null
            }
        }
    }

    fun dismiss() {
        mainHandler.post { dismissInternal() }
    }

    private fun dismissInternal() {
        burstCount = 0
        dismissViewOnly()
    }

    private fun dismissViewOnly() {
        mainHandler.removeCallbacks(dismissRunnable)
        val view = currentView ?: return
        currentView = null
        try {
            windowManager.removeViewImmediate(view)
        } catch (_: Exception) {
        }
    }

    private fun buildBannerView(packet: NotifPacket, privacyMode: Boolean, extraInBurst: Int): View {
        var revealed = !privacyMode

        val root = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(20))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F20F172A"))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(2), Color.parseColor("#38BDF8"))
            }
            elevation = dp(12).toFloat()
        }

        val appLabel = packet.appName.ifBlank { "Notification" }.uppercase()
        val burstSuffix = if (extraInBurst > 0) "   •   +$extraInBurst MORE IN BURST" else ""
        val appBadge = TextView(appContext).apply {
            text = "$appLabel$burstSuffix"
            setTextColor(if (extraInBurst > 0) Color.parseColor("#34D399") else Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        val sender = packet.sender.ifBlank { packet.title.ifBlank { packet.appName } }
        val headerLine = if (packet.title.isNotBlank() && !packet.title.equals(sender, ignoreCase = true)) {
            "$sender  •  ${packet.title}"
        } else {
            sender
        }

        val titleView = TextView(appContext).apply {
            text = headerLine
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(4), 0, dp(6))
        }

        val bodyView = TextView(appContext).apply {
            text = if (revealed) {
                packet.text.ifBlank { "(No message body)" }
            } else {
                "Privacy Mode ON — Tap here to reveal message"
            }
            setTextColor(if (revealed) Color.parseColor("#E2E8F0") else Color.parseColor("#FBBF24"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 0, 0, dp(16))
        }

        root.setOnClickListener {
            if (!revealed) {
                revealed = true
                bodyView.text = packet.text.ifBlank { "(No message body)" }
                bodyView.setTextColor(Color.parseColor("#E2E8F0"))
                mainHandler.removeCallbacks(dismissRunnable)
                mainHandler.postDelayed(dismissRunnable, REVEALED_DISMISS_MS)
            }
        }

        val btnRow = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        val speakBtn = Button(appContext).apply {
            text = "READ ALOUD"
            setTextColor(Color.parseColor("#082F49"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#38BDF8"))
                cornerRadius = dp(16).toFloat()
            }
            setPadding(dp(24), dp(16), dp(24), dp(16))
            minHeight = dp(60)
            setOnClickListener {
                onSpeakRequested(packet)
                mainHandler.removeCallbacks(dismissRunnable)
                mainHandler.postDelayed(dismissRunnable, REVEALED_DISMISS_MS)
            }
        }

        val dismissBtn = Button(appContext).apply {
            text = "DISMISS"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#334155"))
                cornerRadius = dp(16).toFloat()
            }
            setPadding(dp(28), dp(16), dp(28), dp(16))
            minHeight = dp(60)
            setOnClickListener { dismissInternal() }
        }

        val lpSpeak = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            .apply { marginEnd = dp(12) }
        val lpDismiss = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

        btnRow.addView(speakBtn, lpSpeak)
        btnRow.addView(dismissBtn, lpDismiss)

        root.addView(appBadge)
        root.addView(titleView)
        root.addView(bodyView)
        root.addView(btnRow)
        return root
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            appContext.resources.displayMetrics
        ).toInt()
    }

    companion object {
        private const val AUTO_DISMISS_MS = 8500L
        private const val REVEALED_DISMISS_MS = 12000L
        private const val BURST_WINDOW_MS = 7000L
    }
}
