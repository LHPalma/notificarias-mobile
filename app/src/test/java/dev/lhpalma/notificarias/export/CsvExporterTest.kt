package dev.lhpalma.notificarias.export

import dev.lhpalma.notificarias.context
import dev.lhpalma.notificarias.data.HistoryStore
import dev.lhpalma.notificarias.plain
import java.io.StringWriter
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CsvExporterTest {
    @Test fun `escapes quotes, neutralizes formulas and sorts by time`() {
        val store = HistoryStore(context, null)
        store.save(plain("=1+1; \"hi\"", 1_000, key = "2"))
        store.save(plain("first", 0, key = "1"))
        store.markRemoved("1", 2, now = 60_000)
        val out = StringWriter()

        val count = CsvExporter("header", { "Store app" }, { "me" }, { "reason $it" }, ZoneOffset.UTC).export(store, out)
        store.close()

        assertEquals(2, count)
        assertEquals(
            listOf(
                "\uFEFFheader",
                "\"1970-01-01 00:00:00\";\"Store app\";\"com.store\";\"channel\";\"Store\";\"me\";\"first\";\"1970-01-01 00:01:00\";\"reason 2\"",
                "\"1970-01-01 00:00:01\";\"Store app\";\"com.store\";\"channel\";\"Store\";\"me\";\"'=1+1; \"\"hi\"\"\";\"\";\"\"",
                "",
            ),
            out.toString().split("\r\n"),
        )
    }
}
