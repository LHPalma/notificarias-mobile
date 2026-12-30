package dev.lhpalma.notificarias.ui

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.lhpalma.notificarias.R
import dev.lhpalma.notificarias.data.HistoryRecord
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val brazil = Locale.forLanguageTag("pt-BR")
private val hourFormat = DateTimeFormatter.ofPattern("HH:mm")
private val fullFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
private val shortDayFormat = DateTimeFormatter.ofPattern("dd/MM")
private val longDayFormat = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", brazil)

private fun Long.toLocal(): ZonedDateTime = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault())

fun Long.toDay(): LocalDate = toLocal().toLocalDate()
fun Long.toHour(): String = toLocal().format(hourFormat)
fun Long.toFullTime(): String = toLocal().format(fullFormat)

/** The hour for today's messages, the day for older ones. */
fun Long.toShortTime(): String = if (toDay() == LocalDate.now()) toHour() else toLocal().format(shortDayFormat)

@Composable
fun dayLabel(day: LocalDate): String = when (day) {
    LocalDate.now() -> stringResource(R.string.today)
    LocalDate.now().minusDays(1) -> stringResource(R.string.yesterday)
    else -> day.format(longDayFormat).replaceFirstChar { it.titlecase(brazil) }
}

@Composable
fun HistoryRecord.displayText(): String = text.ifEmpty { if (threadId != null) stringResource(R.string.attachment) else "" }

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
fun AppIcon(app: AppInfo, size: Dp = 40.dp) {
    if (app.icon != null) {
        Image(app.icon, app.name, Modifier.size(size))
    } else {
        Box(Modifier.size(size).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), Alignment.Center) {
            Text(app.name.take(1).uppercase(), color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
fun EmptyMessage(text: String) = Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

@Composable
fun ConfirmDelete(title: String, body: String, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(body) },
    confirmButton = { TextButton({ onConfirm(); onDismiss() }) { Text(stringResource(R.string.delete)) } },
    dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
)
