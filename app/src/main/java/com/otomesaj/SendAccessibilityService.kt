package com.otomesaj

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class SendAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: SendAccessibilityService? = null
    }

    private val handler = Handler(Looper.getMainLooper())
    private var sendClicks = 0
    private var noSendTicks = 0
    private var scrolls = 0
    private var picks = 0
    private var lastPickAt = 0L
    private var lastSendAt = 0L
    private var searchIconClicks = 0
    private var searchTyped = false
    private var seenWa = false
    private var lastWaDump = ""
    private var searchTypedAt = 0L
    private var searchDumpLogged = false
    private var pickDumpLogged = false

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun begin() {
        sendClicks = 0; noSendTicks = 0; scrolls = 0; picks = 0
        lastPickAt = 0L; lastSendAt = 0L; searchIconClicks = 0; searchTyped = false
        seenWa = false; lastWaDump = ""
        searchTypedAt = 0L; searchDumpLogged = false; pickDumpLogged = false
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ tick() }, 2500)
    }

    private fun next() {
        handler.postDelayed({ tick() }, 800)
    }

    private fun tick() {
        val plan = Sender.pending ?: return
        val now = System.currentTimeMillis()
        if (now - Sender.pendingAt > 75_000) {
            finish(false, "zaman aşımı")
            return
        }
        val root = rootInActiveWindow
        if (root == null || root.packageName?.toString() != "com.whatsapp") {
            next(); return
        }
        if (!seenWa) Store.log(this, "WhatsApp ekranı görüldü")
        seenWa = true
        lastWaDump = dump(root)

        val send = findSend(root)
        if (send != null) {
            noSendTicks = 0
            if (now - lastSendAt > 1500) {
                if (clickNode(send) || tap(send)) {
                    sendClicks++
                    lastSendAt = now
                }
            }
            if (sendClicks > 4) {
                finish(false, "Gönder düğmesi tekrar tekrar göründü")
                return
            }
            next(); return
        }

        if (sendClicks > 0) {
            noSendTicks++
            if (noSendTicks >= 3) {
                finish(true, "gönderildi")
                return
            }
            next(); return
        }

        if (picks > 0 && !pickDumpLogged && now - lastPickAt > 6000) {
            pickDumpLogged = true
            Store.log(this, "Alıcı seçildi ama Gönder düğmesi bulunamadı. Ekran: $lastWaDump")
        }
        if (plan.phone.isBlank()) pickRecipient(root, plan.name)
        next()
    }

    private fun finish(ok: Boolean, msg: String) {
        val plan = Sender.pending
        Store.log(this, (if (ok) "✔ " else "✖ ") + "${plan?.name}: $msg")
        if (!ok) Store.log(this,
            if (seenWa) "WhatsApp son ekran: $lastWaDump"
            else "WhatsApp hiç öne gelmedi (açılamadı ya da servis göremedi)")
        Sender.pending = null
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 1500)
    }

    private fun norm(s: String?): String =
        s?.lowercase(java.util.Locale.forLanguageTag("tr"))?.filter { it.isLetterOrDigit() } ?: ""

    private fun label(n: AccessibilityNodeInfo): String =
        norm(n.text?.toString()).ifEmpty { norm(n.contentDescription?.toString()) }

    private fun isEdit(n: AccessibilityNodeInfo) = n.className?.toString()?.contains("EditText") == true

    private fun tap(n: AccessibilityNodeInfo): Boolean {
        val r = Rect()
        n.getBoundsInScreen(r)
        if (r.isEmpty) return false
        val path = Path().apply { moveTo(r.exactCenterX(), r.exactCenterY()) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 80))
            .build()
        return dispatchGesture(g, null, null)
    }

    private fun pickRecipient(root: AccessibilityNodeInfo, name: String) {
        if (picks >= 2) return
        val now = System.currentTimeMillis()
        if (now - lastPickAt < 3500) return
        val t = norm(name)
        if (t.isEmpty()) return

        // 1) emoji/boşluk fark etmeksizin tam eşleşme
        var hit = findAll(root) { !isEdit(it) && label(it) == t }.firstOrNull()
        // 2) arama yapıldıysa liste süzülmüştür: ismi içeren satırı kabul et
        if (hit == null && searchTyped) {
            hit = findAll(root) { n -> !isEdit(n) && label(n).let { it.isNotEmpty() && it.contains(t) } }.firstOrNull()
        }
        if (hit != null) {
            val ok = clickNode(hit) || tap(hit)
            Store.log(this, "Alıcı seçildi: ${hit.text ?: hit.contentDescription} (tıklama=$ok)")
            if (ok) {
                picks++
                lastPickAt = now
            }
            return
        }

        // Bulunamadı: önce listeyi kaydır
        if (scrolls < 8) {
            val sc = find(root) { it.isScrollable }
            sc?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            scrolls++
            return
        }

        // Hâlâ yok: arama kutusunu kullan
        val field = find(root) { isEdit(it) }
        if (field != null) {
            if (!searchTyped) {
                val args = Bundle()
                args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, name.trim())
                field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                searchTyped = true
                searchTypedAt = now
            } else if (!searchDumpLogged && now - searchTypedAt > 5000) {
                searchDumpLogged = true
                Store.log(this, "Aramada '${name.trim()}' satırı bulunamadı. Ekran: $lastWaDump")
            }
            return
        }
        if (searchIconClicks < 3) {
            val icon = find(root) {
                val d = it.contentDescription?.toString()?.trim()?.lowercase()
                d == "search" || d == "ara"
            }
            if (icon != null) clickNode(icon)
            searchIconClicks++
        }
    }

    private fun findSend(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        for (id in listOf("com.whatsapp:id/send", "com.whatsapp:id/next_btn")) {
            val l = root.findAccessibilityNodeInfosByViewId(id) ?: emptyList()
            val hit = l.firstOrNull { it.isVisibleToUser }
            if (hit != null) return hit
        }
        return find(root) {
            val d = it.contentDescription?.toString()?.trim()?.lowercase()
            it.isVisibleToUser && (d == "send" || d == "gönder")
        }
    }

    private fun clickNode(n: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = n
        while (cur != null) {
            if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            cur = cur.parent
        }
        return false
    }

    private fun find(n: AccessibilityNodeInfo?, p: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (n == null) return null
        if (p(n)) return n
        for (i in 0 until n.childCount) {
            val r = find(n.getChild(i), p)
            if (r != null) return r
        }
        return null
    }

    private fun findAll(n: AccessibilityNodeInfo?, p: (AccessibilityNodeInfo) -> Boolean): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        fun walk(x: AccessibilityNodeInfo?) {
            if (x == null) return
            if (p(x)) out.add(x)
            for (i in 0 until x.childCount) walk(x.getChild(i))
        }
        walk(n)
        return out
    }

    private fun dump(root: AccessibilityNodeInfo): String {
        val sb = StringBuilder("EKRAN: ")
        var count = 0
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null || count > 50) return
            val id = n.viewIdResourceName?.substringAfter(":id/") ?: ""
            val t = n.text?.toString()?.take(25) ?: ""
            val d = n.contentDescription?.toString()?.take(25) ?: ""
            if (id.isNotEmpty() || t.isNotEmpty() || d.isNotEmpty()) {
                sb.append("[$id|$t|$d] ")
                count++
            }
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(root)
        return sb.toString()
    }
}
