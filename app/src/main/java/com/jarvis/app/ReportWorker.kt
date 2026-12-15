package com.jarvis.app

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

class ReportWorker(val c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result {
        var data = Phone.reportData(c)
        try { data += "\nOkunmamış mailler:\n" + Mailer.unread(c) } catch (_: Exception) { }
        val text = GeminiClient.summarize(c, "Bugünün günlük raporunu hazırla: önemli cevapsız aramalar, mesajlar, mailler, yarının takvimi ve hatırlatıcılar.", data)
        postNote(c, "report", "Günlük rapor", 2, "Günlük rapor", text)
        Store.addLog("Günlük rapor hazırlandı"); return Result.success()
    }
}
