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

    /** Month ("2026-12") whose starting balances were last confirmed. */
    var balancesConfirmedFor: String
        get() = prefs.getString("balances_month", "") ?: ""
        set(v) = prefs.edit().putString("balances_month", v).apply()

    /** Ask for starting balances on the first open of each month. */
    var monthStartPrompt: Boolean
        get() = prefs.getBoolean("month_prompt", true)
        set(v) = prefs.edit().putBoolean("month_prompt", v).apply()

    /** Card-only mode: bank messages are skipped and bank accounts hidden. */
    var cardOnly: Boolean
        get() = prefs.getBoolean("card_only", false)
        set(v) { prefs.edit().putBoolean("card_only", v).apply(); cardOnlyFlow.value = v }

    val cardOnlyFlow = kotlinx.coroutines.flow.MutableStateFlow(prefs.getBoolean("card_only", false))

    var notifyReview: Boolean
        get() = prefs.getBoolean("notify_review", true)
        set(v) = prefs.edit().putBoolean("notify_review", v).apply()
}
