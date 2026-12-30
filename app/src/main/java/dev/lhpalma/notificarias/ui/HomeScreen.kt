package dev.lhpalma.notificarias.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.lhpalma.notificarias.R
import dev.lhpalma.notificarias.data.Conversation
import dev.lhpalma.notificarias.data.HistoryRecord
import dev.lhpalma.notificarias.data.RemovalReason
import dev.lhpalma.notificarias.data.ThreadKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeState,
    filter: HistoryFilter,
    hasAccess: Boolean,
    tab: Int,
    appInfo: (String) -> AppInfo,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    onTab: (Int) -> Unit = {},
    onSearch: (String) -> Unit = {},
    onSelectApp: (String?) -> Unit = {},
    onOpen: (ThreadKey) -> Unit = {},
    onLoadMore: () -> Unit = {},
    onDelete: (HistoryRecord) -> Unit = {},
    onSettings: () -> Unit = {},
    onRequestAccess: () -> Unit = {},
) = Scaffold(
    topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.app_name)) },
            actions = { TextButton(onSettings) { Text(stringResource(R.string.settings)) } },
        )
    },
    snackbarHost = { SnackbarHost(snackbar) },
) { padding ->
    Column(Modifier.padding(padding).fillMaxSize()) {
        if (!hasAccess) AccessCard(onRequestAccess)
        SearchField(filter.query, onSearch)
        if (state.apps.isNotEmpty()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(filter.packageName == null, { onSelectApp(null) }, { Text(stringResource(R.string.filter_all)) }) }
                items(state.apps, key = { it.packageName }) { app ->
                    val selected = filter.packageName == app.packageName
                    FilterChip(selected, { onSelectApp(if (selected) null else app.packageName) }, { Text(appInfo(app.packageName).name) })
                }
            }
        }
        PrimaryTabRow(tab) {
            Tab(tab == 0, { onTab(0) }, text = { Text(stringResource(R.string.tab_conversations)) })
            Tab(tab == 1, { onTab(1) }, text = { Text(stringResource(R.string.tab_others)) })
        }

        val isEmpty = if (tab == 0) state.conversations.isEmpty() else state.others.isEmpty()
        when {
            state.loading -> Unit
            isEmpty -> EmptyMessage(
                stringResource(
                    when {
                        filter.isActive -> R.string.empty_filtered
                        hasAccess -> R.string.empty_ready
                        else -> R.string.empty_no_access
                    }
                )
            )
            tab == 0 -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(state.conversations, key = { "${it.key.packageName}|${it.key.threadId}" }) {
                    ConversationRow(it, appInfo(it.key.packageName)) { onOpen(it.key) }
                }
            }
            else -> OthersList(state, appInfo, onLoadMore, onDelete)
        }
    }
}

@Composable
private fun SearchField(query: String, onSearch: (String) -> Unit) = OutlinedTextField(
    value = query,
    onValueChange = onSearch,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    placeholder = { Text(stringResource(R.string.search_hint)) },
    trailingIcon = { if (query.isNotEmpty()) TextButton({ onSearch("") }) { Text(stringResource(R.string.clear)) } },
    singleLine = true,
)

@Composable
private fun AccessCard(onRequest: () -> Unit) = Card(Modifier.fillMaxWidth().padding(16.dp)) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.access_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.access_body))
        Button(onRequest) { Text(stringResource(R.string.access_button)) }
    }
}

@Composable
private fun ConversationRow(conversation: Conversation, app: AppInfo, onClick: () -> Unit) {
    val last = conversation.last
    // In a private chat the sender is the title itself, so repeating it adds nothing.
    val author = when {
        last.fromMe -> stringResource(R.string.you)
        last.sender.isEmpty() || last.sender == conversation.title -> null
        else -> last.sender
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(app)
        Column(Modifier.weight(1f)) {
            TitleAndTime(conversation.title.ifEmpty { stringResource(R.string.unnamed_conversation) }, last.sentAt.toShortTime(), 1)
            Text(
                listOfNotNull(author, last.displayText()).joinToString(": "),
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (conversation.missingCount > 0) Text(
                pluralStringResource(R.plurals.missing_count, conversation.missingCount, conversation.missingCount),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun TitleAndTime(title: String, time: String, maxLines: Int) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    Text(time, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun OthersList(state: HomeState, appInfo: (String) -> AppInfo, onLoadMore: () -> Unit, onDelete: (HistoryRecord) -> Unit) {
    val byDay = remember(state.others) { state.others.groupBy { it.sentAt.toDay() } }
    var expanded by rememberSaveable { mutableStateOf<Long?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        byDay.forEach { (day, records) ->
            stickyHeader(key = day.toString()) {
                Text(
                    dayLabel(day),
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                )
            }
            items(records, key = { it.id }) { record ->
                OtherRow(record, appInfo(record.packageName), expanded == record.id, { onDelete(record) }) {
                    expanded = if (expanded == record.id) null else record.id
                }
            }
        }
        if (state.hasMoreOthers) item(key = "more") { LaunchedEffect(state.others.size) { onLoadMore() } }
    }
}

@Composable
private fun OtherRow(record: HistoryRecord, app: AppInfo, expanded: Boolean, onDelete: () -> Unit, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    AppIcon(app)
    Column(Modifier.weight(1f)) {
        TitleAndTime(record.title.ifEmpty { app.name }, record.sentAt.toHour(), if (expanded) Int.MAX_VALUE else 1)
        if (expanded) {
            SelectionContainer { Text(record.text) }
            RecordDetails(record, onDelete)
        } else if (record.text.isNotEmpty()) {
            Text(record.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun RecordDetails(record: HistoryRecord, onDelete: () -> Unit) = Column {
    val style = MaterialTheme.typography.bodySmall
    Text(stringResource(R.string.detail_received, record.sentAt.toFullTime()), style = style)
    if (record.removedAt != null && record.removalReason != null) {
        Text(
            stringResource(R.string.detail_removed, stringResource(RemovalReason.label(record.removalReason)), record.removedAt.toFullTime()),
            style = style,
        )
    }
    if (record.removalReason == RemovalReason.VANISHED) Text(stringResource(R.string.vanished_explanation), style = style)
    TextButton(onDelete, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.delete_record)) }
}
