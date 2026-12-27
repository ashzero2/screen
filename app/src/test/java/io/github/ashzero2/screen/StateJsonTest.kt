package io.github.ashzero2.screen

import io.github.ashzero2.screen.core.*
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class StateJsonTest {
    private fun roundTrip(s: State) = JSONObject(s.toJson().toString()).toState()

    @Test fun emptyStateSurvivesSaving() = assertEquals(State(), roundTrip(State()))

    @Test fun fullStateSurvivesSaving() {
        val full = State(
            limits = mapOf("a" to Limit(10, 5), "b" to Limit(0, 1)),
            schedule = Schedule(LocalTime.of(22, 30), LocalTime.of(6, 0)),
            blockNow = Deadline(wall = 1_798_300_000_000, elapsed = 9_000_000_000, boot = 7),
            opensDay = LocalDate.of(2026, 12, 27),
            opens = mapOf("a" to 4),
            grants = mapOf("a" to Deadline(1, 2, 3)),
        )
        assertEquals(full, roundTrip(full))
    }

    @Test fun newerFormatIsRefused() {
        val newer = State().toJson().put("format", 99)
        assertThrows(IllegalArgumentException::class.java) { newer.toState() }
    }
}
