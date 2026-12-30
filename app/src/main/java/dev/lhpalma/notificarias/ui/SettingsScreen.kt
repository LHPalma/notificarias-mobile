package dev.lhpalma.notificarias.ui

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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.lhpalma.notificarias.R
import dev.lhpalma.notificarias.data.AppSettings.Companion.KEEP_FOREVER

private val retentionOptions = listOf(KEEP_FOREVER, 30, 90, 365)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    packages: List<String>,
    ignored: Set<String>,
    retentionDays: Int,
    appInfo: (String) -> AppInfo,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    onBack: () -> Unit = {},
    onRetention: (Int) -> Unit = {},
    onExport: () -> Unit = {},
    onExportJournal: () -> Unit = {},
    onDeleteAll: () -> Unit = {},
    onIgnore: (String, Boolean) -> Unit = { _, _ -> },
    onBatterySettings: () -> Unit = {},
) {
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var confirmRetention by remember { mutableStateOf<Int?>(null) }
    val apps = remember(packages) { packages.map(appInfo).sortedBy { it.name.lowercase() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = { TextButton(onBack) { Text(stringResource(R.string.back)) } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { SectionTitle(stringResource(R.string.keep_for)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(retentionOptions) { days ->
                        FilterChip(
                            selected = retentionDays == days,
                            onClick = {
                                if (days == KEEP_FOREVER) onRetention(days) else if (days != retentionDays) confirmRetention = days
                            },
                            label = {
                                Text(if (days == KEEP_FOREVER) stringResource(R.string.keep_forever) else stringResource(R.string.keep_days, days))
                            },
                        )
                    }
                }
            }
            item { SectionTitle(stringResource(R.string.background)) }
            item {
                Section {
                    Note(stringResource(R.string.battery_body))
                    OutlinedButton(onBatterySettings) { Text(stringResource(R.string.battery_button)) }
                }
            }
            item { SectionTitle(stringResource(R.string.data)) }
            item {
                Section {
                    Note(stringResource(R.string.export_warning))
                    Button(onExport) { Text(stringResource(R.string.export_csv)) }
                    Note(stringResource(R.string.journal_note))
                    OutlinedButton(onExportJournal) { Text(stringResource(R.string.export_journal)) }
                    OutlinedButton({ confirmDeleteAll = true }) { Text(stringResource(R.string.delete_all)) }
                }
            }
            item { SectionTitle(stringResource(R.string.saved_apps)) }
            if (apps.isEmpty()) item { Section { Note(stringResource(R.string.saved_apps_empty)) } }
            items(apps, key = { it.packageName }) { app ->
                val saved = app.packageName !in ignored
                Row(
                    Modifier.fillMaxWidth()
                        .toggleable(saved, role = Role.Switch) { onIgnore(app.packageName, !it) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(app, 32.dp)
                    Text(app.name, Modifier.weight(1f))
                    Switch(saved, onCheckedChange = null)
                }
            }
        }
    }

    if (confirmDeleteAll) ConfirmDelete(
        stringResource(R.string.delete_all_title), stringResource(R.string.cannot_undo), { confirmDeleteAll = false }, onDeleteAll,
    )
    confirmRetention?.let { days ->
        ConfirmDelete(
            stringResource(R.string.keep_days_title, days), stringResource(R.string.keep_days_body), { confirmRetention = null },
        ) { onRetention(days) }
    }
}

@Composable
private fun SectionTitle(title: String) = Column {
    HorizontalDivider(Modifier.padding(top = 16.dp))
    Text(title, Modifier.padding(16.dp, 12.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Section(content: @Composable () -> Unit) =
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
