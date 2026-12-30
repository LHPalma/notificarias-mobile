package dev.lhpalma.notificarias.data

import android.service.notification.NotificationListenerService
import androidx.annotation.StringRes
import dev.lhpalma.notificarias.R

/** Why something left the status bar: Android's own codes, plus ours as negative numbers. */
object RemovalReason {
    /** The conversation was posted again without this message. A hint of deletion, not proof. */
    const val VANISHED = -1
    /** A newer notification took this one's place. */
    const val REPLACED = -2
    /** The app itself swapped the message for a "message deleted" notice. */
    const val DELETED = -3
    /** Same sender and time, different text. */
    const val EDITED = -4

    fun isMissing(reason: Int?) = reason == VANISHED || reason == DELETED

    @StringRes
    fun label(reason: Int): Int = when (reason) {
        VANISHED -> R.string.reason_vanished
        REPLACED -> R.string.reason_replaced
        DELETED -> R.string.reason_deleted
        EDITED -> R.string.reason_edited
        NotificationListenerService.REASON_CLICK -> R.string.reason_opened
        NotificationListenerService.REASON_CANCEL,
        NotificationListenerService.REASON_CANCEL_ALL -> R.string.reason_dismissed
        NotificationListenerService.REASON_APP_CANCEL,
        NotificationListenerService.REASON_APP_CANCEL_ALL -> R.string.reason_app_cancelled
        NotificationListenerService.REASON_TIMEOUT -> R.string.reason_expired
        NotificationListenerService.REASON_SNOOZED -> R.string.reason_snoozed
        else -> R.string.reason_other
    }
}
