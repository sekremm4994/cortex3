package com.jarvis.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat

fun postNote(c: Context, channel: String, channelName: String, id: Int, title: String, text: String, openApp: Boolean = true) {
    val nm = c.getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_HIGH))
    val b = NotificationCompat.Builder(c, channel).setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH)
    if (openApp) b.setContentIntent(PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    try { nm.notify(id, b.build()) } catch (_: Exception) { }
}

/** Gelen / cevapsız / giden arama durumunu izler. */
class CallReceiver : BroadcastReceiver() {
    companion object { private var prev = TelephonyManager.EXTRA_STATE_IDLE; private var ringNum: String? = null }

    override fun onReceive(c: Context, i: Intent) {
        val st = i.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        val num = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
        when (st) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                if (num.isNullOrBlank() || num == ringNum) { prev = st; return }
                ringNum = num
                val name = Phone.nameFor(c, num)
                Store.addLog("GELEN ARAMA: $name")
                JarvisService.instance?.announce("$name arıyor")
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                if (prev == TelephonyManager.EXTRA_STATE_RINGING) Store.addLog("Arama cevaplandı")
                else if (prev == TelephonyManager.EXTRA_STATE_IDLE) Store.addLog("Giden arama / görüşme başladı")
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                if (prev == TelephonyManager.EXTRA_STATE_RINGING && ringNum != null)
                    Store.addLog("CEVAPSIZ ARAMA: ${Phone.nameFor(c, ringNum!!)}")
                else if (prev == TelephonyManager.EXTRA_STATE_OFFHOOK) Store.addLog("Görüşme bitti")
                ringNum = null
            }
        }
        prev = st
    }
}

/** Gelen SMS'leri kaydeder; sesli haber verir (içeriği sadece sorarsan okur). */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(i) ?: return
        msgs.groupBy { it.originatingAddress ?: "?" }.forEach { (from, list) ->
            val name = Phone.nameFor(c, from)
            val body = list.joinToString("") { it.messageBody ?: "" }
            Store.addLog("SMS $name: ${body.take(80)}")
            JarvisService.instance?.announce("$name'den SMS geldi")
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val text = i.getStringExtra("text") ?: return
        Reminders.fire(c, i.getIntExtra("id", 0))
        Store.addLog("HATIRLATMA: $text")
        postNote(c, "reminder", "Hatırlatıcılar", i.getIntExtra("id", 3), "Hatırlatma", text)
        JarvisService.instance?.announceForce("Hatırlatma: $text")
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED) return
        Reminders.rescheduleAll(c)
        // Android 14+ mikrofon servisinin açılışta otomatik başlamasına izin vermez; bildirimle hatırlat.
        postNote(c, "boot", "Cortex başlatma", 4, "Cortex kapalı", "Dinlemeyi başlatmak için dokun ve \"Cortex'i başlat\"a bas.")
    }
}
