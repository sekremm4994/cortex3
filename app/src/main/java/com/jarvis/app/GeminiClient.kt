package com.jarvis.app

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object GeminiClient {
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    const val DEFAULT_MODEL = "gemini-3.8-flash"

    private fun call(c: Context, system: String, user: String, tools: JSONArray? = null): JSONObject {
        val p = c.getSharedPreferences("jarvis", 0)
        val key = p.getString("gemini", "")?.trim().orEmpty()
        val model = p.getString("model", DEFAULT_MODEL)?.trim().orEmpty().ifEmpty { DEFAULT_MODEL }
        if (key.isEmpty()) return JSONObject().put("error", JSONObject().put("message", "Gemini anahtarı girilmemiş"))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", user)))))
            .put("generationConfig", JSONObject().put("maxOutputTokens", 4096))
        if (tools != null) {
            body.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", tools)))
            body.put("toolConfig", JSONObject().put("functionCallingConfig", JSONObject().put("mode", "ANY")))
        }
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .header("x-goog-api-key", key).header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        return try {
            http.newCall(req).execute().use { JSONObject(it.body!!.string()) }
        } catch (e: Exception) {
            JSONObject().put("error", JSONObject().put("message", e.message ?: "ağ hatası"))
        }
    }

    private fun s(d: String = "") = JSONObject().put("type", "STRING").apply { if (d.isNotEmpty()) put("description", d) }
    private fun tool(name: String, desc: String, props: JSONObject? = null, req: List<String> = listOf()): JSONObject {
        val t = JSONObject().put("name", name).put("description", desc)
        // Gemini boş properties kabul etmez; parametresiz araçta parameters alanı eklenmez.
        if (props != null) t.put("parameters", JSONObject().put("type", "OBJECT").put("properties", props).put("required", JSONArray(req)))
        return t
    }
    private fun o(vararg kv: Pair<String, JSONObject>) = JSONObject().also { j -> kv.forEach { j.put(it.first, it.second) } }

    private val PC_ACTIONS = listOf("lock", "sleep", "shutdown", "cancel_shutdown", "restart", "volume_up", "volume_down", "mute",
        "play_pause", "next", "prev")

    /** Komutu eyleme çevirir: {action, ...args} */
    fun parse(c: Context, utterance: String): JSONObject {
        val iso = "yyyy-MM-dd'T'HH:mm"
        val tools = JSONArray()
            .put(tool("call", "Rehberdeki kişiyi ara", o("name" to s()), listOf("name")))
            .put(tool("send_sms", "SMS gönder", o("name" to s(), "text" to s()), listOf("name", "text")))
            .put(tool("whatsapp_send", "WhatsApp'tan mesaj gönder", o("name" to s(), "text" to s()), listOf("name", "text")))
            .put(tool("read_sms", "Son SMS'leri oku ve özetle"))
            .put(tool("read_whatsapp", "Son WhatsApp mesajlarını oku ve özetle"))
            .put(tool("read_notifications", "Diğer bildirimleri özetle"))
            .put(tool("missed_calls", "Cevapsız aramaları söyle"))
            .put(tool("open_app", "Telefonda uygulama aç", o("name" to s()), listOf("name")))
            .put(tool("play_media", "Telefonda Netflix, Spotify, YouTube, YouTube Müzik, Disney, Prime gibi uygulamada içerik ara/aç/çal",
                o("app" to s("youtube | youtube music | spotify | netflix | disney | prime"), "query" to s("film, dizi, şarkı, sanatçı veya video adı")),
                listOf("app", "query")))
            .put(tool("add_reminder", "Hatırlatıcı kur", o("text" to s("neyi hatırlatacak"), "datetime" to s("yerel zaman, biçim $iso")), listOf("text", "datetime")))
            .put(tool("list_reminders", "Bekleyen hatırlatıcıları söyle"))
            .put(tool("add_event", "Takvime etkinlik ekle",
                o("title" to s(), "start" to s("yerel zaman, biçim $iso"), "minutes" to JSONObject().put("type", "INTEGER").put("description", "süre dakika")),
                listOf("title", "start")))
            .put(tool("read_calendar", "Yaklaşan takvim etkinliklerini söyle"))
            .put(tool("check_mail", "Okunmamış mailleri kontrol et ve özetle"))
            .put(tool("pc_media", "BİLGİSAYARDA (telefonda değil) YouTube/Spotify/Netflix/YouTube Müzik içeriği aç",
                o("app" to s("youtube | youtube music | spotify | netflix"), "query" to s()), listOf("app", "query")))
            .put(tool("pc_open_url", "BİLGİSAYARDA web sitesi aç", o("url" to s()), listOf("url")))
            .put(tool("pc_open_app", "BİLGİSAYARDA program aç (chrome, not defteri, hesap makinesi vb.)", o("name" to s()), listOf("name")))
            .put(tool("pc_control", "BİLGİSAYARI kontrol et: kilitle, uyut, kapat, yeniden başlat, ses, medya",
                o("action" to JSONObject().put("type", "STRING").put("enum", JSONArray(PC_ACTIONS))), listOf("action")))
            .put(tool("device_control", "TELEFONUN ayarlarını değiştir: bluetooth, wifi, mobil veri, mobil erişim noktası, uçak modu, konum, el feneri, parlaklık, ses, zil sesi, sessiz/titreşim modu, telefonu kilitle (lock_screen, value=on). 'Bilgisayarı kilitle' ise pc_control lock",
                o("setting" to JSONObject().put("type", "STRING").put("enum", JSONArray(listOf("bluetooth", "wifi", "mobile_data", "hotspot", "airplane", "location", "flashlight", "brightness", "volume", "ring_volume", "ringer_mode", "lock_screen"))),
                    "value" to s("aç/kapat için on veya off; parlaklık ve ses için up, down, max, min veya 0-100 yüzde; ringer_mode için silent, vibrate, normal")),
                listOf("setting", "value")))
            .put(tool("report", "Günlük raporu şimdi oku"))
            .put(tool("chat", "Genel soru/sohbet; cevabı text alanına yaz", o("text" to s()), listOf("text")))

        val now = SimpleDateFormat("EEEE, dd MMMM yyyy HH:mm", Locale("tr", "TR")).format(Date())
        val sys = "Sen Cortex'sin, Türkçe sesli asistan. Şu an: $now. Kullanıcı komutuna uygun aracı çağır. " +
            "Bilgisayar/PC/laptop denmişse pc_ araçlarını, denmemişse telefon araçlarını kullan. Göreli zamanları (yarın, akşam) tam tarihe çevir."
        val r = call(c, sys, utterance, tools)
        val parts = r.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: return JSONObject().put("action", "chat").put("text", "Bağlanamadım: ${r.optJSONObject("error")?.optString("message") ?: "boş cevap"}")
        for (i in 0 until parts.length()) {
            val fc = parts.getJSONObject(i).optJSONObject("functionCall") ?: continue
            return (fc.optJSONObject("args") ?: JSONObject()).put("action", fc.getString("name"))
        }
        return JSONObject().put("action", "chat").put("text", "Anlayamadım")
    }

    fun summarize(c: Context, instruction: String, data: String): String {
        if (data.isBlank()) return "Gösterilecek bir şey yok."
        val r = call(c, "Sen Cortex'sin. Kısa, net, sesli okunmaya uygun Türkçe yaz. Madde işareti ve sembol kullanma.", "$instruction\n\n$data")
        return r.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")
            ?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")
            ?: "Özet alınamadı: ${r.optJSONObject("error")?.optString("message") ?: ""}"
    }
}
