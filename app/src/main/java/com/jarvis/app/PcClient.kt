package com.jarvis.app

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Bilgisayardaki Cortex PC ajanına komut yollar (aynı Wi-Fi veya Tailscale ile). */
object PcClient {
    private val http = OkHttpClient.Builder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()

    fun send(c: Context, action: String, arg: String = "", arg2: String = ""): String {
        val p = c.getSharedPreferences("jarvis", 0)
        var base = p.getString("pc_url", "")?.trim()?.trimEnd('/').orEmpty()
        val token = p.getString("pc_token", "")?.trim().orEmpty()
        if (base.isEmpty()) return "Bilgisayar adresi ayarlanmamış"
        if (!base.startsWith("http")) base = "http://$base"
        if (!Regex(":\\d+$").containsMatchIn(base)) base += ":8765"
        val body = JSONObject().put("token", token).put("action", action).put("arg", arg).put("arg2", arg2)
        val req = Request.Builder().url("$base/cmd")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        return try {
            http.newCall(req).execute().use { r ->
                val j = try { JSONObject(r.body?.string() ?: "{}") } catch (e: Exception) { JSONObject() }
                val msg = j.optString("msg", if (r.isSuccessful) "Tamam" else "hata ${r.code}")
                Store.addLog("PC $action $arg → $msg")
                if (r.isSuccessful) msg else "Bilgisayar reddetti: $msg"
            }
        } catch (e: Exception) {
            "Bilgisayara ulaşamadım. Açık ve aynı ağda mı?"
        }
    }
}
