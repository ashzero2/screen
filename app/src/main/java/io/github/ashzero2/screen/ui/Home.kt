package io.github.ashzero2.screen.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.ashzero2.screen.R
import io.github.ashzero2.screen.clock
import io.github.ashzero2.screen.core.*

private const val MOST_ROWS = 6

/** [names] holds the limited or closed apps that are still installed. */
@Composable
fun Home(
    state: State, now: Now, names: Map<String, String>, blocking: Boolean, edit: (String) -> Unit, add: () -> Unit,
    fix: () -> Unit, blockNow: () -> Unit, nav: @Composable () -> Unit,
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
        val decision = decide(pkg, state, now)
        (decision as? Decision.Block)?.by?.let { return stringResource(R.string.row_until, clock(context, it.until)) }
        val limit = limits[pkg] ?: return ""
        val left = (limit.opens - state.opensUsed(pkg, now)).coerceAtLeast(0)
        val session = maxOf(state.grants[pkg]?.remaining(now) ?: 0, state.passes[pkg]?.remaining(now) ?: 0)
        val status = when (decision) {
            is Decision.Block -> stringResource(R.string.row_midnight)
            Decision.Allow -> ((session + 59_999) / 60_000).toInt().let { pluralStringResource(R.plurals.row_running, it, it) }
            is Decision.Pause -> pluralStringResource(R.plurals.row_left, limit.opens, left, limit.opens, limit.minutes)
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
        if (blocking && limits.isNotEmpty()) Soft(stringResource(R.string.home_working), Modifier.fillMaxWidth().padding(vertical = 4.dp),
            MaterialTheme.typography.bodySmall.copy(textAlign = TextAlign.Center))
    }) {
        val room = (roomForKeeper() * 0.43f).toInt()
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
            Title(when {
                !blocking -> stringResource(R.string.home_off)
                main != null -> stringResource(R.string.home_mode_on, main.name.ifEmpty { stringResource(R.string.block_now) }, clock(context, main.until))
                limits.isEmpty() -> stringResource(R.string.home_empty)
                closed.isEmpty() -> stringResource(R.string.home_open)
                else -> pluralStringResource(R.plurals.home_closed, closed.size, closed.size)
            }, Modifier.weight(1f).padding(top = 16.dp, bottom = 6.dp, end = 4.dp))
            KeeperArt(when {
                !blocking -> Keeper.WATCHING
                closed.isEmpty() && main == null -> Keeper.HAPPY
                else -> Keeper.ASLEEP
            }, room)
        }
        if (!blocking) Soft(stringResource(R.string.home_off_body), Modifier.padding(top = 8.dp))
        else if (limits.isEmpty() && main == null) Soft(stringResource(R.string.home_empty_body), Modifier.padding(top = 8.dp))
        if (closed.isNotEmpty()) {
            Section(stringResource(R.string.home_closed_now), Modifier.padding(top = 24.dp, bottom = 4.dp))
            val shown = maxOf(MOST_ROWS, closed.count { it in limits })
            closed.take(shown).forEach { pkg ->
                DoorRow(true, names.getValue(pkg), detail(pkg), R.string.change_limit, if (pkg in limits) ({ edit(pkg) }) else null)
            }
            val more = closed.size - shown
            if (more > 0) Soft(pluralStringResource(R.plurals.home_more, more, more), Modifier.padding(start = 42.dp, top = 6.dp))
        }
        if (open.isNotEmpty()) {
            Section(stringResource(R.string.home_limited), Modifier.padding(top = 24.dp, bottom = 4.dp))
            open.forEach { DoorRow(false, names.getValue(it), detail(it), R.string.change_limit) { edit(it) } }
        }
        if (limits.isNotEmpty() || !blocking) QuietButton(stringResource(R.string.home_add), Modifier.padding(top = 8.dp).offset(x = (-12).dp), add)
    }
}
