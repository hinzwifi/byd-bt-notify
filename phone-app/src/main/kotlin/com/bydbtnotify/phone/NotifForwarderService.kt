package com.bydbtnotify.phone

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.bydbtnotify.shared.BtProtocol
import com.bydbtnotify.shared.NotifPacket
import com.bydbtnotify.shared.NotificationFilterEngine
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap

class NotifForwarderService : NotificationListenerService() {

    private data class ReplyTarget(
        val actionIntent: PendingIntent,
        val remoteInput: RemoteInput,
        val createdAtMs: Long = System.currentTimeMillis()
    )

    private val recentFingerprints = ConcurrentHashMap<String, Long>()
    private val replyTargets = ConcurrentHashMap<String, ReplyTarget>()
    private val coalesceHandler = Handler(Looper.getMainLooper())
    private val pendingCoalesce = ConcurrentHashMap<String, Runnable>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeInstance = WeakReference(this)
    }

    override fun onListenerDisconnected() {
        activeInstance = null
        replyTargets.clear()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        activeInstance = null
        coalesceHandler.removeCallbacksAndMessages(null)
        pendingCoalesce.clear()
        replyTargets.clear()
        super.onDestroy()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        replyTargets.remove(key)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val posted = sbn ?: return
        val pkg = posted.packageName ?: return
        if (pkg == packageName) return

        val store = AllowedAppsStore.get(this)
        if (!store.isAllowed(pkg)) return

        val notification = posted.notification ?: return
        val isCall = notification.category == Notification.CATEGORY_CALL
        if (!isCall && (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: return
        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val rawText = bigText.ifBlank {
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        }

        val (styleSender, styleText) = extractLatestMessagingStyle(extras)
        val combinedText = styleText.ifBlank { rawText }
        val finalSender = styleSender.ifBlank { rawTitle }
        val finalTitle = rawTitle.ifBlank { finalSender }

        val filterCfg = store.currentFilterConfig()
        val now = System.currentTimeMillis()
        if (!isCall && NotificationFilterEngine.shouldDrop(finalSender, finalTitle, combinedText, filterCfg, now)) {
            return
        }

        val sanitizedText = NotificationFilterEngine.sanitizeText(combinedText, filterCfg.redactOtp)

        val fingerprint = "$pkg|$finalSender|$finalTitle|$sanitizedText"
        val prev = recentFingerprints[fingerprint]
        if (prev != null && (now - prev) < DEDUPE_WINDOW_MS) return
        recentFingerprints[fingerprint] = now
        if (recentFingerprints.size > 64) {
            recentFingerprints.entries.removeIf { (now - it.value) > 30_000L }
        }

        // Capture RemoteInput quick-reply target if present
        val replyTarget = extractReplyTarget(notification)
        val notifKey = posted.key.orEmpty()
        val canReply = replyTarget != null && notifKey.isNotBlank()
        if (canReply && replyTarget != null) {
            if (replyTargets.size >= MAX_REPLY_TARGETS) {
                val oldestKey = replyTargets.entries.minByOrNull { it.value.createdAtMs }?.key
                if (oldestKey != null) replyTargets.remove(oldestKey)
            }
            replyTargets[notifKey] = replyTarget
        }

        val appName = resolveAppName(pkg)
        val meta = NotificationFilterEngine.classifyApp(pkg, isCall = isCall)
        val forcePrivate = store.isPrivateApp(pkg) || meta.defaultPrivate
        val allowTts = store.isTtsAllowed(pkg)

        val packet = NotifPacket(
            id = "${posted.id}-$now",
            type = BtProtocol.TYPE_NOTIFICATION,
            packageName = pkg,
            appName = appName,
            sender = finalSender.ifBlank { appName },
            title = finalTitle.ifBlank { appName },
            text = if (isCall && sanitizedText.isBlank()) "Incoming VoIP call" else sanitizedText,
            timestamp = now,
            notifKey = notifKey,
            canReply = canReply,
            forcePrivate = forcePrivate,
            allowTts = allowTts,
            category = meta.category,
            accentHex = meta.accentHex,
            isCall = isCall
        )

        // Rate-limit / coalesce rapid bursts per conversation (300ms debounce)
        val coalesceKey = "$pkg|$finalTitle"
        pendingCoalesce.remove(coalesceKey)?.let { coalesceHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingCoalesce.remove(coalesceKey)
            BtClientManager.sendNotification(packet)
        }
        pendingCoalesce[coalesceKey] = task
        coalesceHandler.postDelayed(task, if (isCall) 0L else COALESCE_DELAY_MS)
    }

    private fun performReplyInternal(notifKey: String, replyText: String): Boolean {
        val target = replyTargets[notifKey] ?: return false
        return try {
            val fillIn = Intent()
            val bundle = Bundle().apply {
                putCharSequence(target.remoteInput.resultKey, replyText)
            }
            RemoteInput.addResultsToIntent(arrayOf(target.remoteInput), fillIn, bundle)
            target.actionIntent.send(this, 0, fillIn)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun performDismissInternal(notifKey: String) {
        if (notifKey.isBlank()) return
        try {
            cancelNotification(notifKey)
            replyTargets.remove(notifKey)
        } catch (_: Exception) {
        }
    }

    private fun extractReplyTarget(notification: Notification): ReplyTarget? {
        val actions = notification.actions ?: return null
        for (action in actions) {
            val inputs = action.remoteInputs ?: continue
            val pi = action.actionIntent ?: continue
            val first = inputs.firstOrNull { it.allowFreeFormInput } ?: inputs.firstOrNull() ?: continue
            return ReplyTarget(pi, first)
        }
        return null
    }

    private fun extractLatestMessagingStyle(extras: Bundle): Pair<String, String> {
        return try {
            @Suppress("DEPRECATION")
            val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            if (messages.isNullOrEmpty()) return "" to ""
            val last = messages.lastOrNull() as? Bundle ?: return "" to ""
            val msgText = last.getCharSequence("text")?.toString()?.trim().orEmpty()
            var senderName = ""
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                val person = last.getParcelable<Person>("sender_person")
                senderName = person?.name?.toString()?.trim().orEmpty()
            }
            if (senderName.isBlank()) {
                senderName = last.getCharSequence("sender")?.toString()?.trim().orEmpty()
            }
            senderName to msgText
        } catch (_: Exception) {
            "" to ""
        }
    }

    private fun resolveAppName(pkg: String): String {
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            pkg
        }
    }

    companion object {
        private const val DEDUPE_WINDOW_MS = 2500L
        private const val COALESCE_DELAY_MS = 300L
        private const val MAX_REPLY_TARGETS = 30

        @Volatile
        private var activeInstance: WeakReference<NotifForwarderService>? = null

        fun executeReply(notifKey: String, replyText: String): Boolean {
            return activeInstance?.get()?.performReplyInternal(notifKey, replyText) ?: false
        }

        fun executeDismiss(notifKey: String) {
            activeInstance?.get()?.performDismissInternal(notifKey)
        }
    }
}
