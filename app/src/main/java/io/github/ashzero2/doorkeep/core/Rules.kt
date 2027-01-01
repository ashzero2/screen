package io.github.ashzero2.doorkeep.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * The clocks at one instant. [elapsed] never jumps when the user changes the time, but resets on
 * reboot.
 */
data class Now(val wall: Long, val elapsed: Long, val boot: Int, val local: LocalDateTime)

/**
 * An end time that a change to the phone's clock cannot shorten. After a reboot only the wall clock
 * is left. Never more than [length] milliseconds remain, so a clock moved back can't stretch it.
 */
data class Deadline(
    val wall: Long,
    val elapsed: Long,
    val boot: Int,
    val length: Long = Long.MAX_VALUE,
) {
    fun remaining(now: Now): Long =
        (if (now.boot == boot) elapsed - now.elapsed else wall - now.wall).coerceIn(0, length)

    /** The same end, measured by today's clock and this boot. */
    fun anchored(now: Now) = after(now, remaining(now))

    companion object {
        fun after(now: Now, millis: Long) =
            Deadline(now.wall + millis, now.elapsed + millis, now.boot, millis)
    }
}

/**
 * A session the user opened at the door. [daily] is true if the app had a daily total then. Such a
 * session may have no useful end of its own, so it only counts while the limit is still a daily
 * total. [minutes] is how long it was to last, or 0 if that wasn't chosen.
 */
data class Grant(val until: Deadline, val daily: Boolean, val minutes: Int = 0)

/** Shorter visits offered at the door, in minutes, when there is more time than that. */
private val VISITS = listOf(2, 5)

/**
 * How long the user can choose to go in for when [most] minutes are left. The last is all of it.
 */
fun visits(most: Int): List<Int> = VISITS.filter { it < most } + most

/**
 * [opens] sessions a day of [minutes] each. With no opens, [minutes] is one total for the day. On
 * Saturday and Sunday [weekend] takes its place, if there is one.
 */
data class Limit(val opens: Int, val minutes: Int, val weekend: Limit? = null) {
    /** The plain limit for [day]. */
    fun on(day: LocalDate): Limit =
        when {
            weekend == null -> this
            day.dayOfWeek >= DayOfWeek.SATURDAY -> weekend
            else -> copy(weekend = null)
        }

    val daily
        get() = opens == 0

    val mostMinutes
        get() = if (daily) minutes else opens * minutes

    /**
     * A change between opens and a daily total always counts as more: what was used of the one says
     * little about the other, so it would start a fresh allowance. Both must be for one day.
     */
    fun allowsMoreThan(other: Limit) =
        daily != other.daily || opens > other.opens || minutes > other.minutes
}

/** A looser limit that takes over on [from]. A null [limit] means the app will have no limit. */
data class Later(val from: LocalDate, val limit: Limit?)

/**
 * A named set of apps that close together, on [days] from [start] to [end]. With no days it only
 * runs when the user starts it. An end at or before the start means the next day.
 */
data class Mode(
    val id: Int,
    val name: String,
    val apps: Set<String>,
    val days: Set<DayOfWeek>,
    val start: LocalTime,
    val end: LocalTime,
) {
    /** When the scheduled run that includes [t] ends, or null if the mode is off then. */
    fun endOfRunAt(t: LocalDateTime): LocalDateTime? = runAt(t)?.second

    /**
     * The start and end of the scheduled run that includes [t], or null if the mode is off then.
     */
    fun runAt(t: LocalDateTime): Pair<LocalDateTime, LocalDateTime>? {
        val today = t.toLocalDate()
        return listOf(today, today.minusDays(1))
            .filter { it.dayOfWeek in days }
            .firstNotNullOfOrNull { day ->
                val starts = day.atTime(start)
                val ends = (if (end > start) day else day.plusDays(1)).atTime(end)
                (starts to ends).takeIf { t >= starts && t < ends }
            }
    }
}

/**
 * A looser version of a mode that takes over at [from], when the current run ends. Null removes the
 * mode.
 */
data class LaterMode(val from: LocalDateTime, val mode: Mode?)

/**
 * Closed by hand until a set time. [mode] is 0 for Block now. The apps are fixed at the start, so
 * later edits can't free them.
 */
data class Timed(val mode: Int, val name: String, val apps: Set<String>, val until: Deadline)

/**
 * Something that keeps [apps] closed right now. [mode] is 0 for Block now. [from] is only known for
 * a scheduled run.
 */
data class Closure(
    val mode: Int,
    val name: String,
    val apps: Set<String>,
    val until: LocalDateTime,
    val from: LocalDateTime? = null,
)

const val PASSES_A_DAY = 2
const val PASS_MINUTES = 5

/** Minutes to wait for an app once the passes are gone. Each time that day takes the next step. */
val REQUEST_STEPS = listOf(1, 2, 5, 10)

/** How long an app stays ready before the user has to ask again. */
const val READY_MINUTES = 10

/** A new limit can be undone at once for this long, in case it was a mistake. */
const val UNDO_MINUTES = 10

/** The user still needs [pkg] with no passes left. It can be opened from [ready] to [expires]. */
data class Request(val pkg: String, val ready: Deadline, val expires: Deadline)

/** The longest message, so it fits at the door. */
const val MESSAGE_LENGTH = 80

/** The wait at the door starts at 3 seconds and grows with every open that day. */
const val WAIT_GROWS = -1

data class State(
    val limits: Map<String, Limit> = emptyMap(),
    val later: Map<String, Later> = emptyMap(),
    val modes: Map<Int, Mode> = emptyMap(),
    val laterModes: Map<Int, LaterMode> = emptyMap(),
    val timed: List<Timed> = emptyList(),
    val opensDay: LocalDate? = null,
    val opens: Map<String, Int> = emptyMap(),
    val grants: Map<String, Grant> = emptyMap(),
    /** Milliseconds left on [opensDay] of an open that wasn't used to the end. */
    val kept: Map<String, Long> = emptyMap(),
    /** Visits on [opensDay] that used such time, and so no open. */
    val returns: Int = 0,
    /** Passes spent on [opensDay]. */
    val passesUsed: Int = 0,
    /** Times on [opensDay] the door asked and the user went elsewhere. */
    val left: Int = 0,
    /** Apps an emergency pass is holding open. */
    val passes: Map<String, Deadline> = emptyMap(),
    /** The one app the user is waiting for, and how many were opened this way on [opensDay]. */
    val request: Request? = null,
    val requestsUsed: Int = 0,
    /** Minutes the first request of a day takes, from [REQUEST_STEPS]. 0 allows none. */
    val requestWait: Int = REQUEST_STEPS.first(),
    /** Limits so new that they can still be undone. */
    val undo: Map<String, Deadline> = emptyMap(),
    /** Milliseconds spent on [opensDay] in each limited app after going through its door. */
    val spent: Map<String, Long> = emptyMap(),
    /** Seconds the door waits before it can be opened, or [WAIT_GROWS]. */
    val wait: Int = 5,
    /** Minutes before the end of a session to send a notice. 0 sends none. */
    val warn: Int = 2,
    /** What to call the user, and their own words for every door. Either may be empty. */
    val name: String = "",
    val message: String = "",
    /** When each app was last opened on [opensDay], and whether the door says so. */
    val lastOpened: Map<String, LocalTime> = emptyMap(),
    val showLast: Boolean = true,
    /** Take the colours from the phone's wallpaper instead of the app's purple. */
    val wallpaper: Boolean = false,
    /**
     * The user says they have changed the phone maker's own battery setting, which apps can't read.
     */
    val makerBattery: Boolean = false,
) {
    /** True when nothing could close an app, now or later. */
    val hasNoRules
        get() =
            limits.isEmpty() &&
                later.isEmpty() &&
                modes.isEmpty() &&
                laterModes.isEmpty() &&
                timed.isEmpty()

    /** The plain limits for [today], with every change that has come due. */
    fun limitsOn(today: LocalDate): Map<String, Limit> =
        weekLimitsOn(today).mapValues { it.value.on(today) }

    /** The same limits with their weekends, for changing and saving them. */
    fun weekLimitsOn(today: LocalDate): Map<String, Limit> {
        val due = later.filterValues { it.from <= today }
        return if (due.isEmpty()) limits
        else (limits - due.keys) + due.mapNotNull { (pkg, l) -> l.limit?.let { pkg to it } }
    }

    /**
     * Changes to limits that have not started yet. Ones that have stay in [later] until an edit.
     */
    fun waitingOn(today: LocalDate): Map<String, Later> = later.filterValues { it.from > today }

    /** Changes to modes that have not started yet. */
    fun waitingModesAt(t: LocalDateTime): Map<Int, LaterMode> = laterModes.filterValues {
        it.from > t
    }

    fun modesAt(t: LocalDateTime): Map<Int, Mode> {
        val due = laterModes.filterValues { it.from <= t }
        return if (due.isEmpty()) modes
        else (modes - due.keys) + due.mapNotNull { (id, l) -> l.mode?.let { id to it } }
    }

    /** Everything that is closing apps right now: started by hand or by a schedule. */
    fun closures(now: Now): List<Closure> =
        timed
            .filter { it.until.remaining(now) > 0 }
            .map {
                Closure(
                    it.mode,
                    it.name,
                    it.apps,
                    now.local.plusNanos(it.until.remaining(now) * 1_000_000),
                )
            } +
            modesAt(now.local).values.mapNotNull { m ->
                m.runAt(now.local)?.let { (from, to) -> Closure(m.id, m.name, m.apps, to, from) }
            }

    fun passesLeft(now: Now) =
        PASSES_A_DAY - (if (opensDay == now.local.toLocalDate()) passesUsed else 0)

    /** Minutes the next request would take, or 0 when the user has switched requests off. */
    fun requestMinutes(now: Now): Int {
        if (requestWait == 0) return 0
        val used = if (opensDay == now.local.toLocalDate()) requestsUsed else 0
        val steps = REQUEST_STEPS.filter { it >= requestWait }
        return steps.getOrElse(used) { REQUEST_STEPS.last() }
    }

    fun requestFor(pkg: String, now: Now) = request?.takeIf {
        it.pkg == pkg && it.expires.remaining(now) > 0
    }

    fun leftToday(now: Now) = if (opensDay == now.local.toLocalDate()) left else 0

    /** Times the user went in through a door today. */
    fun visitsToday(now: Now) =
        if (opensDay == now.local.toLocalDate()) opens.values.sum() + returns else 0

    /** Milliseconds still to use of an open already spent on [pkg]. Never more than one allows. */
    fun keptFor(pkg: String, limit: Limit, now: Now) =
        if (limit.daily || opensDay != now.local.toLocalDate()) 0
        else (kept[pkg] ?: 0).coerceAtMost(limit.minutes * 60_000L)

    fun spentOn(pkg: String, now: Now) =
        if (opensDay == now.local.toLocalDate()) spent[pkg] ?: 0 else 0

    /** Milliseconds left of the session in [pkg], or 0 if [limit] no longer allows it. */
    fun sessionLeft(pkg: String, limit: Limit, now: Now): Long =
        grants[pkg]?.takeIf { !it.daily || limit.daily }?.until?.remaining(now) ?: 0

    /**
     * Milliseconds until the door comes back for an app that is open, or null if it has no session.
     */
    fun timeLeft(pkg: String, now: Now): Long? {
        val pass = passes[pkg]?.remaining(now) ?: 0
        if (pass > 0) return pass
        val limit = limitsOn(now.local.toLocalDate())[pkg] ?: return null
        val session = sessionLeft(pkg, limit, now).takeIf { it > 0 } ?: return null
        return if (limit.daily) (limit.minutes * 60_000L - spentOn(pkg, now)).coerceIn(0, session)
        else session
    }

    /**
     * When [pkg] was last opened today, or null if it wasn't or the user doesn't want to see it.
     */
    fun lastOpenedToday(pkg: String, now: Now): LocalTime? =
        // After the clock is moved back, the saved time can still be to come.
        lastOpened[pkg]?.takeIf {
            showLast && opensDay == now.local.toLocalDate() && it <= now.local.toLocalTime()
        }

    fun waitFor(pkg: String, now: Now) =
        if (wait == WAIT_GROWS) (3 + 3 * opensUsed(pkg, now)).coerceAtMost(15) else wait

    fun opensUsed(pkg: String, now: Now) =
        if (opensDay == now.local.toLocalDate()) opens[pkg] ?: 0 else 0
}

/**
 * Ties every running timer to the clock as it is now. Call it when the clock changes and after a
 * reboot, so that doing both can't end a timer early or late.
 */
fun anchorTimers(state: State, now: Now): State =
    state.copy(
        timed = state.timed.map { it.copy(until = it.until.anchored(now)) },
        grants = state.grants.mapValues { (_, g) -> g.copy(until = g.until.anchored(now)) },
        passes = state.passes.mapValues { it.value.anchored(now) },
        undo = state.undo.mapValues { it.value.anchored(now) },
        request =
            state.request?.let {
                it.copy(ready = it.ready.anchored(now), expires = it.expires.anchored(now))
            },
    )

sealed interface Decision {
    data object Allow : Decision

    /**
     * The user may still choose to open the app. [kept] is how many minutes of the last open are
     * left, rounded up. They go first, before another open.
     */
    data class Pause(val used: Int, val limit: Limit, val kept: Int = 0) : Decision

    /** [by] is what closed the app, or null when today's opens are used up. */
    data class Block(val by: Closure?) : Decision
}

/**
 * Only an emergency pass beats a closed door. Modes and Block now override a session that is
 * already running.
 */
fun decide(pkg: String, state: State, now: Now): Decision {
    val today = now.local.toLocalDate()
    if ((state.passes[pkg]?.remaining(now) ?: 0) > 0) return Decision.Allow
    val closed = state.closures(now).filter { pkg in it.apps }.maxByOrNull { it.until }
    val limit = state.limitsOn(today)[pkg]
    val over = limit != null && limit.daily && state.spentOn(pkg, now) >= limit.minutes * 60_000L
    val running = limit != null && !over && state.sessionLeft(pkg, limit, now) > 0
    val used = state.opensUsed(pkg, now)
    // Name whichever keeps the app closed longest, so the door never promises a time that isn't
    // true.
    val kept = limit?.let { state.keptFor(pkg, it, now) } ?: 0
    val spent =
        limit != null && !running && (over || !limit.daily && used >= limit.opens && kept == 0L)
    if (spent && (closed == null || closed.until < today.plusDays(1).atStartOfDay()))
        return Decision.Block(null)
    if (closed != null) return Decision.Block(closed)
    return if (limit == null || running) Decision.Allow
    else Decision.Pause(used, limit, ((kept + 59_999) / 60_000).toInt())
}

/**
 * Starts a visit of [minutes], or of all there is when null. It uses what was kept from the last
 * open, or else spends a new one and keeps the rest. Does nothing unless the app is currently at
 * the pause step.
 */
fun openApp(pkg: String, state: State, now: Now, minutes: Int? = null): State {
    val pause = decide(pkg, state, now) as? Decision.Pause ?: return state
    val today = now.local.toLocalDate()
    val fresh = state.countsFor(today)
    val most =
        if (pause.kept > 0) state.keptFor(pkg, pause.limit, now) else pause.limit.minutes * 60_000L
    val visit = minutes?.let { (it * 60_000L).coerceIn(0, most) } ?: most
    return fresh.copy(
        opens = if (pause.kept > 0) fresh.opens else fresh.opens + (pkg to pause.used + 1),
        kept = fresh.kept + (pkg to if (pause.limit.daily) 0 else most - visit),
        returns = fresh.returns + if (pause.kept > 0) 1 else 0,
        lastOpened = fresh.lastOpened + (pkg to now.local.toLocalTime()),
        grants =
            state.grants +
                (pkg to
                    Grant(
                        Deadline.after(
                            now,
                            if (pause.limit.daily && minutes == null) DAILY_SESSION else visit,
                        ),
                        pause.limit.daily,
                        if (pause.limit.daily && minutes == null) 0
                        else ((visit + 59_999) / 60_000).toInt(),
                    )),
    )
}

/**
 * Unless the user chose how long, a session on a daily total ends when the total runs out or the
 * user leaves, so this only has to be long enough.
 */
private const val DAILY_SESSION = 24 * 3_600_000L

/** Adds time spent in apps the user was let into. */
fun addSpent(times: Map<String, Long>, state: State, now: Now): State =
    state.countsFor(now.local.toLocalDate()).let { s ->
        s.copy(spent = s.spent + times.mapValues { (pkg, ms) -> (s.spent[pkg] ?: 0) + ms })
    }

/** Less than this is not worth another visit. */
private const val LEAST_KEPT_MS = 30_000L

/**
 * The user left [pkg] with [unused] milliseconds of the session to go. They are kept for later
 * today, and the door asks again next time.
 */
fun endSession(pkg: String, unused: Long, state: State, now: Now): State {
    val ended = state.copy(grants = state.grants - pkg)
    val daily = state.grants[pkg]?.daily != false
    // A session from before midnight has no open today to give anything back to.
    if (daily || unused < LEAST_KEPT_MS || state.opensUsed(pkg, now) == 0) return ended
    return ended.copy(kept = state.kept + (pkg to (state.kept[pkg] ?: 0) + unused))
}

/**
 * True when changing [pkg]'s limit to [to] has to wait until tomorrow. A stricter limit starts at
 * once. A looser one waits if the app was already used today, so a weak moment can't undo the
 * limit, unless the limit is brand new. Only today's part of the limit matters, so a change to
 * another day's starts at once. A null [to] removes the limit.
 */
fun mustWait(pkg: String, to: Limit?, state: State, now: Now): Boolean {
    val today = now.local.toLocalDate()
    val current = state.limitsOn(today)[pkg] ?: return false
    // A session from before midnight has no opens today, but the app is still in use.
    val used =
        state.opensUsed(pkg, now) > 0 ||
            state.spentOn(pkg, now) > 0 ||
            state.sessionLeft(pkg, current, now) > 0
    return (to == null || to.on(today).allowsMoreThan(current)) &&
        used &&
        (state.undo[pkg]?.remaining(now) ?: 0) == 0L
}

fun changeLimit(pkg: String, to: Limit?, state: State, now: Now): State {
    val today = now.local.toLocalDate()
    val limits = state.weekLimitsOn(today)
    val later = state.waitingOn(today) - pkg
    return when {
        mustWait(pkg, to, state, now) ->
            state.copy(limits = limits, later = later + (pkg to Later(today.plusDays(1), to)))
        to == null -> state.copy(limits = limits - pkg, later = later, undo = state.undo - pkg)
        else ->
            state.copy(
                limits = limits + (pkg to to),
                later = later,
                grants = shorten(pkg, to.on(today), state, now),
                undo =
                    if (pkg in limits) state.undo
                    else state.undo + (pkg to Deadline.after(now, UNDO_MINUTES * 60_000L)),
            )
    }
}

/** A session that is already running gets no longer than the new limit would give it. */
private fun shorten(pkg: String, to: Limit, state: State, now: Now): Map<String, Grant> {
    val grant = state.grants[pkg]?.takeIf { !it.daily && !to.daily } ?: return state.grants
    val most = to.minutes * 60_000L
    return if (grant.until.remaining(now) <= most) state.grants
    else state.grants + (pkg to grant.copy(until = Deadline.after(now, most), minutes = to.minutes))
}

/**
 * What a week looks like if [average] daily milliseconds in each app were cut to its limit. Never
 * negative.
 */
fun savedAWeek(average: Map<String, Long>, limit: Limit): Long =
    average.values.sumOf { ms ->
        fun cut(l: Limit) = (ms - l.mostMinutes * 60_000L).coerceAtLeast(0)
        5 * cut(limit) + 2 * cut(limit.weekend ?: limit)
    }

/** Clears yesterday's counts. */
private fun State.countsFor(today: LocalDate) =
    if (opensDay == today) this
    else
        copy(
            opensDay = today,
            opens = emptyMap(),
            passesUsed = 0,
            requestsUsed = 0,
            left = 0,
            spent = emptyMap(),
            lastOpened = emptyMap(),
            kept = emptyMap(),
            returns = 0,
        )

/** Counts one time the user saw the door and went elsewhere. */
fun leaveApp(state: State, now: Now): State =
    state.countsFor(now.local.toLocalDate()).let { it.copy(left = it.left + 1) }

/**
 * Opens a closed app for a few minutes. Does nothing if the app isn't closed or no pass is left.
 */
fun usePass(pkg: String, state: State, now: Now): State {
    if (decide(pkg, state, now) !is Decision.Block || state.passesLeft(now) <= 0) return state
    val fresh = state.countsFor(now.local.toLocalDate())
    return fresh.copy(
        passesUsed = fresh.passesUsed + 1,
        lastOpened = fresh.lastOpened + (pkg to now.local.toLocalTime()),
        passes = fresh.passes + (pkg to Deadline.after(now, PASS_MINUTES * 60_000L)),
    )
}

/**
 * Starts the wait for a closed app once the passes are gone. Asking for another app replaces the
 * first.
 */
fun askFor(pkg: String, state: State, now: Now): State {
    val minutes = state.requestMinutes(now)
    if (decide(pkg, state, now) !is Decision.Block || state.passesLeft(now) > 0 || minutes == 0)
        return state
    return state.copy(
        request =
            Request(
                pkg,
                Deadline.after(now, minutes * 60_000L),
                Deadline.after(now, (minutes + READY_MINUTES) * 60_000L),
            )
    )
}

/** The user no longer needs the app. Changing your mind costs nothing. */
fun stopAsking(state: State): State = state.copy(request = null)

/** Opens a closed app the user has waited for, for as long as a pass would. */
fun openRequested(pkg: String, state: State, now: Now): State {
    val request = state.requestFor(pkg, now) ?: return state
    if (decide(pkg, state, now) !is Decision.Block || request.ready.remaining(now) > 0) return state
    val fresh = state.countsFor(now.local.toLocalDate())
    return fresh.copy(
        request = null,
        requestsUsed = fresh.requestsUsed + 1,
        lastOpened = fresh.lastOpened + (pkg to now.local.toLocalTime()),
        passes = fresh.passes + (pkg to Deadline.after(now, PASS_MINUTES * 60_000L)),
    )
}

/**
 * True when changing the first wait to [minutes] would be a way round a closed door: the passes are
 * gone and the new choice is easier. It is allowed again tomorrow.
 */
fun requestWaitLocked(minutes: Int, state: State, now: Now): Boolean {
    fun strength(m: Int) = if (m == 0) Int.MAX_VALUE else m
    return state.passesLeft(now) <= 0 && strength(minutes) < strength(state.requestWait)
}

/** Switching requests off also calls off the one that is waiting. */
fun changeRequestWait(minutes: Int, state: State): State =
    state.copy(requestWait = minutes, request = state.request.takeIf { minutes != 0 })

/**
 * Closes a mode's apps for [minutes], or every app with a limit when [mode] is null. It can't be
 * cut short.
 */
fun closeFor(minutes: Int, mode: Mode?, state: State, now: Now): State =
    state.copy(
        timed =
            state.timed.filter { it.until.remaining(now) > 0 } +
                Timed(
                    mode?.id ?: 0,
                    mode?.name.orEmpty(),
                    mode?.apps ?: state.limitsOn(now.local.toLocalDate()).keys,
                    Deadline.after(now, minutes * 60_000L),
                )
    )

/**
 * When a change to mode [id] can start, or null for at once. Only a change that would free an app
 * or end the current run sooner has to wait, and only until that run ends. A null [to] removes the
 * mode.
 */
fun modeWaitsUntil(id: Int, to: Mode?, state: State, now: Now): LocalDateTime? {
    val current = state.modesAt(now.local)[id] ?: return null
    val ends = current.endOfRunAt(now.local) ?: return null
    val newEnd = to?.endOfRunAt(now.local)
    return ends.takeIf { newEnd == null || newEnd < ends || !to.apps.containsAll(current.apps) }
}

fun changeMode(id: Int, to: Mode?, state: State, now: Now): State {
    val modes = state.modesAt(now.local)
    val later = state.waitingModesAt(now.local) - id
    val wait = modeWaitsUntil(id, to, state, now)
    return when {
        wait != null -> state.copy(modes = modes, laterModes = later + (id to LaterMode(wait, to)))
        to == null -> state.copy(modes = modes - id, laterModes = later)
        else -> state.copy(modes = modes + (id to to), laterModes = later)
    }
}

/**
 * Replaces the limits and modes with the ones in [backup]. Each change follows the usual rules, so
 * restoring an old, looser backup can't open an app that is closed now.
 */
fun restore(backup: State, state: State, now: Now): State {
    val pkgs = state.limitsOn(now.local.toLocalDate()).keys + backup.limits.keys
    val ids = state.modesAt(now.local).keys + backup.modes.keys
    val limited = pkgs.fold(state) { s, pkg -> changeLimit(pkg, backup.limits[pkg], s, now) }
    return ids.fold(limited) { s, id -> changeMode(id, backup.modes[id], s, now) }
        .copy(
            wait = backup.wait,
            warn = backup.warn,
            showLast = backup.showLast,
            // Older backups have none, and that must not wipe the one here.
            message = backup.message.ifEmpty { state.message },
        )
        .let {
            if (requestWaitLocked(backup.requestWait, state, now)) it
            else changeRequestWait(backup.requestWait, it)
        }
}
