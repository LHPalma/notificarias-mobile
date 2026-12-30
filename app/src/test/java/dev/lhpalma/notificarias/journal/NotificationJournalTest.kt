package dev.lhpalma.notificarias.journal

import android.graphics.Bitmap
import android.os.Bundle
import dev.lhpalma.notificarias.INSTAGRAM
import dev.lhpalma.notificarias.builder
import dev.lhpalma.notificarias.message
import dev.lhpalma.notificarias.messagingStyle
import dev.lhpalma.notificarias.person
import dev.lhpalma.notificarias.posted
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.zip.ZipInputStream
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NotificationJournalTest {
    @get:Rule val folder = TemporaryFolder()
    private val journal by lazy { NotificationJournal(folder.root, ZoneOffset.UTC) }

    private fun day(text: String) = LocalDate.parse(text).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun event(n: Int) = JSONObject().put("n", n).put("text", "line\nbreak")
    private fun paths() = journal.files().map { it.relativeTo(folder.root).invariantSeparatorsPath }

    @Test fun `appends one line per event, split by app and month`() {
        journal.append("com.a", event(1), day("2026-12-31"))
        journal.append("com.a", event(2), day("2026-12-31"))
        journal.append("com.a", event(3), day("2027-01-01"))
        journal.append("com.b", event(4), day("2027-01-01"))
        assertEquals(listOf("com.a/2026-12.jsonl", "com.a/2027-01.jsonl", "com.b/2027-01.jsonl"), paths())
        assertEquals(listOf(1, 2), journal.files().first().readLines().map { JSONObject(it).getInt("n") })
    }

    @Test fun `a half written line costs only that event`() {
        val now = day("2026-12-31")
        journal.append("com.a", event(1), now)
        journal.files().single().appendText("{\"n\":2,\"te")
        journal.append("com.a", event(3), now)
        val readable = journal.files().single().readLines().mapNotNull { runCatching { JSONObject(it).getInt("n") }.getOrNull() }
        assertEquals(listOf(1, 3), readable)
    }

    @Test fun `expires whole months only`() {
        listOf("2026-10-05", "2026-11-05", "2026-12-05").forEach { journal.append("com.a", event(1), day(it)) }
        journal.deleteOlderThan(day("2026-11-20"))
        assertEquals(listOf("com.a/2026-11.jsonl", "com.a/2026-12.jsonl"), paths())
    }

    @Test fun `exports every file to a zip and clears`() {
        journal.append("com.a", event(1), day("2026-12-01"))
        journal.append("com.b", event(2), day("2026-12-01"))
        val out = ByteArrayOutputStream()
        assertEquals(2, journal.exportZip(out))
        val zip = ZipInputStream(ByteArrayInputStream(out.toByteArray()))
        val entries = generateSequence { zip.nextEntry }.map { it.name to zip.readBytes().decodeToString() }.toList()
        assertEquals(listOf("com.a/2026-12.jsonl", "com.b/2026-12.jsonl"), entries.map { it.first })
        assertEquals("${event(1)}\n", entries.first().second)
        journal.deleteAll()
        assertTrue(journal.files().isEmpty())
    }

    @Test fun `snapshot keeps the original fields`() {
        val extras = Bundle().apply {
            putString("app.custom", "value")
            putFloat("app.nan", Float.NaN)
            putParcelable("app.picture", Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
            putBundle("app.nested", Bundle().apply { putInt("n", 7) })
        }
        val notification = builder("ig_direct").setShortcutId("thread_1").addExtras(extras)
            .setStyle(messagingStyle(message("hi", 10, person("Ana", "ana-id")))).build()

        // Parsed back, because the line has to survive as text.
        val json = JSONObject(NotificationSnapshot.posted(posted(notification, packageName = INSTAGRAM, tag = "direct"), 99).toString())

        assertEquals("posted", json.getString("event"))
        assertEquals(99L, json.getLong("at"))
        assertEquals(INSTAGRAM, json.getString("package"))
        assertEquals("ig_direct", json.getString("channel"))
        assertEquals("thread_1", json.getString("shortcutId"))
        assertEquals("direct", json.getString("tag"))
        val saved = json.getJSONObject("extras")
        assertEquals("value", saved.getString("app.custom"))
        assertEquals("NaN", saved.getString("app.nan"))
        assertEquals(7, saved.getJSONObject("app.nested").getInt("n"))
        assertEquals("android.graphics.Bitmap", saved.getJSONObject("app.picture").getString("\$type"))
        val message = saved.getJSONArray("android.messages").getJSONObject(0)
        assertEquals("hi", message.getString("text"))
        assertEquals("ana-id", message.getJSONObject("sender_person").getString("key"))
    }

    @Test fun `snapshot of a removal carries the reason`() {
        val json = NotificationSnapshot.removed(posted(builder().build()), 8, 99)
        assertEquals("removed", json.getString("event"))
        assertEquals(8, json.getInt("reason"))
    }
}
