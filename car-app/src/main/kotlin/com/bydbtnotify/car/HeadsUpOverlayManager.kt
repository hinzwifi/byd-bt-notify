package com.bydbtnotify.car

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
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
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.bydbtnotify.shared.NotifPacket
import kotlin.math.abs

class HeadsUpOverlayManager(
    context: Context,
    private val onSpeakRequested: (NotifPacket) -> Unit,
    private val onReplyRequested: (NotifPacket, String) -> Unit,
    private val onVoiceReplyRequested: (NotifPacket) -> Unit,
    private val onDismissRequested: (NotifPacket) -> Unit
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
    private var miniBubbleView: View? = null
    private val entries = ArrayList<BannerEntry>()
    private var overflowCount = 0

    private val tickRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val removed = entries.removeAll { it.expiresAtMs in 1..now }
            if (entries.isEmpty()) {
                overflowCount = 0
                removeContainerInternal()
                refreshMiniBubbleInternal()
            } else {
                if (removed) renderStackInternal()
                mainHandler.postDelayed(this, TICK_INTERVAL_MS)
            }
        }
    }

    fun show(packet: NotifPacket, settings: CarSettings) {
        if (!Settings.canDrawOverlays(appContext)) return
        mainHandler.post {
            val now = System.currentTimeMillis()
            val effectivePrivate = settings.privacyMode || packet.forcePrivate
            val baseDurationMs = when {
                packet.isCall -> 20_000L
                settings.bannerDurationSec <= 0 -> 0L // Sticky
                else -> settings.bannerDurationSec * 1000L
            }
            val expiresAt = if (baseDurationMs == 0L) 0L else now + baseDurationMs
            val groupKey = "${packet.packageName}|${packet.title.ifBlank { packet.sender }}"

            val existingIdx = entries.indexOfFirst { it.groupKey == groupKey }
            if (existingIdx >= 0) {
                val existing = entries.removeAt(existingIdx)
                existing.packet = packet
                existing.count += 1
                existing.expiresAtMs = expiresAt
                if (!effectivePrivate) existing.revealed = true
                entries.add(0, existing)
            } else {
                entries.add(
                    0,
                    BannerEntry(
                        groupKey = groupKey,
                        packet = packet,
                        count = 1,
                        revealed = !effectivePrivate,
                        expiresAtMs = expiresAt
                    )
                )
                while (entries.size > MAX_VISIBLE_CARDS) {
                    entries.removeAt(entries.lastIndex)
                    overflowCount++
                }
            }

            removeMiniBubbleInternal()
            ensureContainerAttached(settings)
            renderStackInternal(settings)
            mainHandler.removeCallbacks(tickRunnable)
            mainHandler.postDelayed(tickRunnable, TICK_INTERVAL_MS)
        }
    }

    fun refreshMiniBubble() {
        mainHandler.post { refreshMiniBubbleInternal() }
    }

    fun dismiss() {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post {
            entries.clear()
            overflowCount = 0
            removeContainerInternal()
            removeMiniBubbleInternal()
        }
    }

    private fun ensureContainerAttached(settings: CarSettings) {
        val gravityPos = when (settings.bannerPosition) {
            BannerPosition.TOP_LEFT -> Gravity.TOP or Gravity.START
            BannerPosition.TOP_RIGHT -> Gravity.TOP or Gravity.END
            BannerPosition.TOP_CENTER -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
        }
        val widthPx = (appContext.resources.displayMetrics.widthPixels * if (settings.compactTicker) 0.65f else 0.72f).toInt()
            .coerceAtMost(dp(740))
            .coerceAtLeast(dp(320))

        val params = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = gravityPos
            x = if (settings.bannerPosition == BannerPosition.TOP_CENTER) 0 else dp(18)
            y = dp(18)
        }

        val existing = containerView
        if (existing != null) {
            runCatching { windowManager.updateViewLayout(existing, params) }
            return
        }

        val container = LinearLayout(appContext).apply { orientation = LinearLayout.VERTICAL }
        runCatching {
            windowManager.addView(container, params)
            containerView = container
        }
    }

    private fun removeContainerInternal() {
        mainHandler.removeCallbacks(tickRunnable)
        val view = containerView ?: return
        containerView = null
        runCatching { windowManager.removeViewImmediate(view) }
    }

    private fun refreshMiniBubbleInternal() {
        val settings = CarSettingsStore.get(appContext).settings.value
        val unread = CarNotifStore.unreadCount.value
        if (!settings.miniBubbleEnabled || unread <= 0 || entries.isNotEmpty() || !Settings.canDrawOverlays(appContext)) {
            removeMiniBubbleInternal()
            return
        }
        removeMiniBubbleInternal()
        val bubble = TextView(appContext).apply {
            text = "🔔 $unread"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(18), dp(12), dp(18), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E60284C7"))
                cornerRadius = dp(28).toFloat()
                setStroke(dp(2), Color.WHITE)
            }
            elevation = dp(8).toFloat()
            setOnClickListener {
                removeMiniBubbleInternal()
                val intent = Intent(appContext, CarMainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                appContext.startActivity(intent)
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(20)
            y = dp(84)
        }
        runCatching {
            windowManager.addView(bubble, params)
            miniBubbleView = bubble
        }
    }

    private fun removeMiniBubbleInternal() {
        val b = miniBubbleView ?: return
        miniBubbleView = null
        runCatching { windowManager.removeViewImmediate(b) }
    }

    private fun renderStackInternal(settings: CarSettings = CarSettingsStore.get(appContext).settings.value) {
        val container = containerView ?: return
        container.removeAllViews()
        if (entries.isEmpty()) {
            removeContainerInternal()
            refreshMiniBubbleInternal()
            return
        }

        val isDark = settings.isDarkNow()
        if (entries.size > 1 || overflowCount > 0) {
            container.addView(buildDismissAllBar(isDark), LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
        }

        val compact = settings.compactTicker || entries.size >= 2
        val tokens = UiStyleTokens.resolve(settings.designSystem, isDark, settings.accentPreset)
        container.alpha = if (settings.isNightDimNow()) 0.78f else 1.0f
        entries.forEachIndexed { idx, entry ->
            val card = buildCardView(entry, compact, settings.compactTicker, isDark, tokens, settings.quickReplies())
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                if (idx < entries.lastIndex) bottomMargin = dp(8)
            }
            container.addView(card, lp)
        }
    }

    private fun buildDismissAllBar(isDark: Boolean): View {
        val bar = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (isDark) "#EB1E293B" else "#F2E2E8F0"))
                cornerRadius = dp(16).toFloat()
            }
        }
        val summary = if (overflowCount > 0) {
            "${entries.size} ACTIVE  •  +$overflowCount MORE IN HISTORY"
        } else {
            "${entries.size} ACTIVE NOTIFICATIONS (SWIPE TO DISMISS)"
        }
        val label = TextView(appContext).apply {
            text = summary
            setTextColor(Color.parseColor(if (isDark) "#94A3B8" else "#334155"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
        }
        val btn = Button(appContext).apply {
            text = "DISMISS ALL"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#DC2626"))
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(18), dp(8), dp(18), dp(8))
            minHeight = dp(44)
            setOnClickListener {
                entries.forEach { onDismissRequested(it.packet) }
                dismiss()
            }
        }
        bar.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(btn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        return bar
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildCardView(
        entry: BannerEntry,
        compact: Boolean,
        tickerOnly: Boolean,
        isDark: Boolean,
        tokens: DesignTokens,
        quickReplies: List<String>
    ): View {
        val packet = entry.packet
        val accentColor = runCatching { Color.parseColor(packet.accentHex) }.getOrDefault(Color.parseColor(tokens.accentHex))
        val bgColor = Color.parseColor(tokens.bannerBgHex)
        val titleColor = Color.parseColor(tokens.bannerTitleHex)
        val bodyColor = Color.parseColor(tokens.bannerBodyHex)

        val root = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(if (tickerOnly) 10 else if (compact) 12 else 16), dp(18), dp(if (tickerOnly) 10 else if (compact) 12 else 16))
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(tokens.bannerCornerDp).toFloat()
                setStroke(dp(if (packet.isCall) 3 else 2), accentColor)
            }
            elevation = dp(10).toFloat()
        }

        val prefix = if (packet.isCall) "📞 VOIP CALL • " else ""
        val countBadge = if (entry.count > 1) " • ${entry.count} NEW" else ""
        val sender = packet.sender.ifBlank { packet.title.ifBlank { packet.appName } }
        val headerLine = if (packet.title.isNotBlank() && !packet.title.equals(sender, ignoreCase = true)) {
            "$sender • ${packet.title}"
        } else sender

        if (tickerOnly) {
            val ticker = TextView(appContext).apply {
                val msg = if (entry.revealed) packet.text else "(Hidden — tap)"
                text = "$prefix${packet.appName.uppercase()}$countBadge  |  $sender: $msg"
                setTextColor(titleColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            root.addView(ticker)
        } else {
            val appBadge = TextView(appContext).apply {
                text = "$prefix${packet.appName.ifBlank { "App" }.uppercase()}$countBadge"
                setTextColor(accentColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val titleView = TextView(appContext).apply {
                text = headerLine
                setTextColor(titleColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 19f else 22f)
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(2), 0, dp(4))
            }
            val bodyView = TextView(appContext).apply {
                text = if (entry.revealed) packet.text.ifBlank { "(No message body)" } else "Privacy Mode ON — Tap card to reveal"
                setTextColor(if (entry.revealed) bodyColor else Color.parseColor("#D97706"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 16f else 19f)
                maxLines = if (compact) 2 else 3
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, 0, 0, dp(10))
            }
            root.addView(appBadge)
            root.addView(titleView)
            root.addView(bodyView)

            // Quick-Reply chips when notification supports RemoteInput
            if (packet.canReply && !compact) {
                val replyRow = LinearLayout(appContext).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 0, 0, dp(10))
                }
                val presets = quickReplies.ifEmpty { listOf("Driving, call later", "On my way", "👍") }
                presets.forEachIndexed { i, text ->
                    val chip = Button(appContext).apply {
                        this.text = text
                        setTextColor(titleColor)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor(if (isDark) "#1E293B" else "#E2E8F0"))
                            cornerRadius = dp(12).toFloat()
                        }
                        setPadding(dp(12), dp(8), dp(12), dp(8))
                        minHeight = dp(44)
                        setOnClickListener {
                            onReplyRequested(packet, text)
                            entries.remove(entry)
                            renderStackInternal()
                        }
                    }
                    replyRow.addView(chip, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (i < presets.lastIndex) marginEnd = dp(8)
                    })
                }
                root.addView(replyRow)
            }

            // Bottom action buttons: SPEAK, VOICE REPLY (if replyable), DISMISS
            val btnRow = LinearLayout(appContext).apply { orientation = LinearLayout.HORIZONTAL }
            val speakBtn = makeOverlayBtn("SPEAK", Color.parseColor("#082F49"), Color.parseColor("#38BDF8")) {
                entry.expiresAtMs = System.currentTimeMillis() + REVEALED_DISMISS_MS
                onSpeakRequested(entry.packet)
            }
            btnRow.addView(speakBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })

            if (packet.canReply) {
                val voiceBtn = makeOverlayBtn("VOICE REPLY", Color.WHITE, Color.parseColor("#059669")) {
                    entries.remove(entry)
                    renderStackInternal()
                    onVoiceReplyRequested(packet)
                }
                btnRow.addView(voiceBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
            }

            val dismissBtn = makeOverlayBtn("DISMISS", Color.WHITE, Color.parseColor("#475569")) {
                onDismissRequested(entry.packet)
                entries.remove(entry)
                renderStackInternal()
            }
            btnRow.addView(dismissBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            root.addView(btnRow)
        }

        // Swipe-to-dismiss + Tap-to-reveal gesture handler
        var downX = 0f
        var swiping = false
        root.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    swiping = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    if (abs(dx) > dp(16)) swiping = true
                    if (swiping) {
                        v.translationX = dx
                        v.alpha = (1f - abs(dx) / dp(260)).coerceIn(0.25f, 1f)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val dx = event.rawX - downX
                    if (swiping && abs(dx) > dp(110)) {
                        onDismissRequested(entry.packet)
                        entries.remove(entry)
                        renderStackInternal()
                    } else {
                        v.translationX = 0f
                        v.alpha = 1f
                        if (!swiping && !entry.revealed) {
                            entry.revealed = true
                            entry.expiresAtMs = System.currentTimeMillis() + REVEALED_DISMISS_MS
                            renderStackInternal()
                        }
                    }
                    true
                }
                else -> false
            }
        }
        return root
    }

    private fun makeOverlayBtn(label: String, fg: Int, bg: Int, onClick: () -> Unit): Button {
        return Button(appContext).apply {
            text = label
            setTextColor(fg)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(bg)
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            minHeight = dp(48)
            setOnClickListener { onClick() }
        }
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
        private const val REVEALED_DISMISS_MS = 14000L
        private const val TICK_INTERVAL_MS = 500L
    }
}
