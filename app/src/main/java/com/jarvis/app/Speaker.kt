package com.jarvis.app

import android.content.Context

/** Ses kilidi (Picovoice Eagle) kaldırıldı; Cortex artık herkesin sesiyle uyanır. */
object Speaker {
    fun enrolled(c: Context) = false
    fun lockOn(c: Context) = false
    fun clear(c: Context) { }
}
