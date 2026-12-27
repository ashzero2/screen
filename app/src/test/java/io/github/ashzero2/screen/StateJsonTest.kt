package io.github.ashzero2.screen

import io.github.ashzero2.screen.core.*
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class StateJsonTest {
    private fun roundTrip(s: State) = JSONObject(s.toJson().toString()).toState()

    private val sleep = Mode(4, "Sleep", setOf("a", "b"), setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY), LocalTime.of(22, 30), LocalTime.of(6, 0))

    @Test fun emptyStateSurvivesSaving() = assertEquals(State(), roundTrip(State()))

    @Test fun fullStateSurvivesSaving() {
        val full = State(
            limits = mapOf("a" to Limit(10, 5), "b" to Limit(0, 1)),
            later = mapOf("a" to Later(LocalDate.of(2026, 12, 28), Limit(20, 5)), "b" to Later(LocalDate.of(2026, 12, 28), null)),
            modes = mapOf(4 to sleep, 5 to sleep.copy(id = 5, name = "By hand", days = emptySet())),
            laterModes = mapOf(4 to LaterMode(LocalDateTime.of(2026, 12, 28, 6, 0), sleep.copy(apps = setOf("a"))),
                5 to LaterMode(LocalDateTime.of(2026, 12, 28, 6, 0), null)),
            timed = listOf(Timed(0, "", setOf("a"), Deadline(wall = 1_798_300_000_000, elapsed = 9_000_000_000, boot = 7))),
            opensDay = LocalDate.of(2026, 12, 27),
            opens = mapOf("a" to 4),
            grants = mapOf("a" to Deadline(1, 2, 3)),
            passesUsed = 1,
            passes = mapOf("b" to Deadline(4, 5, 6)),
        )
        assertEquals(full, roundTrip(full))
    }

    @Test fun filesFromOlderVersionsStillLoad() {
        val old = State(limits = mapOf("a" to Limit(1, 2))).toJson()
            .apply { listOf("later", "modes", "laterModes", "timed", "passesUsed", "passes").forEach(::remove) }
        assertEquals(mapOf("a" to Limit(1, 2)), old.toState().limits)
    }

    @Test fun newerFormatIsRefused() {
        val newer = State().toJson().put("format", 99)
        assertThrows(IllegalArgumentException::class.java) { newer.toState() }
    }
}
