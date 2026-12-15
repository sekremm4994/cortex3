package com.jarvis.app

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

/** Cortex'in konuşma sesini seçme: ses, ton, hız + "Jarvis tarzı" hazır ayar. */
class VoiceActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var voices: List<Voice> = emptyList()
    private lateinit var spinner: Spinner
    private lateinit var pitchBar: SeekBar
    private lateinit var rateBar: SeekBar
    private lateinit var pitchTxt: TextView
    private lateinit var rateTxt: TextView

    private fun pitch() = 0.5f + pitchBar.progress / 100f
    private fun rate() = 0.5f + rateBar.progress / 100f
    private fun toProgress(v: Float) = ((v - 0.5f) * 100).toInt().coerceIn(0, 100)

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val p = getSharedPreferences("jarvis", 0)
        val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 48, 48, 48) }
        fun text(t: String) = TextView(this).apply { text = t; textSize = 15f; setPadding(0, 20, 0, 6) }.also { l.addView(it) }

        text("Cortex'in sesi\n\nListeden bir ses seç ve her birini \"Dinle\" ile dene. Jarvis gibi sakin, kalın bir erkek sesi için erkek sesi seçip \"Jarvis tarzı ayar\"a bas. " +
            "Listede erkek ses yoksa Ayarlar > Metinden konuşmaya > Google'ı seç ve Türkçe ses verisini indir.")
        text("Ses")
        spinner = Spinner(this); l.addView(spinner)
        pitchTxt = text("")
        pitchBar = SeekBar(this).apply { max = 100; progress = toProgress(p.getFloat("tts_pitch", 1f)) }; l.addView(pitchBar)
        rateTxt = text("")
        rateBar = SeekBar(this).apply { max = 100; progress = toProgress(p.getFloat("tts_rate", 1f)) }; l.addView(rateBar)

        val upd = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(b: SeekBar?, v: Int, u: Boolean) { labels() }
            override fun onStartTrackingTouch(b: SeekBar?) {}
            override fun onStopTrackingTouch(b: SeekBar?) {}
        }
        pitchBar.setOnSeekBarChangeListener(upd); rateBar.setOnSeekBarChangeListener(upd); labels()

        fun btn(t: String, a: () -> Unit) = Button(this).apply { text = t; setOnClickListener { a() } }.also { l.addView(it) }
        btn("Jarvis tarzı ayar (kalın ton, sakin hız)") { pitchBar.progress = toProgress(0.80f); rateBar.progress = toProgress(0.92f); speak() }
        btn("Dinle") { speak() }
        btn("Varsayılana dön") { pitchBar.progress = toProgress(1f); rateBar.progress = toProgress(1f) }
        btn("Kaydet") {
            p.edit().putFloat("tts_pitch", pitch()).putFloat("tts_rate", rate())
                .putString("tts_voice", voices.getOrNull(spinner.selectedItemPosition)?.name).apply()
            Toast.makeText(this, "Kaydedildi. Cortex bir sonraki konuşmada bu sesi kullanır.", Toast.LENGTH_LONG).show()
        }
        setContentView(ScrollView(this).apply { addView(l) })
        tts = TextToSpeech(this, this)
    }

    private fun labels() {
        pitchTxt.text = "Ton (düşük = kalın): %.2f".format(pitch())
        rateTxt.text = "Hız (düşük = yavaş): %.2f".format(rate())
    }

    override fun onInit(status: Int) {
        val t = tts ?: return
        if (status != TextToSpeech.SUCCESS) { Toast.makeText(this, "Konuşma motoru başlamadı", Toast.LENGTH_LONG).show(); return }
        t.language = Locale("tr", "TR")
        voices = (t.voices ?: emptySet<Voice>()).filter { it.locale.language == "tr" }.sortedBy { it.name }
        val saved = getSharedPreferences("jarvis", 0).getString("tts_voice", null)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            if (voices.isEmpty()) listOf("(Türkçe ses bulunamadı, varsayılan kullanılır)")
            else voices.mapIndexed { i, v -> "Ses ${i + 1}  (${v.name})" + if (v.isNetworkConnectionRequired) "  • internet gerekir" else "" })
        voices.indexOfFirst { it.name == saved }.takeIf { it >= 0 }?.let { spinner.setSelection(it) }
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(a: AdapterView<*>?, v: View?, pos: Int, id: Long) {}
            override fun onNothingSelected(a: AdapterView<*>?) {}
        }
    }

    private fun speak() {
        val t = tts ?: return
        voices.getOrNull(spinner.selectedItemPosition)?.let { t.voice = it }
        t.setPitch(pitch()); t.setSpeechRate(rate())
        t.speak("Günaydın efendim. Sistemler hazır. Sizinleyim.", TextToSpeech.QUEUE_FLUSH, null, "demo")
    }

    override fun onDestroy() { tts?.stop(); tts?.shutdown(); super.onDestroy() }
}
