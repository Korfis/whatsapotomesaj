package com.otomesaj

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Plan(
    val id: Long,
    val name: String,
    val phone: String,
    val message: String,
    val hour: Int,
    val minute: Int,
    val enabled: Boolean
)

object Store {
    private fun p(c: Context) = c.getSharedPreferences("otomesaj", Context.MODE_PRIVATE)

    fun plans(c: Context): MutableList<Plan> {
        val out = mutableListOf<Plan>()
        try {
            val arr = JSONArray(p(c).getString("plans", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    Plan(
                        o.getLong("id"), o.optString("name"), o.optString("phone"),
                        o.optString("message"), o.optInt("hour", 9), o.optInt("minute", 0),
                        o.optBoolean("enabled", true)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun savePlans(c: Context, list: List<Plan>) {
        val arr = JSONArray()
        for (j in list) {
            arr.put(
                JSONObject().put("id", j.id).put("name", j.name).put("phone", j.phone)
                    .put("message", j.message).put("hour", j.hour).put("minute", j.minute)
                    .put("enabled", j.enabled)
            )
        }
        p(c).edit().putString("plans", arr.toString()).apply()
    }

    fun upsert(c: Context, plan: Plan) {
        val l = plans(c)
        val i = l.indexOfFirst { it.id == plan.id }
        if (i >= 0) l[i] = plan else l.add(plan)
        savePlans(c, l)
    }

    fun remove(c: Context, id: Long) = savePlans(c, plans(c).filter { it.id != id })

    // Otomatik cevap ayarları
    fun replyEnabled(c: Context) = p(c).getBoolean("re", false)
    fun setReplyEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("re", v).apply()
    fun replyDefault(c: Context) = p(c).getString("rd", "") ?: ""
    fun setReplyDefault(c: Context, v: String) = p(c).edit().putString("rd", v).apply()
    fun rules(c: Context) = p(c).getString("rr", "") ?: ""
    fun setRules(c: Context, v: String) = p(c).edit().putString("rr", v).apply()
    fun replyGroups(c: Context) = p(c).getBoolean("rg", false)
    fun setReplyGroups(c: Context, v: Boolean) = p(c).edit().putBoolean("rg", v).apply()
    fun cooldown(c: Context) = p(c).getInt("cd", 60)
    fun setCooldown(c: Context, v: Int) = p(c).edit().putInt("cd", v).apply()
    fun lastReply(c: Context, key: String) = p(c).getLong("last_$key", 0L)
    fun setLastReply(c: Context, key: String, t: Long) = p(c).edit().putLong("last_$key", t).apply()

    // Kayıt (log)
    fun log(c: Context, s: String) {
        val t = SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault()).format(Date())
        val old = p(c).getString("log", "") ?: ""
        val lines = (old.split("\n").filter { it.isNotBlank() } + "$t  $s").takeLast(60)
        p(c).edit().putString("log", lines.joinToString("\n")).commit()
    }

    fun getLog(c: Context) = p(c).getString("log", "") ?: ""
    fun clearLog(c: Context) = p(c).edit().putString("log", "").apply()
}
