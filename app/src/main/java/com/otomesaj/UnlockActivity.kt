package com.otomesaj

import android.app.Activity
import android.app.KeyguardManager
import android.os.Bundle

class UnlockActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)

        val plan = Sender.pending
        if (plan == null) {
            finish()
            return
        }
        val km = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        if (!km.isKeyguardLocked) {
            Sender.launch(this, plan)
            finish()
            return
        }
        Store.log(this, "Kilit ekranı kaldırılıyor")
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() {
                Store.log(this@UnlockActivity, "Kilit ekranı kalktı")
                Sender.launch(this@UnlockActivity, plan)
                finish()
            }

            override fun onDismissError() {
                Store.log(this@UnlockActivity, "✖ Kilit ekranı kaldırılamadı (hata)")
                Sender.pending = null
                finish()
            }

            override fun onDismissCancelled() {
                Store.log(this@UnlockActivity, "✖ Kilit ekranı kaldırılamadı (PIN/desen açık olabilir)")
                Sender.pending = null
                finish()
            }
        })
    }
}
