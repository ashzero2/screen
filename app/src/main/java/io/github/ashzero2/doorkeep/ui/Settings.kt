package io.github.ashzero2.doorkeep.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ashzero2.doorkeep.R
import io.github.ashzero2.doorkeep.core.State

/** One thing blocking needs from Android. */
class Need(val title: Int, val body: Int, val on: Boolean, val open: () -> Unit)

@Composable
fun SettingsScreen(needs: List<Need>, message: String?, version: String, back: () -> Unit, save: () -> Unit, restore: () -> Unit, source: () -> Unit, licences: () -> Unit) = Page(back) {
    Title(stringResource(R.string.settings))
    Section(stringResource(R.string.settings_needs), Modifier.padding(top = 24.dp, bottom = 4.dp))
    needs.forEach { SettingRow(it.title, stringResource(it.body), it.on, it.open) }
    Section(stringResource(R.string.settings_data), Modifier.padding(top = 24.dp, bottom = 4.dp))
    SettingRow(R.string.backup_save, stringResource(R.string.backup_save_body), onClick = save)
    SettingRow(R.string.backup_restore, stringResource(R.string.backup_restore_body), onClick = restore)
    if (message != null) Text(message, Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelMedium)
    Section(stringResource(R.string.settings_about), Modifier.padding(top = 24.dp, bottom = 4.dp))
    SettingRow(R.string.source, stringResource(R.string.source_body, version), onClick = source)
    SettingRow(R.string.licences, stringResource(R.string.licences_body), onClick = licences)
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
        if (on == true) Text(stringResource(R.string.on), color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelMedium)
        // Dark text on yellow in both themes.
        if (on == false) Text(stringResource(R.string.fix), Modifier.background(colorResource(R.color.open), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp), Color(0xFF12343B), style = MaterialTheme.typography.labelMedium)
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
