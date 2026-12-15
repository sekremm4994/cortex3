package com.jarvis.app

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Cortex'in hazırladığı WhatsApp mesajında yalnızca "Gönder" düğmesine basar (20 sn pencere). */
object WaSend {
    @Volatile private var until = 0L
    fun arm() { until = System.currentTimeMillis() + 20_000 }
    fun armed() = System.currentTimeMillis() < until
    fun disarm() { until = 0 }
}

/** Hızlı ayarlar panelinde (Bluetooth, Wi-Fi, mobil veri...) tek bir düğmeye basmak için kısa süreli görev. */
object QsToggle {
    @Volatile var labels: List<String> = emptyList()
    @Volatile var want = "toggle"      // on | off | toggle
    @Volatile var title = ""
    @Volatile var wasScreenOff = false
    @Volatile private var until = 0L
    fun arm(l: List<String>, w: String, t: String) { labels = l; want = w; title = t; until = System.currentTimeMillis() + 9_000 }
    fun armed() = System.currentTimeMillis() < until
    fun disarm() { until = 0 }
}

class WaAccessibility : AccessibilityService() {
    companion object { @Volatile var instance: WaAccessibility? = null }
    private val main = Handler(Looper.getMainLooper())
    private var lastTry = 0L

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: android.content.Intent?): Boolean { instance = null; return super.onUnbind(intent) }

    fun openQuickSettings() { performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS) }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        val pkg = e?.packageName?.toString() ?: return
        if (QsToggle.armed()) {
            if (pkg.contains("systemui")) {
                val now = System.currentTimeMillis()
                if (now - lastTry > 350) { lastTry = now; tryTile() }
            }
            return
        }
        if (!WaSend.armed() || !pkg.startsWith("com.whatsapp")) return
        val root = rootInActiveWindow ?: return
        var n: AccessibilityNodeInfo? = findSend(root)
        while (n != null && !n.isClickable) n = n.parent
        if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            WaSend.disarm(); Store.addLog("WhatsApp mesajı gönderildi")
        }
    }

    // ---------- WhatsApp ----------
    private fun findSend(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        for (id in listOf("com.whatsapp:id/send", "com.whatsapp.w4b:id/send"))
            root.findAccessibilityNodeInfosByViewId(id)?.firstOrNull()?.let { return it }
        for (d in listOf("Gönder", "Send"))
            root.findAccessibilityNodeInfosByText(d)?.firstOrNull { it.contentDescription?.toString() == d }?.let { return it }
        return null
    }

    // ---------- Hızlı ayarlar düğmeleri ----------
    private fun textOf(n: AccessibilityNodeInfo): String =
        norm("${n.text ?: ""} ${n.contentDescription ?: ""} ${if (android.os.Build.VERSION.SDK_INT >= 30) n.stateDescription ?: "" else ""}")

    private fun collect(n: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>, depth: Int = 0) {
        if (n == null || depth > 25) return
        out.add(n)
        for (i in 0 until n.childCount) collect(n.getChild(i), out, depth + 1)
    }

    private fun clickableAncestor(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var p: AccessibilityNodeInfo? = n
        var d = 0
        while (p != null && !p.isClickable && d++ < 6) p = p.parent
        return if (p != null && p.isClickable) p else null
    }

    private fun stateOf(tile: AccessibilityNodeInfo, label: AccessibilityNodeInfo): Boolean? {
        val t = textOf(tile) + " " + textOf(label)
        if (t.contains("kapali") || Regex("\\boff\\b").containsMatchIn(t)) return false
        if (t.contains("acik") || Regex("\\bon\\b").containsMatchIn(t)) return true
        if (tile.isCheckable || tile.isChecked) return tile.isChecked
        return null
    }

    private fun tryTile() {
        val root = rootInActiveWindow ?: return
        val all = mutableListOf<AccessibilityNodeInfo>(); collect(root, all)
        for (lab in QsToggle.labels) {
            val node = all.firstOrNull { textOf(it).contains(lab) && clickableAncestor(it) != null } ?: continue
            val tile = clickableAncestor(node)!!
            val cur = stateOf(tile, node)
            val want = QsToggle.want
            val skip = (want == "on" && cur == true) || (want == "off" && cur == false)
            if (!skip) tile.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Store.addLog("AYAR ${QsToggle.title}: " + if (skip) "zaten ${if (cur == true) "açık" else "kapalı"}" else "düğmeye basıldı ($want)")
            QsToggle.disarm()
            main.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 500)
            if (QsToggle.wasScreenOff) main.postDelayed({ performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) }, 1200)
            return
        }
    }

    override fun onInterrupt() {}
}
