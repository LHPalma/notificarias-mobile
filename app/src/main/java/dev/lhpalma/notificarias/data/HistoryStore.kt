package dev.lhpalma.notificarias.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** SQLite history. Pass a null [name] for an in-memory database. */
class HistoryStore(context: Context, name: String? = "history.db") : SQLiteOpenHelper(context, name, null, 1) {

    private val _version = MutableStateFlow(0)

    /** Bumped after every change, so screens know when to reload. */
    val version: StateFlow<Int> = _version.asStateFlow()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE records(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                notification_key TEXT NOT NULL,
                package_name TEXT NOT NULL,
                channel_id TEXT NOT NULL,
                thread_id TEXT,
                title TEXT NOT NULL,
                sender TEXT NOT NULL,
                text TEXT NOT NULL,
                sent_at INTEGER NOT NULL,
                from_me INTEGER NOT NULL,
                removed_at INTEGER,
                removal_reason INTEGER,
                UNIQUE(notification_key, sender, text, sent_at))"""
        )
        db.execSQL("CREATE INDEX idx_records_thread ON records(package_name, thread_id, sent_at)")
        db.execSQL("CREATE INDEX idx_records_time ON records(sent_at)")
        db.execSQL("CREATE INDEX idx_records_active ON records(notification_key) WHERE removed_at IS NULL")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun save(notification: CapturedNotification, now: Long = System.currentTimeMillis()) {
        val changed = writableDatabase.inTransaction {
            val active = activeItems(notification.key)
            if (notification.listsMessages) saveMessages(notification, active, now)
            else saveSingle(notification, active, now)
        }
        if (changed) notifyChanged()
    }

    /** Apps repost the whole list for every new message; the UNIQUE constraint drops known ones. */
    private fun SQLiteDatabase.saveMessages(n: CapturedNotification, active: List<ActiveItem>, now: Long): Boolean {
        val current = n.items.map { it.identity }.toSet()
        // Long conversations are trimmed from the top, so anything older than the list proves nothing.
        val oldest = n.items.minOf { it.sentAt }
        val gone = active.filter { it.item.sentAt >= oldest && it.item.identity !in current }
        gone.forEach { old ->
            val successor = n.items.firstOrNull { it.sentAt == old.item.sentAt && it.sender == old.item.sender }
            val reason = when {
                successor == null -> RemovalReason.VANISHED
                DeletionNotice.matches(successor.text) -> RemovalReason.DELETED
                else -> RemovalReason.EDITED
            }
            markRemoved("id=?", old.id.toString(), reason, now)
        }
        // The notice adds nothing once the original message carries the mark.
        val inserted = n.items
            .filterNot { DeletionNotice.matches(it.text) && isMarkedDeleted(n.key, it) }
            .count { insert(n, it) }
        return inserted > 0 || gone.isNotEmpty()
    }

    private fun SQLiteDatabase.saveSingle(n: CapturedNotification, active: List<ActiveItem>, now: Long): Boolean {
        val item = n.items.single()
        val previous = active.lastOrNull()
        val unchanged = previous != null && previous.title == n.title &&
            previous.item.sender == item.sender && previous.item.text == item.text
        if (unchanged) return false
        active.forEach { markRemoved("id=?", it.id.toString(), RemovalReason.REPLACED, now) }
        return insert(n, item) || active.isNotEmpty()
    }

    private fun SQLiteDatabase.insert(n: CapturedNotification, item: CapturedItem): Boolean = insertWithOnConflict(
        "records", null,
        ContentValues().apply {
            put("notification_key", n.key)
            put("package_name", n.packageName)
            put("channel_id", n.channelId)
            put("thread_id", n.threadId)
            put("title", n.title)
            put("sender", item.sender)
            put("text", item.text)
            put("sent_at", item.sentAt)
            put("from_me", if (item.fromMe) 1 else 0)
        },
        SQLiteDatabase.CONFLICT_IGNORE,
    ) != -1L

    fun markRemoved(notificationKey: String, reason: Int, now: Long = System.currentTimeMillis()) {
        if (writableDatabase.markRemoved("notification_key=?", notificationKey, reason, now) > 0) notifyChanged()
    }

    private fun SQLiteDatabase.markRemoved(where: String, arg: String, reason: Int, now: Long): Int = update(
        "records",
        ContentValues().apply { put("removed_at", now); put("removal_reason", reason) },
        "$where AND removed_at IS NULL", arrayOf(arg),
    )

    fun delete(id: Long) = deleteWhere("id=?", id.toString())
    fun delete(key: ThreadKey) = deleteWhere("package_name=? AND thread_id=?", key.packageName, key.threadId)
    fun deleteAll() = deleteWhere("1")
    fun deleteOlderThan(time: Long) = deleteWhere("sent_at < CAST(? AS INTEGER)", time.toString())

    private fun deleteWhere(where: String, vararg args: String) {
        if (writableDatabase.delete("records", where, args) > 0) notifyChanged()
    }

    private fun notifyChanged() = _version.update { it + 1 }

    /** Conversations by most recent message. A search keeps those with any matching message. */
    fun conversations(query: String = "", packageName: String? = null): List<Conversation> {
        val base = Filter().where("thread_id IS NOT NULL").app(packageName)
        val search = Filter().where("thread_id IS NOT NULL").app(packageName).matching(query)
        val sql = """
            SELECT $COLUMNS, missing FROM (
                SELECT $COLUMNS,
                    ROW_NUMBER() OVER (PARTITION BY package_name, thread_id ORDER BY sent_at DESC, id DESC) AS position,
                    SUM(COALESCE(removal_reason, 0) IN (${RemovalReason.VANISHED}, ${RemovalReason.DELETED}))
                        OVER (PARTITION BY package_name, thread_id) AS missing
                FROM records WHERE ${base.sql}
                    AND (package_name, thread_id) IN (SELECT package_name, thread_id FROM records WHERE ${search.sql})
            ) WHERE position = 1 ORDER BY sent_at DESC, id DESC"""
        return readableDatabase.rawQuery(sql, (base.args + search.args).toTypedArray()).map {
            val last = toRecord()
            Conversation(ThreadKey(last.packageName, last.threadId!!), last.title, last, getInt(COLUMN_COUNT))
        }
    }

    /** Newest first. */
    fun messages(key: ThreadKey, limit: Int): List<HistoryRecord> = readableDatabase.rawQuery(
        "SELECT $COLUMNS FROM records WHERE package_name=? AND thread_id=? ORDER BY sent_at DESC, id DESC LIMIT $limit",
        arrayOf(key.packageName, key.threadId),
    ).map { toRecord() }

    /** Everything that is not part of a conversation, newest first. */
    fun others(query: String = "", packageName: String? = null, limit: Int): List<HistoryRecord> {
        val filter = Filter().where("thread_id IS NULL").app(packageName).matching(query)
        return readableDatabase.rawQuery(
            "SELECT $COLUMNS FROM records WHERE ${filter.sql} ORDER BY sent_at DESC, id DESC LIMIT $limit",
            filter.args.toTypedArray(),
        ).map { toRecord() }
    }

    fun apps(): List<AppCount> = readableDatabase.rawQuery(
        "SELECT package_name, COUNT(*) FROM records GROUP BY package_name ORDER BY MAX(sent_at) DESC", null,
    ).map { AppCount(getString(0), getInt(1)) }

    /** Walks the whole history in chronological order without loading it into memory. */
    fun forEachRecord(action: (HistoryRecord) -> Unit) {
        readableDatabase.rawQuery("SELECT $COLUMNS FROM records ORDER BY sent_at, id", null)
            .use { while (it.moveToNext()) action(it.toRecord()) }
    }

    private fun SQLiteDatabase.activeItems(key: String): List<ActiveItem> = rawQuery(
        "SELECT id, title, sender, text, sent_at, from_me FROM records " +
            "WHERE notification_key=? AND removed_at IS NULL ORDER BY id",
        arrayOf(key),
    ).map { ActiveItem(getLong(0), getString(1), CapturedItem(getString(2), getString(3), getLong(4), getInt(5) == 1)) }

    private fun SQLiteDatabase.isMarkedDeleted(key: String, notice: CapturedItem): Boolean = rawQuery(
        "SELECT 1 FROM records WHERE notification_key=? AND sender=? AND sent_at=CAST(? AS INTEGER) " +
            "AND removal_reason=${RemovalReason.DELETED}",
        arrayOf(key, notice.sender, notice.sentAt.toString()),
    ).use { it.moveToFirst() }

    private data class ActiveItem(val id: Long, val title: String, val item: CapturedItem)

    private val CapturedItem.identity get() = Triple(sender, text, sentAt)

    /** Builds a WHERE clause next to its arguments. */
    private class Filter {
        private val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        val sql get() = clauses.joinToString(" AND ")

        fun where(clause: String) = apply { clauses += clause }
        fun app(packageName: String?) = apply {
            if (packageName != null) { clauses += "package_name=?"; args += packageName }
        }
        fun matching(query: String) = apply {
            if (query.isNotBlank()) {
                val escaped = query.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
                clauses += "(text LIKE ? ESCAPE '\\' OR title LIKE ? ESCAPE '\\' OR sender LIKE ? ESCAPE '\\')"
                repeat(3) { args += "%$escaped%" }
            }
        }
    }

    private fun Cursor.toRecord() = HistoryRecord(
        id = getLong(0),
        packageName = getString(1),
        channelId = getString(2),
        threadId = getString(3),
        title = getString(4),
        sender = getString(5),
        text = getString(6),
        sentAt = getLong(7),
        fromMe = getInt(8) == 1,
        removedAt = if (isNull(9)) null else getLong(9),
        removalReason = if (isNull(10)) null else getInt(10),
    )

    private fun <T> Cursor.map(read: Cursor.() -> T): List<T> = use { buildList { while (moveToNext()) add(read()) } }

    private fun <T> SQLiteDatabase.inTransaction(block: SQLiteDatabase.() -> T): T {
        beginTransaction()
        try {
            return block().also { setTransactionSuccessful() }
        } finally {
            endTransaction()
        }
    }

    companion object {
        private const val COLUMNS =
            "id, package_name, channel_id, thread_id, title, sender, text, sent_at, from_me, removed_at, removal_reason"
        private const val COLUMN_COUNT = 11

        @Volatile private var instance: HistoryStore? = null

        /** Shared by the service and the screens, so [version] reaches both. */
        fun get(context: Context): HistoryStore = instance ?: synchronized(this) {
            instance ?: HistoryStore(context.applicationContext).also { instance = it }
        }
    }
}
