package com.otomesaj

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.WindowManager

object Sender {
    @Volatile var pending: Plan? = null
    @Volatile var pendingAt = 0L

    fun send(c: Context, plan: Plan, done: () -> Unit = {}) {
        val app = c.applicationContext
        Store.log(app, "Gönderim başlıyor: ${plan.name}")
        if (SendAccessibilityService.instance == null) {
            Store.log(app, "✖ Erişilebilirlik servisi kapalı, gönderilemedi")
            done()
            return
        }
        wake(app)

        // Android 15+: arka plandan uygulama açabilmek için görünür bir üstte-gösterme penceresi gerekir
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val marker = View(app)
        if (Settings.canDrawOverlays(app)) {
            try {
                val lp = WindowManager.LayoutParams(
                    1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT
                )
                wm.addView(marker, lp)
            } catch (e: Exception) {
                Store.log(app, "Üstte gösterme penceresi açılamadı: ${e.message}")
            }
        } else {
            Store.log(app, "Uyarı: 'Üstte gösterme' izni kapalı, WhatsApp açılmayabilir")
        }

        val h = Handler(Looper.getMainLooper())
        h.postDelayed({
            pending = plan // UnlockActivity buradan okur
            try {
                app.startActivity(
                    Intent(app, UnlockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: Exception) {
                Store.log(app, "Kilit ekranı adımı açılamadı: ${e.message}")
                launch(app, plan)
            }
            h.postDelayed({
                try { wm.removeView(marker) } catch (_: Exception) {}
                done()
            }, 5000)
        }, 800)
    }

    @Suppress("DEPRECATION")
    private fun wake(c: Context) {
        val pm = c.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wl = pm.newWakeLock(
            PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
            "otomesaj:send"
        )
        wl.acquire(90_000)
    }

    fun launch(c: Context, plan: Plan) {
        pending = plan
        pendingAt = System.currentTimeMillis()
        val intent = if (plan.phone.isNotBlank()) {
            // Kişi: sohbet doğrudan numarayla, mesaj hazır yazılı açılır
            Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${plan.phone}?text=${Uri.encode(plan.message)}"))
        } else {
            // Grup / isimle kişi: WhatsApp'ın "Paylaş" listesi açılır, servis ismi bulup seçer
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, plan.message)
        }
        intent.setPackage("com.whatsapp")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        try {
            c.startActivity(intent)
            SendAccessibilityService.instance?.begin()
        } catch (e: Exception) {
            Store.log(c, "✖ WhatsApp açılamadı: ${e.message}")
            pending = null
        }
    }
}
