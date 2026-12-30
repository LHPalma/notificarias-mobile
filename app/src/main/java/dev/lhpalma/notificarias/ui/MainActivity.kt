package dev.lhpalma.notificarias.ui

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.lhpalma.notificarias.capture.NotificationCaptureService

class MainActivity : ComponentActivity() {
    private val viewModel: HistoryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme { NotificariasApp(viewModel, ::requestAccess, ::openBatterySettings) }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshAccess()
    }

    private fun requestAccess() {
        val direct = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
            NotificationCaptureService.component(this).flattenToString(),
        )
        openFirst(direct, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    private fun openBatterySettings() =
        openFirst(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), Intent(Settings.ACTION_SETTINGS))

    /** Manufacturers do not always ship every settings screen. */
    private fun openFirst(vararg intents: Intent) {
        intents.firstOrNull { runCatching { startActivity(it) }.isSuccess }
    }
}
