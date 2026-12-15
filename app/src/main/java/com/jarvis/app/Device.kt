package com.jarvis.app

import android.app.NotificationManager
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings

/** Telefon ayarları: parlaklık, ses, sessiz mod, fener (doğrudan) + Bluetooth/Wi-Fi/mobil veri vb. (hızlı ayarlar düğmesiyle). */
object Device {
    private var torchOn = false

    private fun isOn(v: String) = v in setOf("on", "ac", "acik", "open", "1", "true")
    private fun isOff(v: String) = v in setOf("off", "kapat", "kapali", "0", "false")

    fun apply(c: Context, setting: String, value: String): String = try {
        val v = norm(value)
        when (setting) {
            "flashlight" -> torch(c, v)
            "brightness" -> brightness(c, v)
            "volume" -> volume(c, AudioManager.STREAM_MUSIC, "Medya sesi", v)
            "ring_volume" -> volume(c, AudioManager.STREAM_RING, "Zil sesi", v)
            "ringer_mode" -> ringer(c, v)
            "lock_screen" -> lockScreen()
            else -> tile(c, setting, v)
        }
    } catch (e: SecurityException) { "İzin eksik: ${e.message}" } catch (e: Exception) { "Yapılamadı: ${e.message}" }

    private fun torch(c: Context, v: String): String {
        val cm = c.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            ?: return "Bu telefonda fener bulunamadı"
        torchOn = if (isOn(v)) true else if (isOff(v)) false else !torchOn
        cm.setTorchMode(id, torchOn)
        return if (torchOn) "Fener açıldı" else "Fener kapandı"
    }

    private fun brightness(c: Context, v: String): String {
        if (!Settings.System.canWrite(c)) return "Parlaklık için sistem ayarlarını değiştirme izni gerekli. Uygulamadaki A düğmesinden ver."
        val cr = c.contentResolver
        val cur = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128)
        val pct = v.toIntOrNull()
        val n = when {
            pct != null -> pct * 255 / 100
            v == "up" -> cur + 51
            v == "down" -> cur - 51
            v == "max" -> 255
            v == "min" -> 10
            else -> return "Parlaklık için artır, azalt, en yüksek, en düşük veya yüzde söyle"
        }.coerceIn(5, 255)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, n)
        return "Parlaklık yüzde ${n * 100 / 255}"
    }

    private fun volume(c: Context, stream: Int, name: String, v: String): String {
        val am = c.getSystemService(AudioManager::class.java)
        val max = am.getStreamMaxVolume(stream); val cur = am.getStreamVolume(stream)
        val step = maxOf(1, max / 7)
        val pct = v.toIntOrNull()
        val n = when {
            pct != null -> max * pct / 100
            v == "up" -> cur + step
            v == "down" -> cur - step
            v == "max" -> max
            v == "min" || v == "mute" -> 0
            else -> return "$name için artır, azalt, en yüksek, kıs veya yüzde söyle"
        }.coerceIn(0, max)
        am.setStreamVolume(stream, n, 0)
        return "$name yüzde ${if (max == 0) 0 else n * 100 / max}"
    }

    private fun ringer(c: Context, v: String): String {
        val am = c.getSystemService(AudioManager::class.java)
        val nm = c.getSystemService(NotificationManager::class.java)
        return when (v) {
            "silent", "sessiz" -> {
                if (!nm.isNotificationPolicyAccessGranted) return "Sessize almak için Rahatsız Etme erişimi gerekli. Uygulamadaki B düğmesinden ver."
                am.ringerMode = AudioManager.RINGER_MODE_SILENT; "Telefon sessize alındı"
            }
            "vibrate", "titresim" -> { am.ringerMode = AudioManager.RINGER_MODE_VIBRATE; "Titreşim moduna alındı" }
            "normal" -> { am.ringerMode = AudioManager.RINGER_MODE_NORMAL; "Zil sesi açıldı" }
            else -> "Sessiz, titreşim veya normal söyle"
        }
    }

    /** Telefonu kilitler (güç tuşuna basmak gibi). Erişilebilirlik servisi ve Android 9+ gerekir. */
    private fun lockScreen(): String {
        if (android.os.Build.VERSION.SDK_INT < 28) return "Kilitleme Android 9 ve üstünde çalışır"
        val svc = WaAccessibility.instance ?: return "Kilitlemek için Erişilebilirlik servisi kapalı. Uygulamadaki 5. düğmeden Cortex'i aç."
        // Cortex'in \"kilitliyorum\" cevabını söylemesi için kısa bekle
        Handler(Looper.getMainLooper()).postDelayed({ svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) }, 1800)
        Store.addLog("AYAR Ekran kilitlendi")
        return "Telefon kilitleniyor"
    }

    @Suppress("DEPRECATION")
    private fun tile(c: Context, setting: String, v: String): String {
        val (name, labels) = when (setting) {
            "bluetooth" -> "Bluetooth" to listOf("bluetooth")
            "wifi" -> "Wi-Fi" to listOf("wi-fi", "wifi", "internet")
            "mobile_data" -> "Mobil veri" to listOf("mobil veri", "mobile data", "internet")
            "hotspot" -> "Mobil erişim noktası" to listOf("mobil erisim noktasi", "erisim noktasi", "hotspot")
            "airplane" -> "Uçak modu" to listOf("ucak modu", "ucak", "airplane")
            "location" -> "Konum" to listOf("konum", "location")
            else -> return "Bilinmeyen ayar: $setting"
        }
        val svc = WaAccessibility.instance
            ?: return "$name için Erişilebilirlik servisi kapalı. Uygulamadaki 5. düğmeden Cortex'i aç."
        val want = if (isOn(v)) "on" else if (isOff(v)) "off" else "toggle"
        val pm = c.getSystemService(PowerManager::class.java)
        val off = !pm.isInteractive
        QsToggle.wasScreenOff = off
        QsToggle.arm(labels, want, name)
        if (off) pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "cortex:screen").acquire(10_000)
        Handler(Looper.getMainLooper()).postDelayed({ svc.openQuickSettings() }, if (off) 800 else 100)
        return "$name ${when (want) { "on" -> "açılıyor"; "off" -> "kapatılıyor"; else -> "değiştiriliyor" }}"
    }
}
