package com.grimorio.core.model.util

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Date buckets of the Cronologia list, newest first. */
enum class HistoryDateGroup(val label: String) {
    TODAY("Oggi"),
    YESTERDAY("Ieri"),
    THIS_WEEK("Questa settimana"),
    THIS_MONTH("Questo mese"),
    LAST_MONTH("Mese scorso"),
    OLDER("Più vecchi");

    companion object {
        fun of(
            timestampMillis: Long,
            nowMillis: Long = System.currentTimeMillis(),
            zone: ZoneId = ZoneId.systemDefault(),
        ): HistoryDateGroup {
            val day = Instant.ofEpochMilli(timestampMillis).atZone(zone).toLocalDate()
            val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
            return classify(day, today)
        }

        internal fun classify(day: LocalDate, today: LocalDate): HistoryDateGroup {
            val daysAgo = ChronoUnit.DAYS.between(day, today)
            val month = YearMonth.from(day)
            val thisMonth = YearMonth.from(today)
            return when {
                daysAgo <= 0 -> TODAY
                daysAgo == 1L -> YESTERDAY
                daysAgo <= 6 -> THIS_WEEK
                month == thisMonth -> THIS_MONTH
                month == thisMonth.minusMonths(1) -> LAST_MONTH
                else -> OLDER
            }
        }
    }
}

/** Quick date filters shown as chips on top of the Cronologia list. */
enum class HistoryDateFilter(val label: String, private val groups: Set<HistoryDateGroup>?) {
    ALL("Tutto", null),
    TODAY("Oggi", setOf(HistoryDateGroup.TODAY)),
    WEEK(
        "Settimana",
        setOf(HistoryDateGroup.TODAY, HistoryDateGroup.YESTERDAY, HistoryDateGroup.THIS_WEEK),
    ),
    MONTH(
        "Mese",
        setOf(
            HistoryDateGroup.TODAY,
            HistoryDateGroup.YESTERDAY,
            HistoryDateGroup.THIS_WEEK,
            HistoryDateGroup.THIS_MONTH,
        ),
    );

    fun accepts(group: HistoryDateGroup): Boolean = groups?.contains(group) ?: true
}
