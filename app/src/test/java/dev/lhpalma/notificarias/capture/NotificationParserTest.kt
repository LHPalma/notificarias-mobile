package dev.lhpalma.notificarias.capture

import android.app.Notification
import androidx.core.app.NotificationCompat
import dev.lhpalma.notificarias.INSTAGRAM
import dev.lhpalma.notificarias.builder
import dev.lhpalma.notificarias.message
import dev.lhpalma.notificarias.messagingStyle
import dev.lhpalma.notificarias.person
import dev.lhpalma.notificarias.posted
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NotificationParserTest {
    private val ana = person("Ana", key = "ana-id")

    private fun parse(builder: NotificationCompat.Builder, packageName: String = "com.example") =
        NotificationParser.parse(posted(builder.build(), packageName = packageName))

    @Test fun `reads every message with sender, time and authorship`() {
        val result = parse(builder().setStyle(messagingStyle(message("hi", 10, ana), message("hello", 20, null))))!!
        assertTrue(result.listsMessages)
        assertEquals("Ana", result.title)
        assertEquals(listOf("hi", "hello"), result.items.map { it.text })
        assertEquals(listOf(10L, 20L), result.items.map { it.sentAt })
        assertEquals(listOf(false, true), result.items.map { it.fromMe })
        assertEquals(listOf("Ana", ""), result.items.map { it.sender })
    }

    @Test fun `prefers the shortcut to identify the conversation`() {
        val result = parse(builder().setShortcutId("thread_1").setStyle(messagingStyle(message("hi", 10, ana))))!!
        assertEquals("shortcut:thread_1", result.threadId)
    }

    @Test fun `falls back to the contact and then to the name`() {
        assertEquals("person:ana-id", parse(builder().setStyle(messagingStyle(message("hi", 10, ana))))!!.threadId)
        assertEquals("title:ana", parse(builder().setStyle(messagingStyle(message("hi", 10, person("Ana")))))!!.threadId)
    }

    @Test fun `a group is never identified by one of its members`() {
        val result = parse(builder().setStyle(messagingStyle(message("hi", 10, ana), group = "Rugby (3 mensagens)")))!!
        assertEquals("Rugby", result.title)
        assertEquals("title:rugby", result.threadId)
    }

    @Test fun `only message counters are stripped from names`() {
        fun titleOf(group: String) = parse(builder().setStyle(messagingStyle(message("hi", 10, ana), group = group)))!!.title
        assertEquals("Rugby", titleOf("Rugby (12 new messages)"))
        assertEquals("Turma (2024)", titleOf("Turma (2024)"))
    }

    @Test fun `a message without text is kept as an attachment`() {
        assertEquals("", parse(builder().setStyle(messagingStyle(message(null, 10, ana))))!!.items.single().text)
    }

    @Test fun `instagram direct counts as a conversation even without messaging style`() {
        val direct = parse(builder("ig_direct").setContentTitle("Ana").setContentText("hi"), INSTAGRAM)!!
        assertEquals("title:ana", direct.threadId)
        assertFalse(direct.listsMessages)
        assertNull(parse(builder("ig_posting_status").setContentTitle("Posted").setContentText("ok"), INSTAGRAM)!!.threadId)
    }

    @Test fun `the message category marks a conversation in any app`() {
        val sms = builder().setCategory(Notification.CATEGORY_MESSAGE).setContentTitle("Ana").setContentText("hi")
        assertEquals("title:ana", parse(sms)!!.threadId)
    }

    @Test fun `prefers the expanded text`() {
        val style = NotificationCompat.BigTextStyle().bigText("the whole text")
        assertEquals("the whole text", parse(builder().setContentText("the who…").setStyle(style))!!.items.single().text)
    }

    @Test fun `skips noise but keeps calls`() {
        assertNull(parse(builder().setContentText("x").setGroup("g").setGroupSummary(true)))
        assertNull(parse(builder().setContentText("x").setOngoing(true)))
        assertNull(parse(builder().setContentText("x").setProgress(100, 5, false)))
        assertNull(parse(builder()))
        assertNotNull(parse(builder().setContentText("Ana").setOngoing(true).setCategory(Notification.CATEGORY_CALL)))
    }
}
