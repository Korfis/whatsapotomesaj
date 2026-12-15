package com.otomesaj

import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.*

class MainActivity : Activity() {

    private var replyBox: EditText? = null
    private var rulesBox: EditText? = null
    private var cooldownBox: EditText? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try { Scheduler.scheduleAll(this) } catch (e: Throwable) { Store.log(this, "Alarm hatası: $e") }
    }

    override fun onResume() {
        super.onResume()
        try { Scheduler.scheduleAll(this) } catch (e: Throwable) { Store.log(this, "Alarm hatası: $e") }
        build()
    }

    override fun onPause() {
        super.onPause()
        saveReply()
    }

    // ---------- yardımcılar ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(s: String, size: Float = 16f, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(6), 0, dp(6))
    }

    private fun btn(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 16f
        setAllCaps(false)
        setOnClickListener { onClick() }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun open(i: Intent) {
        try { startActivity(i) } catch (e: Exception) { toast("Ayar ekranı açılamadı") }
    }

    private fun a11yOn(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.contains("$packageName/") && s.contains("SendAccessibilityService")
    }

    private fun listenerOn(): Boolean =
        (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "").contains(packageName)

    private fun exactOk(): Boolean =
        (getSystemService(ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()

    private fun batteryOk(): Boolean =
        (getSystemService(POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)

    private fun perm(root: LinearLayout, label: String, ok: Boolean, i: Intent) {
        root.addView(tv((if (ok) "✔ " else "✖ ") + label, 16f))
        if (!ok) root.addView(btn("Ayarı aç") { open(i) })
    }

    // ---------- ekran ----------
    private fun build() {
        saveReply()
        val sv = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(40))
        }
        sv.addView(root)
        setContentView(sv)

        root.addView(tv("OtoMesaj", 28f, true))

        // 1) Kurulum
        root.addView(tv("1) Kurulum – hepsi ✔ olmalı", 20f, true))
        perm(root, "Erişilebilirlik servisi (mesajı göndermek için)", a11yOn(),
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        perm(root, "Bildirim erişimi (otomatik cevap için)", listenerOn(),
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        perm(root, "Diğer uygulamaların üstünde gösterme (WhatsApp'ı arka plandan açmak için)",
            Settings.canDrawOverlays(this),
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        perm(root, "Tam zamanlı alarm izni (mesajı tam saatinde göndermek için)", exactOk(),
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        perm(root, "Pil optimizasyonu kapalı (uygulama öldürülmesin)", batteryOk(),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        root.addView(tv("İzin verirken 'Kısıtlı ayar' uyarısı çıkarsa: aşağıdaki düğmeyle Uygulama bilgisi'ni aç, sağ üstteki ⋮ menüsünden 'Kısıtlı ayarlara izin ver'i seç, sonra izni tekrar dene.", 14f))
        root.addView(btn("Uygulama bilgisi") {
            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })

        // 2) Zamanlanmış mesajlar
        root.addView(tv("2) Her gün gönderilecek mesajlar", 20f, true))
        val plans = Store.plans(this)
        if (plans.isEmpty()) root.addView(tv("Henüz mesaj yok."))
        plans.forEach {
            try { root.addView(planRow(it)) } catch (e: Throwable) { Store.log(this, "Liste hatası: $e") }
        }
        root.addView(btn("+ Yeni mesaj ekle") { editPlan(null) })

        // 3) Otomatik cevap
        root.addView(tv("3) Otomatik cevap", 20f, true))
        root.addView(Switch(this).apply {
            text = "Otomatik cevap açık"
            textSize = 18f
            isChecked = Store.replyEnabled(this@MainActivity)
            setOnCheckedChangeListener { _, on -> Store.setReplyEnabled(this@MainActivity, on) }
        })
        val rb = EditText(this).apply {
            hint = "Varsayılan cevap (örn: Şu an müsait değilim, sonra dönerim)"
            setText(Store.replyDefault(this@MainActivity))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
        }
        replyBox = rb
        root.addView(rb)
        root.addView(tv("Anahtar kelimeye özel cevaplar (her satıra bir tane: kelime => cevap):", 14f))
        val ru = EditText(this).apply {
            hint = "saat kaç => Akşam 6'da görüşürüz"
            setText(Store.rules(this@MainActivity))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
        }
        rulesBox = ru
        root.addView(ru)
        root.addView(tv("Aynı kişiye tekrar cevap vermeden önce beklenecek süre (dakika):", 14f))
        val cd = EditText(this).apply {
            setText(Store.cooldown(this@MainActivity).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        cooldownBox = cd
        root.addView(cd)
        root.addView(Switch(this).apply {
            text = "Gruplara da cevap ver (önerilmez)"
            textSize = 16f
            isChecked = Store.replyGroups(this@MainActivity)
            setOnCheckedChangeListener { _, on -> Store.setReplyGroups(this@MainActivity, on) }
        })
        root.addView(btn("Cevap ayarlarını kaydet") { saveReply(); toast("Kaydedildi") })

        // 4) Kayıt
        root.addView(tv("4) Kayıt (ne oldu?)", 20f, true))
        val logText = Store.getLog(this).lines().filter { it.isNotBlank() }.reversed().joinToString("\n")
        root.addView(TextView(this).apply {
            text = if (logText.isBlank()) "Boş" else logText
            textSize = 12f
            setTextIsSelectable(true)
        })
        root.addView(btn("Kaydı kopyala") {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("log", Store.getLog(this)))
            toast("Kopyalandı")
        })
        root.addView(btn("Kaydı temizle") { Store.clearLog(this); build() })
    }

    private fun saveReply() {
        val r = replyBox ?: return
        Store.setReplyDefault(this, r.text.toString())
        Store.setRules(this, rulesBox?.text?.toString() ?: "")
        Store.setCooldown(this, cooldownBox?.text?.toString()?.toIntOrNull() ?: 60)
    }

    private fun planRow(p: Plan): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setBackgroundColor(0x14000000)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(8), 0, dp(8)) }
        }
        box.addView(Switch(this).apply {
            text = "%02d:%02d  %s".format(p.hour, p.minute, p.name)
            textSize = 18f
            isChecked = p.enabled
            setOnCheckedChangeListener { _, on ->
                val u = p.copy(enabled = on)
                Store.upsert(this@MainActivity, u)
                Scheduler.schedule(this@MainActivity, u)
            }
        })
        box.addView(tv(p.message, 15f))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val lp = { LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        row.addView(btn("Düzenle") { editPlan(p) }, lp())
        row.addView(btn("Şimdi dene") {
            toast("Gönderim başlıyor, ekrana dokunma")
            try { Sender.send(this, p) } catch (e: Throwable) { Store.log(this, "✖ Gönderim hatası: $e") }
        }, lp())
        row.addView(btn("Sil") {
            AlertDialog.Builder(this)
                .setTitle("Silinsin mi?")
                .setMessage(p.name)
                .setPositiveButton("Sil") { _, _ ->
                    Scheduler.cancel(this, p.id)
                    Store.remove(this, p.id)
                    build()
                }
                .setNegativeButton("Vazgeç", null)
                .show()
        }, lp())
        box.addView(row)
        return box
    }

    private fun editPlan(old: Plan?) {
        val lay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val name = EditText(this).apply {
            hint = "Grup veya kişi adı (WhatsApp'ta göründüğü gibi)"
            setText(old?.name ?: "")
        }
        val phone = EditText(this).apply {
            hint = "Sadece kişiyse numara, örn 905551234567 (grupta boş bırak)"
            inputType = InputType.TYPE_CLASS_PHONE
            setText(old?.phone ?: "")
        }
        val msg = EditText(this).apply {
            hint = "Gönderilecek mesaj"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            setText(old?.message ?: "")
        }
        val tp = TimePicker(this).apply {
            setIs24HourView(true)
            hour = old?.hour ?: 9
            minute = old?.minute ?: 0
        }
        lay.addView(name); lay.addView(phone); lay.addView(msg); lay.addView(tp)

        AlertDialog.Builder(this)
            .setTitle(if (old == null) "Yeni mesaj" else "Mesajı düzenle")
            .setView(ScrollView(this).apply { addView(lay) })
            .setPositiveButton("Kaydet") { _, _ ->
                val digits = phone.text.toString().filter { it.isDigit() }
                var n = name.text.toString().trim()
                val m = msg.text.toString().trim()
                if (n.isEmpty()) n = digits
                if (n.isEmpty() || m.isEmpty()) {
                    toast("İsim ve mesaj boş olamaz")
                    return@setPositiveButton
                }
                try {
                    val plan = Plan(old?.id ?: System.currentTimeMillis(), n, digits, m, tp.hour, tp.minute, old?.enabled ?: true)
                    Store.upsert(this, plan)
                    Store.log(this, "Kaydedildi: ${plan.name} %02d:%02d".format(plan.hour, plan.minute))
                    Scheduler.schedule(this, plan)
                } catch (e: Throwable) {
                    Store.log(this, "✖ Kaydetme hatası: $e")
                    toast("Hata: ${e.message}")
                }
                build()
            }
            .setNegativeButton("İptal", null)
            .show()
    }
}
