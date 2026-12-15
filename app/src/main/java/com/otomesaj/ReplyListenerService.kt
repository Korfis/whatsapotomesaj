package com.otomesaj

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class ReplyListenerService : NotificationListenerService() {

    private val handler = Handler(Looper.getMainLooper())

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            handle(sbn)
        } catch (e: Exception) {
            Store.log(this, "Cevap hatası: ${e.message}")
        }
    }

    private fun handle(sbn: StatusBarNotification) {
        if (sbn.packageName != "com.whatsapp") return
        if (!Store.replyEnabled(this)) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val ex = n.extras
        val isGroup = ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)
        if (isGroup && !Store.replyGroups(this)) return

        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val body = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return
        val action = n.actions?.firstOrNull { !it.remoteInputs.isNullOrEmpty() } ?: return

        val reply = pickReply(body) ?: return
        if (body.trim() == reply.trim()) return // kendi cevabımıza cevap verme

        val now = System.currentTimeMillis()
        if (now - Store.lastReply(this, title) < Store.cooldown(this) * 60_000L) return
        Store.setLastReply(this, title, now)

        handler.postDelayed({ sendReply(action, reply, title) }, 3000)
    }

    private fun pickReply(body: String): String? {
        val low = body.lowercase()
        for (line in Store.rules(this).lines()) {
            val i = line.indexOf("=>")
            if (i <= 0) continue
            val kw = line.substring(0, i).trim().lowercase()
            val ans = line.substring(i + 2).trim()
            if (kw.isNotEmpty() && ans.isNotEmpty() && low.contains(kw)) return ans
        }
        return Store.replyDefault(this).trim().ifEmpty { null }
    }

    private fun sendReply(a: Notification.Action, reply: String, title: String) {
        val inputs = a.remoteInputs ?: return
        val intent = Intent()
        val bundle = Bundle()
        for (ri in inputs) bundle.putCharSequence(ri.resultKey, reply)
        RemoteInput.addResultsToIntent(inputs, intent, bundle)
        try {
            a.actionIntent.send(this, 0, intent)
            Store.log(this, "↩ Cevap gitti: $title")
        } catch (e: PendingIntent.CanceledException) {
            Store.log(this, "✖ Cevap gönderilemedi: $title")
        }
    }
}
