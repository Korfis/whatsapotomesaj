package com.otomesaj

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getLongExtra("id", -1L)
        val plan = Store.plans(c).firstOrNull { it.id == id } ?: return
        Scheduler.schedule(c, plan) // yarının alarmını kur
        if (!plan.enabled) return
        val pr = goAsync()
        Sender.send(c, plan) { pr.finish() }
    }
}
