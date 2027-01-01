package io.github.ashzero2.doorkeep

import io.github.ashzero2.doorkeep.core.Deadline
import io.github.ashzero2.doorkeep.core.Grant
import io.github.ashzero2.doorkeep.core.Later
import io.github.ashzero2.doorkeep.core.LaterMode
import io.github.ashzero2.doorkeep.core.Limit
import io.github.ashzero2.doorkeep.core.Mode
import io.github.ashzero2.doorkeep.core.Now
import io.github.ashzero2.doorkeep.core.Request
import io.github.ashzero2.doorkeep.core.State
import io.github.ashzero2.doorkeep.core.Timed
import io.github.ashzero2.doorkeep.core.WAIT_GROWS
import io.github.ashzero2.doorkeep.core.restore
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class StateJsonTest {
    @Test
    fun aBackupHasTheMessageButNotTheName() {
        val s = State(name = "Sam", message = "Call Mum", showLast = false)
        assertEquals(s.copy(name = ""), readBackup(s.toBackup(now), emptySet()))
    }

    @Test
    fun restoringOnlyReplacesTheMessageWithAnother() {
        val here = State(name = "Sam", message = "Call Mum")
        assertEquals(here, restore(State(), here, now))
        assertEquals("Read", restore(State(message = "Read"), here, now).message)
    }

    /** Before the message there was a reason, which the door finished as a sentence. */
    @Test
    fun anOldReasonBecomesTheMessage() {
        fun read(reason: String) =
            State().toJson().apply { remove("message") }.put("reason", reason).toState().message
        assertEquals("I want this time for sleep.", read("Sleep"))
        assertEquals("Finish my thesis", read("Finish my thesis"))
        assertEquals("", read(""))
    }

    private fun roundTrip(s: State) = JSONObject(s.toJson().toString()).toState()

    private val sleep =
        Mode(
            4,
            "Sleep",
            setOf("a", "b"),
            setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY),
            LocalTime.of(22, 30),
            LocalTime.of(6, 0),
        )

    @Test fun emptyStateSurvivesSaving() = assertEquals(State(), roundTrip(State()))

    @Test
    fun fullStateSurvivesSaving() {
        val full =
            State(
                limits = mapOf("a" to Limit(10, 5), "b" to Limit(0, 1, weekend = Limit(3, 20))),
                later =
                    mapOf(
                        "a" to Later(LocalDate.of(2026, 12, 28), Limit(20, 5, Limit(0, 90))),
                        "b" to Later(LocalDate.of(2026, 12, 28), null),
                    ),
                modes =
                    mapOf(4 to sleep, 5 to sleep.copy(id = 5, name = "By hand", days = emptySet())),
                laterModes =
                    mapOf(
                        4 to
                            LaterMode(
                                LocalDateTime.of(2026, 12, 28, 6, 0),
                                sleep.copy(apps = setOf("a")),
                            ),
                        5 to LaterMode(LocalDateTime.of(2026, 12, 28, 6, 0), null),
                    ),
                timed =
                    listOf(
                        Timed(
                            0,
                            "",
                            setOf("a"),
                            Deadline(1_798_300_000_000, 9_000_000_000, boot = 7, length = 60_000),
                        )
                    ),
                opensDay = LocalDate.of(2026, 12, 27),
                opens = mapOf("a" to 4),
                grants =
                    mapOf(
                        "a" to Grant(Deadline(1, 2, 3), daily = false),
                        "b" to Grant(Deadline(4, 5, 6), daily = true, minutes = 2),
                    ),
                kept = mapOf("a" to 480_000L),
                returns = 3,
                passesUsed = 1,
                request = Request("a", Deadline(1, 2, 3), Deadline(7, 8, 9)),
                requestsUsed = 2,
                requestWait = 5,
                undo = mapOf("a" to Deadline(2, 3, 4)),
                left = 6,
                spent = mapOf("a" to 90_000L),
                wait = WAIT_GROWS,
                warn = 5,
                name = "Sam",
                message = "Sleep",
                lastOpened = mapOf("a" to LocalTime.of(15, 40, 12)),
                showLast = false,
                wallpaper = true,
                makerBattery = true,
                passes = mapOf("b" to Deadline(4, 5, 6)),
            )
        assertEquals(full, roundTrip(full))
    }

    @Test
    fun filesFromOlderVersionsStillLoad() {
        val old =
            State(limits = mapOf("a" to Limit(1, 2))).toJson().apply {
                listOf(
                        "later",
                        "modes",
                        "laterModes",
                        "timed",
                        "passesUsed",
                        "passes",
                        "left",
                        "spent",
                        "wait",
                        "warn",
                        "requestsUsed",
                        "requestWait",
                        "undo",
                        "lastOpened",
                        "showLast",
                    )
                    .forEach(::remove)
            }
        assertEquals(mapOf("a" to Limit(1, 2)), old.toState().limits)
    }

    /** Older files don't say what kind a session is, so it is taken from the app's limit. */
    @Test
    fun sessionsFromOlderVersionsKeepRunning() {
        val grants =
            mapOf(
                "a" to Grant(Deadline(1, 2, 3), daily = false),
                "b" to Grant(Deadline(4, 5, 6), daily = true),
            )
        val old =
            State(limits = mapOf("a" to Limit(2, 5), "b" to Limit(0, 30)), grants = grants).toJson()
        old.getJSONObject("grants").run { keys().forEach { getJSONObject(it).remove("daily") } }
        assertEquals(grants, old.toState().grants)
    }

    @Test
    fun newerFormatIsRefused() {
        val newer = State().toJson().put("format", 99)
        assertThrows(IllegalArgumentException::class.java) { newer.toState() }
    }

    private val now = Now(0, 0, 1, LocalDateTime.of(2026, 12, 27, 12, 0))

    @Test
    fun backupKeepsLimitsAndModesButNotTheDay() {
        val s =
            State(
                limits = mapOf("a" to Limit(3, 5, weekend = Limit(0, 60))),
                modes = mapOf(4 to sleep),
                opensDay = LocalDate.of(2026, 12, 27),
                opens = mapOf("a" to 2),
                left = 4,
            )
        assertEquals(
            State(limits = s.limits, modes = s.modes),
            readBackup(s.toBackup(now), emptySet()),
        )
    }

    @Test
    fun backupNeverLimitsEssentialApps() {
        val s =
            State(
                limits = mapOf("phone" to Limit(1, 1), "a" to Limit(1, 1)),
                modes = mapOf(4 to sleep, 5 to sleep.copy(id = 5, apps = setOf("phone"))),
            )
        val read = readBackup(s.toBackup(now), setOf("phone", "b"))
        assertEquals(setOf("a"), read.limits.keys)
        assertEquals(mapOf(4 to setOf("a")), read.modes.mapValues { it.value.apps })
    }

    @Test
    fun wrongFilesAreRefused() {
        val bad = State(limits = mapOf("a" to Limit(-1, 5))).toBackup(now)
        val huge = State(limits = mapOf("a" to Limit(50_000, 50_000))).toBackup(now)
        val hugeWeekend = State(limits = mapOf("a" to Limit(1, 5, Limit(1, 50_000))))
        val hugeId = State(modes = mapOf(Int.MAX_VALUE to sleep.copy(id = Int.MAX_VALUE)))
        val longName = State(modes = mapOf(4 to sleep.copy(name = "x".repeat(101))))
        for (text in
            listOf(
                "",
                "hello",
                "{}",
                "[]",
                State().toJson().toString(),
                bad,
                huge,
                hugeWeekend.toBackup(now),
                hugeId.toBackup(now),
                longName.toBackup(now),
                State(message = "x".repeat(81)).toBackup(now),
            )) assertThrows(
            text,
            Exception::class.java,
        ) {
            readBackup(text, emptySet())
        }
    }
}
