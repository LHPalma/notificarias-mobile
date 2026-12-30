package dev.lhpalma.notificarias.capture

import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import dev.lhpalma.notificarias.data.AppSettings
import dev.lhpalma.notificarias.data.HistoryStore
import dev.lhpalma.notificarias.journal.NotificationJournal
import dev.lhpalma.notificarias.journal.NotificationSnapshot
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Bound by Android for as long as notification access is granted, including after a reboot.
 *
 * Every event is recorded twice, independently: raw in the [NotificationJournal] and then
 * interpreted in the [HistoryStore]. A failure in one never costs the other.
 */
class NotificationCaptureService : NotificationListenerService() {

    // A single thread keeps posts and removals in the order they arrived.
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()
    private val store by lazy { HistoryStore.get(this) }
    private val journal by lazy { NotificationJournal.get(this) }
    private val settings by lazy { AppSettings(this) }

    override fun onListenerConnected() {
        // Catches up with whatever arrived while the service was not running.
        val active = runCatching { activeNotifications }.getOrNull().orEmpty()
        enqueue { settings.applyRetention(store, journal) }
        active.forEach(::capture)
    }

    override fun onListenerDisconnected() {
        // Some manufacturers drop the binding to save battery. Has no effect if access was revoked.
        runCatching { requestRebind(component(this)) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = capture(sbn)

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap?, reason: Int) {
        val now = System.currentTimeMillis()
        enqueue { if (isWanted(sbn)) journal.append(sbn.packageName, NotificationSnapshot.removed(sbn, reason, now), now) }
        enqueue { store.markRemoved(sbn.key, reason, now) }
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    private fun capture(sbn: StatusBarNotification) {
        val now = System.currentTimeMillis()
        enqueue { if (isWanted(sbn)) journal.append(sbn.packageName, NotificationSnapshot.posted(sbn, now), now) }
        enqueue { if (isWanted(sbn)) NotificationParser.parse(sbn)?.let { store.save(it, now) } }
    }

    private fun isWanted(sbn: StatusBarNotification) = sbn.packageName != packageName &&
        sbn.packageName !in settings.ignoredPackages && !NotificationParser.isConstantNoise(sbn)

    private fun enqueue(action: () -> Unit) {
        if (worker.isShutdown) return
        worker.execute {
            // One malformed notification must not stop the capture. Never log its content.
            runCatching(action).onFailure { Log.w(TAG, "Could not record: ${it.javaClass.simpleName}") }
        }
    }

    companion object {
        private const val TAG = "Notificarias"
        fun component(context: Context) = ComponentName(context, NotificationCaptureService::class.java)
    }
}
