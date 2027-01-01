package io.github.ashzero2.doorkeep.core

/**
 * Counts time in open apps and decides when a session is over or nearly over. Call it on every look
 * at the screen.
 */
class SessionClock {
    /**
     * [times] to add to today's total, and apps the user has left, with the milliseconds their
     * session still had then.
     */
    data class Due(val times: Map<String, Long>, val gone: Map<String, Long>)

    private val unsaved = HashMap<String, Long>()
    /** When each session's app was last in front. */
    private val lastSeen = HashMap<String, Pair<Grant, Long>>()
    private var lastTick = 0L
    /** Open apps whose session still has longer to go than the notice needs. */
    private val beforeNotice = HashSet<String>()

    /**
     * Adds up time in the [open] apps, and ends a session once the user has been away for a minute.
     * Null means there is nothing worth saving yet.
     */
    fun count(open: List<String>, state: State, now: Now): Due? {
        // A longer gap means nobody was looking, so it is not known to be time in the app.
        val passed = (now.elapsed - lastTick).coerceIn(0, MOST_GAP_MS)
        lastTick = now.elapsed
        val limits = state.limitsOn(now.local.toLocalDate())
        // Forget older sessions, or the next one would seem to have been away since then.
        lastSeen.entries.retainAll { (pkg, seen) -> state.grants[pkg] == seen.first }
        val gone = HashMap<String, Long>()
        for ((pkg, grant) in state.grants) {
            val away = now.elapsed - lastSeen.getOrPut(pkg) { grant to now.elapsed }.second
            if (away > AWAY_MS)
                gone[pkg] =
                    grant.until.remaining(
                        now.copy(wall = now.wall - away, elapsed = now.elapsed - away)
                    )
        }
        // A session can outlive its limit, and then there is nothing to count.
        val sessions = open.filter { it in state.grants && it in limits }
        for (pkg in sessions) {
            lastSeen[pkg] = state.grants.getValue(pkg) to now.elapsed
            if ((state.passes[pkg]?.remaining(now) ?: 0) == 0L)
                unsaved.merge(pkg, passed, Long::plus)
        }
        // Writing the file four times a second would be wasteful, but the last moments must be
        // exact.
        val due = unsaved.any { (pkg, ms) ->
            val limit = limits[pkg]
            ms >= SAVE_MS ||
                pkg !in sessions ||
                (limit?.daily == true && state.spentOn(pkg, now) + ms >= limit.minutes * 60_000L)
        }
        if (!due && gone.isEmpty()) return null
        val times = unsaved.toMap()
        unsaved.clear()
        lastSeen.keys.removeAll(gone.keys)
        // Or a short visit later would start with a notice.
        beforeNotice.removeAll(gone.keys)
        return Due(times, gone)
    }

    /** The [open] apps that should get a notice now, with the milliseconds they have left. */
    fun notices(open: List<String>, state: State, now: Now): Map<String, Long> {
        val out = HashMap<String, Long>()
        for (pkg in open) {
            val left = state.timeLeft(pkg, now) ?: continue
            if (left > state.warn * 60_000L) beforeNotice.add(pkg)
            else if (beforeNotice.remove(pkg) && left > 0 && state.warn > 0) out[pkg] = left
        }
        return out
    }

    private companion object {
        const val MOST_GAP_MS = 1_000L
        const val AWAY_MS = 60_000L
        const val SAVE_MS = 15_000L
    }
}
