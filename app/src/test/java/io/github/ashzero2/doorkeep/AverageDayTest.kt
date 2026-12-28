package io.github.ashzero2.doorkeep

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class AverageDayTest {
    private val first = LocalDate.of(2026, 12, 20)

    private fun days(vararg minutes: Long) = minutes.mapIndexed { i, m ->
        DayUse(first.plusDays(i.toLong()), if (m == 0L) emptyMap() else mapOf("a" to m))
    }

    @Test fun todayIsLeftOut() = assertEquals(mapOf("a" to 20L), averageDay(days(10, 30, 999)))

    @Test
    fun theOldestDayAndroidKeptMayBeIncomplete() =
        assertEquals(mapOf("a" to 40L), averageDay(days(0, 1, 40, 40, 5)))

    @Test
    fun nothingButTodayMeansNoAverage() =
        assertEquals(emptyMap<String, Long>(), averageDay(days(0, 0, 50)))
}
