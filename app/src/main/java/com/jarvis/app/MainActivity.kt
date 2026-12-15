package com.jarvis.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {
    private val fields = LinkedHashMap<String, EditText>()
    private lateinit var voiceStatus: TextView

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val p = getSharedPreferences("jarvis", MODE_PRIVATE)
        val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 40, 40, 40) }

        fun label(t: String) = TextView(this).apply { text = t; textSize = 16f; setPadding(0, 28, 0, 6) }.also { l.addView(it) }
        fun field(h: String, k: String, def: String = "", pass: Boolean = false) = EditText(this).apply {
            hint = h; setText(p.getString(k, def)); setSingleLine()
            if (pass) transformationMethod = android.text.method.PasswordTransformationMethod.getInstance()
        }.also { fields[k] = it; l.addView(it) }
        fun btn(t: String, a: () -> Unit) = Button(this).apply { text = t; setOnClickListener { save(); a() } }.also { l.addView(it) }
        fun toast(t: String) = runOnUiThread { Toast.makeText(this, t, Toast.LENGTH_LONG).show() }

        label("Anahtarlar")
        field("Gemini API anahtarı (aistudio.google.com/apikey)", "gemini", pass = true)
        field("Gemini model adı", "model", GeminiClient.DEFAULT_MODEL)

        label("Mail (isteğe bağlı) — Gmail için Uygulama Şifresi")
        field("Mail adresi", "mail_user")
        field("Uygulama şifresi", "mail_pass", pass = true)
        field("IMAP sunucusu", "mail_host", "imap.gmail.com")

        label("Bilgisayar (isteğe bağlı)")
        field("PC adresi, örn 192.168.1.20:8765", "pc_url")
        field("PC jetonu (token)", "pc_token", pass = true)
        btn("Bilgisayar bağlantısını dene") { Thread { toast(PcClient.send(this, "ping")) }.start() }
        btn("Mail bağlantısını dene") {
            Thread { toast(try { Mailer.unread(this, 3) } catch (e: Exception) { "Hata: ${e.message}" }) }.start()
        }

        label("Kurulum adımları (sırayla)")
        btn("0) APK ile kurduysan: Kısıtlı ayarlara izin ver") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            toast("Sağ üst ⋮ menüsü > Kısıtlı ayarlara izin ver")
        }
        btn("1) İzinleri ver") {
            ActivityCompat.requestPermissions(this, arrayOf(
                Manifest.permission.RECORD_AUDIO, Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS,
                Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_SMS,
                Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_CALENDAR,
                Manifest.permission.WRITE_CALENDAR, Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        btn("2) Bildirim erişimi ver (WhatsApp okuma)") { startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }
        btn("3) Üstte gösterme izni (ekran kapalıyken uygulama açma/arama)") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        btn("4) Pil kısıtlamasını kaldır") {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }
        btn("5) Erişilebilirlik: WhatsApp'ta Gönder'e otomatik bas") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }

        label("İsteğe bağlı izinler (parlaklık / sessiz mod)")
        btn("A) Parlaklık için: sistem ayarlarını değiştirme izni") {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
        }
        btn("B) Sessiz mod için: Rahatsız Etme erişimi") { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }

        voiceStatus = TextView(this).apply { textSize = 14f }; l.addView(voiceStatus)
        btn("Cortex'in konuşma sesini ayarla (Jarvis tarzı)") { startActivity(Intent(this, VoiceActivity::class.java)) }

        label("Çalıştır")
        val sw = Switch(this).apply {
            text = "Gelen arama/SMS/WhatsApp'ı sesli haber ver"; isChecked = p.getBoolean("announce", true)
            setOnCheckedChangeListener { _, v -> p.edit().putBoolean("announce", v).apply() }
        }; l.addView(sw)
        btn("6) Cortex'i BAŞLAT") {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                return@btn toast("Önce 1) İzinleri ver")
            if (p.getString("gemini", "").isNullOrBlank())
                return@btn toast("Gemini anahtarını gir")
            ContextCompat.startForegroundService(this, Intent(this, JarvisService::class.java))
            WorkManager.getInstance(this).enqueueUniquePeriodicWork("report", ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<ReportWorker>(24, TimeUnit.HOURS).build())
            toast("Cortex başladı. \"Cortex\" de.")
        }
        btn("Cortex'i durdur") { stopService(Intent(this, JarvisService::class.java)); toast("Durduruldu") }
        btn("Eylem kaydını göster") { startActivity(Intent(this, LogActivity::class.java)) }

        setContentView(ScrollView(this).apply { addView(l) })
    }

    private fun save() {
        val e = getSharedPreferences("jarvis", MODE_PRIVATE).edit()
        fields.forEach { (k, v) -> e.putString(k, v.text.toString().trim()) }
        e.apply()
    }

    override fun onResume() {
        super.onResume()
        voiceStatus.text = "Uyanma: \"Cortex\" (anahtarsız, herkesin sesiyle)"
    }

    override fun onPause() { save(); super.onPause() }
}
