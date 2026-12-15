package com.jarvis.app

import android.content.Context
import java.util.Properties
import javax.mail.Flags
import javax.mail.Folder
import javax.mail.Session
import javax.mail.internet.InternetAddress
import javax.mail.search.FlagTerm

/** IMAP ile okunmamış mailleri listeler. Gmail için "uygulama şifresi" gerekir (ücretsiz). */
object Mailer {
    fun unread(c: Context, max: Int = 8): String {
        val p = c.getSharedPreferences("jarvis", 0)
        val user = p.getString("mail_user", "")?.trim().orEmpty()
        val pass = p.getString("mail_pass", "")?.replace(" ", "").orEmpty()
        val host = p.getString("mail_host", "imap.gmail.com")?.trim().orEmpty().ifEmpty { "imap.gmail.com" }
        if (user.isEmpty() || pass.isEmpty()) throw IllegalStateException("Mail ayarı yapılmamış")

        val props = Properties().apply {
            put("mail.store.protocol", "imaps")
            put("mail.imaps.host", host); put("mail.imaps.port", "993"); put("mail.imaps.ssl.enable", "true")
            put("mail.imaps.connectiontimeout", "10000"); put("mail.imaps.timeout", "20000")
        }
        val store = Session.getInstance(props).getStore("imaps")
        try {
            store.connect(host, user, pass)
            val inbox = store.getFolder("INBOX")
            inbox.open(Folder.READ_ONLY)
            val unread = inbox.search(FlagTerm(Flags(Flags.Flag.SEEN), false))
            val sb = StringBuilder("Okunmamış toplam: ${unread.size}\n")
            unread.takeLast(max).reversed().forEach { m ->
                val a = m.from?.firstOrNull()
                val from = (a as? InternetAddress)?.personal ?: (a as? InternetAddress)?.address ?: a?.toString() ?: "?"
                sb.append("$from: ${m.subject ?: "(konusuz)"}\n")
            }
            inbox.close(false)
            return sb.toString()
        } finally {
            try { store.close() } catch (_: Exception) { }
        }
    }
}
