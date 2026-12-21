package com.webseitenblockierer.app

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The "Punktekonto": every exercise rep earns one second of time on a blocked
 * site. The balance never expires.
 */
class CreditStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS = "guthaben"
        private const val KEY_BALANCE = "balanceSeconds"
        /** Only used by older versions, where the balance expired at midnight. */
        private const val KEY_DAY = "day"

        /** What it costs to take a site off the block list. */
        const val REMOVE_SITE_COST = 100
    }

    init {
        migrateFromDailyBalance()
    }

    /** Seconds available. */
    fun balance(): Int = prefs.getInt(KEY_BALANCE, 0)

    fun add(seconds: Int) {
        if (seconds <= 0) return
        save(balance() + seconds)
    }

    /** Deduct [seconds] from the balance. Returns false if there is not enough. */
    fun spend(seconds: Int): Boolean {
        val current = balance()
        if (seconds <= 0 || seconds > current) return false
        save(current - seconds)
        return true
    }

    private fun save(balance: Int) {
        prefs.edit().putInt(KEY_BALANCE, balance).apply()
    }

    /**
     * Older versions stored the day with the balance and treated a balance from
     * an earlier day as expired. Honour that expiry once (so an old balance does
     * not reappear), then drop the day for good.
     */
    private fun migrateFromDailyBalance() {
        val day = prefs.getString(KEY_DAY, null) ?: return
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val edit = prefs.edit().remove(KEY_DAY)
        if (day != today) edit.putInt(KEY_BALANCE, 0)
        edit.apply()
    }
}
