package com.jarvis.app

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SmsManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object Phone {
    // ---------- Rehber ----------
    fun findContacts(c: Context, name: String): List<Pair<String, String>> {
        val q = norm(name)
        if (q.isEmpty()) return emptyList()
        val out = mutableListOf<Pair<String, String>>()
        c.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null
        )?.use {
            while (it.moveToNext()) {
                val n = it.getString(0) ?: continue
                val num = it.getString(1) ?: continue
                val nn = norm(n)
                if (nn.contains(q) || q.split(" ").all { part -> nn.contains(part) }) out += n to num
            }
        }
        return out.distinctBy { it.first }
    }

    /** Numaradan rehberdeki ismi bulur, yoksa numarayı döner. */
    fun nameFor(c: Context, number: String): String {
        return try {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            c.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: number
        } catch (e: Exception) { number }
    }

    // ---------- Arama / SMS ----------
    @SuppressLint("MissingPermission")
    fun call(c: Context, number: String) {
        c.startActivity(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun sms(c: Context, number: String, text: String) {
        val m: SmsManager = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(SmsManager::class.java)
        else @Suppress("DEPRECATION") SmsManager.getDefault()
        m.sendMultipartTextMessage(number, null, m.divideMessage(text), null, null)
    }

    fun recentSms(c: Context): String {
        val sb = StringBuilder()
        c.contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI, arrayOf("address", "body"), null, null, "date DESC")?.use {
            var i = 0
            while (it.moveToNext() && i++ < 10) sb.append("${nameFor(c, it.getString(0) ?: "?")}: ${it.getString(1)}\n")
        }
        return sb.toString()
    }

    fun missedCalls(c: Context): String {
        val sb = StringBuilder()
        c.contentResolver.query(
            CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DATE),
            "${CallLog.Calls.TYPE}=${CallLog.Calls.MISSED_TYPE}", null, "date DESC"
        )?.use {
            var i = 0
            val f = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault())
            while (it.moveToNext() && i++ < 10) sb.append("${it.getString(1) ?: it.getString(0)} (${f.format(Date(it.getLong(2)))})\n")
        }
        return sb.toString()
    }

    // ---------- WhatsApp ----------
    /** Türkiye varsayılan: 05xx -> 905xx */
    fun intlNumber(raw: String): String {
        val d = raw.filter { it.isDigit() }
        if (raw.trim().startsWith("+")) return d
        if (d.startsWith("00")) return d.drop(2)
        if (d.startsWith("0")) return "90" + d.drop(1)
        if (d.length == 10) return "90$d"
        return d
    }

    /** Mesajı hazırlar; Erişilebilirlik servisi açıksa Gönder'e kendisi basar. */
    fun whatsapp(c: Context, number: String, text: String): Boolean {
        val uri = Uri.parse("https://wa.me/${intlNumber(number)}?text=${Uri.encode(text)}")
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            try {
                WaSend.arm()
                c.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: Exception) { }
        }
        return false
    }

    // ---------- Takvim ----------
    fun calendarEvents(c: Context, hours: Int = 48): String {
        val start = System.currentTimeMillis(); val end = start + hours * 3600_000L
        val sb = StringBuilder()
        val f = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault())
        c.contentResolver.query(
            CalendarContract.Events.CONTENT_URI, arrayOf("title", "dtstart"),
            "dtstart>=? AND dtstart<=?", arrayOf("$start", "$end"), "dtstart ASC"
        )?.use { while (it.moveToNext()) sb.append("${f.format(Date(it.getLong(1)))} ${it.getString(0)}\n") }
        return sb.toString()
    }

    private fun writableCalendarId(c: Context): Long? =
        c.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._ID),
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL}>=?", arrayOf("500"), null
        )?.use { if (it.moveToFirst()) it.getLong(0) else null }

    fun parseTime(s: String): Long? = try {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).parse(s.trim().take(16))?.time
    } catch (e: Exception) { null }

    fun addEvent(c: Context, title: String, startIso: String, minutes: Int): String {
        val start = parseTime(startIso) ?: return "Tarihi anlayamadım"
        val calId = writableCalendarId(c) ?: return "Yazılabilir takvim bulamadım"
        val v = ContentValues().apply {
            put(CalendarContract.Events.DTSTART, start)
            put(CalendarContract.Events.DTEND, start + minutes.coerceAtLeast(5) * 60_000L)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.CALENDAR_ID, calId)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
        }
        return if (c.contentResolver.insert(CalendarContract.Events.CONTENT_URI, v) != null) {
            Store.addLog("TAKVİM $title @ $startIso"); "Takvime eklendi: $title"
        } else "Takvime eklenemedi"
    }

    // ---------- Uygulama aç ----------
    fun openApp(c: Context, name: String): Boolean {
        val pm = c.packageManager
        val q = norm(name)
        val app = pm.getInstalledApplications(0).firstOrNull { norm(pm.getApplicationLabel(it).toString()).contains(q) } ?: return false
        val i = pm.getLaunchIntentForPackage(app.packageName) ?: return false
        c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true
    }

    fun reportData(c: Context): String =
        "Cevapsız aramalar:\n${missedCalls(c)}\n" +
        "Son SMS'ler:\n${recentSms(c)}\n" +
        "WhatsApp:\n${Store.waList().take(20).joinToString("\n")}\n" +
        "Diğer bildirimler:\n${Store.notifList().take(30).joinToString("\n")}\n" +
        "Takvim:\n${calendarEvents(c)}\n" +
        "Hatırlatıcılar:\n${Reminders.upcoming(c)}"
}
