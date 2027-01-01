package io.github.ashzero2.doorkeep.core

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    private val noon = LocalDateTime.of(2026, 12, 26, 12, 0)
    private val start = Now(wall = 1_000_000, elapsed = 5_000, boot = 1, local = noon)
    private val state = State(limits = mapOf("a" to Limit(opens = 2, minutes = 5)))

    private fun Now.plus(ms: Long) =
        copy(wall = wall + ms, elapsed = elapsed + ms, local = local.plusNanos(ms * 1_000_000))

    @Test fun unlistedAppIsAllowed() = assertEquals(Decision.Allow, decide("other", state, start))

    @Test
    fun sessionRunsThenPausesThenBlocks() {
        assertEquals(Decision.Pause(0, Limit(2, 5)), decide("a", state, start))
        val once = openApp("a", state, start)
        assertEquals(Decision.Allow, decide("a", once, start.plus(299_999)))
        val later = start.plus(300_000)
        assertEquals(Decision.Pause(1, Limit(2, 5)), decide("a", once, later))
        val twice = openApp("a", once, later)
        assertEquals(Decision.Block(null), decide("a", twice, later.plus(300_000)))
    }

    @Test
    fun doubleTapSpendsOneOpen() {
        val once = openApp("a", state, start)
        assertSame(once, openApp("a", once, start))
    }

    @Test
    fun opensResetNextDay() {
        val once = openApp("a", state, start)
        assertEquals(Decision.Pause(0, Limit(2, 5)), decide("a", once, start.plus(24 * 3_600_000L)))
    }

    @Test
    fun noOpensLeftEndsAtMidnight() {
        val late = start.copy(local = LocalDateTime.of(2026, 12, 31, 23, 50))
        val spent = state.copy(opensDay = late.local.toLocalDate(), opens = mapOf("a" to 2))
        assertEquals(Decision.Block(null), decide("a", spent, late.plus(599_999)))
        assertEquals(Decision.Pause(0, Limit(2, 5)), decide("a", spent, late.plus(600_000)))
    }

    @Test
    fun sessionAcrossMidnightRunsOnAndCountsForTheOldDay() {
        val late = start.copy(local = LocalDateTime.of(2026, 12, 26, 23, 58))
        val open = openApp("a", state, late)
        assertEquals(Decision.Allow, decide("a", open, late.plus(299_999)))
        assertEquals(Decision.Pause(0, Limit(2, 5)), decide("a", open, late.plus(300_000)))
    }

    @Test
    fun firstOpenOfTheDayClearsYesterdaysCounts() {
        val old =
            state.copy(
                opensDay = noon.toLocalDate().minusDays(1),
                opens = mapOf("a" to 2, "b" to 9),
            )
        assertEquals(mapOf("a" to 1), openApp("a", old, start).opens)
    }

    @Test
    fun theDoorKnowsWhenAnAppWasLastOpenedToday() {
        val open = openApp("a", state, start)
        val later = start.plus(3_600_000)
        assertNull(state.lastOpenedToday("a", start))
        assertEquals(LocalTime.NOON, open.lastOpenedToday("a", later))
        assertNull(open.lastOpenedToday("b", later))
        assertNull(open.copy(showLast = false).lastOpenedToday("a", later))
        assertNull(open.lastOpenedToday("a", start.plus(24 * 3_600_000L)))
        assertNull(open.lastOpenedToday("a", start.copy(local = noon.minusHours(1))))
        // A pass opens the app too.
        val shut = closeFor(60, null, state, start)
        assertEquals(LocalTime.NOON, usePass("a", shut, start).lastOpenedToday("a", later))
    }

    @Test
    fun visitsOfferOnlyWhatFits() {
        assertEquals(listOf(2, 5, 10), visits(10))
        assertEquals(listOf(2, 5), visits(5))
        assertEquals(listOf(2, 3), visits(3))
        assertEquals(listOf(2), visits(2))
        assertEquals(listOf(1), visits(1))
    }

    @Test
    fun aShortVisitKeepsTheRestOfItsOpen() {
        val limit = Limit(1, 10)
        val short = openApp("a", State(limits = mapOf("a" to limit)), start, 2)
        assertEquals(Decision.Allow, decide("a", short, start.plus(119_999)))
        val then = start.plus(120_000)
        // The only open is used, but 8 of its minutes are not.
        assertEquals(Decision.Pause(1, limit, kept = 8), decide("a", short, then))
        val again = openApp("a", short, then, 5)
        assertEquals(1, again.opensUsed("a", then))
        assertEquals(2, again.visitsToday(then))
        val last = then.plus(300_000)
        assertEquals(Decision.Pause(1, limit, kept = 3), decide("a", again, last))
        // No more than what was kept, whatever is asked for.
        val end = openApp("a", again, last, 60)
        assertEquals(Decision.Allow, decide("a", end, last.plus(179_999)))
        assertEquals(Decision.Block(null), decide("a", end, last.plus(180_000)))
    }

    @Test
    fun keptMinutesGoAtMidnightAndShrinkWithTheLimit() {
        val s = openApp("a", State(limits = mapOf("a" to Limit(2, 10))), start, 2)
        val limit = Limit(2, 10)
        assertEquals(480_000L, s.keptFor("a", limit, start))
        assertEquals(0L, s.keptFor("a", limit, start.plus(24 * 3_600_000L)))
        val strict = changeLimit("a", Limit(2, 5), s, start)
        assertEquals(300_000L, strict.keptFor("a", Limit(2, 5), start))
        assertEquals(0L, s.keptFor("a", Limit(0, 30), start))
    }

    @Test
    fun aVisitOnADailyTotalEndsWhenChosen() {
        val limit = Limit(0, 30)
        val s = openApp("a", State(limits = mapOf("a" to limit)), start, 5)
        assertEquals(300_000L, s.timeLeft("a", start))
        assertEquals(Decision.Allow, decide("a", s, start.plus(299_999)))
        assertEquals(Decision.Pause(1, limit), decide("a", s, start.plus(300_000)))
        // The total still wins when less of it is left.
        val nearly = s.copy(spent = mapOf("a" to 29 * 60_000L))
        assertEquals(60_000L, nearly.timeLeft("a", start))
    }

    private val friday = start.copy(local = LocalDateTime.of(2026, 12, 25, 12, 0))
    private val day = 24 * 3_600_000L

    @Test
    fun theWeekendHasItsOwnLimit() {
        val s = State(limits = mapOf("a" to Limit(2, 5, weekend = Limit(0, 60))))
        fun limitAfter(days: Int) = decide("a", s, friday.plus(days * day))
        assertEquals(Decision.Pause(0, Limit(2, 5)), limitAfter(0))
        assertEquals(Decision.Pause(0, Limit(0, 60)), limitAfter(1))
        assertEquals(Decision.Pause(0, Limit(0, 60)), limitAfter(2))
        assertEquals(Decision.Pause(0, Limit(2, 5)), limitAfter(3))
    }

    @Test
    fun onlyTodaysPartOfTheLimitHasToWait() {
        val limit = Limit(2, 5, weekend = Limit(3, 5))
        val looserWeekend = limit.copy(weekend = Limit(9, 5))
        val looserWeek = limit.copy(opens = 9)
        val used = State(limits = mapOf("a" to limit))
        // On Friday a looser weekend starts at once, because it changes nothing today.
        val onFriday = openApp("a", used, friday)
        assertEquals(false, mustWait("a", looserWeekend, onFriday, friday))
        assertEquals(true, mustWait("a", looserWeek, onFriday, friday))
        // On Saturday it is the other way round.
        val saturday = friday.plus(day)
        val onSaturday = openApp("a", used, saturday)
        assertEquals(true, mustWait("a", looserWeekend, onSaturday, saturday))
        assertEquals(false, mustWait("a", looserWeek, onSaturday, saturday))
        // Dropping the weekend limit counts too: 2 opens are fewer than 3, but 9 are more.
        assertEquals(false, mustWait("a", Limit(2, 5), onSaturday, saturday))
        assertEquals(true, mustWait("a", Limit(9, 5), onSaturday, saturday))
        val waiting = changeLimit("a", looserWeekend, onSaturday, saturday)
        assertEquals(Limit(3, 5), waiting.limitsOn(saturday.local.toLocalDate())["a"])
        assertEquals(Limit(9, 5), waiting.limitsOn(saturday.plus(day).local.toLocalDate())["a"])
        assertEquals(Limit(2, 5), waiting.limitsOn(friday.plus(3 * day).local.toLocalDate())["a"])
    }

    @Test
    fun savingsCountWeekendsApart() {
        val average = mapOf("a" to 60 * 60_000L)
        assertEquals(7 * 30 * 60_000L, savedAWeek(average, Limit(0, 30)))
        assertEquals(5 * 30 * 60_000L, savedAWeek(average, Limit(0, 30, Limit(0, 90))))
    }

    @Test
    fun appsKeepTheirOwnLimits() {
        val two = State(limits = mapOf("a" to Limit(1, 5), "b" to Limit(3, 10)))
        val s = openApp("a", two, start)
        assertEquals(Decision.Block(null), decide("a", s, start.plus(300_000)))
        assertEquals(Decision.Pause(0, Limit(3, 10)), decide("b", s, start.plus(300_000)))
        assertEquals(Decision.Allow, decide("b", openApp("b", s, start), start.plus(599_999)))
    }

    private val tomorrow = start.plus(24 * 3_600_000L)

    private fun State.limit(now: Now) = limitsOn(now.local.toLocalDate())["a"]

    @Test
    fun stricterLimitStartsNow() {
        val s = changeLimit("a", Limit(1, 5), openApp("a", state, start), start)
        assertEquals(Limit(1, 5), s.limit(start))
        assertEquals(emptyMap<String, Later>(), s.later)
    }

    @Test
    fun looserLimitWaitsOnceTheAppWasOpened() {
        val s = changeLimit("a", Limit(9, 5), openApp("a", state, start), start)
        assertEquals(Limit(2, 5), s.limit(start))
        assertEquals(Limit(9, 5), s.limit(tomorrow))
        assertEquals(Decision.Pause(0, Limit(9, 5)), decide("a", s, tomorrow))
    }

    @Test
    fun fewerOpensButLongerSessionsCountsAsLooser() =
        assertTrue(mustWait("a", Limit(1, 60), openApp("a", state, start), start))

    @Test
    fun looserLimitStartsNowIfTheAppIsUnopenedToday() =
        assertEquals(Limit(9, 5), changeLimit("a", Limit(9, 5), state, start).limit(start))

    @Test
    fun removingALimitWaitsToo() {
        val s = changeLimit("a", null, openApp("a", state, start), start)
        assertEquals(Limit(2, 5), s.limit(start))
        assertEquals(Decision.Allow, decide("a", s, tomorrow))
    }

    @Test
    fun savingTheCurrentLimitCancelsAWaitingChange() {
        val waiting = changeLimit("a", Limit(9, 5), openApp("a", state, start), start)
        assertEquals(Limit(2, 5), changeLimit("a", Limit(2, 5), waiting, start).limit(tomorrow))
    }

    @Test
    fun changingOneAppKeepsAnotherAppsDueChange() {
        val waiting = changeLimit("a", Limit(9, 5), openApp("a", state, start), start)
        val s = changeLimit("b", Limit(1, 1), waiting, tomorrow)
        assertEquals(
            mapOf("a" to Limit(9, 5), "b" to Limit(1, 1)),
            s.limitsOn(tomorrow.local.toLocalDate()),
        )
    }

    @Test
    fun blockNowOverridesRunningSession() {
        val s = closeFor(1, null, openApp("a", state, start), start)
        assertEquals(0, (decide("a", s, start) as Decision.Block).by!!.mode)
        assertEquals(Decision.Allow, decide("other", s, start))
        assertEquals(Decision.Allow, decide("a", s, start.plus(60_000)))
    }

    @Test
    fun changingTheClockAndRestartingMovesNoTimer() {
        val s =
            closeFor(60, null, openApp("a", state, start), start)
                .copy(passes = mapOf("b" to Deadline.after(start, 300_000)))
        for (jump in listOf(-86_400_000L, 86_400_000L)) {
            val changed = start.copy(wall = start.wall + jump)
            val anchored = anchorTimers(s, changed)
            val restarted = Now(changed.wall + 60_000, elapsed = 100, boot = 2, local = noon)
            assertEquals(59 * 60_000L, anchored.timed.single().until.remaining(restarted))
            assertEquals(240_000L, anchored.passes.getValue("b").remaining(restarted))
            assertEquals(240_000L, anchored.grants.getValue("a").until.remaining(restarted))
        }
    }

    @Test
    fun aTimerNeverGrowsPastItsLength() {
        val pass = Deadline.after(start, 300_000)
        assertEquals(300_000L, pass.remaining(start.copy(wall = 0, boot = 2)))
    }

    @Test
    fun shorterSessionsAlsoShortenTheOneThatIsRunning() {
        val long = State(limits = mapOf("a" to Limit(2, 60)))
        val s = changeLimit("a", Limit(2, 5), openApp("a", long, start), start)
        assertEquals(300_000L, s.timeLeft("a", start))
        val nearlyOver = start.plus(58 * 60_000L)
        val t = changeLimit("a", Limit(2, 5), openApp("a", long, start), nearlyOver)
        assertEquals(120_000L, t.timeLeft("a", nearlyOver))
    }

    @Test
    fun switchingRequestsOffCallsOffTheOneWaiting() {
        val request = Request("a", Deadline.after(start, 1), Deadline.after(start, 2))
        val s = state.copy(request = request)
        assertNull(changeRequestWait(0, s).request)
        assertEquals(request, changeRequestWait(5, s).request)
        assertNull(restore(State(requestWait = 0), s, start).request)
    }

    @Test
    fun removingALimitDoesNotEscapeBlockNow() {
        val s = changeLimit("a", null, closeFor(1, null, state, start), start)
        assertTrue(decide("a", s, start) is Decision.Block)
        assertEquals(Decision.Allow, decide("a", s, start.plus(60_000)))
    }

    @Test
    fun aSecondShorterBlockDoesNotShortenTheFirst() {
        val s = closeFor(1, null, closeFor(30, null, state, start), start)
        assertTrue(decide("a", s, start.plus(29 * 60_000)) is Decision.Block)
    }

    @Test
    fun changingTheClockDoesNotShortenBlockNow() {
        val d = Deadline.after(start, 60_000)
        val moved =
            start.copy(
                wall = start.wall + 86_400_000,
                local = noon.plusDays(1),
                elapsed = start.elapsed + 1_000,
            )
        assertEquals(59_000, d.remaining(moved))
    }

    @Test
    fun deadlineUsesWallClockAfterReboot() {
        val d = Deadline.after(start, 60_000)
        assertEquals(
            40_000,
            d.remaining(start.copy(wall = start.wall + 20_000, elapsed = 100, boot = 2)),
        )
    }

    // 2026-12-26 is a Saturday, so the next Monday is the 28th.
    private val weekdays = DayOfWeek.entries.take(5).toSet()
    private val work =
        Mode(1, "Work", setOf("a", "x"), weekdays, LocalTime.of(9, 0), LocalTime.of(17, 30))
    private val sleep =
        Mode(
            4,
            "Sleep",
            setOf("a"),
            setOf(DayOfWeek.FRIDAY),
            LocalTime.of(22, 0),
            LocalTime.of(6, 0),
        )

    private fun at(day: Int, hour: Int, minute: Int = 0) =
        start.copy(local = LocalDateTime.of(2026, 12, day, hour, minute))

    private fun closedBy(pkg: String, s: State, now: Now) =
        (decide(pkg, s, now) as? Decision.Block)?.by?.name

    @Test
    fun modeClosesItsAppsOnItsDays() {
        val s = state.copy(modes = mapOf(1 to work))
        assertEquals("Work", closedBy("x", s, at(28, 9)))
        assertNull(closedBy("x", s, at(28, 8, 59)))
        assertNull(closedBy("x", s, at(28, 17, 30)))
        assertNull(closedBy("x", s, at(26, 12)))
        assertNull(closedBy("other", s, at(28, 9)))
    }

    @Test
    fun overnightModeBelongsToTheDayItStarts() {
        assertEquals(at(26, 6).local, sleep.endOfRunAt(at(25, 23).local))
        assertEquals(at(26, 6).local, sleep.endOfRunAt(at(26, 5, 59).local))
        assertEquals(at(25, 22).local to at(26, 6).local, sleep.runAt(at(26, 5, 59).local))
        assertNull(sleep.endOfRunAt(at(26, 6).local))
        assertNull(sleep.endOfRunAt(at(26, 23).local))
        assertNull(sleep.endOfRunAt(at(25, 5).local))
    }

    @Test
    fun sameStartAndEndLastsAWholeDay() {
        val all = sleep.copy(start = LocalTime.MIDNIGHT, end = LocalTime.MIDNIGHT)
        assertEquals(at(26, 0).local, all.endOfRunAt(at(25, 23, 59).local))
        assertNull(all.endOfRunAt(at(26, 0).local))
    }

    @Test
    fun modeWithoutDaysOnlyRunsWhenStarted() {
        val study = work.copy(days = emptySet())
        val s = State(modes = mapOf(1 to study))
        assertEquals(Decision.Allow, decide("x", s, at(28, 12)))
        assertEquals("Work", closedBy("x", closeFor(15, study, s, at(28, 12)), at(28, 12)))
    }

    @Test
    fun theLongestClosureIsNamed() {
        val s =
            State(
                modes =
                    mapOf(
                        1 to work,
                        2 to work.copy(id = 2, name = "Late", end = LocalTime.of(20, 0)),
                    )
            )
        assertEquals("Late", closedBy("x", s, at(28, 12)))
    }

    @Test
    fun usedUpOpensOutlastAModeThatEndsToday() {
        val s =
            state.copy(
                modes = mapOf(1 to work),
                opensDay = at(28, 12).local.toLocalDate(),
                opens = mapOf("a" to 2),
            )
        assertEquals(Decision.Block(null), decide("a", s, at(28, 12)))
    }

    @Test
    fun looseningARunningModeWaitsUntilItEnds() {
        val s = State(modes = mapOf(4 to sleep))
        for (to in
            listOf(
                null,
                sleep.copy(apps = setOf("b")),
                sleep.copy(end = LocalTime.of(5, 0)),
                sleep.copy(days = emptySet()),
            )) {
            val changed = changeMode(4, to, s, at(25, 23))
            assertEquals("Sleep", closedBy("a", changed, at(26, 5, 59)))
            assertEquals(to, changed.modesAt(at(26, 6).local)[4])
        }
    }

    @Test
    fun tighteningARunningModeStartsNow() {
        val s =
            changeMode(
                4,
                sleep.copy(apps = setOf("a", "b"), end = LocalTime.of(7, 0)),
                State(modes = mapOf(4 to sleep)),
                at(25, 23),
            )
        assertEquals("Sleep", closedBy("b", s, at(25, 23)))
        assertEquals("Sleep", closedBy("a", s, at(26, 6, 30)))
    }

    @Test
    fun aModeThatIsOffCanChangeAtOnce() =
        assertEquals(
            emptyMap<Int, Mode>(),
            changeMode(1, null, State(modes = mapOf(1 to work)), at(28, 8)).modes,
        )

    @Test
    fun editingAModeDoesNotFreeAppsItWasStartedFor() {
        val study = work.copy(days = emptySet())
        val started = closeFor(30, study, State(modes = mapOf(1 to study)), at(28, 12))
        assertEquals("Work", closedBy("x", changeMode(1, null, started, at(28, 12)), at(28, 12)))
    }

    @Test
    fun passOpensOneAppForAFewMinutes() {
        val now = at(28, 12)
        val s = usePass("a", state.copy(modes = mapOf(1 to work)), now)
        assertEquals(1, s.passesLeft(now))
        assertEquals(Decision.Allow, decide("a", s, now.plus(299_999)))
        assertEquals("Work", closedBy("x", s, now))
        assertEquals("Work", closedBy("a", s, now.plus(300_000)))
        assertEquals(0, s.opensUsed("a", now))
    }

    @Test
    fun passesRunOutAndComeBackTheNextDay() {
        val s = State(modes = mapOf(1 to work))
        val both = usePass("x", usePass("a", s, at(28, 12)), at(28, 12))
        val later = at(28, 12).plus(300_000)
        assertSame(both, usePass("a", both, later))
        assertEquals(PASSES_A_DAY, both.passesLeft(at(29, 12)))
        assertEquals(
            1,
            usePass("a", both, at(29, 12).copy(elapsed = 90_000_000)).passesLeft(at(29, 12)),
        )
    }

    @Test
    fun passIsNotSpentOnAnAppThatIsOpenOrOnPause() {
        assertSame(state, usePass("a", state, start))
        val used = usePass("a", closeFor(30, null, state, start), start)
        assertSame(used, usePass("a", used, start))
    }

    @Test
    fun passWorksWhenOpensAreUsedUp() {
        val spent = state.copy(opensDay = noon.toLocalDate(), opens = mapOf("a" to 2))
        assertEquals(Decision.Allow, decide("a", usePass("a", spent, start), start))
    }

    @Test
    fun leavingCountsForTodayOnly() {
        val s = leaveApp(leaveApp(state, start), start)
        assertEquals(2, s.leftToday(start))
        assertEquals(0, s.leftToday(tomorrow))
        assertEquals(1, leaveApp(s, tomorrow).leftToday(tomorrow))
    }

    @Test
    fun restoringReplacesLimitsAndModes() {
        val s =
            restore(
                State(limits = mapOf("b" to Limit(1, 1)), modes = mapOf(4 to sleep)),
                state.copy(modes = mapOf(1 to work)),
                start,
            )
        assertEquals(mapOf("b" to Limit(1, 1)), s.limits)
        assertEquals(mapOf(4 to sleep), s.modes)
    }

    @Test
    fun restoringALooserBackupDoesNotOpenWhatIsClosed() {
        val now = at(28, 12)
        val used =
            openApp("b", State(limits = mapOf("b" to Limit(1, 5)), modes = mapOf(1 to work)), now)
        val s = restore(State(limits = mapOf("b" to Limit(50, 60))), used, now)
        assertEquals("Work", closedBy("x", s, now))
        assertEquals(Limit(1, 5), s.limitsOn(now.local.toLocalDate())["b"])
        assertEquals(Limit(50, 60), s.limitsOn(now.local.toLocalDate().plusDays(1))["b"])
        assertNull(closedBy("x", s, at(28, 18)))
    }

    private val daily = State(limits = mapOf("a" to Limit(0, 30)))

    private fun spend(minutes: Int, s: State, now: Now) =
        addSpent(mapOf("a" to minutes * 60_000L), s, now)

    @Test
    fun dailyTotalAsksThenClosesWhenUsedUp() {
        assertEquals(Decision.Pause(0, Limit(0, 30)), decide("a", daily, start))
        val open = openApp("a", daily, start)
        assertEquals(Decision.Allow, decide("a", spend(29, open, start), start.plus(29 * 60_000L)))
        assertEquals(
            Decision.Block(null),
            decide("a", spend(30, open, start), start.plus(30 * 60_000L)),
        )
    }

    @Test
    fun dailyTotalCountsOnlyTimeInTheApp() {
        val open = spend(10, openApp("a", daily, start), start)
        assertEquals(20 * 60_000L, open.timeLeft("a", start.plus(3 * 3_600_000L)))
        assertEquals(
            Decision.Pause(1, Limit(0, 30)),
            decide("a", endSession("a", 0, open, start), start.plus(3 * 3_600_000L)),
        )
    }

    /** A limit this new can change at once, even to the other kind. */
    private val fresh = mapOf("a" to Deadline.after(start, 60_000))

    @Test
    fun changingADailyTotalToOpensEndsTheSession() {
        val open = openApp("a", daily.copy(undo = fresh), start)
        val s = changeLimit("a", Limit(2, 5), open, start)
        assertEquals(Decision.Pause(1, Limit(2, 5)), decide("a", s, start))
        assertNull(s.timeLeft("a", start))
        // Not even in the last minutes of the day-long session.
        val end = start.plus(24 * 3_600_000L - 1)
        assertEquals(Decision.Pause(0, Limit(2, 5)), decide("a", s, end))
        // Opening it again starts a normal session.
        val again = openApp("a", s, start)
        assertEquals(Decision.Allow, decide("a", again, start.plus(299_999)))
        assertEquals(Decision.Block(null), decide("a", again, start.plus(300_000)))
    }

    @Test
    fun aChangeToOpensThatComesDueOvernightEndsTheSession() {
        val evening = start.copy(local = noon.withHour(22))
        val s = changeLimit("a", Limit(10, 5), openApp("a", daily, evening), evening)
        assertEquals(Decision.Allow, decide("a", s, evening))
        val morning = evening.plus(10 * 3_600_000L)
        assertEquals(Decision.Pause(0, Limit(10, 5)), decide("a", s, morning))
        assertNull(s.timeLeft("a", morning))
    }

    @Test
    fun changingOpensToADailyTotalKeepsTheSession() {
        val s = changeLimit("a", Limit(0, 8), openApp("a", state.copy(undo = fresh), start), start)
        assertEquals(Decision.Allow, decide("a", s, start.plus(299_999)))
        assertEquals(Decision.Pause(1, Limit(0, 8)), decide("a", s, start.plus(300_000)))
    }

    @Test
    fun dailyTotalResetsNextDay() {
        val used = spend(30, openApp("a", daily, start), start)
        assertEquals(
            Decision.Pause(0, Limit(0, 30)),
            decide("a", endSession("a", 0, used, start), start.plus(24 * 3_600_000L)),
        )
    }

    @Test
    fun timeSpentCarriesOverWhenTheLimitChangesKind() {
        val used =
            spend(
                10,
                openApp("a", state.copy(undo = fresh), start),
                start,
            ) // 2 opens of 5 minutes, so 10 in all
        val changed = changeLimit("a", Limit(0, 10), endSession("a", 0, used, start), start)
        assertEquals(Decision.Block(null), decide("a", changed, start))
    }

    @Test
    fun switchingKindWaitsOnceTheAppWasOpened() {
        assertEquals(false, mustWait("a", Limit(0, 60), state, start))
        val used = openApp("a", state, start)
        assertTrue(mustWait("a", Limit(0, 1), used, start))
        assertTrue(mustWait("a", Limit(1, 1), openApp("a", daily, start), start))
        // Going through the other kind can't refill opens that are used up.
        val spent = used.copy(opens = mapOf("a" to 2), grants = emptyMap())
        val s = changeLimit("a", Limit(0, 50), spent, start)
        assertEquals(Decision.Block(null), decide("a", s, start))
        assertEquals(Limit(0, 50), s.limit(tomorrow))
    }

    @Test
    fun useThatBeganBeforeMidnightStillHoldsTheLimit() {
        val late = start.copy(local = noon.withHour(23).withMinute(58))
        val after = late.plus(3 * 60_000)
        assertTrue(mustWait("a", null, openApp("a", state, late), after))
        val total = spend(30, openApp("a", daily, late), after)
        assertTrue(mustWait("a", null, total, after))
        assertTrue(mustWait("a", null, endSession("a", 0, total, after), after))
        // The next day nothing has been used yet.
        assertEquals(
            false,
            mustWait("a", null, endSession("a", 0, total, after), after.plus(24 * 3_600_000L)),
        )
    }

    @Test
    fun aChangeThatHasStartedIsNoLongerWaiting() {
        val s = changeLimit("a", Limit(9, 5), openApp("a", state, start), start)
        assertEquals(setOf("a"), s.waitingOn(noon.toLocalDate()).keys)
        assertEquals(emptySet<String>(), s.waitingOn(noon.toLocalDate().plusDays(1)).keys)
    }

    @Test
    fun timeLeftFollowsTheSessionOrThePass() {
        assertNull(state.timeLeft("a", start))
        assertEquals(240_000L, openApp("a", state, start).timeLeft("a", start.plus(60_000)))
    }

    @Test
    fun waitCanGrowWithEveryOpen() {
        val growing = state.copy(limits = mapOf("a" to Limit(10, 5)), wait = WAIT_GROWS)
        assertEquals(3, growing.waitFor("a", start))
        assertEquals(6, openApp("a", growing, start).waitFor("a", start))
        assertEquals(
            15,
            growing
                .copy(opensDay = noon.toLocalDate(), opens = mapOf("a" to 9))
                .waitFor("a", start),
        )
        assertEquals(5, state.waitFor("a", start))
    }

    @Test
    fun savingsAreNeverNegative() {
        val hour = 3_600_000L
        assertEquals(7 * hour / 2, savedAWeek(mapOf("a" to hour, "b" to hour / 10), Limit(0, 30)))
    }

    private val minute = 60_000L
    private val outOfPasses =
        closeFor(600, null, state, start).copy(opensDay = noon.toLocalDate(), passesUsed = 2)

    @Test
    fun requestOpensOnlyAfterTheWaitAndForAsLongAsAPass() {
        val asked = askFor("a", outOfPasses, start)
        assertSame(asked, openRequested("a", asked, start.plus(minute - 1)))
        val ready = start.plus(minute)
        val opened = openRequested("a", asked, ready)
        assertEquals(Decision.Allow, decide("a", opened, ready.plus(5 * minute - 1)))
        assertTrue(decide("a", opened, ready.plus(5 * minute)) is Decision.Block)
        assertNull(opened.request)
    }

    @Test
    fun requestNeedsAClosedAppAndNoPasses() {
        val onePass = outOfPasses.copy(passesUsed = 1)
        assertSame(onePass, askFor("a", onePass, start))
        val notClosed = state.copy(opensDay = noon.toLocalDate(), passesUsed = 2)
        assertSame(notClosed, askFor("a", notClosed, start))
        val off = outOfPasses.copy(requestWait = 0)
        assertSame(off, askFor("a", off, start))
    }

    @Test
    fun requestsTakeLongerEachTimeAndResetNextDay() {
        fun waits(s: State) = (0..4).map { s.copy(requestsUsed = it).requestMinutes(start) }
        assertEquals(listOf(1, 2, 5, 10, 10), waits(outOfPasses))
        assertEquals(listOf(5, 10, 10, 10, 10), waits(outOfPasses.copy(requestWait = 5)))
        val used = outOfPasses.copy(requestsUsed = 3)
        assertEquals(1, used.requestMinutes(start.plus(24 * 3_600_000L)))
    }

    @Test
    fun changingYourMindIsFreeAndAnOldRequestRunsOut() {
        val asked = askFor("a", outOfPasses, start)
        assertEquals(1, stopAsking(asked).requestMinutes(start))
        val late = start.plus(11 * minute)
        assertNull(asked.requestFor("a", late))
        assertSame(asked, openRequested("a", asked, late))
    }

    @Test
    fun theWaitCantBeMadeEasierOnceThePassesAreGone() {
        assertTrue(requestWaitLocked(1, outOfPasses.copy(requestWait = 0), start))
        assertTrue(requestWaitLocked(1, outOfPasses.copy(requestWait = 5), start))
        assertEquals(false, requestWaitLocked(0, outOfPasses, start))
        assertEquals(false, requestWaitLocked(1, state.copy(requestWait = 0), start))
        val strict = outOfPasses.copy(requestWait = 0)
        assertEquals(0, restore(State(requestWait = 1), strict, start).requestWait)
    }

    @Test
    fun aNewLimitCanBeUndoneForTenMinutes() {
        val used = openApp("b", changeLimit("b", Limit(2, 5), state, start), start)
        assertEquals(false, mustWait("b", null, used, start.plus(10 * minute - 1)))
        assertTrue(mustWait("b", null, used, start.plus(10 * minute)))
        // Editing an old limit doesn't make it new.
        val edited = changeLimit("a", Limit(1, 5), openApp("a", state, start), start)
        assertTrue(mustWait("a", null, edited, start))
    }

    @Test
    fun aLimitThatEndsTonightCanBeKept() {
        val ending = changeLimit("a", null, openApp("a", state, start), start)
        assertNull(ending.later.getValue("a").limit)
        assertEquals(emptyMap<String, Later>(), changeLimit("a", Limit(2, 5), ending, start).later)
    }
}
