package io.github.ashzero2.screen.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.ashzero2.screen.R
import io.github.ashzero2.screen.core.*

/** [names] holds the limited apps that are still installed. */
@Composable
fun Home(state: State, now: Now, names: Map<String, String>, blocking: Boolean, edit: (String) -> Unit, add: () -> Unit, fix: () -> Unit) {
    val limits = state.limitsOn(now.local.toLocalDate()).filterKeys { it in names }
    val (closed, open) = names.keys.filter { it in limits }.sortedBy { names.getValue(it).lowercase() }
        .partition { blocking && decide(it, state, now) is Decision.Block }

    @Composable
    fun detail(pkg: String): String {
        val limit = limits.getValue(pkg)
        val left = (limit.opens - state.opensUsed(pkg, now)).coerceAtLeast(0)
        val session = state.grants[pkg]?.remaining(now) ?: 0
        val status = when (val d = decide(pkg, state, now)) {
            is Decision.Block -> stringResource(if (d.reason == Reason.NO_OPENS_LEFT) R.string.row_midnight else R.string.row_closed)
            Decision.Allow -> ((session + 59_999) / 60_000).toInt().let { pluralStringResource(R.plurals.row_running, it, it) }
            is Decision.Pause -> pluralStringResource(R.plurals.row_left, limit.opens, left, limit.opens, limit.minutes)
        }
        val waiting = state.later[pkg] ?: return status
        return status + " " + stringResource(if (waiting.limit == null) R.string.row_ends else R.string.row_changes)
    }

    Page(bottom = {
        if (blocking) MainButton(stringResource(R.string.home_add), add)
        else {
            MainButton(stringResource(R.string.home_fix), fix)
            QuietButton(stringResource(R.string.home_add), onClick = add)
        }
        if (blocking && limits.isNotEmpty()) Soft(stringResource(R.string.home_working), Modifier.fillMaxWidth().padding(vertical = 4.dp),
            MaterialTheme.typography.bodySmall.copy(textAlign = TextAlign.Center))
    }) {
        val room = (roomForKeeper() * 0.43f).toInt()
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
            Title(when {
                !blocking -> stringResource(R.string.home_off)
                limits.isEmpty() -> stringResource(R.string.home_empty)
                closed.isEmpty() -> stringResource(R.string.home_open)
                else -> pluralStringResource(R.plurals.home_closed, closed.size, closed.size)
            }, Modifier.weight(1f).padding(top = 16.dp, bottom = 6.dp, end = 4.dp))
            KeeperArt(when {
                !blocking -> Keeper.WATCHING
                closed.isEmpty() -> Keeper.HAPPY
                else -> Keeper.ASLEEP
            }, room)
        }
        if (!blocking) Soft(stringResource(R.string.home_off_body), Modifier.padding(top = 8.dp))
        else if (limits.isEmpty()) Soft(stringResource(R.string.home_empty_body), Modifier.padding(top = 8.dp))
        if (closed.isNotEmpty()) {
            Section(stringResource(R.string.home_closed_now), Modifier.padding(top = 24.dp, bottom = 4.dp))
            closed.forEach { DoorRow(true, names.getValue(it), detail(it), R.string.change_limit) { edit(it) } }
        }
        if (open.isNotEmpty()) {
            Section(stringResource(R.string.home_limited), Modifier.padding(top = 24.dp, bottom = 4.dp))
            open.forEach { DoorRow(false, names.getValue(it), detail(it), R.string.change_limit) { edit(it) } }
        }
    }
}
