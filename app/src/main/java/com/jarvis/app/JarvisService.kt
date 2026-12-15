package com.jarvis.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import org.json.JSONObject
import java.util.Locale

class JarvisService : Service(), TextToSpeech.OnInitListener {
    companion object { @Volatile var instance: JarvisService? = null }

    private var engine: WakeEngine? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var sr: SpeechRecognizer? = null
    private var wake: PowerManager.WakeLock? = null
    private val main = Handler(Looper.getMainLooper())
    private val doneCallbacks = HashMap<String, () -> Unit>()
    private var uid = 0
    private var busy = false
    private var pendingPick: List<Pair<String, String>>? = null

    private fun prefs() = getSharedPreferences("jarvis", 0)

    override fun onBind(i: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("svc", "Cortex", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, "svc").setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Cortex dinliyor").setContentText("\"Cortex\" de").setOngoing(true).setContentIntent(open).build()
        ServiceCompat.startForeground(this, 1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)

        // Ekran kapalıyken de çalışsın
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cortex:wake")
        wake?.acquire()

        tts = TextToSpeech(this, this)
        startWake()
    }

    override fun onInit(status: Int) {
        val t = tts ?: return
        t.language = Locale("tr", "TR")
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { id?.let { main.post { doneCallbacks.remove(it)?.invoke() } } }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { onDone(id) }
            override fun onError(id: String?, errorCode: Int) { onDone(id) }
        })
        ttsReady = true
    }

    // ---------- Konuşma ----------
    /** Ayarlardan seçilen ses/ton/hızı uygular (değişiklik hemen etkili olur). */
    private fun applyVoice(t: TextToSpeech) {
        val p = prefs()
        try {
            p.getString("tts_voice", null)?.let { n ->
                if (t.voice?.name != n) t.voices?.firstOrNull { it.name == n }?.let { v -> t.voice = v }
            }
            t.setPitch(p.getFloat("tts_pitch", 1f)); t.setSpeechRate(p.getFloat("tts_rate", 1f))
        } catch (_: Exception) { }
    }

    private fun say(text: String, after: (() -> Unit)? = null) {
        Store.addLog("Cortex: $text")
        val id = "u${uid++}"
        if (after != null) { doneCallbacks.clear(); doneCallbacks[id] = after }
        val t = tts
        if (t == null || !ttsReady) { main.postDelayed({ after?.invoke() }, 800); return }
        applyVoice(t)
        t.speak(text.take(3500), TextToSpeech.QUEUE_FLUSH, null, id)
    }

    /** Gelen arama/SMS/WhatsApp bilgisi: sadece boştayken ve ayar açıksa konuşur. */
    fun announce(text: String) = main.post { if (!busy && prefs().getBoolean("announce", true)) say(text) }

    /** Hatırlatıcı: ayardan bağımsız konuşur. */
    fun announceForce(text: String) = main.post { if (!busy) say(text) }

    // ---------- Uyandırma ----------
    private fun startWake() {
        try {
            val e = WakeEngine(this) { main.post { onWake() } }
            e.init(); engine = e; e.start()
            Store.addLog(if (Speaker.lockOn(this)) "Cortex dinliyor (sadece kayıtlı ses)" else "Cortex dinliyor (herkesin sesi)")
        } catch (e: Exception) {
            Store.addLog("Wake hatası: ${e.message}")
        }
    }

    private fun onWake() {
        if (busy) return
        busy = true
        try { engine?.stop() } catch (_: Exception) { }
        Store.addLog("Uyandırıldı")
        say("Sizinleyim efendim") { listen() }
    }

    private fun finish() {
        pendingPick = null; busy = false
        main.postDelayed({ try { engine?.start() } catch (_: Exception) { } }, 800)
    }

    private fun reply(text: String) = say(text) { finish() }

    private fun listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { Store.addLog("Konuşma tanıma servisi yok"); return finish() }
        sr?.destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(this); sr = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(b: Bundle?) {
                val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                r.destroy(); sr = null
                if (t.isNullOrBlank()) finish() else handle(t)
            }
            override fun onError(e: Int) { r.destroy(); sr = null; Store.addLog("(duyamadım: $e)"); finish() }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(b: Bundle?) {}
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L))
    }

    // ---------- Komut işleme ----------
    private fun handle(text: String) {
        Store.addLog("Sen: $text")
        Thread {
            val cmd = if (pendingPick != null) null else GeminiClient.parse(this, text)
            main.post { route(text, cmd) }
        }.start()
    }

    private fun bg(f: () -> String) = Thread {
        val t = try { f() } catch (e: IllegalStateException) { e.message ?: "Hata" } catch (e: Exception) { "Hata: ${e.message}" }
        main.post { reply(t) }
    }.start()

    private fun route(raw: String, cmd: JSONObject?) {
        pendingPick?.let { list ->
            val m = list.firstOrNull { norm(raw).contains(norm(it.first).split(" ").last()) }
            pendingPick = null
            if (m != null) return say("${m.first} aranıyor") { Phone.call(this, m.second); finish() }
            return reply("Anlaşılamadı, iptal")
        }
        val c = cmd ?: return finish()
        when (c.optString("action")) {
            "call" -> {
                val r = Phone.findContacts(this, c.optString("name"))
                when {
                    r.isEmpty() -> reply("Rehberde ${c.optString("name")} bulamadım")
                    r.size == 1 -> say("${r[0].first} aranıyor") { Store.addLog("ARAMA ${r[0].first}"); Phone.call(this, r[0].second); finish() }
                    else -> { pendingPick = r.take(4); say("Hangisi: " + r.take(4).joinToString(", ") { it.first } + "?") { listen() } }
                }
            }
            "send_sms" -> {
                val r = Phone.findContacts(this, c.optString("name")).firstOrNull()
                val msg = c.optString("text")
                if (r == null) reply("Kişi bulunamadı") else say("${r.first} kişisine SMS gönderiyorum") {
                    try { Phone.sms(this, r.second, msg); Store.addLog("SMS ${r.first}: $msg") }
                    catch (e: Exception) { Store.addLog("SMS hatası: ${e.message}") }
                    finish()
                }
            }
            "whatsapp_send" -> {
                val r = Phone.findContacts(this, c.optString("name")).firstOrNull()
                val msg = c.optString("text")
                if (r == null) reply("Kişi bulunamadı") else say("${r.first} kişisine WhatsApp yazıyorum") {
                    val ok = Phone.whatsapp(this, r.second, msg)
                    Store.addLog(if (ok) "WHATSAPP ${r.first}: $msg" else "WhatsApp açılamadı")
                    finish()
                }
            }
            "read_sms" -> bg { GeminiClient.summarize(this, "Bu SMS'leri kısaca özetle.", Phone.recentSms(this)) }
            "read_whatsapp" -> bg { GeminiClient.summarize(this, "Bu WhatsApp mesajlarını kimden ne geldiğiyle kısaca özetle.", Store.waList().joinToString("\n")) }
            "read_notifications" -> bg { GeminiClient.summarize(this, "Bu bildirimleri önem sırasıyla özetle.", Store.notifList().joinToString("\n")) }
            "missed_calls" -> bg { Phone.missedCalls(this).let { if (it.isBlank()) "Cevapsız arama yok" else "Cevapsız aramalar: " + it.replace("\n", ", ") } }
            "open_app" -> reply(if (Phone.openApp(this, c.optString("name"))) "${c.optString("name")} açılıyor" else "Uygulama bulunamadı")
            "play_media" -> reply(Media.play(this, c.optString("app"), c.optString("query")))
            "add_reminder" -> reply(Reminders.addFromAi(this, c.optString("text"), c.optString("datetime")))
            "list_reminders" -> reply(Reminders.upcoming(this).ifEmpty { "Bekleyen hatırlatıcı yok" }.replace("\n", ", "))
            "add_event" -> reply(Phone.addEvent(this, c.optString("title"), c.optString("start"), c.optInt("minutes", 60)))
            "read_calendar" -> bg { Phone.calendarEvents(this).let { if (it.isBlank()) "Yaklaşan etkinlik yok" else "Yaklaşan etkinlikler: " + it.replace("\n", ", ") } }
            "check_mail" -> bg { GeminiClient.summarize(this, "Okunmamış mailleri kısaca özetle: kimden, ne hakkında.", Mailer.unread(this)) }
            "pc_media" -> bg { PcClient.send(this, "play_media", c.optString("app"), c.optString("query")) }
            "pc_open_url" -> bg { PcClient.send(this, "open_url", c.optString("url")) }
            "pc_open_app" -> bg { PcClient.send(this, "open_app", c.optString("name")) }
            "pc_control" -> bg { PcClient.send(this, c.optString("action")) }
            "device_control" -> bg { Device.apply(this, c.optString("setting"), c.optString("value")) }
            "report" -> bg {
                var d = Phone.reportData(this)
                try { d += "\nOkunmamış mailler:\n" + Mailer.unread(this) } catch (_: Exception) { }
                GeminiClient.summarize(this, "Günlük rapor hazırla.", d)
            }
            else -> reply(c.optString("text").ifEmpty { "Anlayamadım" })
        }
    }

    override fun onStartCommand(i: Intent?, f: Int, s: Int) = START_STICKY

    override fun onDestroy() {
        instance = null
        try { engine?.release() } catch (_: Exception) { }
        sr?.destroy(); tts?.shutdown()
        if (wake?.isHeld == true) wake?.release()
        super.onDestroy()
    }
}
