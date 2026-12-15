package com.jarvis.app

import java.util.Locale

/** Türkçe karakterleri sadeleştirip küçük harfe çevirir (kişi/uygulama eşleştirme için). */
fun norm(s: String): String = s.lowercase(Locale.ROOT).replace("\u0307", "")
    .replace('ı', 'i').replace('ğ', 'g').replace('ü', 'u').replace('ş', 's').replace('ö', 'o').replace('ç', 'c').trim()

object Store {
    private val log = ArrayDeque<String>()
    private val notifs = ArrayDeque<String>()
    private val wa = ArrayDeque<String>()

    private fun stamp() = java.text.SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(java.util.Date())

    @Synchronized fun addLog(s: String) { log.addFirst("${stamp()}  $s"); while (log.size > 300) log.removeLast() }
    @Synchronized fun addNotif(s: String) { if (notifs.firstOrNull() == s) return; notifs.addFirst(s); while (notifs.size > 100) notifs.removeLast() }
    @Synchronized fun addWa(s: String) { if (wa.firstOrNull()?.endsWith(s) == true) return; wa.addFirst("${stamp()} $s"); while (wa.size > 100) wa.removeLast() }

    @Synchronized fun logList(): List<String> = log.toList()
    @Synchronized fun notifList(): List<String> = notifs.toList()
    @Synchronized fun waList(): List<String> = wa.toList()
}
