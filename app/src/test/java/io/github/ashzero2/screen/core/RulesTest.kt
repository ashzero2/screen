package io.github.ashzero2.screen.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime

class RulesTest {
    private val noon = LocalDateTime.of(2026, 12, 26, 12, 0)
    private val start = Now(wall = 1_000_000, elapsed = 5_000, boot = 1, local = noon)
    private val state = State(limits = mapOf("a" to Limit(opens = 2, minutes = 5)))
    private fun Now.plus(ms: Long) = copy(wall = wall + ms, elapsed = elapsed + ms, local = local.plusNanos(ms * 1_000_000))

    @Test fun unlistedAppIsAllowed() = assertEquals(Decision.Allow, decide("other", state, start))

    @Test fun sessionRunsThenPausesThenBlocks() {
        assertEquals(Decision.Pause(0, Limit(2, 5)), decide("a", state, start))
        val once = openApp("a", state, start)
        assertEquals(Decision.Allow, decide("a", once, start.plus(299_999)))
        val later = start.plus(300_000)
        assertEquals(Decision.Pause(1, Limit(2, 5)), decide("a", once, later))
        val twice = openApp("a", once, later)
        assertEquals(Decision.Block(Reason.NO_OPENS_LEFT), decide("a", twice, later.plus(300_000)))
    }

    @Test fun doubleTapSpendsOneOpen() {
        val once = openApp("a", state, start)
        assertSame(once, openApp("a", once, start))
    }

    @Test fun opensResetNextDay() {
        val once = openApp("a", state, start)
        assertEquals(Decision.Pause(0, Limit(2, 5)), decide("a", once, start.plus(24 * 3_600_000L)))
    }

    @Test fun noOpensLeftEndsAtMidnight() {
        val late = start.copy(local = LocalDateTime.of(2026, 12, 31, 23, 50))
        val spent = state.copy(opensDay = late.local.toLocalDate(), opens = mapOf("a" to 2))
        assertEquals(Decision.Block(Reason.NO_OPENS_LEFT), decide("a", spent, late.plus(599_999)))
        assertEquals(Decision.Pause(0, Limit(2, 5)), decide("a", spent, late.plus(600_000)))
    }

    @Test fun sessionAcrossMidnightRunsOnAndCountsForTheOldDay() {
        val late = start.copy(local = LocalDateTime.of(2026, 12, 26, 23, 58))
        val open = openApp("a", state, late)
        assertEquals(Decision.Allow, decide("a", open, late.plus(299_999)))
        assertEquals(Decision.Pause(0, Limit(2, 5)), decide("a", open, late.plus(300_000)))
    }

    @Test fun firstOpenOfTheDayClearsYesterdaysCounts() {
        val old = state.copy(opensDay = noon.toLocalDate().minusDays(1), opens = mapOf("a" to 2, "b" to 9))
        assertEquals(mapOf("a" to 1), openApp("a", old, start).opens)
    }

    @Test fun appsKeepTheirOwnLimits() {
        val two = State(limits = mapOf("a" to Limit(1, 5), "b" to Limit(3, 10)))
        val s = openApp("a", two, start)
        assertEquals(Decision.Block(Reason.NO_OPENS_LEFT), decide("a", s, start.plus(300_000)))
        assertEquals(Decision.Pause(0, Limit(3, 10)), decide("b", s, start.plus(300_000)))
        assertEquals(Decision.Allow, decide("b", openApp("b", s, start), start.plus(599_999)))
    }

    private val tomorrow = start.plus(24 * 3_600_000L)
    private fun State.limit(now: Now) = limitsOn(now.local.toLocalDate())["a"]

    @Test fun stricterLimitStartsNow() {
        val s = changeLimit("a", Limit(1, 5), openApp("a", state, start), start)
        assertEquals(Limit(1, 5), s.limit(start))
        assertEquals(emptyMap<String, Later>(), s.later)
    }

    @Test fun looserLimitWaitsOnceTheAppWasOpened() {
        val s = changeLimit("a", Limit(9, 5), openApp("a", state, start), start)
        assertEquals(Limit(2, 5), s.limit(start))
        assertEquals(Limit(9, 5), s.limit(tomorrow))
        assertEquals(Decision.Pause(0, Limit(9, 5)), decide("a", s, tomorrow))
    }

    @Test fun fewerOpensButLongerSessionsCountsAsLooser() =
        assertTrue(mustWait("a", Limit(1, 60), openApp("a", state, start), start))

    @Test fun looserLimitStartsNowIfTheAppIsUnopenedToday() =
        assertEquals(Limit(9, 5), changeLimit("a", Limit(9, 5), state, start).limit(start))

    @Test fun removingALimitWaitsToo() {
        val s = changeLimit("a", null, openApp("a", state, start), start)
        assertEquals(Limit(2, 5), s.limit(start))
        assertEquals(Decision.Allow, decide("a", s, tomorrow))
    }

    @Test fun savingTheCurrentLimitCancelsAWaitingChange() {
        val waiting = changeLimit("a", Limit(9, 5), openApp("a", state, start), start)
        assertEquals(Limit(2, 5), changeLimit("a", Limit(2, 5), waiting, start).limit(tomorrow))
    }

    @Test fun changingOneAppKeepsAnotherAppsDueChange() {
        val waiting = changeLimit("a", Limit(9, 5), openApp("a", state, start), start)
        val s = changeLimit("b", Limit(1, 1), waiting, tomorrow)
        assertEquals(mapOf("a" to Limit(9, 5), "b" to Limit(1, 1)), s.limitsOn(tomorrow.local.toLocalDate()))
    }

    @Test fun blockNowOverridesRunningSession() {
        val s = openApp("a", state, start).copy(blockNow = Deadline.after(start, 60_000))
        assertEquals(Decision.Block(Reason.BLOCK_NOW), decide("a", s, start))
    }

    @Test fun changingTheClockDoesNotShortenBlockNow() {
        val d = Deadline.after(start, 60_000)
        val moved = start.copy(wall = start.wall + 86_400_000, local = noon.plusDays(1), elapsed = start.elapsed + 1_000)
        assertEquals(59_000, d.remaining(moved))
    }

    @Test fun deadlineUsesWallClockAfterReboot() {
        val d = Deadline.after(start, 60_000)
        assertEquals(40_000, d.remaining(start.copy(wall = start.wall + 20_000, elapsed = 100, boot = 2)))
    }

    @Test fun overnightSchedule() {
        val night = Schedule(LocalTime.of(22, 0), LocalTime.of(6, 0))
        assertTrue(night.contains(LocalTime.of(23, 0)) && night.contains(LocalTime.of(5, 59)))
        assertTrue(!night.contains(LocalTime.of(6, 0)) && !night.contains(LocalTime.of(12, 0)))
    }
}
