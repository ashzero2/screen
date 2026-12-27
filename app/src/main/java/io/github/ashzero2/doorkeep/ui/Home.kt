package io.github.ashzero2.doorkeep.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.ashzero2.doorkeep.R
import io.github.ashzero2.doorkeep.clock
import io.github.ashzero2.doorkeep.core.*

private const val MOST_ROWS = 6

/** Something about keeping the blocker alive that only the user can fix. */
sealed interface Note {
    /** The phone shut the blocker down. [background] is true when it already had permission to keep running. */
    data class Stopped(val at: Long, val millis: Long, val background: Boolean) : Note
    data object Background : Note
    data object Notifications : Note
}

@Composable
private fun NoteCard(note: Note, act: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    Surface(Modifier.fillMaxWidth().padding(top = 20.dp), RoundedCornerShape(18.dp), colorResource(R.color.surface)) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
            Text(when (note) {
                is Note.Stopped -> {
                    val minutes = (note.millis / 60_000).toInt()
                    stringResource(R.string.note_stopped, if (minutes < 60) pluralStringResource(R.plurals.minutes, minutes, minutes)
                        else pluralStringResource(R.plurals.hours, minutes / 60, minutes / 60))
                }
                Note.Background -> stringResource(R.string.note_background)
                Note.Notifications -> stringResource(R.string.note_notifications)
            }, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium)
            Soft(when (note) {
                is Note.Stopped -> stringResource(if (note.background) R.string.note_stopped_body_phone else R.string.note_stopped_body,
                    DateUtils.formatDateTime(context, note.at, DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY))
                Note.Background -> stringResource(R.string.note_background_body)
                Note.Notifications -> stringResource(R.string.note_notifications_body)
            }, Modifier.padding(top = 4.dp), MaterialTheme.typography.bodySmall)
            FlowRow(Modifier.offset(x = (-12).dp)) {
                QuietButton(stringResource(when {
                    note is Note.Stopped && note.background -> R.string.note_phone_steps
                    note == Note.Notifications -> R.string.note_allow_notifications
                    else -> R.string.note_keep_running
                }), onClick = act)
                QuietButton(stringResource(if (note is Note.Stopped) R.string.dismiss else R.string.not_now), onClick = close)
            }
        }
    }
}

/** [names] holds the limited or closed apps that are still installed. */
@Composable
fun Home(
    state: State, now: Now, names: Map<String, String>, blocking: Boolean, edit: (String) -> Unit, add: () -> Unit,
    fix: () -> Unit, blockNow: () -> Unit,
    note: Note?, act: (Note) -> Unit, closeNote: (Note) -> Unit, nav: @Composable () -> Unit,
) {
    val context = LocalContext.current
    // Apps with a limit come first: they are the ones that can be tapped.
    val limits = state.limitsOn(now.local.toLocalDate()).filterKeys { it in names }
    val closures = if (blocking) state.closures(now) else emptyList()
    val (closed, open) = names.keys.sortedWith(compareBy({ it !in limits }, { names.getValue(it).lowercase() }))
        .partition { blocking && decide(it, state, now) is Decision.Block }
        .let { (closed, open) -> closed to open.filter { it in limits } }

    @Composable
    fun detail(pkg: String): String {
        if (!blocking) return stringResource(R.string.row_off)
        val decision = decide(pkg, state, now)
        (decision as? Decision.Block)?.by?.let { return stringResource(R.string.row_until, clock(context, it.until)) }
        val limit = limits[pkg] ?: return ""
        val left = (limit.opens - state.opensUsed(pkg, now)).coerceAtLeast(0)
        val session = state.timeLeft(pkg, now) ?: 0
        val status = when (decision) {
            is Decision.Block -> stringResource(R.string.row_midnight)
            Decision.Allow -> ((session + 59_999) / 60_000).toInt().let { pluralStringResource(R.plurals.row_running, it, it) }
            is Decision.Pause -> if (limit.daily) stringResource(R.string.row_daily, duration(((limit.minutes * 60_000L - state.spentOn(pkg, now) + 59_999) / 60_000).toInt()), duration(limit.minutes))
                else pluralStringResource(R.plurals.row_left, limit.opens, left, limit.opens, limit.minutes)
        }
        val waiting = state.later[pkg] ?: return status
        return status + " " + stringResource(if (waiting.limit == null) R.string.row_ends else R.string.row_changes)
    }

    val main = closures.maxByOrNull { it.until }
    Page(nav = nav, bottom = {
        when {
            !blocking -> MainButton(stringResource(R.string.home_fix), fix)
            limits.isEmpty() -> MainButton(stringResource(R.string.home_add), add)
            closures.none { it.mode == 0 } -> MainButton(stringResource(R.string.block_now), blockNow)
        }
        if (blocking && limits.isNotEmpty()) Soft(stringResource(R.string.home_working), Modifier.fillMaxWidth(), MaterialTheme.typography.bodySmall)
    }) {
        val room = (roomForKeeper() * 0.5f).toInt()
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
            Title(when {
                !blocking -> stringResource(R.string.home_off)
                main != null -> stringResource(R.string.home_mode_on, main.name.ifEmpty { stringResource(R.string.block_now) }, clock(context, main.until))
                limits.isEmpty() -> stringResource(R.string.home_empty)
                closed.isEmpty() -> pluralStringResource(R.plurals.home_watching, limits.size, limits.size)
                else -> pluralStringResource(R.plurals.home_closed, closed.size, closed.size)
            }, Modifier.weight(1f).padding(top = 16.dp, bottom = 6.dp, end = 4.dp))
            KeeperArt(when {
                !blocking -> Keeper.SAD
                closed.isEmpty() && main == null -> Keeper.WATCHING
                else -> Keeper.CLOSED
            }, room)
        }
        if (!blocking) Soft(stringResource(R.string.home_off_body), Modifier.padding(top = 8.dp))
        else if (limits.isEmpty() && main == null) Soft(stringResource(R.string.home_empty_body), Modifier.padding(top = 8.dp))
        if (blocking && note != null) NoteCard(note, { act(note) }, { closeNote(note) })
        if (closed.isNotEmpty()) {
            Section(stringResource(R.string.home_closed_now), Modifier.padding(top = 24.dp, bottom = 4.dp))
            val shown = maxOf(MOST_ROWS, closed.count { it in limits })
            closed.take(shown).forEach { pkg ->
                DoorRow(true, pkg, names.getValue(pkg), detail(pkg), R.string.change_limit, if (pkg in limits) ({ edit(pkg) }) else null)
            }
            val more = closed.size - shown
            if (more > 0) Soft(pluralStringResource(R.plurals.home_more, more, more), Modifier.padding(start = 52.dp, top = 6.dp))
        }
        if (open.isNotEmpty()) {
            Section(stringResource(R.string.home_limited), Modifier.padding(top = 24.dp, bottom = 4.dp))
            open.forEach { DoorRow(false, it, names.getValue(it), detail(it), R.string.change_limit) { edit(it) } }
        }
        if (limits.isNotEmpty() || !blocking) QuietButton(stringResource(R.string.home_add), Modifier.padding(top = 8.dp).offset(x = (-12).dp), add)
    }
}
