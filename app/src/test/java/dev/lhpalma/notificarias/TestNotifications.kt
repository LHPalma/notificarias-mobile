package dev.lhpalma.notificarias

import android.app.Notification
import android.content.Context
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.MessagingStyle
import androidx.core.app.Person
import androidx.test.core.app.ApplicationProvider
import dev.lhpalma.notificarias.data.CapturedItem
import dev.lhpalma.notificarias.data.CapturedNotification

const val INSTAGRAM = "com.instagram.android"

val context: Context get() = ApplicationProvider.getApplicationContext()

fun person(name: String, key: String? = null): Person = Person.Builder().setName(name).setKey(key).build()

fun builder(channel: String = "channel"): NotificationCompat.Builder =
    NotificationCompat.Builder(context, channel).setSmallIcon(android.R.drawable.ic_dialog_info)

fun messagingStyle(vararg messages: MessagingStyle.Message, group: String? = null): MessagingStyle =
    MessagingStyle(person("Me")).also { style ->
        if (group != null) { style.conversationTitle = group; style.isGroupConversation = true }
        messages.forEach(style::addMessage)
    }

fun message(text: String?, at: Long, from: Person?) = MessagingStyle.Message(text, at, from)

@Suppress("DEPRECATION")
fun posted(
    notification: Notification, id: Int = 1, at: Long = 1_000, packageName: String = "com.example", tag: String? = null,
) = StatusBarNotification(packageName, packageName, id, tag, 10_001, 0, 0, notification, Process.myUserHandle(), at)

/** A conversation as the parser would deliver it. Items are "sender" to "text" at a time. */
fun conversation(
    vararg items: CapturedItem, key: String = "chat", thread: String = "shortcut:ana", title: String = "Ana",
    packageName: String = INSTAGRAM,
) = CapturedNotification(key, packageName, "ig_direct", thread, title, listsMessages = true, items = items.toList())

fun item(text: String, at: Long, sender: String = "Ana") = CapturedItem(sender, text, at)

fun plain(text: String, at: Long, key: String = "plain", title: String = "Store", packageName: String = "com.store", thread: String? = null) =
    CapturedNotification(key, packageName, "channel", thread, title, listsMessages = false, items = listOf(CapturedItem("", text, at)))
