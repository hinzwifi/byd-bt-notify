package com.bydbtnotify.phone

import android.app.Notification
import android.content.pm.PackageManager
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
        // Skip ongoing persistent notifications and group summaries
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val text = bigText.ifBlank {
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        }

        if (title.isBlank() && text.isBlank()) return

        val now = System.currentTimeMillis()
        val fingerprint = "$pkg|$title|$text"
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
            title = title.ifBlank { appName },
            text = text,
            timestamp = now
        )

        BtClientManager.sendNotification(packet)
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
