package com.grimorio.feature.collections

import com.grimorio.core.database.entity.DailyReadingStat
import com.grimorio.core.database.entity.ReadingSpeedStat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ReadingStatsCalculatorTest {

    @Test
    fun `computes 20-week heatmap, pages per hour, and reading streaks accurately`() {
        val today = LocalDate.of(2026, 12, 25)
        val daily = listOf(
            DailyReadingStat(day = "2026-12-23", pages = 30, durationMillis = 1_800_000L),
            DailyReadingStat(day = "2026-12-24", pages = 60, durationMillis = 3_600_000L),
            DailyReadingStat(day = "2026-12-25", pages = 90, durationMillis = 3_600_000L),
        )
        val speed = ReadingSpeedStat(
            totalPages = 180,
            totalDurationMillis = 9_000_000L, // 2.5 hours -> 72 pages/hour
        )

        val computed = ReadingStatsCalculator.compute(
            dailyStats = daily,
            speedStat = speed,
            today = today,
            weeksToShow = 20,
        )

        assertEquals(20, computed.weeks.size)
        assertTrue(computed.weeks.all { it.days.size == 7 })
        assertEquals(72, computed.pagesPerHour)
        assertEquals(180, computed.totalPagesRead)
        assertEquals(3, computed.activeDaysCount)
        assertEquals(3, computed.currentStreakDays)
        assertEquals(3, computed.bestStreakDays)

        val todayCell = computed.weeks.last().days.first { it.dateIso == "2026-12-25" }
        assertEquals(90, todayCell.pagesRead)
        assertEquals(4, todayCell.level)
    }
}
