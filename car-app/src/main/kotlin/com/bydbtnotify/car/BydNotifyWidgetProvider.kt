package com.bydbtnotify.car

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class BydNotifyWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            updateWidget(context, appWidgetManager, id)
        }
    }

    companion object {
        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, BydNotifyWidgetProvider::class.java))
            for (id in ids) {
                updateWidget(context, mgr, id)
            }
        }

        private fun updateWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_byd_notify)
            val state = CarNotifStore.serverState.value
            val history = CarNotifStore.history.value

            val batStr = if (state.phoneBatteryPct >= 0) {
                " • ${state.phoneBatteryPct}%${if (state.phoneCharging) "⚡" else ""}"
            } else ""
            val statusLine = if (state.handshakeVerified) {
                "CONNECTED • ${state.peerName}$batStr"
            } else {
                state.detail
            }
            views.setTextViewText(R.id.widget_status, statusLine)

            val recentText = if (history.isEmpty()) {
                "No recent notifications"
            } else {
                history.take(3).joinToString("\n") { p ->
                    val sender = p.sender.ifBlank { p.title }
                    "• ${p.appName}: $sender"
                }
            }
            views.setTextViewText(R.id.widget_body, recentText)

            val openIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, CarMainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_root, openIntent)
            mgr.updateAppWidget(widgetId, views)
        }
    }
}
