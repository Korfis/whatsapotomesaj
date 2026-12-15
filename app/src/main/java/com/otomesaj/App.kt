package com.otomesaj

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                var root: Throwable = e
                while (true) { root = root.cause ?: break }
                val where = root.stackTrace.take(5).joinToString(" < ") { "${it.fileName}:${it.lineNumber}" }
                Store.log(this, "ÇÖKME: ${root.javaClass.simpleName}: ${root.message} @ $where")
            } catch (_: Throwable) {
            }
            old?.uncaughtException(t, e)
        }
    }
}
