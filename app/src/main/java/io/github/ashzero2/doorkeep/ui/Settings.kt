package io.github.ashzero2.doorkeep.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ashzero2.doorkeep.R
import io.github.ashzero2.doorkeep.core.State
import io.github.ashzero2.doorkeep.core.WAIT_GROWS

/** One thing blocking needs from Android. */
class Need(val title: Int, val body: Int, val on: Boolean, val open: () -> Unit)

@Composable
fun SettingsScreen(name: String, reason: String, you: () -> Unit, needs: List<Need>, wait: Int, warn: Int, setWait: (Int) -> Unit, setWarn: (Int) -> Unit, message: String?, version: String, save: () -> Unit, restore: () -> Unit, source: () -> Unit, licences: () -> Unit, nav: @Composable () -> Unit) = Page(nav = nav) {
    var asking by rememberSaveable { mutableStateOf("") }
    Title(stringResource(R.string.settings))
    Section(stringResource(R.string.settings_you), Modifier.padding(top = 24.dp, bottom = 4.dp))
    SettingRow(R.string.you_row, listOf(name, reason).filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { stringResource(R.string.you_row_empty) }, onClick = you)
    Section(stringResource(R.string.settings_door), Modifier.padding(top = 24.dp, bottom = 4.dp))
    SettingRow(R.string.wait_title, waitLabel(wait)) { asking = "wait" }
    SettingRow(R.string.warn_title, warnLabel(warn)) { asking = "warn" }
    if (asking == "wait") Options(R.string.wait_title, listOf(0, 3, 5, 10, 20, WAIT_GROWS), wait, { waitLabel(it) }, { asking = "" }, setWait)
    if (asking == "warn") Options(R.string.warn_title, listOf(0, 1, 2, 5), warn, { warnLabel(it) }, { asking = "" }, setWarn)
    Section(stringResource(R.string.settings_needs), Modifier.padding(top = 24.dp, bottom = 4.dp))
    needs.forEach { SettingRow(it.title, stringResource(it.body), it.on, it.open) }
    Section(stringResource(R.string.settings_data), Modifier.padding(top = 24.dp, bottom = 4.dp))
    // Above the rows, where it is on screen when the user comes back from choosing a file.
    if (message != null) Text(message, Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelMedium)
    SettingRow(R.string.backup_save, stringResource(R.string.backup_save_body), onClick = save)
    SettingRow(R.string.backup_restore, stringResource(R.string.backup_restore_body), onClick = restore)
    Section(stringResource(R.string.settings_about), Modifier.padding(top = 24.dp, bottom = 4.dp))
    SettingRow(R.string.source, stringResource(R.string.source_body, version), onClick = source)
    SettingRow(R.string.licences, stringResource(R.string.licences_body), onClick = licences)
}

@Composable
private fun waitLabel(seconds: Int) = when (seconds) {
    0 -> stringResource(R.string.wait_none)
    WAIT_GROWS -> stringResource(R.string.wait_grows)
    else -> pluralStringResource(R.plurals.seconds, seconds, seconds)
}

@Composable
private fun warnLabel(minutes: Int) = if (minutes == 0) stringResource(R.string.warn_none) else pluralStringResource(R.plurals.warn_before, minutes, minutes)

/** One choice from a few. Picking one is enough, so there is no button to confirm. */
@Composable
private fun Options(title: Int, values: List<Int>, now: Int, label: @Composable (Int) -> String, close: () -> Unit, pick: (Int) -> Unit) = AlertDialog(close,
    confirmButton = { QuietButton(stringResource(R.string.cancel), onClick = close) },
    title = { Text(stringResource(title), style = MaterialTheme.typography.headlineSmall) },
    text = {
        Column(Modifier.selectableGroup().scrollable()) {
            values.forEach { v ->
                Row(Modifier.fillMaxWidth().selectable(v == now, role = Role.RadioButton) { pick(v); close() }.heightIn(min = 52.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    RadioButton(v == now, null)
                    Text(label(v), color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }, containerColor = MaterialTheme.colorScheme.background)

/** A tick with the word, so it doesn't depend on colour. */
@Composable
fun IsOn() = Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(painterResource(R.drawable.ic_check), null, Modifier.size(22.dp), Color.Unspecified)
    Text(stringResource(R.string.on), color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelMedium)
}

/** [on] is null for rows that are only an action. */
@Composable
private fun SettingRow(title: Int, body: String, on: Boolean? = null, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 60.dp).padding(vertical = 6.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium)
            Soft(body, style = MaterialTheme.typography.bodySmall)
        }
        if (on == true) IsOn()
        if (on == false) Text(stringResource(R.string.fix), Modifier.background(colorResource(R.color.accent), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp), colorResource(R.color.on_accent), style = MaterialTheme.typography.labelMedium)
    }

@Composable
fun RestoreDialog(backup: State, close: () -> Unit, restore: () -> Unit) = Ask(stringResource(R.string.backup_ask), close, restore, R.string.backup_replace) {
    val limits = pluralStringResource(R.plurals.backup_limits, backup.limits.size, backup.limits.size)
    val modes = pluralStringResource(R.plurals.backup_modes, backup.modes.size, backup.modes.size)
    Text(stringResource(R.string.backup_ask_body, limits, modes), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun Licences(texts: List<Pair<Int, String>>, back: () -> Unit) = Page(back) {
    Title(stringResource(R.string.licences))
    Soft(stringResource(R.string.licences_intro), Modifier.padding(top = 12.dp))
    texts.forEach { (title, text) ->
        Text(stringResource(title), Modifier.padding(top = 28.dp, bottom = 8.dp), MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium)
        Soft(text, style = MaterialTheme.typography.bodySmall)
    }
}
