package dev.lhpalma.notificarias.journal

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONObject

/**
 * Append-only log of raw events: one folder per app, one file per month, one JSON object per line.
 * Lines are never edited. Files are only deleted whole, when they expire or the user clears the history.
 */
class NotificationJournal(private val root: File, private val zone: ZoneId = ZoneId.systemDefault()) {

    @Synchronized
    fun append(packageName: String, event: JSONObject, now: Long) {
        val file = File(File(root, packageName), "${YearMonth.from(Instant.ofEpochMilli(now).atZone(zone))}$EXTENSION")
        file.parentFile?.mkdirs()
        // If the process died halfway through a line, start a new one so only that event is lost.
        val prefix = if (endsMidLine(file)) "\n" else ""
        FileOutputStream(file, true).use { it.write("$prefix$event\n".toByteArray()) }
    }

    private fun endsMidLine(file: File): Boolean {
        if (file.length() == 0L) return false
        return RandomAccessFile(file, "r").use { it.seek(it.length() - 1); it.read() != '\n'.code }
    }

    /** Every file, sorted by app and then by month. */
    @Synchronized
    fun files(): List<File> = root.walkTopDown().filter { it.isFile && it.name.endsWith(EXTENSION) }.sortedBy { it.path }.toList()

    /** Returns how many files were written. */
    @Synchronized
    fun exportZip(out: OutputStream): Int {
        val files = files()
        ZipOutputStream(out).use { zip ->
            files.forEach { file ->
                zip.putNextEntry(ZipEntry(file.relativeTo(root).invariantSeparatorsPath))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return files.size
    }

    /** Deletes the months that ended before [time]; a month still partly in range stays whole. */
    @Synchronized
    fun deleteOlderThan(time: Long) {
        val oldestKept = YearMonth.from(Instant.ofEpochMilli(time).atZone(zone))
        files().filter { file ->
            runCatching { YearMonth.parse(file.name.removeSuffix(EXTENSION)) < oldestKept }.getOrDefault(false)
        }.forEach { it.delete() }
    }

    @Synchronized
    fun deleteAll() { root.deleteRecursively() }

    companion object {
        private const val EXTENSION = ".jsonl"

        @Volatile private var instance: NotificationJournal? = null

        /** One instance, because the lock only protects the files within it. */
        fun get(context: Context): NotificationJournal = instance ?: synchronized(this) {
            instance ?: NotificationJournal(File(context.applicationContext.filesDir, "journal")).also { instance = it }
        }
    }
}
