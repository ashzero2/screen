package io.github.ashzero2.doorkeep.ui

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ashzero2.doorkeep.R
import io.github.ashzero2.doorkeep.Store
import io.github.ashzero2.doorkeep.core.Now
import io.github.ashzero2.doorkeep.core.PASSES_A_DAY
import io.github.ashzero2.doorkeep.core.PASS_MINUTES
import io.github.ashzero2.doorkeep.core.REQUEST_STEPS
import io.github.ashzero2.doorkeep.core.State
import io.github.ashzero2.doorkeep.core.WAIT_GROWS
import io.github.ashzero2.doorkeep.core.changeRequestWait
import io.github.ashzero2.doorkeep.core.requestWaitLocked

/**
 * One thing blocking needs from Android. [info] says why. [hint] is what to look for on the next
 * screen. A [manual] one can't be checked, so the user says when it is done.
 */
class Need(
    val icon: Int,
    val title: String,
    val info: String,
    val on: Boolean,
    val hint: String = "",
    val manual: Boolean = false,
    val open: () -> Unit,
)

@Composable
fun SettingsScreen(
    state: State,
    now: Now,
    needs: List<Need>,
    message: String?,
    version: String,
    set: ((State) -> State) -> Unit,
    you: () -> Unit,
    permissions: () -> Unit,
    save: () -> Unit,
    restore: () -> Unit,
    source: () -> Unit,
    licences: () -> Unit,
    saveLog: () -> Unit,
    clearLog: () -> Unit,
    nav: @Composable () -> Unit,
) =
    Page(nav = nav) {
        var asking by rememberSaveable { mutableStateOf("") }
        // Switching off and on again gives back the same time.
        val lastWait = lastOn("lastWait", state.wait, State().wait)
        val lastWarn = lastOn("lastWarn", state.warn, State().warn)
        val lastRequest = lastOn("lastRequest", state.requestWait, State().requestWait)
        // With the passes gone, an easier choice would be a way round the door.
        val passesGone = state.passesLeft(now) <= 0
        val requestLocked = { minutes: Int -> requestWaitLocked(minutes, state, now) }
        Title(stringResource(R.string.settings))
        // At the top, where it is on screen when the user comes back from choosing a file.
        if (message != null)
            Text(
                message,
                Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.labelMedium,
            )
        Group(Modifier.padding(top = 14.dp)) {
            GroupRow(
                R.drawable.ic_person,
                state.name.ifEmpty { stringResource(R.string.you_row) },
                if (state.reason.isEmpty()) stringResource(R.string.you_row_empty)
                else stringResource(R.string.you_row_reason, state.reason),
                you,
            )
        }
        val head = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp)
        Section(stringResource(R.string.settings_door), head)
        Group {
            GroupRow(
                R.drawable.ic_timer,
                stringResource(R.string.wait_title),
                waitLabel(state.wait),
                { asking = "wait" },
            ) {
                Toggle(state.wait != 0, R.string.wait_title) { on ->
                    set { it.copy(wait = if (on) lastWait else 0) }
                }
            }
            GroupRow(
                R.drawable.ic_notifications,
                stringResource(R.string.warn_title),
                warnLabel(state.warn),
                { asking = "warn" },
            ) {
                Toggle(state.warn != 0, R.string.warn_title) { on ->
                    set { it.copy(warn = if (on) lastWarn else 0) }
                }
            }
            GroupRow(
                R.drawable.ic_hourglass,
                stringResource(R.string.request_title),
                requestLabel(state.requestWait),
                { asking = "request" },
            ) {
                Toggle(
                    state.requestWait != 0,
                    R.string.request_title,
                    state.requestWait != 0 || !requestLocked(lastRequest),
                ) { on ->
                    // Switching it off couldn't be undone today, so say that first.
                    if (passesGone) asking = "request"
                    else set { changeRequestWait(if (on) lastRequest else 0, it) }
                }
            }
        }
        Section(stringResource(R.string.settings_app), head)
        Group {
            val off = needs.filter { !it.on && !it.manual }
            off.forEach {
                GroupRow(it.icon, it.title, it.hint, it.open) {
                    Tag(stringResource(R.string.fix), tint(R.color.accent), tint(R.color.on_accent))
                }
            }
            if (off.isEmpty())
                GroupRow(
                    R.drawable.ic_permissions,
                    stringResource(R.string.permissions),
                    needs
                        .find { !it.on }
                        ?.let { stringResource(R.string.permissions_check, it.title) }
                        ?: stringResource(R.string.permissions_on),
                    permissions,
                )
            // Android takes colours from the wallpaper from version 12.
            if (Build.VERSION.SDK_INT >= 31)
                GroupRow(R.drawable.ic_palette, stringResource(R.string.wallpaper)) {
                    Toggle(state.wallpaper, R.string.wallpaper) { on ->
                        set { it.copy(wallpaper = on) }
                    }
                }
            GroupRow(
                R.drawable.ic_save,
                stringResource(R.string.backup),
                onClick = { asking = "backup" },
            )
            GroupRow(
                R.drawable.ic_info,
                stringResource(R.string.about),
                stringResource(R.string.source_body, version),
                { asking = "about" },
            )
        }
        val close = { asking = "" }
        when (asking) {
            "wait" ->
                Options(
                    R.string.wait_title,
                    listOf(0, 3, 5, 10, 20, WAIT_GROWS),
                    state.wait,
                    { waitLabel(it) },
                    close,
                ) { v ->
                    set { it.copy(wait = v) }
                }
            "warn" ->
                Options(
                    R.string.warn_title,
                    listOf(0, 1, 2, 5),
                    state.warn,
                    { warnLabel(it) },
                    close,
                    stringResource(R.string.warn_about),
                ) { v ->
                    set { it.copy(warn = v) }
                }
            "request" ->
                Options(
                    R.string.request_title,
                    listOf(0) + REQUEST_STEPS,
                    state.requestWait,
                    { requestLabel(it) },
                    close,
                    stringResource(R.string.request_about, PASSES_A_DAY, PASS_MINUTES) +
                        if (passesGone) " " + stringResource(R.string.request_locked) else "",
                    { !requestLocked(it) },
                ) { v ->
                    set { changeRequestWait(v, it) }
                }
            "backup" ->
                Actions(
                    R.string.backup,
                    close,
                    listOf(
                        Triple(R.string.backup_save, R.string.backup_save_body, save),
                        Triple(R.string.backup_restore, R.string.backup_restore_body, restore),
                    ),
                )
            "about" ->
                Actions(
                    R.string.about,
                    close,
                    listOf(
                        Triple(R.string.source, R.string.source_where, source),
                        Triple(R.string.licences, R.string.licences_body, licences),
                        Triple(R.string.log_save, R.string.log_save_body, saveLog),
                        Triple(R.string.log_clear, R.string.log_clear_body, clearLog),
                    ),
                )
        }
    }

/** The last value of a setting that wasn't off, or [first]. Kept after leaving Settings. */
@Composable
private fun lastOn(key: String, now: Int, first: Int): Int {
    val prefs = Store.prefs(LocalContext.current)
    LaunchedEffect(now) { if (now != 0) prefs.edit().putInt(key, now).apply() }
    return if (now != 0) now else prefs.getInt(key, first)
}

@Composable
private fun Toggle(
    on: Boolean,
    label: Int,
    enabled: Boolean = true,
    change: (Boolean) -> Unit,
) {
    val name = stringResource(label)
    Switch(on, change, Modifier.semantics { contentDescription = name }, enabled = enabled)
}

/** A few things to do, each with a line about it. */
@Composable
private fun Actions(title: Int, close: () -> Unit, actions: List<Triple<Int, Int, () -> Unit>>) =
    AlertDialog(
        close,
        confirmButton = { QuietButton(stringResource(R.string.cancel), onClick = close) },
        title = { Text(stringResource(title), style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(Modifier.scrollable()) {
                actions.forEach { (name, body, run) ->
                    Column(
                        Modifier.fillMaxWidth()
                            .clickable(role = Role.Button) {
                                close()
                                run()
                            }
                            .heightIn(min = 60.dp)
                            .padding(vertical = 8.dp),
                        Arrangement.Center,
                    ) {
                        Text(
                            stringResource(name),
                            color = MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Soft(stringResource(body), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    )

@Composable
private fun waitLabel(seconds: Int) =
    when (seconds) {
        0 -> stringResource(R.string.wait_none)
        WAIT_GROWS -> stringResource(R.string.wait_grows)
        else -> pluralStringResource(R.plurals.seconds, seconds, seconds)
    }

@Composable
private fun warnLabel(minutes: Int) =
    if (minutes == 0) stringResource(R.string.warn_none)
    else pluralStringResource(R.plurals.warn_before, minutes, minutes)

@Composable
private fun requestLabel(minutes: Int) =
    if (minutes == 0) stringResource(R.string.request_none)
    else pluralStringResource(R.plurals.request_wait, minutes, minutes)

/** One choice from a few. Picking one is enough, so there is no button to confirm. */
@Composable
private fun Options(
    title: Int,
    values: List<Int>,
    now: Int,
    label: @Composable (Int) -> String,
    close: () -> Unit,
    about: String = "",
    allowed: (Int) -> Boolean = { true },
    pick: (Int) -> Unit,
) =
    AlertDialog(
        close,
        confirmButton = { QuietButton(stringResource(R.string.cancel), onClick = close) },
        title = { Text(stringResource(title), style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(Modifier.selectableGroup().scrollable()) {
                if (about.isNotEmpty()) Soft(about, Modifier.padding(bottom = 8.dp))
                values.forEach { v ->
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(v == now, allowed(v), Role.RadioButton) {
                                pick(v)
                                close()
                            }
                            .heightIn(min = 52.dp),
                        Arrangement.spacedBy(12.dp),
                        Alignment.CenterVertically,
                    ) {
                        RadioButton(v == now, null, enabled = allowed(v))
                        Text(
                            label(v),
                            color =
                                if (allowed(v)) MaterialTheme.colorScheme.onBackground
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    )

@Composable
fun RestoreDialog(backup: State, close: () -> Unit, restore: () -> Unit) =
    Ask(stringResource(R.string.backup_ask), close, restore, R.string.backup_replace) {
        val limits =
            pluralStringResource(R.plurals.backup_limits, backup.limits.size, backup.limits.size)
        val modes =
            pluralStringResource(R.plurals.backup_modes, backup.modes.size, backup.modes.size)
        Text(
            stringResource(R.string.backup_ask_body, limits, modes),
            Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodyMedium,
        )
    }

@Composable
fun Licences(texts: List<Pair<Int, String>>, back: () -> Unit) =
    Page(back) {
        Title(stringResource(R.string.licences))
        Soft(stringResource(R.string.licences_intro), Modifier.padding(top = 12.dp))
        texts.forEach { (title, text) ->
            Text(
                stringResource(title),
                Modifier.padding(top = 28.dp, bottom = 8.dp),
                MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleMedium,
            )
            Soft(text, style = MaterialTheme.typography.bodySmall)
        }
    }
