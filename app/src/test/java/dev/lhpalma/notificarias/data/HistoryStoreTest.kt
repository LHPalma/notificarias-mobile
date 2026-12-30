package dev.lhpalma.notificarias.data

import android.service.notification.NotificationListenerService
import dev.lhpalma.notificarias.context
import dev.lhpalma.notificarias.conversation
import dev.lhpalma.notificarias.item
import dev.lhpalma.notificarias.journal.NotificationJournal
import dev.lhpalma.notificarias.plain
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HistoryStoreTest {
    private val store = HistoryStore(context, null)
    private val ana = ThreadKey("com.instagram.android", "shortcut:ana")

    @After fun close() = store.close()

    private fun messages(key: ThreadKey = ana) = store.messages(key, 100)
    private fun reasons() = messages().associate { it.text to it.removalReason }

    @Test fun `reposting a conversation does not duplicate messages`() {
        store.save(conversation(item("a", 10)))
        store.save(conversation(item("a", 10), item("b", 20)))
        assertEquals(listOf("b", "a"), messages().map { it.text })
    }

    @Test fun `a message missing from a repost is kept and marked as vanished`() {
        store.save(conversation(item("a", 10), item("secret", 20)))
        store.save(conversation(item("a", 10), item("c", 30)), now = 99)
        assertEquals(mapOf("a" to null, "secret" to RemovalReason.VANISHED, "c" to null), reasons())
        assertEquals(99L, messages().single { it.text == "secret" }.removedAt)
    }

    @Test fun `messages trimmed from the top are not marked`() {
        store.save(conversation(item("a", 10), item("b", 20)))
        store.save(conversation(item("b", 20), item("c", 30)))
        assertTrue(messages().all { it.removalReason == null })
    }

    @Test fun `a deletion notice marks the original and is not stored`() {
        store.save(conversation(item("secret", 20)))
        repeat(2) { store.save(conversation(item("🚫 Mensagem apagada", 20))) }
        assertEquals(mapOf("secret" to RemovalReason.DELETED), reasons())
    }

    @Test fun `a deletion notice without the original is stored as it came`() {
        store.save(conversation(item("Mensagem apagada", 20)))
        assertEquals(mapOf("Mensagem apagada" to null), reasons())
    }

    @Test fun `an edited message keeps both versions`() {
        store.save(conversation(item("helo", 20)))
        store.save(conversation(item("hello", 20)))
        assertEquals(mapOf("helo" to RemovalReason.EDITED, "hello" to null), reasons())
    }

    @Test fun `removal keeps the text and does not overwrite an earlier reason`() {
        store.save(conversation(item("a", 10), item("b", 20)))
        store.save(conversation(item("a", 10), item("c", 30)))
        store.markRemoved("chat", NotificationListenerService.REASON_APP_CANCEL)
        assertEquals(
            mapOf("a" to NotificationListenerService.REASON_APP_CANCEL, "b" to RemovalReason.VANISHED, "c" to NotificationListenerService.REASON_APP_CANCEL),
            reasons(),
        )
    }

    @Test fun `plain notifications repeat only when something changed or after removal`() {
        store.save(plain("ordered", 10))
        store.save(plain("ordered", 20))
        assertEquals(1, store.others(limit = 10).size)
        store.save(plain("shipped", 30))
        assertEquals(listOf(null, RemovalReason.REPLACED), store.others(limit = 10).map { it.removalReason })
        store.markRemoved("plain", NotificationListenerService.REASON_CANCEL)
        store.save(plain("shipped", 40))
        assertEquals(3, store.others(limit = 10).size)
    }

    @Test fun `conversations show the last message, the current name and what is missing`() {
        store.save(conversation(item("a", 10), item("b", 20), title = "Old name"))
        store.save(conversation(item("a", 10), item("c", 30), title = "Ana"))
        store.save(conversation(item("yo", 25, "Bia"), key = "k2", thread = "shortcut:bia", title = "Bia"))
        val list = store.conversations()
        assertEquals(listOf("Ana", "Bia"), list.map { it.title })
        assertEquals(listOf("c", "yo"), list.map { it.last.text })
        assertEquals(listOf(1, 0), list.map { it.missingCount })
    }

    @Test fun `the same thread id in another app is another conversation`() {
        store.save(conversation(item("a", 10)))
        store.save(conversation(item("b", 20), key = "k2", packageName = "com.other"))
        assertEquals(2, store.conversations().size)
        assertEquals(1, store.conversations(packageName = "com.other").size)
        assertEquals(listOf("a"), messages().map { it.text })
    }

    @Test fun `messages and other notifications do not mix`() {
        store.save(conversation(item("a", 10)))
        store.save(plain("shipped", 20))
        assertEquals(1, store.conversations().size)
        assertEquals(listOf("shipped"), store.others(limit = 10).map { it.text })
        assertEquals(listOf(AppCount("com.store", 1), AppCount("com.instagram.android", 1)), store.apps())
    }

    @Test fun `search finds old messages and still shows the latest one`() {
        store.save(conversation(item("birthday party", 10), item("ok", 20)))
        assertEquals("ok", store.conversations("BIRTHDAY").single().last.text)
        assertTrue(store.conversations("nothing").isEmpty())
        assertTrue(store.conversations("birthday", "com.other").isEmpty())
    }

    @Test fun `search treats wildcards as text`() {
        store.save(plain("50% off", 10))
        assertEquals(1, store.others("50%", limit = 10).size)
        assertEquals(0, store.others("5_%", limit = 10).size)
    }

    @Test fun `deletes one record, one conversation or everything`() {
        store.save(conversation(item("a", 10), item("b", 20)))
        store.save(plain("shipped", 30))
        store.delete(messages().last().id)
        assertEquals(listOf("b"), messages().map { it.text })
        store.delete(ana)
        assertTrue(store.conversations().isEmpty())
        assertEquals(1, store.others(limit = 10).size)
        store.deleteAll()
        assertTrue(store.apps().isEmpty())
    }

    @Test fun `retention deletes only what is older than the limit`() {
        val day = TimeUnit.DAYS.toMillis(1)
        val settings = AppSettings(context)
        val journal = NotificationJournal.get(context)
        store.save(plain("old", day, key = "1"))
        store.save(plain("new", 95 * day, key = "2"))
        settings.applyRetention(store, journal, now = 100 * day)
        assertEquals(2, store.others(limit = 10).size)
        settings.retentionDays = 30
        settings.applyRetention(store, journal, now = 100 * day)
        assertEquals(listOf("new"), store.others(limit = 10).map { it.text })
    }

    @Test fun `version changes only when the history does`() {
        store.save(plain("a", 10))
        val before = store.version.value
        store.save(plain("a", 20))
        store.markRemoved("unknown", 1)
        assertEquals(before, store.version.value)
        store.markRemoved("plain", 1)
        assertEquals(before + 1, store.version.value)
    }

    @Test fun `deletion notice needs the whole text`() {
        assertTrue(DeletionNotice.matches("This message was deleted."))
        assertTrue(!DeletionNotice.matches("vi que a mensagem apagada era sua"))
        assertNull(messages().firstOrNull())
    }
}
