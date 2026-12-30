package dev.lhpalma.notificarias.data

/** One message, or one plain notification, as read from the status bar. */
data class CapturedItem(
    val sender: String,
    /** Empty when the notification carried only an attachment. */
    val text: String,
    val sentAt: Long,
    /** Written by the owner of this device, e.g. an inline reply. */
    val fromMe: Boolean = false,
)

/** Everything worth keeping from one posted notification. */
data class CapturedNotification(
    val key: String,
    val packageName: String,
    val channelId: String,
    /** Identifies the conversation; null for anything that is not a message. */
    val threadId: String?,
    val title: String,
    /** The notification lists its recent messages, so one going missing means something. */
    val listsMessages: Boolean,
    val items: List<CapturedItem>,
)

data class HistoryRecord(
    val id: Long,
    val packageName: String,
    val channelId: String,
    val threadId: String?,
    val title: String,
    val sender: String,
    val text: String,
    val sentAt: Long,
    val fromMe: Boolean,
    val removedAt: Long?,
    val removalReason: Int?,
) {
    val isMissing: Boolean get() = RemovalReason.isMissing(removalReason)
}

data class ThreadKey(val packageName: String, val threadId: String)

data class Conversation(val key: ThreadKey, val title: String, val last: HistoryRecord, val missingCount: Int)

data class AppCount(val packageName: String, val count: Int)
