package dev.lhpalma.notificarias.journal

import android.app.Notification
import android.app.Person
import android.os.Bundle
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject

/**
 * Turns a notification into JSON exactly as Android delivered it, with no interpretation.
 * If the parser misreads an app, the original fields are still here.
 */
object NotificationSnapshot {
    const val SCHEMA = 1

    fun posted(sbn: StatusBarNotification, now: Long): JSONObject {
        val n = sbn.notification
        return event("posted", sbn, now)
            .put("postTime", sbn.postTime)
            .put("id", sbn.id)
            .put("tag", sbn.tag)
            .put("groupKey", sbn.groupKey)
            .put("channel", n.channelId)
            .put("shortcutId", n.shortcutId)
            .put("category", n.category)
            .put("flags", n.flags)
            .put("when", n.`when`)
            .put("ticker", n.tickerText?.toString())
            .put("actions", JSONArray(n.actions.orEmpty().map { it.title?.toString().orEmpty() }))
            .put("extras", bundle(n.extras))
    }

    fun removed(sbn: StatusBarNotification, reason: Int, now: Long): JSONObject =
        event("removed", sbn, now).put("reason", reason)

    private fun event(type: String, sbn: StatusBarNotification, now: Long) = JSONObject()
        .put("v", SCHEMA)
        .put("event", type)
        .put("at", now)
        .put("package", sbn.packageName)
        .put("key", sbn.key)

    private fun bundle(extras: Bundle?): JSONObject {
        val json = JSONObject()
        // A field that cannot be read must not cost the others.
        val names = runCatching { extras?.keySet() }.getOrNull().orEmpty().sorted()
        names.forEach { name ->
            @Suppress("DEPRECATION")
            json.put(name, runCatching { value(extras?.get(name)) }.getOrElse { marker("unreadable:${it.javaClass.simpleName}") })
        }
        return json
    }

    private fun value(value: Any?): Any = when (value) {
        null -> JSONObject.NULL
        is CharSequence -> value.toString()
        is Boolean, is Int, is Long -> value
        // JSON has no NaN or infinity.
        is Number -> if (value.toDouble().isFinite()) value else value.toString()
        is Bundle -> bundle(value)
        is Person -> JSONObject().put("name", value.name?.toString()).put("key", value.key).put("uri", value.uri)
        is Notification.Action -> value.title?.toString().orEmpty()
        is Array<*> -> JSONArray(value.map(::value))
        is Iterable<*> -> JSONArray(value.map(::value))
        is IntArray -> JSONArray(value.toList())
        is LongArray -> JSONArray(value.toList())
        // Pictures and other objects: only what they were.
        else -> marker(value.javaClass.name)
    }

    private fun marker(type: String) = JSONObject().put("\$type", type)
}
