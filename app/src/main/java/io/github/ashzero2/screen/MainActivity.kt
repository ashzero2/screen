package io.github.ashzero2.screen

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ashzero2.screen.ui.*

/** What stands between the user and working blocking. */
private enum class Step { USAGE, OVERLAY, READY }

class MainActivity : ComponentActivity() {
    private var step by mutableStateOf(Step.USAGE)
    private var limited by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ScreenTheme { StatusScreen(step, limited, ::openSettings) } }
    }

    // Permissions are granted in Settings, so look again each time the user comes back.
    override fun onResume() {
        super.onResume()
        step = when {
            !hasUsageAccess(this) -> Step.USAGE
            !Settings.canDrawOverlays(this) -> Step.OVERLAY
            else -> Step.READY
        }
        limited = Store.state(this).limits.size
        if (step == Step.READY && BlockerService.running == null) BlockerService.start(this)
    }

    private fun openSettings() = startActivity(
        if (step == Step.USAGE) Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        else Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
}

@Composable
private fun StatusScreen(step: Step, limited: Int, openSettings: () -> Unit) {
    val type = MaterialTheme.typography
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(24.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            KeeperArt(if (step == Step.READY) Keeper.HAPPY else Keeper.ASKING, 300.dp, Modifier.align(Alignment.CenterHorizontally))
            Text(stringResource(when (step) {
                Step.USAGE -> R.string.usage_title
                Step.OVERLAY -> R.string.overlay_title
                Step.READY -> R.string.ready_title
            }), Modifier.padding(top = 32.dp).semantics { heading() }, MaterialTheme.colorScheme.onBackground, style = type.headlineMedium)
            Text(when (step) {
                Step.USAGE -> stringResource(R.string.usage_body)
                Step.OVERLAY -> stringResource(R.string.overlay_body)
                Step.READY -> if (limited == 0) stringResource(R.string.ready_none) else pluralStringResource(R.plurals.ready_some, limited, limited)
            }, Modifier.padding(top = 14.dp), soft, style = type.bodyLarge)
            if (step != Step.READY) Text(
                stringResource(R.string.find_row, stringResource(R.string.app_name),
                    stringResource(if (step == Step.USAGE) R.string.usage_place else R.string.overlay_place)),
                Modifier.padding(vertical = 24.dp), MaterialTheme.colorScheme.onBackground, style = type.titleMedium)
        }
        if (step != Step.READY) MainButton(stringResource(R.string.open_settings), openSettings)
    }
}
