package com.grimorio.feature.collections

import com.grimorio.core.database.entity.DailyReadingStat
import com.grimorio.core.database.entity.ReadingSpeedStat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToInt

data class HeatmapDayCell(
    val dateIso: String,
    val displayDate: String,
    val pagesRead: Int,
    val durationMillis: Long,
    /** Intensity bucket 0..4 (0 = no reading, 4 = peak day). */
    val level: Int,
    val isFuture: Boolean = false,
)

data class HeatmapWeekColumn(
    val monthLabel: String?,
    val days: List<HeatmapDayCell>,
)

data class ComputedReadingStats(
    val pagesPerHour: Int,
    val totalPagesRead: Int,
    val totalDurationMillis: Long,
    val activeDaysCount: Int,
    val currentStreakDays: Int,
    val bestStreakDays: Int,
    val weeks: List<HeatmapWeekColumn>,
)

object ReadingStatsCalculator {

    private val isoFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val displayFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ITALIAN)
    private val monthShortFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM", Locale.ITALIAN)

    fun compute(
        dailyStats: List<DailyReadingStat>,
        speedStat: ReadingSpeedStat,
        today: LocalDate = LocalDate.now(),
        weeksToShow: Int = 20,
    ): ComputedReadingStats {
        val byDay = dailyStats.associateBy { it.day }

        val pagesPerHour = if (speedStat.totalDurationMillis >= 5_000L && speedStat.totalPages > 0) {
            ((speedStat.totalPages * 3_600_000.0) / speedStat.totalDurationMillis.toDouble())
                .roundToInt()
                .coerceAtLeast(1)
        } else {
            0
        }

        val totalPages = maxOf(
            speedStat.totalPages,
            dailyStats.sumOf { it.pages },
        )
        val totalDuration = maxOf(
            speedStat.totalDurationMillis,
            dailyStats.sumOf { it.durationMillis },
        )

        val endMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val startMonday = endMonday.minusWeeks((weeksToShow - 1).toLong())

        val maxDailyPages = dailyStats.maxOfOrNull { it.pages }?.coerceAtLeast(1) ?: 1

        val weekColumns = ArrayList<HeatmapWeekColumn>(weeksToShow)
        var lastLabeledMonth = -1

        for (w in 0 until weeksToShow) {
            val weekStart = startMonday.plusWeeks(w.toLong())
            val firstOfWeekMonth = weekStart.monthValue
            val monthLabel = if (firstOfWeekMonth != lastLabeledMonth) {
                lastLabeledMonth = firstOfWeekMonth
                weekStart.format(monthShortFormatter).replaceFirstChar { it.titlecase(Locale.ITALIAN) }
            } else {
                null
            }

            val cells = (0..6).map { dayOffset ->
                val date = weekStart.plusDays(dayOffset.toLong())
                val iso = date.format(isoFormatter)
                val stat = byDay[iso]
                val pages = stat?.pages ?: 0
                val duration = stat?.durationMillis ?: 0L
                val isFuture = date.isAfter(today)
                HeatmapDayCell(
                    dateIso = iso,
                    displayDate = date.format(displayFormatter),
                    pagesRead = pages,
                    durationMillis = duration,
                    level = computeIntensityLevel(pages, maxDailyPages),
                    isFuture = isFuture,
                )
            }
            weekColumns.add(HeatmapWeekColumn(monthLabel = monthLabel, days = cells))
        }

        // Compute active days & streaks across available dailyStats
        val activeDates = dailyStats
            .filter { it.pages > 0 }
            .mapNotNull { runCatching { LocalDate.parse(it.day, isoFormatter) }.getOrNull() }
            .toSortedSet()

        var bestStreak = 0
        var running = 0
        var prevDate: LocalDate? = null
        for (d in activeDates) {
            running = if (prevDate != null && prevDate.plusDays(1) == d) running + 1 else 1
            if (running > bestStreak) bestStreak = running
            prevDate = d
        }

        var currentStreak = 0
        var cursor = if (today in activeDates) today else today.minusDays(1)
        while (cursor in activeDates) {
            currentStreak++
            cursor = cursor.minusDays(1)
        }

        return ComputedReadingStats(
            pagesPerHour = pagesPerHour,
            totalPagesRead = totalPages,
            totalDurationMillis = totalDuration,
            activeDaysCount = activeDates.size,
            currentStreakDays = currentStreak,
            bestStreakDays = bestStreak,
            weeks = weekColumns,
        )
    }

    internal fun computeIntensityLevel(pages: Int, maxPages: Int): Int {
        if (pages <= 0) return 0
        if (maxPages <= 4) return minOf(4, pages)
        val ratio = pages.toFloat() / maxPages.toFloat()
        return when {
            ratio <= 0.25f -> 1
            ratio <= 0.50f -> 2
            ratio <= 0.75f -> 3
            else -> 4
        }
    }
}
