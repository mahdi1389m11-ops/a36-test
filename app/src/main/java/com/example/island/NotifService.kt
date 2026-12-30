package com.example.island

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class NotifService : NotificationListenerService() {
    companion object {
        var count = 0
        var onChange: ((Boolean) -> Unit)? = null   // true = پیام تازه
    }

    private val apps = setOf(
        "com.samsung.android.messaging", "com.google.android.apps.messaging",
        "org.telegram.messenger", "com.whatsapp", "com.instagram.android",
        "ir.eitaa.messenger", "ir.resaneh1.iptv", "mobi.mmdt.ottplus"
    )

    private fun recount(isNew: Boolean) {
        count = (activeNotifications ?: return)
            .filter { isMessage(it) }
            .sumOf { it.notification.extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.size ?: 1 }
        onChange?.invoke(isNew)
    }

    private fun isMessage(s: StatusBarNotification): Boolean {
        val n = s.notification
        if (n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT) != 0) return false
        return n.category == Notification.CATEGORY_MESSAGE || s.packageName in apps
    }

    override fun onListenerConnected() = recount(false)
    override fun onNotificationPosted(s: StatusBarNotification) { if (isMessage(s)) recount(true) }
    override fun onNotificationRemoved(s: StatusBarNotification) = recount(false)
}
