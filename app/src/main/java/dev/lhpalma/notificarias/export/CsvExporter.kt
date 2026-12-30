package dev.lhpalma.notificarias.export

import dev.lhpalma.notificarias.data.HistoryRecord
import dev.lhpalma.notificarias.data.HistoryStore
import java.io.Writer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Semicolons and a BOM let Excel in Portuguese open the file directly, accents included. */
class CsvExporter(
    private val header: String,
    private val appName: (String) -> String,
    private val senderName: (HistoryRecord) -> String,
    private val reasonLabel: (Int) -> String,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    /** Returns how many records were written. */
    fun export(store: HistoryStore, out: Writer): Int {
        var count = 0
        out.write("\uFEFF$header\r\n")
        store.forEachRecord { record ->
            out.write(row(record).joinToString(";", transform = ::field) + "\r\n")
            count++
        }
        return count
    }

    private fun row(r: HistoryRecord) = listOf(
        time(r.sentAt), appName(r.packageName), r.packageName, r.channelId, r.title, senderName(r), r.text,
        r.removedAt?.let(::time).orEmpty(), r.removalReason?.let(reasonLabel).orEmpty(),
    )

    private fun time(millis: Long) = FORMAT.format(Instant.ofEpochMilli(millis).atZone(zone))

    /** The apostrophe stops text written by strangers from running as a spreadsheet formula. */
    private fun field(value: String): String {
        val safe = if (value.isNotEmpty() && value[0] in "=+-@\t\r") "'$value" else value
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }

    private companion object {
        val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    }
}
