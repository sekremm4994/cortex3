package com.jarvis.app

import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class LogActivity : AppCompatActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        setContentView(ScrollView(this).apply {
            addView(TextView(this@LogActivity).apply {
                setPadding(40, 40, 40, 40); textSize = 13f
                text = Store.logList().joinToString("\n").ifEmpty { "Kayıt yok" }
            })
        })
    }
}
