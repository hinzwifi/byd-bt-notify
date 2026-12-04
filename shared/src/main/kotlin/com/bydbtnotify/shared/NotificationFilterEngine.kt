package com.bydbtnotify.shared

data class FilterConfig(
    val redactOtp: Boolean = true,
    val blockPromos: Boolean = true,
    val vipSenders: Set<String> = emptySet(),
    val dndUntilMs: Long = 0L
)

data class AppMetadata(
    val category: String,
    val accentHex: String,
    val defaultPrivate: Boolean = false
)

object NotificationFilterEngine {

    private val NOISE_PATTERNS = listOf(
        "checking for new messages",
        "whatsapp web is currently active",
        "is typing",
        "typing...",
        "chat heads active",
        "messenger is running",
        "running in the background",
        "backup in progress"
    )

    private val SUMMARY_REGEX = Regex("^\\d+\\s+(new\\s+)?messages?\\s+from\\s+\\d+\\s+chats?$", RegexOption.IGNORE_CASE)

    private val PROMO_KEYWORDS = listOf(
        "% off", "flash sale", "voucher", "promo code", "free shipping",
        "limited time offer", "claim now", "shop now", "discount"
    )

    private val OTP_CONTEXT_REGEX = Regex(
        "(otp|one[- ]time|verification|verify|passcode|pin|mpin|auth(?:entication)?\\s*code|security\\s*code)",
        RegexOption.IGNORE_CASE
    )

    private val OTP_DIGITS_REGEX = Regex("\\b\\d{4,8}\\b")

    val PH_ESSENTIAL_PACKAGES = setOf(
        "com.whatsapp",
        "com.facebook.orca",
        "com.viber.voip",
        "org.telegram.messenger",
        "com.google.android.apps.messaging",
        "com.android.mms",
        "com.grabtaxi.passenger",
        "com.globe.gcash.android",
        "com.paymaya",
        "com.google.android.gm"
    )

    val DEFAULT_BANK_PRIVATE_PACKAGES = setOf(
        "com.globe.gcash.android",
        "com.paymaya",
        "ph.com.bdo.retail",
        "com.bpi.ng.mobilebanking",
        "com.unionbankph.online",
        "com.gotyme.bank",
        "com.seabank.ph"
    )

    fun classifyApp(packageName: String, isCall: Boolean = false): AppMetadata {
        if (isCall) return AppMetadata(BtProtocol.CAT_CALL, "#F59E0B")
        val p = packageName.lowercase()
        return when {
            p.contains("whatsapp") -> AppMetadata(BtProtocol.CAT_CHAT, "#25D366")
            p.contains("facebook.orca") || p.contains("messenger") -> AppMetadata(BtProtocol.CAT_CHAT, "#0084FF")
            p.contains("viber") -> AppMetadata(BtProtocol.CAT_CHAT, "#7360F2")
            p.contains("telegram") -> AppMetadata(BtProtocol.CAT_CHAT, "#26A5E4")
            p.contains("messaging") || p.contains("mms") -> AppMetadata(BtProtocol.CAT_CHAT, "#38BDF8")
            p.contains("grab") || p.contains("foodpanda") || p.contains("lalamove") -> AppMetadata(BtProtocol.CAT_DELIVERY, "#00B14F")
            p.contains("gcash") -> AppMetadata(BtProtocol.CAT_BANK, "#007DFE", defaultPrivate = true)
            p.contains("maya") || p.contains("bdo") || p.contains("bpi") || p.contains("unionbank") || p.contains("gotyme") || p.contains("seabank") ->
                AppMetadata(BtProtocol.CAT_BANK, "#10B981", defaultPrivate = true)
            p.contains("android.gm") || p.contains("outlook") -> AppMetadata(BtProtocol.CAT_GENERAL, "#EA4335")
            else -> AppMetadata(BtProtocol.CAT_GENERAL, "#38BDF8")
        }
    }

    fun isVip(sender: String, title: String, vipSenders: Set<String>): Boolean {
        if (vipSenders.isEmpty()) return false
        return vipSenders.any { vip ->
            val v = vip.trim()
            v.isNotEmpty() && (
                sender.contains(v, ignoreCase = true) ||
                    title.contains(v, ignoreCase = true)
                )
        }
    }

    fun shouldDrop(
        sender: String,
        title: String,
        text: String,
        config: FilterConfig,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val combined = "$title $text".trim()
        if (combined.isBlank()) return true

        val lowerText = text.trim().lowercase()
        if (NOISE_PATTERNS.any { lowerText.contains(it) }) return true
        if (SUMMARY_REGEX.matches(text.trim())) return true

        val vip = isVip(sender, title, config.vipSenders)
        if (!vip && config.dndUntilMs > nowMs) return true

        if (!vip && config.blockPromos) {
            val lowerCombined = combined.lowercase()
            if (PROMO_KEYWORDS.any { lowerCombined.contains(it) }) return true
        }
        return false
    }

    fun sanitizeText(text: String, redactOtp: Boolean): String {
        if (!redactOtp || text.isBlank()) return text
        if (!OTP_CONTEXT_REGEX.containsMatchIn(text)) return text
        return OTP_DIGITS_REGEX.replace(text, "••••••")
    }
}
