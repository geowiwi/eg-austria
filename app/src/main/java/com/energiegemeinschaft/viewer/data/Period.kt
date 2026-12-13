package com.energiegemeinschaft.viewer.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

val VIENNA: ZoneId = ZoneId.of("Europe/Vienna")

enum class PeriodKind(val label: String) { DAY("Tag"), WEEK("Woche"), MONTH("Monat"), YEAR("Jahr") }

/** A calendar period shown on screen, mapped to an `analysis-data` request. */
data class Period(val kind: PeriodKind, val anchor: LocalDate) {

    val start: LocalDate
        get() = when (kind) {
            PeriodKind.DAY -> anchor
            PeriodKind.WEEK -> anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            PeriodKind.MONTH -> anchor.withDayOfMonth(1)
            PeriodKind.YEAR -> anchor.withDayOfYear(1)
        }

    val end: LocalDate
        get() = when (kind) {
            PeriodKind.DAY -> anchor
            PeriodKind.WEEK -> start.plusDays(6)
            PeriodKind.MONTH -> anchor.with(TemporalAdjusters.lastDayOfMonth())
            PeriodKind.YEAR -> anchor.with(TemporalAdjusters.lastDayOfYear())
        }

    val aggregation: Aggregation
        get() = when (kind) {
            PeriodKind.DAY -> Aggregation.HOUR
            PeriodKind.WEEK, PeriodKind.MONTH -> Aggregation.DAY
            PeriodKind.YEAR -> Aggregation.MONTH
        }

    fun shift(steps: Long): Period = copy(
        anchor = when (kind) {
            PeriodKind.DAY -> anchor.plusDays(steps)
            PeriodKind.WEEK -> anchor.plusWeeks(steps)
            PeriodKind.MONTH -> anchor.plusMonths(steps)
            PeriodKind.YEAR -> anchor.plusYears(steps)
        },
    )

    fun isInFuture(today: LocalDate = LocalDate.now(VIENNA)): Boolean = start.isAfter(today)

    val title: String
        get() = when (kind) {
            PeriodKind.DAY -> anchor.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", DE))
            PeriodKind.WEEK -> "${start.format(SHORT)} – ${end.format(SHORT)}${end.year}"
            PeriodKind.MONTH -> anchor.format(DateTimeFormatter.ofPattern("MMMM yyyy", DE))
            PeriodKind.YEAR -> anchor.year.toString()
        }

    /** Label for a bucket starting at [date] (local). */
    fun bucketLabel(date: java.time.ZonedDateTime): String = when (aggregation) {
        Aggregation.HOUR, Aggregation.FIFTEEN_MINUTES -> date.format(DateTimeFormatter.ofPattern("HH"))
        Aggregation.DAY, Aggregation.WEEK -> date.format(DateTimeFormatter.ofPattern("d."))
        Aggregation.MONTH -> date.format(DateTimeFormatter.ofPattern("MMM", DE)).take(3)
    }

    companion object {
        val DE: Locale = Locale.GERMAN
        private val SHORT = DateTimeFormatter.ofPattern("d.M.")
        fun yesterday(kind: PeriodKind = PeriodKind.DAY) = Period(kind, LocalDate.now(VIENNA).minusDays(1))
    }
}
