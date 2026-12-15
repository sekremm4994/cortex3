package com.jarvis.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * "Cortex" uyanma kelimesini dinler. Anahtar/hesap gerekmez: Android'in kendi konuşma tanıma servisini
 * (Google) sürekli yeniden başlatarak "cortex / korteks" kelimesini arar.
 */
class WakeEngine(private val c: Context, private val onWake: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var sr: SpeechRecognizer? = null
    @Volatile private var running = false

    private val words = listOf("cortex", "korteks", "kortex", "kortek", "cortek", "korteksi", "kurteks", "cortes")

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    fun init() {
        if (!SpeechRecognizer.isRecognitionAvailable(c))
            throw IllegalStateException("Konuşma tanıma servisi yok (Google uygulaması gerekli)")
    }

    fun start() = onMain {
        if (running) return@onMain
        running = true
        begin()
    }

    fun stop() = onMain {
        running = false
        main.removeCallbacksAndMessages(null)
        destroy()
    }

    fun release() = stop()

    private fun destroy() {
        try { sr?.cancel() } catch (_: Exception) { }
        try { sr?.destroy() } catch (_: Exception) { }
        sr = null
    }

    private fun again(delay: Long) {
        if (!running) return
        main.postDelayed({ if (running) begin() }, delay)
    }

    private fun heard(list: List<String>?): Boolean {
        if (list == null) return false
        return list.any { t -> val s = t.lowercase(); words.any { s.contains(it) } }
    }

    private fun fire() {
        if (!running) return
        running = false
        main.removeCallbacksAndMessages(null)
        destroy()
        Store.addLog("Uyandırma kelimesi duyuldu")
        onWake()
    }

    private fun begin() {
        destroy()
        val r = try { SpeechRecognizer.createSpeechRecognizer(c) } catch (e: Exception) {
            Store.addLog("Dinleme başlamadı: ${e.message}"); again(3000); return
        }
        sr = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onPartialResults(b: Bundle?) {
                if (heard(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))) fire()
            }
            override fun onResults(b: Bundle?) {
                if (heard(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))) fire() else again(150)
            }
            override fun onError(e: Int) {
                when (e) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { running = false; Store.addLog("Mikrofon izni yok") }
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> again(1500)
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> again(4000)
                    else -> again(200)
                }
            }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, p: Bundle?) {}
        })
        try {
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.packageName))
        } catch (e: Exception) {
            Store.addLog("Dinleme hatası: ${e.message}"); again(3000)
        }
    }
}
