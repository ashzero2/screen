package io.github.ashzero2.doorkeep.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** The clocks at one instant. [elapsed] never jumps when the user changes the time, but resets on reboot. */
data class Now(val wall: Long, val elapsed: Long, val boot: Int, val local: LocalDateTime)

/** An end time that a change to the phone's clock cannot shorten. After a reboot only the wall clock is left. */
data class Deadline(val wall: Long, val elapsed: Long, val boot: Int) {
    fun remaining(now: Now): Long =
        (if (now.boot == boot) elapsed - now.elapsed else wall - now.wall).coerceAtLeast(0)

    companion object {
        fun after(now: Now, millis: Long) = Deadline(now.wall + millis, now.elapsed + millis, now.boot)
    }
}

data class Limit(val opens: Int, val minutes: Int) {
    fun allowsMoreThan(other: Limit) = opens > other.opens || minutes > other.minutes
}

/** A looser limit that takes over on [from]. A null [limit] means the app will have no limit. */
data class Later(val from: LocalDate, val limit: Limit?)

/**
 * A named set of apps that close together, on [days] from [start] to [end].
 * With no days it only runs when the user starts it. An end at or before the start means the next day.
 */
data class Mode(
    val id: Int, val name: String, val apps: Set<String>,
    val days: Set<DayOfWeek>, val start: LocalTime, val end: LocalTime,
) {
    /** When the scheduled run that includes [t] ends, or null if the mode is off then. */
    fun endOfRunAt(t: LocalDateTime): LocalDateTime? {
        val today = t.toLocalDate()
        return listOf(today, today.minusDays(1)).filter { it.dayOfWeek in days }.firstNotNullOfOrNull { day ->
            val ends = (if (end > start) day else day.plusDays(1)).atTime(end)
            ends.takeIf { t >= day.atTime(start) && t < ends }
        }
    }
}

/** A looser version of a mode that takes over at [from], when the current run ends. Null removes the mode. */
data class LaterMode(val from: LocalDateTime, val mode: Mode?)

/** Closed by hand until a set time. [mode] is 0 for Block now. The apps are fixed at the start, so later edits can't free them. */
data class Timed(val mode: Int, val name: String, val apps: Set<String>, val until: Deadline)

/** Something that keeps [apps] closed right now. [mode] is 0 for Block now. */
data class Closure(val mode: Int, val name: String, val apps: Set<String>, val until: LocalDateTime)

const val PASSES_A_DAY = 2
const val PASS_MINUTES = 5

data class State(
    val limits: Map<String, Limit> = emptyMap(),
    val later: Map<String, Later> = emptyMap(),
    val modes: Map<Int, Mode> = emptyMap(),
    val laterModes: Map<Int, LaterMode> = emptyMap(),
    val timed: List<Timed> = emptyList(),
    val opensDay: LocalDate? = null,
    val opens: Map<String, Int> = emptyMap(),
    val grants: Map<String, Deadline> = emptyMap(),
    /** Passes spent on [opensDay]. */
    val passesUsed: Int = 0,
    /** Times on [opensDay] the door asked and the user went elsewhere. */
    val left: Int = 0,
    /** Apps an emergency pass is holding open. */
    val passes: Map<String, Deadline> = emptyMap(),
) {
    /** The limits in force today, with every change that has come due. */
    fun limitsOn(today: LocalDate): Map<String, Limit> {
        val due = later.filterValues { it.from <= today }
        return if (due.isEmpty()) limits
        else (limits - due.keys) + due.mapNotNull { (pkg, l) -> l.limit?.let { pkg to it } }
    }

    fun modesAt(t: LocalDateTime): Map<Int, Mode> {
        val due = laterModes.filterValues { it.from <= t }
        return if (due.isEmpty()) modes
        else (modes - due.keys) + due.mapNotNull { (id, l) -> l.mode?.let { id to it } }
    }

    /** Everything that is closing apps right now: started by hand or by a schedule. */
    fun closures(now: Now): List<Closure> =
        timed.filter { it.until.remaining(now) > 0 }
            .map { Closure(it.mode, it.name, it.apps, now.local.plusNanos(it.until.remaining(now) * 1_000_000)) } +
            modesAt(now.local).values.mapNotNull { m -> m.endOfRunAt(now.local)?.let { Closure(m.id, m.name, m.apps, it) } }

    fun passesLeft(now: Now) = PASSES_A_DAY - (if (opensDay == now.local.toLocalDate()) passesUsed else 0)

    fun leftToday(now: Now) = if (opensDay == now.local.toLocalDate()) left else 0

    fun opensToday(now: Now) = if (opensDay == now.local.toLocalDate()) opens.values.sum() else 0

    fun opensUsed(pkg: String, now: Now) = if (opensDay == now.local.toLocalDate()) opens[pkg] ?: 0 else 0
}

sealed interface Decision {
    data object Allow : Decision
    /** The user may still choose to open the app. */
    data class Pause(val used: Int, val limit: Limit) : Decision
    /** [by] is what closed the app, or null when today's opens are used up. */
    data class Block(val by: Closure?) : Decision
}

/** Only an emergency pass beats a closed door. Modes and Block now override a session that is already running. */
fun decide(pkg: String, state: State, now: Now): Decision {
    val today = now.local.toLocalDate()
    if ((state.passes[pkg]?.remaining(now) ?: 0) > 0) return Decision.Allow
    val closed = state.closures(now).filter { pkg in it.apps }.maxByOrNull { it.until }
    val limit = state.limitsOn(today)[pkg]
    val running = (state.grants[pkg]?.remaining(now) ?: 0) > 0
    val used = state.opensUsed(pkg, now)
    // Name whichever keeps the app closed longest, so the door never promises a time that isn't true.
    val spent = limit != null && !running && used >= limit.opens
    if (spent && (closed == null || closed.until < today.plusDays(1).atStartOfDay())) return Decision.Block(null)
    if (closed != null) return Decision.Block(closed)
    return if (limit == null || running) Decision.Allow else Decision.Pause(used, limit)
}

/** Spends one open and starts a session. Does nothing unless the app is currently at the pause step. */
fun openApp(pkg: String, state: State, now: Now): State {
    val pause = decide(pkg, state, now) as? Decision.Pause ?: return state
    val today = now.local.toLocalDate()
    val fresh = state.countsFor(today)
    return fresh.copy(
        opens = fresh.opens + (pkg to pause.used + 1),
        grants = state.grants + (pkg to Deadline.after(now, pause.limit.minutes * 60_000L)),
    )
}

/**
 * True when changing [pkg]'s limit to [to] has to wait until tomorrow. A stricter limit starts at once.
 * A looser one waits if the app was already opened today, so a weak moment can't undo the limit.
 * A null [to] removes the limit.
 */
fun mustWait(pkg: String, to: Limit?, state: State, now: Now): Boolean {
    val current = state.limitsOn(now.local.toLocalDate())[pkg] ?: return false
    return (to == null || to.allowsMoreThan(current)) && state.opensUsed(pkg, now) > 0
}

fun changeLimit(pkg: String, to: Limit?, state: State, now: Now): State {
    val today = now.local.toLocalDate()
    val limits = state.limitsOn(today)
    val later = state.later.filterValues { it.from > today } - pkg
    return when {
        mustWait(pkg, to, state, now) -> state.copy(limits = limits, later = later + (pkg to Later(today.plusDays(1), to)))
        to == null -> state.copy(limits = limits - pkg, later = later)
        else -> state.copy(limits = limits + (pkg to to), later = later)
    }
}

/** Clears yesterday's counts. */
private fun State.countsFor(today: LocalDate) =
    if (opensDay == today) this else copy(opensDay = today, opens = emptyMap(), passesUsed = 0, left = 0)

/** Counts one time the user saw the door and went elsewhere. */
fun leaveApp(state: State, now: Now): State = state.countsFor(now.local.toLocalDate()).let { it.copy(left = it.left + 1) }

/** Opens a closed app for a few minutes. Does nothing if the app isn't closed or no pass is left. */
fun usePass(pkg: String, state: State, now: Now): State {
    if (decide(pkg, state, now) !is Decision.Block || state.passesLeft(now) <= 0) return state
    val fresh = state.countsFor(now.local.toLocalDate())
    return fresh.copy(passesUsed = fresh.passesUsed + 1,
        passes = fresh.passes + (pkg to Deadline.after(now, PASS_MINUTES * 60_000L)))
}

/** Closes a mode's apps for [minutes], or every app with a limit when [mode] is null. It can't be cut short. */
fun closeFor(minutes: Int, mode: Mode?, state: State, now: Now): State = state.copy(
    timed = state.timed.filter { it.until.remaining(now) > 0 } + Timed(mode?.id ?: 0, mode?.name.orEmpty(),
        mode?.apps ?: state.limitsOn(now.local.toLocalDate()).keys, Deadline.after(now, minutes * 60_000L)))

/**
 * When a change to mode [id] can start, or null for at once. Only a change that would free an app
 * or end the current run sooner has to wait, and only until that run ends. A null [to] removes the mode.
 */
fun modeWaitsUntil(id: Int, to: Mode?, state: State, now: Now): LocalDateTime? {
    val current = state.modesAt(now.local)[id] ?: return null
    val ends = current.endOfRunAt(now.local) ?: return null
    val newEnd = to?.endOfRunAt(now.local)
    return ends.takeIf { newEnd == null || newEnd < ends || !to.apps.containsAll(current.apps) }
}

fun changeMode(id: Int, to: Mode?, state: State, now: Now): State {
    val modes = state.modesAt(now.local)
    val later = state.laterModes.filterValues { it.from > now.local } - id
    val wait = modeWaitsUntil(id, to, state, now)
    return when {
        wait != null -> state.copy(modes = modes, laterModes = later + (id to LaterMode(wait, to)))
        to == null -> state.copy(modes = modes - id, laterModes = later)
        else -> state.copy(modes = modes + (id to to), laterModes = later)
    }
}

/**
 * Replaces the limits and modes with the ones in [backup]. Each change follows the usual rules,
 * so restoring an old, looser backup can't open an app that is closed now.
 */
fun restore(backup: State, state: State, now: Now): State {
    val pkgs = state.limitsOn(now.local.toLocalDate()).keys + backup.limits.keys
    val ids = state.modesAt(now.local).keys + backup.modes.keys
    val limited = pkgs.fold(state) { s, pkg -> changeLimit(pkg, backup.limits[pkg], s, now) }
    return ids.fold(limited) { s, id -> changeMode(id, backup.modes[id], s, now) }
}
