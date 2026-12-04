package com.bydbtnotify.car

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class OverDriveBridgeService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val posted = sbn ?: return
        val pkg = posted.packageName?.lowercase() ?: return
        if (!pkg.contains("overdrive") && !pkg.contains("sentry")) return

        val extras = posted.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        BtServerService.sendCarAlertToPhone(
            this,
            title.ifBlank { "BYD OverDrive Alert" },
            text.ifBlank { "Activity detected on car cameras." }
        )
    }
}
