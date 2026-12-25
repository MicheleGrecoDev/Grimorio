package com.grimorio.core.model.util

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryDateGroupTest {
    private val today = LocalDate.of(2026, 12, 24)

    private fun g(date: LocalDate) = HistoryDateGroup.classify(date, today)

    @Test fun today_and_yesterday() {
        assertEquals(HistoryDateGroup.TODAY, g(today))
        assertEquals(HistoryDateGroup.YESTERDAY, g(today.minusDays(1)))
    }

    @Test fun week_month_lastMonth_older() {
        assertEquals(HistoryDateGroup.THIS_WEEK, g(today.minusDays(6)))
        assertEquals(HistoryDateGroup.THIS_MONTH, g(LocalDate.of(2026, 12, 3)))
        assertEquals(HistoryDateGroup.LAST_MONTH, g(LocalDate.of(2026, 11, 30)))
        assertEquals(HistoryDateGroup.OLDER, g(LocalDate.of(2026, 10, 31)))
    }

    @Test fun lastMonth_crossesYear() {
        val jan = LocalDate.of(2027, 1, 20)
        assertEquals(HistoryDateGroup.LAST_MONTH, HistoryDateGroup.classify(LocalDate.of(2026, 12, 5), jan))
    }

    @Test fun filters() {
        assertTrue(HistoryDateFilter.ALL.accepts(HistoryDateGroup.OLDER))
        assertTrue(HistoryDateFilter.WEEK.accepts(HistoryDateGroup.YESTERDAY))
        assertTrue(!HistoryDateFilter.TODAY.accepts(HistoryDateGroup.YESTERDAY))
        assertTrue(!HistoryDateFilter.MONTH.accepts(HistoryDateGroup.LAST_MONTH))
    }

    @Test fun formatDuration() {
        assertEquals("<1 min", formatDurationShort(30_000))
        assertEquals("18 min", formatDurationShort(18 * 60_000L))
        assertEquals("1 h 05 min", formatDurationShort(65 * 60_000L))
    }
}
