package dev.lhpalma.notificarias.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate

/** Connects the view model to the screens, which only know about plain state. */
@Composable
fun NotificariasApp(viewModel: HistoryViewModel, onRequestAccess: () -> Unit, onBatterySettings: () -> Unit) {
    val home by viewModel.home.collectAsStateWithLifecycle()
    val chat by viewModel.chat.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val hasAccess by viewModel.hasAccess.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val screens = rememberSaveableStateHolder()

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); viewModel.messageShown() }
    }

    val openChat = chat
    when {
        showSettings -> {
            val ignored by viewModel.ignoredPackages.collectAsStateWithLifecycle()
            val retention by viewModel.retentionDays.collectAsStateWithLifecycle()
            val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
                uri?.let(viewModel::exportCsv)
            }
            val journalExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
                uri?.let(viewModel::exportJournal)
            }
            BackHandler { showSettings = false }
            SettingsScreen(
                packages = (home.apps.map { it.packageName } + ignored).distinct(),
                ignored = ignored,
                retentionDays = retention,
                appInfo = viewModel::info,
                snackbar = snackbar,
                onBack = { showSettings = false },
                onRetention = viewModel::setRetention,
                onExport = { exporter.launch("notificarias-${LocalDate.now()}.csv") },
                onExportJournal = { journalExporter.launch("notificarias-journal-${LocalDate.now()}.zip") },
                onDeleteAll = viewModel::deleteAll,
                onIgnore = viewModel::setIgnored,
                onBatterySettings = onBatterySettings,
            )
        }
        openChat != null -> {
            BackHandler(onBack = viewModel::closeChat)
            ChatScreen(
                state = openChat,
                app = viewModel.info(openChat.key.packageName),
                onBack = viewModel::closeChat,
                onLoadMore = viewModel::loadMoreMessages,
                onDelete = viewModel::delete,
                onDeleteConversation = { viewModel.deleteConversation(openChat.key) },
            )
        }
        // Keeps the scroll position while a conversation is open.
        else -> screens.SaveableStateProvider("home") {
            HomeScreen(
                state = home,
                filter = filter,
                hasAccess = hasAccess,
                tab = tab,
                appInfo = viewModel::info,
                snackbar = snackbar,
                onTab = { tab = it },
                onSearch = viewModel::search,
                onSelectApp = viewModel::selectApp,
                onOpen = viewModel::open,
                onLoadMore = viewModel::loadMoreOthers,
                onDelete = viewModel::delete,
                onSettings = { showSettings = true },
                onRequestAccess = onRequestAccess,
            )
        }
    }
}
