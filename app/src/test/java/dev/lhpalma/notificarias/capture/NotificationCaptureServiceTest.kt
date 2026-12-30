package dev.lhpalma.notificarias.capture

import android.service.notification.NotificationListenerService
import dev.lhpalma.notificarias.builder
import dev.lhpalma.notificarias.context
import dev.lhpalma.notificarias.data.AppSettings
import dev.lhpalma.notificarias.data.HistoryStore
import dev.lhpalma.notificarias.journal.NotificationJournal
import dev.lhpalma.notificarias.posted
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NotificationCaptureServiceTest {
    private val service = Robolectric.buildService(NotificationCaptureService::class.java).create().get()
    private val store = HistoryStore.get(context)

    private val journal = NotificationJournal.get(context)

    @Before @After fun reset() {
        store.deleteAll()
        journal.deleteAll()
    }

    private fun journalOf(packageName: String) =
        journal.files().filter { it.parentFile!!.name == packageName }.flatMap { it.readLines() }.map(::JSONObject)

    private fun records() = store.others(limit = 10)

    /** The service writes on its own thread. */
    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Timed out" }
            Thread.sleep(10)
        }
    }

    @Test fun `records a post and why it was removed`() {
        val sbn = posted(builder().setContentTitle("Store").setContentText("Shipped").build())
        service.onNotificationPosted(sbn)
        service.onNotificationRemoved(sbn, null, NotificationListenerService.REASON_CLICK)
        waitUntil { records().singleOrNull()?.removalReason != null }
        assertEquals("Shipped", records().single().text)
        assertEquals(NotificationListenerService.REASON_CLICK, records().single().removalReason)
    }

    @Test fun `skips ignored apps and its own notifications`() {
        AppSettings(context).ignoredPackages = setOf("com.bank")
        val notification = builder().setContentText("x").build()
        service.onNotificationPosted(posted(notification, packageName = "com.bank"))
        service.onNotificationPosted(posted(notification, packageName = context.packageName))
        service.onNotificationPosted(posted(notification, packageName = "com.other"))
        waitUntil { records().isNotEmpty() }
        assertEquals(listOf("com.other"), records().map { it.packageName })
        assertTrue(journalOf("com.bank").isEmpty())
    }

    @Test fun `writes both events to the raw journal`() {
        val sbn = posted(builder().setContentTitle("Store").setContentText("Shipped").build())
        service.onNotificationPosted(sbn)
        service.onNotificationRemoved(sbn, null, NotificationListenerService.REASON_CLICK)
        waitUntil { journalOf("com.example").size == 2 }
        assertEquals(listOf("posted", "removed"), journalOf("com.example").map { it.getString("event") })
    }

    @Test fun `the journal keeps what the parser discards`() {
        service.onNotificationPosted(posted(builder().setContentText("5 messages").setGroup("g").setGroupSummary(true).build()))
        service.onNotificationPosted(posted(builder().build(), id = 2))
        waitUntil { journalOf("com.example").size == 2 }
        assertTrue(records().isEmpty())
    }

    @Test fun `the journal still works when the database fails`() {
        store.writableDatabase.execSQL("DROP TABLE records")
        try {
            service.onNotificationPosted(posted(builder().setContentText("x").build()))
            waitUntil { journalOf("com.example").size == 1 }
        } finally {
            store.onCreate(store.writableDatabase)
        }
    }

    @Test fun `constant noise reaches neither record`() {
        service.onNotificationPosted(posted(builder().setContentText("music").setOngoing(true).build(), packageName = "com.player"))
        service.onNotificationPosted(posted(builder().setContentText("x").build()))
        waitUntil { records().isNotEmpty() }
        assertTrue(journalOf("com.player").isEmpty())
    }

    @Test fun `events after shutdown are ignored`() {
        service.onDestroy()
        service.onNotificationPosted(posted(builder().setContentText("x").build()))
        assertTrue(records().isEmpty())
    }
}
