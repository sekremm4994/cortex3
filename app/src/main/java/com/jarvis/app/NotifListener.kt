package com.jarvis.app

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** WhatsApp ve diğer uygulamaların bildirimlerini okur (mesaj/arama durumu). */
class NotifListener : NotificationListenerService() {
    private val lastAnnounce = HashMap<String, Long>()

    private fun dedupe(key: String, ms: Long): Boolean {
        val now = System.currentTimeMillis()
        if (now - (lastAnnounce[key] ?: 0) < ms) return true
        lastAnnounce[key] = now; return false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val e = n.extras
        val title = e.getCharSequence("android.title")?.toString() ?: return
        val text = e.getCharSequence("android.text")?.toString() ?: ""
        val isWa = sbn.packageName == "com.whatsapp" || sbn.packageName == "com.whatsapp.w4b"

        if (isWa) {
            if (n.category == Notification.CATEGORY_CALL) {
                Store.addLog("WhatsApp arama: $title $text")
                if (!dedupe("call:$title", 30_000)) JarvisService.instance?.announce("WhatsApp'ta $title arıyor")
                return
            }
            Store.addWa("$title: $text")
            Store.addNotif("WhatsApp: $title - $text")
            if (!dedupe("msg:$title", 10_000)) JarvisService.instance?.announce("WhatsApp, $title yazdı")
        } else {
            Store.addNotif("${sbn.packageName}: $title - $text")
        }
    }
}
