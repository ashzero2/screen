package io.github.ashzero2.doorkeep.ui

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ashzero2.doorkeep.R
import io.github.ashzero2.doorkeep.clock
import io.github.ashzero2.doorkeep.core.Decision
import io.github.ashzero2.doorkeep.core.Limit
import io.github.ashzero2.doorkeep.core.Now
import io.github.ashzero2.doorkeep.core.State
import io.github.ashzero2.doorkeep.core.decide
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private const val MOST_ROWS = 6

/** Something about keeping the blocker alive that only the user can fix. */
sealed interface Note {
    /**
     * The phone shut the blocker down. [background] is true when it already had permission to keep
     * running.
     */
    data class Stopped(val at: Long, val millis: Long, val background: Boolean) : Note

    /** The phone is full, so the newest changes would be lost in a restart. */
    data object NotSaved : Note

    /** The saved file was damaged, and the app started again without it. */
    data object Unreadable : Note

    data object Background : Note

    data object Notifications : Note
}

@Composable
private fun NoteCard(note: Note, act: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    Surface(
        Modifier.fillMaxWidth().padding(top = 20.dp),
        RoundedCornerShape(16.dp),
        tint(R.color.surface),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
            Text(
                when (note) {
                    is Note.Stopped -> {
                        val minutes = (note.millis / 60_000).toInt()
                        stringResource(
                            R.string.note_stopped,
                            if (minutes < 60)
                                pluralStringResource(R.plurals.minutes, minutes, minutes)
                            else pluralStringResource(R.plurals.hours, minutes / 60, minutes / 60),
                        )
                    }
                    Note.NotSaved -> stringResource(R.string.note_not_saved)
                    Note.Unreadable -> stringResource(R.string.note_unreadable)
                    Note.Background -> stringResource(R.string.note_background)
                    Note.Notifications -> stringResource(R.string.note_notifications)
                },
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleMedium,
            )
            Soft(
                when (note) {
                    is Note.Stopped ->
                        stringResource(
                            if (note.background) R.string.note_stopped_body_phone
                            else R.string.note_stopped_body,
                            DateUtils.formatDateTime(
                                context,
                                note.at,
                                DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY,
                            ),
                        )
                    Note.NotSaved -> stringResource(R.string.note_not_saved_body)
                    Note.Unreadable -> stringResource(R.string.note_unreadable_body)
                    Note.Background -> stringResource(R.string.note_background_body)
                    Note.Notifications -> stringResource(R.string.note_notifications_body)
                },
                Modifier.padding(top = 4.dp),
                MaterialTheme.typography.bodySmall,
            )
            FlowRow(Modifier.offset(x = (-12).dp)) {
                if (note != Note.Unreadable)
                    QuietButton(
                        stringResource(
                            when {
                                note == Note.NotSaved -> R.string.note_free_space
                                note is Note.Stopped && note.background -> R.string.note_phone_steps
                                note == Note.Notifications -> R.string.note_allow_notifications
                                else -> R.string.note_keep_running
                            }
                        ),
                        onClick = act,
                    )
                // This one goes by itself once saving works again.
                if (note != Note.NotSaved)
                    QuietButton(
                        stringResource(
                            if (note is Note.Stopped || note == Note.Unreadable) R.string.dismiss
                            else R.string.not_now
                        ),
                        onClick = close,
                    )
            }
        }
    }
}

/**
 * Today's time, with a bar for every hour. [hours] is null while loading. [usual] is an ordinary
 * day in minutes, or 0 when unknown.
 */
@Composable
private fun Today(name: String, hours: List<Long>?, usual: Int, mood: Keeper) {
    val white = tint(R.color.white)
    val soft = tint(R.color.header_soft)
    val small = MaterialTheme.typography.bodySmall
    val total = (hours.orEmpty().sum() / 60_000).toInt()
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(
                if (name.isEmpty()) stringResource(R.string.home_today)
                else stringResource(R.string.home_today_name, name),
                color = soft,
                style = small,
            )
            BigTime(
                total,
                Modifier.padding(vertical = 2.dp),
                MaterialTheme.typography.displaySmall,
                white,
            )
            if (usual > 0)
                Text(
                    stringResource(R.string.home_usual, duration(usual)),
                    color = soft,
                    style = small,
                )
        }
        KeeperArt(mood, (roomForKeeper() * 0.45f).toInt())
    }
    val accent = tint(R.color.accent)
    val line = tint(R.color.header_line)
    val busiest = hours?.withIndex()?.maxByOrNull { it.value }?.takeIf { it.value >= 60_000 }
    val spoken =
        busiest
            ?.let {
                stringResource(
                    R.string.home_busiest,
                    hour(it.index),
                    duration((it.value / 60_000).toInt()),
                )
            }
            .orEmpty()
    Canvas(
        Modifier.padding(top = 14.dp).fillMaxWidth().height(56.dp).semantics {
            contentDescription = spoken
        }
    ) {
        val step = size.width / 24
        // Short days keep short bars: a quarter of an hour fills the chart at the least.
        val most = maxOf(busiest?.value ?: 0, 15 * 60_000L).toFloat()
        repeat(24) { h ->
            val ms = hours?.getOrNull(h) ?: 0
            val tall = if (ms < 60_000) 2.dp.toPx() else maxOf(size.height * ms / most, 5.dp.toPx())
            drawRoundRect(
                if (ms < 60_000) line else accent,
                Offset(h * step, size.height - tall),
                Size(step - 3.dp.toPx(), tall),
                CornerRadius(2.dp.toPx()),
            )
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics {}) {
        (if (LocalConfiguration.current.fontScale > 1.4f) listOf(0, 12) else listOf(0, 6, 12, 18))
            .forEach {
                Text(
                    hour(it),
                    Modifier.weight(1f),
                    soft,
                    maxLines = 1,
                    softWrap = false,
                    style = small,
                )
            }
    }
}

/** "6 PM" or "18:00", as the phone shows it. */
@Composable
fun hour(h: Int): String {
    val pattern = if (DateFormat.is24HourFormat(LocalContext.current)) "HH:00" else "h a"
    return LocalTime.of(h, 0)
        .format(DateTimeFormatter.ofPattern(pattern, LocalConfiguration.current.locales[0]))
}

/** The bar for an app's limit: a piece for each open, or the part of a daily total that is gone. */
@Composable
private fun LimitBar(pkg: String, limit: Limit, state: State, now: Now) =
    if (limit.daily) TimeBar(state.spentOn(pkg, now) / (limit.minutes * 60_000f))
    else PieceBar(state.opensUsed(pkg, now), limit.opens)

/** [names] holds the limited or closed apps that are still installed. */
@Composable
fun Home(
    state: State,
    now: Now,
    names: Map<String, String>,
    hours: List<Long>?,
    usual: Int,
    blocking: Boolean,
    working: Boolean,
    edit: (String) -> Unit,
    add: () -> Unit,
    fix: () -> Unit,
    blockNow: () -> Unit,
    note: Note?,
    act: (Note) -> Unit,
    closeNote: (Note) -> Unit,
    nav: @Composable () -> Unit,
) {
    val context = LocalContext.current
    // Apps with a limit come first: they are the ones that can be tapped.
    val limits = state.limitsOn(now.local.toLocalDate()).filterKeys { it in names }
    val closures = if (blocking) state.closures(now) else emptyList()
    val (closed, open) =
        names.keys
            .sortedWith(compareBy({ it !in limits }, { names.getValue(it).lowercase() }))
            .partition { blocking && decide(it, state, now) is Decision.Block }
            .let { (closed, open) -> closed to open.filter { it in limits } }

    @Composable
    fun detail(pkg: String): String {
        if (!blocking) return stringResource(R.string.row_off)
        val decision = decide(pkg, state, now)
        (decision as? Decision.Block)?.by?.let {
            return stringResource(R.string.row_until, clock(context, it.until))
        }
        val limit = limits[pkg] ?: return ""
        val session = state.timeLeft(pkg, now) ?: 0
        val status =
            when (decision) {
                is Decision.Block -> stringResource(R.string.row_midnight)
                Decision.Allow ->
                    ((session + 59_999) / 60_000).toInt().let {
                        pluralStringResource(R.plurals.row_running, it, it)
                    }
                is Decision.Pause ->
                    if (limit.daily)
                        stringResource(
                            R.string.row_daily,
                            duration((state.spentOn(pkg, now) / 60_000).toInt()),
                            duration(limit.minutes),
                        )
                    else
                        pluralStringResource(
                            R.plurals.row_used,
                            limit.opens,
                            state.opensUsed(pkg, now),
                            limit.opens,
                            limit.minutes,
                        ) +
                            if (decision.kept == 0) ""
                            else " " + stringResource(R.string.row_kept, decision.kept)
            }
        val waiting = state.waitingOn(now.local.toLocalDate())[pkg] ?: return status
        return status +
            " " +
            stringResource(if (waiting.limit == null) R.string.row_ends else R.string.row_changes)
    }

    val main = closures.maxByOrNull { it.until }
    val mood =
        when {
            !blocking -> Keeper.SAD
            closed.isEmpty() && main == null -> Keeper.WATCHING
            else -> Keeper.CLOSED
        }
    // Without usage access there is no time to show.
    val header: (@Composable ColumnScope.() -> Unit)? =
        if (blocking) ({ Today(state.name, hours, usual, mood) }) else null
    Page(
        nav = nav,
        header = header,
        bottom = {
            when {
                !blocking -> MainButton(stringResource(R.string.home_fix), onClick = fix)
                limits.isEmpty() -> MainButton(stringResource(R.string.home_add), onClick = add)
                closures.none { it.mode == 0 } ->
                    MainButton(stringResource(R.string.block_now), onClick = blockNow)
            }
            if (blocking && working && limits.isNotEmpty())
                Soft(
                    stringResource(R.string.home_working),
                    Modifier.fillMaxWidth(),
                    MaterialTheme.typography.bodySmall,
                )
        },
    ) {
        if (!blocking) KeeperArt(mood, roomForKeeper(), Modifier.padding(bottom = 16.dp))
        val title =
            when {
                !blocking -> stringResource(R.string.home_off)
                main != null ->
                    stringResource(
                        R.string.home_mode_on,
                        main.name.ifEmpty { stringResource(R.string.block_now) },
                        clock(context, main.until),
                    )
                limits.isEmpty() -> stringResource(R.string.home_empty)
                closed.isEmpty() ->
                    pluralStringResource(R.plurals.home_watching, limits.size, limits.size)
                else -> pluralStringResource(R.plurals.home_closed, closed.size, closed.size)
            }
        if (blocking)
            Title(title, Modifier.padding(top = 18.dp), MaterialTheme.typography.headlineSmall)
        else Title(title)
        if (!blocking)
            Soft(
                stringResource(R.string.home_off_body),
                Modifier.padding(top = 8.dp, bottom = 12.dp),
            )
        else if (limits.isEmpty() && main == null)
            Soft(stringResource(R.string.home_empty_body), Modifier.padding(top = 8.dp))
        if (blocking && note != null) NoteCard(note, { act(note) }, { closeNote(note) })
        @Composable
        fun row(pkg: String) =
            AppRow(
                pkg,
                names.getValue(pkg),
                detail = detail(pkg),
                onClick = if (pkg in limits) ({ edit(pkg) }) else null,
                bar = limits[pkg]?.let { limit -> { LimitBar(pkg, limit, state, now) } },
            )
        if (closed.isNotEmpty()) {
            // The title already says so when everything is closed.
            if (open.isNotEmpty())
                Section(
                    stringResource(R.string.home_closed_now),
                    Modifier.padding(top = 16.dp, bottom = 2.dp),
                )
            val shown = maxOf(MOST_ROWS, closed.count { it in limits })
            closed.take(shown).forEach { row(it) }
            val more = closed.size - shown
            if (more > 0)
                Soft(
                    pluralStringResource(R.plurals.home_more, more, more),
                    Modifier.padding(start = 50.dp, top = 6.dp),
                )
        }
        if (open.isNotEmpty()) {
            if (closed.isNotEmpty())
                Section(
                    stringResource(R.string.home_limited),
                    Modifier.padding(top = 16.dp, bottom = 2.dp),
                )
            open.forEach { row(it) }
        }
        if (limits.isNotEmpty() || !blocking)
            Row(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClick = add)
                    .heightIn(min = 60.dp)
                    .padding(vertical = 9.dp),
                Arrangement.spacedBy(14.dp),
                Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(36.dp)
                        .background(tint(R.color.surface), RoundedCornerShape(11.dp)),
                    Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_plus),
                        null,
                        Modifier.size(22.dp),
                        MaterialTheme.colorScheme.onBackground,
                    )
                }
                Text(
                    stringResource(R.string.home_add),
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
    }
}
