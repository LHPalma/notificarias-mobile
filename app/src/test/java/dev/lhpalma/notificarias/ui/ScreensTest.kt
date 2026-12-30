package dev.lhpalma.notificarias.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import dev.lhpalma.notificarias.INSTAGRAM
import dev.lhpalma.notificarias.context
import dev.lhpalma.notificarias.conversation
import dev.lhpalma.notificarias.data.CapturedItem
import dev.lhpalma.notificarias.data.HistoryStore
import dev.lhpalma.notificarias.data.ThreadKey
import dev.lhpalma.notificarias.item
import dev.lhpalma.notificarias.plain
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Every test leaves a picture of the screen in build/screenshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensTest {
    @get:Rule val compose = createComposeRule()

    private val store = HistoryStore(context, null)
    private val group = ThreadKey(INSTAGRAM, "shortcut:rugby")
    private val names = mapOf(INSTAGRAM to "Instagram", "com.store" to "Loja")
    private fun appInfo(packageName: String) = AppInfo(packageName, names[packageName] ?: packageName)

    private fun at(daysAgo: Long, hour: Int, minute: Int) = LocalDate.now().minusDays(daysAgo)
        .atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Before fun fill() {
        val first = item("Treino amanhã?", at(1, 19, 18), "Pedro")
        val reply = CapturedItem("", "Bora!", at(1, 19, 20), fromMe = true)
        store.save(conversation(first, reply, item("Esquece o que eu disse", at(1, 19, 21), "Pedro"), key = "g", thread = "shortcut:rugby", title = "Rugby"))
        store.save(conversation(first, reply, item("Confirmado, 20h", at(0, 0, 2), "Lucas"), key = "g", thread = "shortcut:rugby", title = "Rugby"))
        store.save(conversation(item("chegou bem?", at(0, 0, 1))))
        store.save(plain("Seu pedido saiu para entrega", at(0, 0, 0), title = "Pedido 123"))
    }

    @After fun close() = store.close()

    private fun show(name: String, content: @Composable () -> Unit) {
        compose.setContent { AppTheme(content) }
        picture(name)
    }

    private fun picture(name: String) {
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun homeState() = HomeState(false, store.apps(), store.conversations(), store.others(limit = 10))

    @Test fun `home lists conversations and opens one`() {
        var opened: ThreadKey? = null
        show("home") { HomeScreen(homeState(), HistoryFilter(), true, 0, ::appInfo, onOpen = { opened = it }) }
        compose.onNodeWithText("1 sumiu").assertIsDisplayed()
        compose.onNodeWithText("Lucas: Confirmado, 20h").assertIsDisplayed()
        compose.onNodeWithText("chegou bem?").assertIsDisplayed()
        compose.onNodeWithText("Rugby").performClick()
        assertEquals(group, opened)
    }

    @Test fun `other notifications stay in their own tab and expand`() {
        show("others") { HomeScreen(homeState(), HistoryFilter(), true, 1, ::appInfo) }
        compose.onNodeWithText("Rugby").assertDoesNotExist()
        compose.onNodeWithText("Pedido 123").performClick()
        compose.onNodeWithText("Apagar este registro").assertIsDisplayed()
    }

    @Test fun `asks for access when it is missing`() {
        var asked = false
        show("no_access") { HomeScreen(HomeState(loading = false), HistoryFilter(), false, 0, ::appInfo, onRequestAccess = { asked = true }) }
        compose.onNodeWithText("Nada guardado ainda.").assertIsDisplayed()
        compose.onNodeWithText("Permitir acesso").performClick()
        assertTrue(asked)
    }

    @Test fun `chat highlights the missing message and explains it`() {
        show("chat") { ChatScreen(ChatState(group, "Rugby", store.messages(group, 10), false), appInfo(INSTAGRAM)) }
        compose.onNodeWithText("Bora!").assertIsDisplayed()
        compose.onNodeWithText("Sumiu da notificação").assertIsDisplayed()
        compose.onNodeWithText("Esquece o que eu disse").performClick()
        compose.onNodeWithText("não é uma prova", substring = true).assertIsDisplayed()
        picture("chat_details")
    }

    @Test fun `deleting a conversation needs confirmation`() {
        var deleted = 0
        show("chat_delete") {
            ChatScreen(ChatState(group, "Rugby", store.messages(group, 10), false), appInfo(INSTAGRAM), onDeleteConversation = { deleted++ })
        }
        compose.onNodeWithText("Apagar").performClick()
        assertEquals(0, deleted)
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(0, deleted)
    }

    @Test fun `settings toggles apps and confirms before deleting old records`() {
        var ignored: Pair<String, Boolean>? = null
        var retention: Int? = null
        show("settings") {
            SettingsScreen(listOf(INSTAGRAM, "com.store"), emptySet(), 0, ::appInfo, onIgnore = { p, i -> ignored = p to i }, onRetention = { retention = it })
        }
        compose.onNodeWithText("90 dias").performClick()
        assertEquals(null, retention)
        compose.onNodeWithText("Apagar").performClick()
        assertEquals(90, retention)
        compose.onNodeWithText("Loja").performClick()
        assertEquals("com.store" to true, ignored)
    }
}
