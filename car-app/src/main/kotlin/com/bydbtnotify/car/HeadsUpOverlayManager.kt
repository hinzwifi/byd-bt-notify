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
    private data class BannerEntry(
        val groupKey: String,
        var packet: NotifPacket,
        var count: Int = 1,
        var revealed: Boolean = false,
        var expiresAtMs: Long = 0L
    )

    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var containerView: LinearLayout? = null
    private val entries = ArrayList<BannerEntry>()
    private var overflowCount = 0

    private val tickRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val removed = entries.removeAll { it.expiresAtMs <= now }
            if (entries.isEmpty()) {
                overflowCount = 0
                removeContainerInternal()
            } else {
                if (removed) renderStackInternal()
                mainHandler.postDelayed(this, TICK_INTERVAL_MS)
            }
        }
    }

    fun show(packet: NotifPacket, privacyMode: Boolean) {
        if (!Settings.canDrawOverlays(appContext)) return
        mainHandler.post {
            val now = System.currentTimeMillis()
            val groupKey = "${packet.packageName}|${packet.title.ifBlank { packet.sender }}"

            val existingIdx = entries.indexOfFirst { it.groupKey == groupKey }
            if (existingIdx >= 0) {
                // Same app + same conversation: collapse in-place & move to top!
                val existing = entries.removeAt(existingIdx)
                existing.packet = packet
                existing.count += 1
                existing.expiresAtMs = now + AUTO_DISMISS_MS
                if (!privacyMode) existing.revealed = true
                entries.add(0, existing)
            } else {
                val entry = BannerEntry(
                    groupKey = groupKey,
                    packet = packet,
                    count = 1,
                    revealed = !privacyMode,
                    expiresAtMs = now + AUTO_DISMISS_MS
                )
                entries.add(0, entry)
                while (entries.size > MAX_VISIBLE_CARDS) {
                    entries.removeAt(entries.lastIndex)
                    overflowCount++
                }
            }

            ensureContainerAttached()
            renderStackInternal()
            mainHandler.removeCallbacks(tickRunnable)
            mainHandler.postDelayed(tickRunnable, TICK_INTERVAL_MS)
        }
    }

    fun dismiss() {
        mainHandler.post {
            entries.clear()
            overflowCount = 0
            removeContainerInternal()
        }
    }

    private fun ensureContainerAttached() {
        if (containerView != null) return
        val container = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
        }
        val widthPx = (appContext.resources.displayMetrics.widthPixels * 0.76f).toInt()
            .coerceAtMost(dp(760))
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
            y = dp(20)
        }

        try {
            windowManager.addView(container, params)
            containerView = container
        } catch (_: Exception) {
            containerView = null
        }
    }

    private fun removeContainerInternal() {
        mainHandler.removeCallbacks(tickRunnable)
        val view = containerView ?: return
        containerView = null
        try {
            windowManager.removeViewImmediate(view)
        } catch (_: Exception) {
        }
    }

    private fun renderStackInternal() {
        val container = containerView ?: return
        container.removeAllViews()

        if (entries.isEmpty()) {
            removeContainerInternal()
            return
        }

        // Top action bar when 2+ cards are stacked (easy 1-tap Dismiss All + overflow count)
        if (entries.size > 1 || overflowCount > 0) {
            val bar = LinearLayout(appContext).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(8), dp(12), dp(8))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#E61E293B"))
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), Color.parseColor("#475569"))
                }
            }

            val totalShown = entries.size
            val summaryText = if (overflowCount > 0) {
                "$totalShown ACTIVE  •  +$overflowCount OLDER IN HISTORY"
            } else {
                "$totalShown ACTIVE NOTIFICATIONS"
            }

            val label = TextView(appContext).apply {
                text = summaryText
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.DEFAULT_BOLD
            }

            val dismissAllBtn = Button(appContext).apply {
                text = "DISMISS ALL"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.DEFAULT_BOLD
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#DC2626"))
                    cornerRadius = dp(12).toFloat()
                }
                setPadding(dp(20), dp(10), dp(20), dp(10))
                minHeight = dp(44)
                setOnClickListener { dismiss() }
            }

            bar.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            bar.addView(dismissAllBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))

            val barLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
            container.addView(bar, barLp)
        }

        // Render each stacked card (newest on top, compact when 2+ stacked)
        val compact = entries.size >= 2
        entries.forEachIndexed { idx, entry ->
            val card = buildCardView(entry, compact)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                if (idx < entries.lastIndex) bottomMargin = dp(10)
            }
            container.addView(card, lp)
        }
    }

    private fun buildCardView(entry: BannerEntry, compact: Boolean): View {
        val packet = entry.packet
        val root = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(if (compact) 14 else 18), dp(20), dp(if (compact) 14 else 18))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F50F172A"))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(2), Color.parseColor(if (entry.count > 1) "#34D399" else "#38BDF8"))
            }
            elevation = dp(10).toFloat()
        }

        // Header row: App Name + Grouped Count Badge
        val appLabel = packet.appName.ifBlank { "Notification" }.uppercase()
        val countSuffix = if (entry.count > 1) "   •   ${entry.count} MESSAGES" else ""
        val appBadge = TextView(appContext).apply {
            text = "$appLabel$countSuffix"
            setTextColor(if (entry.count > 1) Color.parseColor("#34D399") else Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 20f else 22f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, dp(4))
        }

        val bodyView = TextView(appContext).apply {
            text = if (entry.revealed) {
                packet.text.ifBlank { "(No message body)" }
            } else {
                "Privacy Mode ON — Tap card to reveal"
            }
            setTextColor(if (entry.revealed) Color.parseColor("#E2E8F0") else Color.parseColor("#FBBF24"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 17f else 19f)
            maxLines = if (compact) 2 else 3
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 0, 0, dp(12))
        }

        root.setOnClickListener {
            if (!entry.revealed) {
                entry.revealed = true
                entry.expiresAtMs = System.currentTimeMillis() + REVEALED_DISMISS_MS
                renderStackInternal()
            }
        }

        // Action buttons: SPEAK + DISMISS
        val btnRow = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        val speakBtn = Button(appContext).apply {
            text = "SPEAK"
            setTextColor(Color.parseColor("#082F49"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#38BDF8"))
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(20), dp(12), dp(20), dp(12))
            minHeight = dp(52)
            setOnClickListener {
                entry.expiresAtMs = System.currentTimeMillis() + REVEALED_DISMISS_MS
                onSpeakRequested(entry.packet)
            }
        }

        val dismissBtn = Button(appContext).apply {
            text = "DISMISS"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#334155"))
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(20), dp(12), dp(20), dp(12))
            minHeight = dp(52)
            setOnClickListener {
                entries.remove(entry)
                renderStackInternal()
            }
        }

        btnRow.addView(
            speakBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) }
        )
        btnRow.addView(
            dismissBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )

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
        private const val MAX_VISIBLE_CARDS = 3
        private const val AUTO_DISMISS_MS = 9000L
        private const val REVEALED_DISMISS_MS = 14000L
        private const val TICK_INTERVAL_MS = 500L
    }
}
