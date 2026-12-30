package dev.lhpalma.notificarias.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.lhpalma.notificarias.INSTAGRAM
import dev.lhpalma.notificarias.context
import dev.lhpalma.notificarias.conversation
import dev.lhpalma.notificarias.data.AppSettings
import dev.lhpalma.notificarias.data.HistoryStore
import dev.lhpalma.notificarias.data.ThreadKey
import dev.lhpalma.notificarias.item
import dev.lhpalma.notificarias.journal.NotificationJournal
import dev.lhpalma.notificarias.plain
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class HistoryViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val store = HistoryStore(context, null)
    private val journal = NotificationJournal(File(context.cacheDir, "journal"))
    private val ana = ThreadKey(INSTAGRAM, "shortcut:ana")
    private lateinit var viewModel: HistoryViewModel

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = HistoryViewModel(ApplicationProvider.getApplicationContext<Application>(), store, journal, AppSettings(context), dispatcher)
    }

    @After fun tearDown() {
        Dispatchers.resetMain()
        store.close()
    }

    private fun test(block: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        backgroundScope.launch { viewModel.home.collect {} }
        backgroundScope.launch { viewModel.chat.collect {} }
        block()
    }

    @Test fun `new notifications reach the screen by themselves`() = test {
        assertTrue(viewModel.home.value.conversations.isEmpty())
        store.save(conversation(item("hi", 10)))
        assertEquals("hi", viewModel.home.value.conversations.single().last.text)
    }

    @Test fun `an open chat follows new messages and closes`() = test {
        store.save(conversation(item("a", 10)))
        viewModel.open(ana)
        store.save(conversation(item("a", 10), item("b", 20)))
        assertEquals(listOf("b", "a"), viewModel.chat.value!!.messages.map { it.text })
        viewModel.closeChat()
        assertNull(viewModel.chat.value)
    }

    @Test fun `search and app filter work together`() = test {
        store.save(conversation(item("hi", 10)))
        store.save(plain("hi there", 20))
        viewModel.search("hi")
        viewModel.selectApp("com.store")
        assertTrue(viewModel.home.value.conversations.isEmpty())
        assertEquals(1, viewModel.home.value.others.size)
        viewModel.selectApp(null)
        assertEquals("hi", viewModel.filter.value.query)
        assertEquals(1, viewModel.home.value.conversations.size)
    }

    @Test fun `long lists load page by page`() = test {
        val total = PAGE_SIZE + 5
        store.save(conversation(*Array(total) { item("m$it", it + 1L) }))
        repeat(total) { store.save(plain("n$it", it + 1L, key = "k$it")) }
        viewModel.open(ana)
        assertEquals(PAGE_SIZE, viewModel.chat.value!!.messages.size)
        assertEquals(PAGE_SIZE, viewModel.home.value.others.size)
        viewModel.loadMoreMessages()
        viewModel.loadMoreOthers()
        assertEquals(total, viewModel.chat.value!!.messages.size)
        assertEquals(total, viewModel.home.value.others.size)
        assertFalse(viewModel.chat.value!!.hasMore)
        assertFalse(viewModel.home.value.hasMoreOthers)
    }

    @Test fun `deleting a conversation closes it`() = test {
        store.save(conversation(item("a", 10)))
        viewModel.open(ana)
        viewModel.deleteConversation(ana)
        assertNull(viewModel.chat.value)
        assertTrue(viewModel.home.value.conversations.isEmpty())
    }

    @Test fun `deleting everything clears the raw journal too`() = test {
        store.save(plain("a", 10))
        journal.append("com.store", JSONObject(), 10)
        viewModel.deleteAll()
        assertTrue(viewModel.home.value.others.isEmpty())
        assertTrue(journal.files().isEmpty())
    }

    @Test fun `settings survive a restart`() = test {
        viewModel.setIgnored("com.bank", true)
        viewModel.setRetention(90)
        assertEquals(setOf("com.bank"), AppSettings(context).ignoredPackages)
        assertEquals(90, AppSettings(context).retentionDays)
        viewModel.setIgnored("com.bank", false)
        assertTrue(AppSettings(context).ignoredPackages.isEmpty())
    }
}
