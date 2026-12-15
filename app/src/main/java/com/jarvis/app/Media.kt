package com.jarvis.app

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore

/** Netflix / Spotify / YouTube / YouTube Music vb. uygulamalarda içerik arar-açar. */
object Media {
    private fun view(c: Context, url: String, pkg: String?): Boolean {
        val base = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (pkg != null) {
            try { c.startActivity(Intent(base).setPackage(pkg)); return true } catch (_: Exception) { }
        }
        return try { c.startActivity(base); true } catch (_: Exception) { false }
    }

    /** Müzik uygulamalarında arayıp doğrudan çalmayı dener. */
    private fun playFromSearch(c: Context, pkg: String, query: String): Boolean = try {
        c.startActivity(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(pkg)
            .putExtra(SearchManager.QUERY, query)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Exception) { false }

    fun play(c: Context, app: String, query: String): String {
        val q = Uri.encode(query)
        val a = norm(app)
        val ok: Boolean
        val label: String
        when {
            a.contains("music") || a.contains("muzik") -> {
                label = "YouTube Müzik"
                ok = playFromSearch(c, "com.google.android.apps.youtube.music", query) ||
                    view(c, "https://music.youtube.com/search?q=$q", "com.google.android.apps.youtube.music")
            }
            a.contains("spotify") -> {
                label = "Spotify"
                ok = playFromSearch(c, "com.spotify.music", query) ||
                    view(c, "https://open.spotify.com/search/$q", "com.spotify.music")
            }
            a.contains("netflix") -> {
                label = "Netflix"; ok = view(c, "https://www.netflix.com/search?q=$q", "com.netflix.mediaclient")
            }
            a.contains("disney") -> {
                label = "Disney Plus"; ok = view(c, "https://www.disneyplus.com/search?q=$q", "com.disney.disneyplus")
            }
            a.contains("prime") || a.contains("amazon") -> {
                label = "Prime Video"; ok = view(c, "https://www.primevideo.com/search/?phrase=$q", "com.amazon.avod.thirdpartyclient")
            }
            else -> {
                label = "YouTube"; ok = view(c, "https://www.youtube.com/results?search_query=$q", "com.google.android.youtube")
            }
        }
        Store.addLog("MEDYA $label: $query")
        return if (ok) "$label'da $query açılıyor" else "$label açılamadı"
    }
}
