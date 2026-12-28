package io.github.ashzero2.doorkeep.core

import io.github.ashzero2.doorkeep.core.EventType.PAUSED
import io.github.ashzero2.doorkeep.core.EventType.RESUMED
import io.github.ashzero2.doorkeep.core.EventType.SCREEN_OFF
import io.github.ashzero2.doorkeep.core.EventType.STOPPED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForegroundTrackerTest {
    private fun tracker(vararg e: AppEvent) =
        ForegroundTracker(setOf("home")).also { t -> e.forEach(t::accept) }

    @Test
    fun lateStopOfPreviousAppKeepsNewAppOpen() {
        val t =
            tracker(
                AppEvent(1, RESUMED, "a", "A"),
                AppEvent(2, PAUSED, "a", "A"),
                AppEvent(3, RESUMED, "b", "B"),
                AppEvent(4, STOPPED, "a", "A"),
            )
        assertEquals("b", t.focused)
    }

    @Test
    fun stopOfOldCopyKeepsSameScreenOpen() {
        val t =
            tracker(
                AppEvent(1, RESUMED, "a", "A"),
                AppEvent(2, PAUSED, "a", "A"),
                AppEvent(3, RESUMED, "a", "A"),
                AppEvent(4, STOPPED, "a", "A"),
            )
        assertEquals("a", t.focused)
    }

    @Test
    fun stopWithoutPauseCloses() {
        assertNull(tracker(AppEvent(1, RESUMED, "a", "A"), AppEvent(2, STOPPED, "a", "A")).focused)
    }

    @Test
    fun homeClearsAppWithMissingPause() {
        val t =
            tracker(
                AppEvent(1, RESUMED, "a", "A"),
                AppEvent(2, RESUMED, "home", "H"),
                AppEvent(3, PAUSED, "home", "H"),
            )
        assertNull(t.focused)
    }

    @Test
    fun splitScreenSeesBothApps() {
        val t = tracker(AppEvent(1, RESUMED, "a", "A"), AppEvent(2, RESUMED, "b", "B"))
        assertEquals(mapOf("a" to 1L, "b" to 2L), t.visible)
    }

    @Test
    fun screenOffClosesEverything() {
        assertNull(tracker(AppEvent(1, RESUMED, "a", "A"), AppEvent(2, SCREEN_OFF)).focused)
    }

    @Test
    fun totalsNeverOverlapWhenPauseIsMissing() {
        val events = listOf(AppEvent(0, RESUMED, "a", "A"), AppEvent(40, RESUMED, "b", "B"))
        assertEquals(mapOf("a" to 40L, "b" to 60L), usageTotals(events, 0, 100))
    }

    @Test
    fun totalsSplitAtMidnight() {
        val events = listOf(AppEvent(50, RESUMED, "a", "A"), AppEvent(130, PAUSED, "a", "A"))
        assertEquals(mapOf("a" to 50L), usageTotals(events, 0, 100))
        assertEquals(mapOf("a" to 30L), usageTotals(events, 100, 200))
    }

    @Test
    fun totalsIgnoreScreenOffTime() {
        val events =
            listOf(
                AppEvent(0, RESUMED, "a", "A"),
                AppEvent(10, SCREEN_OFF),
                AppEvent(90, RESUMED, "a", "A"),
            )
        assertEquals(mapOf("a" to 20L), usageTotals(events, 0, 100))
    }
}
