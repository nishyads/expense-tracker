package com.kharcha.app.data

import android.content.Context

/** Small settings kept on the phone. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var defaultStatementDay: Int
        get() = prefs.getInt("statement_day", 3)
        set(v) = prefs.edit().putInt("statement_day", v).apply()

    var defaultDueDay: Int
        get() = prefs.getInt("due_day", 20)
        set(v) = prefs.edit().putInt("due_day", v).apply()

    /** Newest message time already read from the inbox. */
    var lastScan: Long
        get() = prefs.getLong("last_scan", 0)
        set(v) = prefs.edit().putLong("last_scan", v).apply()

    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(v) = prefs.edit().putBoolean("onboarded", v).apply()

    var lastBackup: Long
        get() = prefs.getLong("last_backup", 0)
        set(v) = prefs.edit().putLong("last_backup", v).apply()

    var notifyReview: Boolean
        get() = prefs.getBoolean("notify_review", true)
        set(v) = prefs.edit().putBoolean("notify_review", v).apply()
}
