package dev.lhpalma.notificarias.capture

import android.app.Notification
import android.os.Bundle
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat.MessagingStyle
import dev.lhpalma.notificarias.data.CapturedItem
import dev.lhpalma.notificarias.data.CapturedNotification

object NotificationParser {
    /** The "(3 mensagens)" some apps append to a conversation name. */
    private val trailingCounter =
        Regex("""\s*\(\d+\s+(mensage\w*|messages?|nov[ao]s?|new)[^)]*\)$""", RegexOption.IGNORE_CASE)

    /** Message channels of apps that may not declare the message category. */
    private val directChannels = mapOf("com.instagram.android" to setOf("ig_direct"))

    /** Returns null for what is not worth keeping: group summaries, ongoing notices and progress bars. */
    fun parse(sbn: StatusBarNotification): CapturedNotification? {
        val notification = sbn.notification ?: return null
        val extras = notification.extras
        val style = MessagingStyle.extractMessagingStyleFromNotification(notification)?.takeIf { it.messages.isNotEmpty() }

        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        if (isConstantNoise(sbn)) return null

        return if (style != null) parseMessages(sbn, style) else parsePlain(sbn)
    }

    /** Players, VPNs and downloads, which repost themselves all the time. Not even the raw journal wants them. */
    fun isConstantNoise(sbn: StatusBarNotification): Boolean {
        val notification = sbn.notification ?: return true
        if (notification.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0) return true
        return sbn.isOngoing && notification.category != Notification.CATEGORY_CALL &&
            !notification.extras.containsKey(Notification.EXTRA_MESSAGES)
    }

    private fun parseMessages(sbn: StatusBarNotification, style: MessagingStyle): CapturedNotification {
        // In MessagingStyle a message without a person was written by the device owner.
        val contact = style.messages.lastOrNull { it.person != null }?.person
        val group = style.conversationTitle.clean()
        val title = listOf(group, contact?.name.clean(), sbn.notification.extras.text(Notification.EXTRA_TITLE))
            .firstOrNull { it.isNotEmpty() }.orEmpty().replace(trailingCounter, "")
        val contactKey = contact?.key.takeIf { group.isEmpty() && !style.isGroupConversation }

        return CapturedNotification(
            key = sbn.key,
            packageName = sbn.packageName,
            channelId = sbn.notification.channelId.orEmpty(),
            threadId = threadId(sbn, contactKey, title),
            title = title,
            listsMessages = true,
            items = style.messages.map {
                CapturedItem(
                    sender = it.person?.name.clean(),
                    text = it.text.clean(),
                    sentAt = it.timestamp.takeIf { time -> time > 0 } ?: sbn.postTime,
                    fromMe = it.person == null,
                )
            },
        )
    }

    private fun parsePlain(sbn: StatusBarNotification): CapturedNotification? {
        val notification = sbn.notification
        val extras = notification.extras
        val rawTitle = extras.text(Notification.EXTRA_TITLE_BIG).ifEmpty { extras.text(Notification.EXTRA_TITLE) }
        val text = extras.text(Notification.EXTRA_BIG_TEXT)
            .ifEmpty { extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n").clean() }
            .ifEmpty { extras.text(Notification.EXTRA_TEXT) }
        if (rawTitle.isEmpty() && text.isEmpty()) return null

        val isMessage = notification.category == Notification.CATEGORY_MESSAGE ||
            notification.channelId in directChannels[sbn.packageName].orEmpty()
        val title = if (isMessage) rawTitle.replace(trailingCounter, "") else rawTitle
        return CapturedNotification(
            key = sbn.key,
            packageName = sbn.packageName,
            channelId = notification.channelId.orEmpty(),
            threadId = if (isMessage) threadId(sbn, null, title) else null,
            title = title,
            listsMessages = false,
            items = listOf(CapturedItem(if (isMessage) title else "", text, sbn.postTime)),
        )
    }

    /** From most to least stable: the conversation shortcut, the contact, the visible name. */
    private fun threadId(sbn: StatusBarNotification, contactKey: String?, title: String): String {
        val shortcut = sbn.notification.shortcutId
        return when {
            !shortcut.isNullOrBlank() -> "shortcut:$shortcut"
            !contactKey.isNullOrBlank() -> "person:$contactKey"
            title.isNotEmpty() -> "title:${title.lowercase()}"
            else -> "key:${sbn.key}"
        }
    }

    private fun CharSequence?.clean() = this?.toString()?.trim().orEmpty()
    private fun Bundle.text(name: String) = getCharSequence(name).clean()
}
