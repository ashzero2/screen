package io.github.ashzero2.screen.core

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

/** Blocks from [start] to [end]; crosses midnight when end is earlier than start. */
data class Schedule(val start: LocalTime, val end: LocalTime) {
    fun contains(t: LocalTime) = when {
        start == end -> false
        start < end -> t >= start && t < end
        else -> t >= start || t < end
    }
}

data class State(
    val limits: Map<String, Limit> = emptyMap(),
    val later: Map<String, Later> = emptyMap(),
    val schedule: Schedule? = null,
    val blockNow: Deadline? = null,
    val opensDay: LocalDate? = null,
    val opens: Map<String, Int> = emptyMap(),
    val grants: Map<String, Deadline> = emptyMap(),
) {
    /** The limits in force today, with every change that has come due. */
    fun limitsOn(today: LocalDate): Map<String, Limit> {
        val due = later.filterValues { it.from <= today }
        return if (due.isEmpty()) limits
        else (limits - due.keys) + due.mapNotNull { (pkg, l) -> l.limit?.let { pkg to it } }
    }

    fun opensUsed(pkg: String, now: Now) = if (opensDay == now.local.toLocalDate()) opens[pkg] ?: 0 else 0
}

sealed interface Decision {
    data object Allow : Decision
    /** The user may still choose to open the app. */
    data class Pause(val used: Int, val limit: Limit) : Decision
    data class Block(val reason: Reason) : Decision
}

enum class Reason { BLOCK_NOW, SCHEDULE, NO_OPENS_LEFT }

/** The strictest rule wins, so Block Now and schedules override a session that is already running. */
fun decide(pkg: String, state: State, now: Now): Decision {
    val limit = state.limitsOn(now.local.toLocalDate())[pkg] ?: return Decision.Allow
    if ((state.blockNow?.remaining(now) ?: 0) > 0) return Decision.Block(Reason.BLOCK_NOW)
    if (state.schedule?.contains(now.local.toLocalTime()) == true) return Decision.Block(Reason.SCHEDULE)
    if ((state.grants[pkg]?.remaining(now) ?: 0) > 0) return Decision.Allow
    val used = state.opensUsed(pkg, now)
    return if (used >= limit.opens) Decision.Block(Reason.NO_OPENS_LEFT) else Decision.Pause(used, limit)
}

/** Spends one open and starts a session. Does nothing unless the app is currently at the pause step. */
fun openApp(pkg: String, state: State, now: Now): State {
    val pause = decide(pkg, state, now) as? Decision.Pause ?: return state
    val today = now.local.toLocalDate()
    val opens = if (state.opensDay == today) state.opens else emptyMap()
    return state.copy(
        opensDay = today,
        opens = opens + (pkg to pause.used + 1),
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
