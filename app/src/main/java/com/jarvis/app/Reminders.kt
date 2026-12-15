package com.jarvis.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Reminders {
    data class R(val id: Int, val text: String, val at: Long)

    private fun prefs(c: Context) = c.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    @Synchronized fun all(c: Context): List<R> {
        val a = JSONArray(prefs(c).getString("list", "[]"))
        return (0 until a.length()).map { val o = a.getJSONObject(it); R(o.getInt("id"), o.getString("text"), o.getLong("at")) }
    }

    @Synchronized private fun save(c: Context, l: List<R>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("id", it.id).put("text", it.text).put("at", it.at)) }
        prefs(c).edit().putString("list", a.toString()).apply()
    }

    private fun pending(c: Context, r: R): PendingIntent = PendingIntent.getBroadcast(
        c, r.id, Intent(c, ReminderReceiver::class.java).putExtra("id", r.id).putExtra("text", r.text),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun schedule(c: Context, r: R) {
        val am = c.getSystemService(AlarmManager::class.java)
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pending(c, r))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pending(c, r))
    }

    fun addFromAi(c: Context, text: String, whenIso: String): String {
        val at = Phone.parseTime(whenIso) ?: return "Zamanı anlayamadım"
        if (at <= System.currentTimeMillis()) return "Bu zaman geçmiş"
        val id = (System.currentTimeMillis() % 1_000_000_000L).toInt()
        val r = R(id, text, at)
        save(c, all(c) + r); schedule(c, r)
        Store.addLog("HATIRLATICI '$text' @ ${fmt(at)}")
        return "Tamam, ${fmt(at)} için hatırlatıcı kuruldu: $text"
    }

    fun fire(c: Context, id: Int) = save(c, all(c).filter { it.id != id })

    fun rescheduleAll(c: Context) {
        val now = System.currentTimeMillis()
        val keep = all(c).filter { it.at > now }
        save(c, keep); keep.forEach { schedule(c, it) }
    }

    fun upcoming(c: Context): String {
        val l = all(c).sortedBy { it.at }
        return if (l.isEmpty()) "" else l.joinToString("\n") { "${fmt(it.at)} ${it.text}" }
    }

    private fun fmt(t: Long) = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(t))
}
