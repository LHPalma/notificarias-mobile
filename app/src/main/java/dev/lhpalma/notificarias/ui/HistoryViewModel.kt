package dev.lhpalma.notificarias.ui

import android.app.Application
import android.app.NotificationManager
import android.net.Uri
import androidx.annotation.PluralsRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.lhpalma.notificarias.R
import dev.lhpalma.notificarias.capture.NotificationCaptureService
import dev.lhpalma.notificarias.data.AppCount
import dev.lhpalma.notificarias.data.AppSettings
import dev.lhpalma.notificarias.data.Conversation
import dev.lhpalma.notificarias.data.HistoryRecord
import dev.lhpalma.notificarias.data.HistoryStore
import dev.lhpalma.notificarias.data.RemovalReason
import dev.lhpalma.notificarias.data.ThreadKey
import dev.lhpalma.notificarias.export.CsvExporter
import dev.lhpalma.notificarias.journal.NotificationJournal
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val PAGE_SIZE = 200

data class AppInfo(val packageName: String, val name: String, val icon: ImageBitmap? = null)

data class HistoryFilter(val query: String = "", val packageName: String? = null, val othersLimit: Int = PAGE_SIZE) {
    val isActive get() = query.isNotBlank() || packageName != null
}

data class HomeState(
    val loading: Boolean = true,
    val apps: List<AppCount> = emptyList(),
    val conversations: List<Conversation> = emptyList(),
    val others: List<HistoryRecord> = emptyList(),
    val hasMoreOthers: Boolean = false,
)

/** Messages are newest first, matching the reversed list on screen. */
data class ChatState(val key: ThreadKey, val title: String, val messages: List<HistoryRecord>, val hasMore: Boolean)

private data class OpenThread(val key: ThreadKey, val limit: Int = PAGE_SIZE)

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModel @JvmOverloads constructor(
    private val app: Application,
    private val store: HistoryStore = HistoryStore.get(app),
    private val journal: NotificationJournal = NotificationJournal.get(app),
    private val settings: AppSettings = AppSettings(app),
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AndroidViewModel(app) {

    private val appInfo = ConcurrentHashMap<String, AppInfo>()

    private val _filter = MutableStateFlow(HistoryFilter())
    val filter: StateFlow<HistoryFilter> = _filter.asStateFlow()

    private val _ignoredPackages = MutableStateFlow(settings.ignoredPackages)
    val ignoredPackages: StateFlow<Set<String>> = _ignoredPackages.asStateFlow()

    private val _retentionDays = MutableStateFlow(settings.retentionDays)
    val retentionDays: StateFlow<Int> = _retentionDays.asStateFlow()

    private val _hasAccess = MutableStateFlow(false)
    val hasAccess: StateFlow<Boolean> = _hasAccess.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val openThread = MutableStateFlow<OpenThread?>(null)

    val home: StateFlow<HomeState> = combine(_filter, store.version) { filter, _ -> filter }
        .mapLatest { filter ->
            // Asks for one extra row to learn whether there is more to load.
            val others = store.others(filter.query, filter.packageName, filter.othersLimit + 1)
            val apps = store.apps()
            apps.forEach { info(it.packageName) }
            HomeState(
                loading = false,
                apps = apps,
                conversations = store.conversations(filter.query, filter.packageName),
                others = others.take(filter.othersLimit),
                hasMoreOthers = others.size > filter.othersLimit,
            )
        }
        .flowOn(io)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    val chat: StateFlow<ChatState?> = combine(openThread, store.version) { thread, _ -> thread }
        .mapLatest { thread ->
            thread?.let {
                val messages = store.messages(it.key, it.limit + 1)
                ChatState(it.key, messages.firstOrNull()?.title.orEmpty(), messages.take(it.limit), messages.size > it.limit)
            }
        }
        .flowOn(io)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refreshAccess() {
        _hasAccess.value = app.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(NotificationCaptureService.component(app))
    }

    fun search(query: String) = _filter.update { HistoryFilter(query, it.packageName) }
    fun selectApp(packageName: String?) = _filter.update { HistoryFilter(it.query, packageName) }

    // Loads only when the previous page has arrived, so one scroll never asks twice.
    fun loadMoreOthers() = _filter.update {
        if (home.value.hasMoreOthers && home.value.others.size == it.othersLimit) it.copy(othersLimit = it.othersLimit + PAGE_SIZE) else it
    }

    fun loadMoreMessages() = openThread.update {
        val state = chat.value
        if (it != null && state?.key == it.key && state.hasMore && state.messages.size == it.limit) it.copy(limit = it.limit + PAGE_SIZE) else it
    }

    fun open(key: ThreadKey) { openThread.value = OpenThread(key) }
    fun closeChat() { openThread.value = null }

    fun info(packageName: String): AppInfo = appInfo.getOrPut(packageName) {
        val pm = app.packageManager
        runCatching {
            val info = pm.getApplicationInfo(packageName, 0)
            AppInfo(packageName, pm.getApplicationLabel(info).toString(), pm.getApplicationIcon(info).toBitmap(96, 96).asImageBitmap())
        }.getOrElse { AppInfo(packageName, packageName) }
    }

    fun setIgnored(packageName: String, ignored: Boolean) {
        _ignoredPackages.update { if (ignored) it + packageName else it - packageName }
        settings.ignoredPackages = _ignoredPackages.value
    }

    fun setRetention(days: Int) {
        settings.retentionDays = days
        _retentionDays.value = days
        viewModelScope.launch(io) { settings.applyRetention(store, journal) }
    }

    fun delete(record: HistoryRecord) { viewModelScope.launch(io) { store.delete(record.id) } }

    fun deleteConversation(key: ThreadKey) {
        closeChat()
        viewModelScope.launch(io) { store.delete(key) }
    }

    fun deleteAll() {
        viewModelScope.launch(io) {
            store.deleteAll()
            journal.deleteAll()
            _message.value = app.getString(R.string.delete_all_done)
        }
    }

    fun messageShown() { _message.value = null }

    fun exportCsv(destination: Uri) = export(destination, R.plurals.export_done) { out ->
        val writer = out.bufferedWriter()
        exporter().export(store, writer).also { writer.flush() }
    }

    fun exportJournal(destination: Uri) = export(destination, R.plurals.export_journal_done, journal::exportZip)

    private fun export(destination: Uri, @PluralsRes done: Int, write: (OutputStream) -> Int) {
        viewModelScope.launch {
            val count = withContext(io) {
                runCatching { checkNotNull(app.contentResolver.openOutputStream(destination, "wt")).use(write) }.getOrNull()
            }
            _message.value = if (count == null) app.getString(R.string.export_failed)
            else app.resources.getQuantityString(done, count, count)
        }
    }

    private fun exporter() = CsvExporter(
        header = app.getString(R.string.csv_header),
        appName = { info(it).name },
        senderName = { if (it.fromMe) app.getString(R.string.you) else it.sender },
        reasonLabel = { app.getString(RemovalReason.label(it)) },
    )
}
