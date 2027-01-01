package io.github.ashzero2.doorkeep.core

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionClockTest {
    private val start = Now(1_000_000, 5_000_000, 1, LocalDateTime.of(2026, 12, 26, 12, 0))
    private val daily = State(limits = mapOf("a" to Limit(0, 1)))

    private fun Now.plus(ms: Long) =
        copy(wall = wall + ms, elapsed = elapsed + ms, local = local.plusNanos(ms * 1_000_000))

    /** Looks at the screen every [step] ms, as the service does, and saves what is due. */
    private class Watch(var state: State, var now: Now, val step: Long = 250) {
        val clock = SessionClock().also { it.count(emptyList(), state, now) }
        val notices = ArrayList<Long>()
        var saves = 0

        fun look(ms: Long, open: List<String>) {
            repeat((ms / step).toInt()) {
                now =
                    now.copy(
                        wall = now.wall + step,
                        elapsed = now.elapsed + step,
                        local = now.local.plusNanos(step * 1_000_000),
                    )
                clock.count(open, state, now)?.let { due ->
                    saves++
                    state =
                        due.gone.entries.fold(addSpent(due.times, state, now)) { s, (p, left) ->
                            endSession(p, left, s, now)
                        }
                }
                notices += clock.notices(open, state, now).values
            }
        }
    }

    @Test
    fun aDailyTotalStopsExactlyWhenItIsUsedUp() {
        val w = Watch(openApp("a", daily, start), start)
        w.look(59_750, listOf("a"))
        assertEquals(Decision.Allow, decide("a", w.state, w.now))
        w.look(250, listOf("a"))
        assertEquals(Decision.Block(null), decide("a", w.state, w.now))
        assertEquals(60_000L, w.state.spentOn("a", w.now))
        assertEquals("saves rarely", 4, w.saves)
    }

    @Test
    fun aDailySessionEndsAfterAMinuteAway() {
        val w = Watch(openApp("a", daily, start), start)
        w.look(10_000, listOf("a"))
        w.look(60_000, emptyList())
        assertEquals(Decision.Allow, decide("a", w.state, w.now))
        w.look(250, emptyList())
        assertEquals(Decision.Pause(1, Limit(0, 1)), decide("a", w.state, w.now))
        assertEquals(10_000L, w.state.spentOn("a", w.now))
    }

    @Test
    fun anEarlierSessionDoesNotEndANewOne() {
        val opens = State(limits = mapOf("a" to Limit(2, 5)))
        val w = Watch(openApp("a", opens, start), start)
        w.look(10_000, listOf("a"))
        w.look(400_000, emptyList())
        w.state = openApp("a", w.state.copy(limits = daily.limits, spent = emptyMap()), w.now)
        w.look(10_000, listOf("a"))
        assertEquals(Decision.Allow, decide("a", w.state, w.now))
    }

    @Test
    fun leavingEarlyKeepsTheUnusedTime() {
        val limit = Limit(1, 5)
        val w = Watch(openApp("a", State(limits = mapOf("a" to limit)), start), start)
        w.look(120_000, listOf("a"))
        w.look(50_000, emptyList())
        // Coming straight back is still the same visit.
        assertEquals(Decision.Allow, decide("a", w.state, w.now))
        w.look(20_000, emptyList())
        assertEquals(180_000L, w.state.keptFor("a", limit, w.now))
        assertEquals(Decision.Pause(1, limit, 3), decide("a", w.state, w.now))
        // The rest can be used to the end, and then nothing is left.
        w.state = openApp("a", w.state, w.now)
        w.look(181_000, listOf("a"))
        w.look(70_000, emptyList())
        assertEquals(Decision.Block(null), decide("a", w.state, w.now))
    }

    @Test
    fun timeWithTheScreenOffIsKept() {
        val limit = Limit(1, 5)
        val w = Watch(openApp("a", State(limits = mapOf("a" to limit)), start), start)
        w.look(60_000, listOf("a"))
        // Nobody looks while the screen is off.
        w.now = w.now.plus(3_600_000)
        w.look(250, listOf("a"))
        assertEquals(240_000L, w.state.keptFor("a", limit, w.now))
    }

    @Test
    fun nothingIsSavedForAnAppWhoseLimitIsGone() {
        val w = Watch(openApp("a", daily, start), start)
        w.look(10_000, listOf("a"))
        w.state = w.state.copy(limits = emptyMap())
        w.look(250, listOf("a"))
        val before = w.saves
        w.look(40_000, listOf("a"))
        assertEquals(before, w.saves)
    }

    @Test
    fun timeNobodyWatchedIsNotCounted() {
        val clock = SessionClock()
        val s = openApp("a", daily.copy(limits = mapOf("a" to Limit(0, 60))), start)
        clock.count(listOf("a"), s, start)
        val due = clock.count(emptyList(), s, start.plus(30_000))
        // The first look has nothing before it, and leaving saves what was counted.
        assertEquals(mapOf("a" to 1_000L), due!!.times)
    }

    @Test
    fun timeOnAPassAndInAppsWithoutASessionIsFree() {
        val pass = daily.copy(passes = mapOf("a" to Deadline.after(start, 300_000)))
        val w =
            Watch(
                openApp("b", pass.copy(limits = pass.limits + ("b" to Limit(1, 5))), start),
                start,
            )
        w.look(20_000, listOf("a", "c"))
        assertEquals(emptyMap<String, Long>(), w.state.spent)
    }

    @Test
    fun theNoticeComesOnceAndOnlyInLongerSessions() {
        fun noticesFor(minutes: Int, warn: Int): List<Long> {
            val s = State(limits = mapOf("a" to Limit(1, minutes)), warn = warn)
            return Watch(openApp("a", s, start), start)
                .apply { look(minutes * 60_000L, listOf("a")) }
                .notices
        }
        assertEquals(listOf(120_000L), noticesFor(5, 2))
        assertEquals(emptyList<Long>(), noticesFor(5, 5))
        assertEquals(emptyList<Long>(), noticesFor(5, 0))
    }

    @Test
    fun nothingIsDueWhenNothingIsOpen() =
        assertNull(SessionClock().count(emptyList(), daily, start))
}
