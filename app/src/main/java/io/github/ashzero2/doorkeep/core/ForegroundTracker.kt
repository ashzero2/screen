package io.github.ashzero2.doorkeep.core

enum class EventType {
    RESUMED,
    PAUSED,
    STOPPED,
    SCREEN_OFF,
    SHUTDOWN,
    STARTUP,
}

/** One usage event. [time] is wall-clock milliseconds, as Android reports it. */
data class AppEvent(val time: Long, val type: EventType, val pkg: String = "", val cls: String = "")

/**
 * Works out which apps are on screen from a stream of usage events.
 *
 * Feed it events from every app, not only the blocked ones: another app opening is often the only
 * sign that the previous one closed.
 */
class ForegroundTracker(private val launchers: Set<String> = emptySet()) {
    private data class Screen(val pkg: String, val cls: String)

    private val resumed = LinkedHashMap<Screen, Long>()
    private val awaitingStop = HashSet<Screen>()

    fun accept(e: AppEvent) {
        val screen = Screen(e.pkg, e.cls)
        when (e.type) {
            EventType.RESUMED -> {
                // The home screen replaces everything, which also clears apps whose PAUSED went
                // missing.
                if (e.pkg in launchers) resumed.clear()
                resumed[screen] = e.time
            }
            EventType.PAUSED -> {
                if (closes(screen, e.time)) resumed.remove(screen)
                awaitingStop.add(screen)
            }
            // A STOPPED that follows a PAUSED may belong to an older copy of a screen that is open
            // again.
            EventType.STOPPED ->
                if (!awaitingStop.remove(screen) && closes(screen, e.time)) resumed.remove(screen)
            EventType.SCREEN_OFF,
            EventType.SHUTDOWN,
            EventType.STARTUP -> {
                resumed.clear()
                awaitingStop.clear()
            }
        }
    }

    private fun closes(screen: Screen, time: Long) = resumed[screen]?.let { it <= time } ?: false

    /** Apps on screen with the time each was last resumed. More than one in split-screen. */
    val visible: Map<String, Long>
        get() = resumed.entries.groupBy({ it.key.pkg }, { it.value }).mapValues { it.value.max() }

    /** The most recently resumed app. */
    val focused: String?
        get() = resumed.maxByOrNull { it.value }?.key?.pkg
}

/** Focused milliseconds per app between [from] and [to]. Only one app counts at a time. */
fun usageTotals(
    events: List<AppEvent>,
    from: Long,
    to: Long,
    launchers: Set<String> = emptySet(),
): Map<String, Long> {
    val tracker = ForegroundTracker(launchers)
    val totals = HashMap<String, Long>()
    var since = from
    fun credit(until: Long) {
        val end = until.coerceIn(from, to)
        tracker.focused?.let { if (end > since) totals.merge(it, end - since, Long::plus) }
        since = maxOf(since, end)
    }
    for (e in events.sortedBy { it.time }) {
        if (e.time > to) break
        credit(e.time)
        tracker.accept(e)
    }
    credit(to)
    return totals
}
