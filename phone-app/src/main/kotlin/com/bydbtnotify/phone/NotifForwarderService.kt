package com.bydbtnotify.phone

import android.app.Notification
import android.app.Person
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.bydbtnotify.shared.BtProtocol
import com.bydbtnotify.shared.NotifPacket
import java.util.concurrent.ConcurrentHashMap

class NotifForwarderService : NotificationListenerService() {

    private val recentFingerprints = ConcurrentHashMap<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val posted = sbn ?: return
        val pkg = posted.packageName ?: return
        if (pkg == packageName) return

        val store = AllowedAppsStore.get(this)
        if (!store.isAllowed(pkg)) return

        val notification = posted.notification ?: return
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: return
        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val rawText = bigText.ifBlank {
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        }

        // Extract explicit sender from MessagingStyle (group chats like WhatsApp/Messenger/Viber)
        val (styleSender, styleText) = extractLatestMessagingStyle(extras)
        val finalText = styleText.ifBlank { rawText }
        val finalSender = styleSender.ifBlank { rawTitle }
        val finalTitle = rawTitle.ifBlank { finalSender }

        if (finalTitle.isBlank() && finalText.isBlank()) return

        val now = System.currentTimeMillis()
        val fingerprint = "$pkg|$finalSender|$finalTitle|$finalText"
        val prev = recentFingerprints[fingerprint]
        if (prev != null && (now - prev) < DEDUPE_WINDOW_MS) return
        recentFingerprints[fingerprint] = now
        if (recentFingerprints.size > 64) {
            recentFingerprints.entries.removeIf { (now - it.value) > 30_000L }
        }

        val appName = resolveAppName(pkg)
        val packet = NotifPacket(
            id = "${posted.id}-$now",
            type = BtProtocol.TYPE_NOTIFICATION,
            packageName = pkg,
            appName = appName,
            sender = finalSender.ifBlank { appName },
            title = finalTitle.ifBlank { appName },
            text = finalText,
            timestamp = now
        )

        BtClientManager.sendNotification(packet)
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
    }
}
