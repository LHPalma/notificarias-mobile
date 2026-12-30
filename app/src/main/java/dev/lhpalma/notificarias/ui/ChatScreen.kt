package dev.lhpalma.notificarias.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.lhpalma.notificarias.R
import dev.lhpalma.notificarias.data.HistoryRecord
import dev.lhpalma.notificarias.data.RemovalReason

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: ChatState,
    app: AppInfo,
    onBack: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    onDelete: (HistoryRecord) -> Unit = {},
    onDeleteConversation: () -> Unit = {},
) {
    var expanded by rememberSaveable(state.key.threadId) { mutableStateOf<Long?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            state.title.ifEmpty { stringResource(R.string.unnamed_conversation) },
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(app.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = { TextButton(onBack) { Text(stringResource(R.string.back)) } },
                actions = { TextButton({ confirmDelete = true }) { Text(stringResource(R.string.delete)) } },
            )
        },
    ) { padding ->
        if (state.messages.isEmpty()) {
            Box(Modifier.padding(padding)) { EmptyMessage(stringResource(R.string.empty_no_access)) }
        } else {
            // Reversed: opens at the newest message and loads older ones when scrolling up.
            LazyColumn(
                Modifier.padding(padding).fillMaxSize(),
                reverseLayout = true,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(state.messages, key = { _, message -> message.id }) { index, message ->
                    val older = state.messages.getOrNull(index + 1)
                    val startsDay = older == null || older.sentAt.toDay() != message.sentAt.toDay()
                    val showSender = !message.fromMe && message.sender.isNotEmpty() && message.sender != state.title &&
                        (startsDay || older.sender != message.sender)
                    Column {
                        if (startsDay) DayDivider(message)
                        Bubble(message, showSender, expanded == message.id, { onDelete(message) }) {
                            expanded = if (expanded == message.id) null else message.id
                        }
                    }
                }
                if (state.hasMore) item(key = "more") { LaunchedEffect(state.messages.size) { onLoadMore() } }
            }
        }
    }

    if (confirmDelete) ConfirmDelete(
        stringResource(R.string.delete_conversation_title), stringResource(R.string.cannot_undo),
        { confirmDelete = false }, onDeleteConversation,
    )
}

@Composable
private fun DayDivider(message: HistoryRecord) = Text(
    dayLabel(message.sentAt.toDay()),
    Modifier.fillMaxWidth().padding(vertical = 12.dp),
    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
)

@Composable
private fun Bubble(message: HistoryRecord, showSender: Boolean, expanded: Boolean, onDelete: () -> Unit, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val (background, content) = when {
        message.isMissing -> colors.errorContainer to colors.onErrorContainer
        message.fromMe -> colors.primaryContainer to colors.onPrimaryContainer
        else -> colors.surfaceContainerHigh to colors.onSurface
    }
    Box(Modifier.fillMaxWidth(), if (message.fromMe) Alignment.CenterEnd else Alignment.CenterStart) {
        Surface(color = background, contentColor = content, shape = MaterialTheme.shapes.large) {
            Column(Modifier.clickable(onClick = onClick).widthIn(max = 300.dp).padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (showSender) Text(message.sender, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Text(message.displayText())
                if (message.isMissing) Text(
                    stringResource(RemovalReason.label(message.removalReason!!)),
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                )
                if (expanded) RecordDetails(message, onDelete)
                else Text(message.sentAt.toHour(), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
