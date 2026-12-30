package dev.lhpalma.notificarias.data

import android.content.Context
import androidx.core.content.edit
import dev.lhpalma.notificarias.journal.NotificationJournal
import java.util.concurrent.TimeUnit

class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var ignoredPackages: Set<String>
        get() = prefs.getStringSet("ignored_packages", emptySet()).orEmpty().toSet()
        set(value) = prefs.edit { putStringSet("ignored_packages", value) }

    var retentionDays: Int
        get() = prefs.getInt("retention_days", KEEP_FOREVER)
        set(value) = prefs.edit { putInt("retention_days", value) }

    fun applyRetention(store: HistoryStore, journal: NotificationJournal, now: Long = System.currentTimeMillis()) {
        val days = retentionDays
        if (days == KEEP_FOREVER) return
        val limit = now - TimeUnit.DAYS.toMillis(days.toLong())
        store.deleteOlderThan(limit)
        journal.deleteOlderThan(limit)
    }

    companion object { const val KEEP_FOREVER = 0 }
}
