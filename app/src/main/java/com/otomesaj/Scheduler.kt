package com.otomesaj

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object Scheduler {

    fun nextTime(p: Plan): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, p.hour)
            set(Calendar.MINUTE, p.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= System.currentTimeMillis() + 1000) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    private fun pending(c: Context, id: Long): PendingIntent {
        val i = Intent(c, AlarmReceiver::class.java).putExtra("id", id)
        return PendingIntent.getBroadcast(
            c, id.hashCode(), i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun schedule(c: Context, p: Plan, quiet: Boolean = false) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pending(c, p.id)
        if (!p.enabled) {
            am.cancel(pi)
            return
        }
        val show = PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val t = nextTime(p)
        val whenText = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(t)
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(t, show), pi)
            if (!quiet) Store.log(c, "Alarm kuruldu: ${p.name} → $whenText")
        } catch (e: SecurityException) {
            // Tam zamanlı alarm izni yok: yaklaşık saatli alarm kur
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
                if (!quiet) Store.log(c, "Alarm kuruldu (YAKLAŞIK, tam zaman izni yok): ${p.name} → $whenText")
            } catch (e2: Throwable) {
                Store.log(c, "✖ Alarm kurulamadı: $e2")
            }
        } catch (e: Throwable) {
            Store.log(c, "✖ Alarm kurulamadı: $e")
        }
    }

    fun cancel(c: Context, id: Long) {
        (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(c, id))
    }

    fun scheduleAll(c: Context) {
        Store.plans(c).forEach { schedule(c, it, quiet = true) }
    }
}
