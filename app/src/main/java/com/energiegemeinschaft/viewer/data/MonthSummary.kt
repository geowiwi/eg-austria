package com.energiegemeinschaft.viewer.data

import java.time.LocalDate
import java.time.YearMonth

/** Which side the widget headline shows. */
enum class WidgetSide(val label: String) {
    AUTO("Automatisch"), CONSUMPTION("Bezug"), GENERATION("Einspeisung");

    fun next(resolved: WidgetSide): WidgetSide =
        if (resolved == CONSUMPTION) GENERATION else CONSUMPTION
}

/**
 * "This month so far" for the widget. Portal data arrive with a delay of a day or more,
 * so the summary always carries the last day it covers ([through]).
 */
data class MonthSummary(
    val month: YearMonth,
    val through: LocalDate,
    val complete: Boolean,
    val consumption: Double,
    val fromCommunity: Double,
    val generation: Double,
    val toCommunity: Double,
    val spendings: Double,
    val earnings: Double,
    /** Shares for the same days of the previous month, if known. */
    val previousConsumptionShare: Double?,
    val previousGenerationShare: Double?,
) {
    /** Share of consumption that came from the community. */
    val consumptionShare: Double get() = pct(fromCommunity, consumption)
    /** Share of generation that went to the community. */
    val generationShare: Double get() = pct(toCommunity, generation)

    /** AUTO: the side with more energy (a PV owner in summer sees feed-in, in winter consumption). */
    fun resolve(side: WidgetSide): WidgetSide = when {
        side != WidgetSide.AUTO -> side
        generation <= 0.0 -> WidgetSide.CONSUMPTION
        consumption <= 0.0 -> WidgetSide.GENERATION
        generation > consumption -> WidgetSide.GENERATION
        else -> WidgetSide.CONSUMPTION
    }

    companion object {
        private fun pct(part: Double, total: Double) = if (total > 0) part / total * 100 else 0.0

        /** Last local day in [a] that has any consumption or generation value. */
        fun lastDayWithData(a: Analysis): LocalDate? =
            (a.consumption + a.generation)
                .filter { (it.total ?: 0.0) > 0.0 }
                .maxOfOrNull { it.start.atZone(VIENNA).toLocalDate() }

        /**
         * Builds the summary. [load] fetches daily data for a date range (inclusive).
         * Falls back to the previous full month while the current one has no data yet.
         */
        suspend fun build(today: LocalDate, load: suspend (LocalDate, LocalDate) -> Analysis): MonthSummary? {
            var month = YearMonth.from(today)
            var a = load(month.atDay(1), minOf(month.atEndOfMonth(), today))
            var through = lastDayWithData(a)
            if (through == null) {
                month = month.minusMonths(1)
                a = load(month.atDay(1), month.atEndOfMonth())
                through = lastDayWithData(a) ?: return null
            }
            val prevMonth = month.minusMonths(1)
            val prevEnd = prevMonth.atDay(minOf(through.dayOfMonth, prevMonth.lengthOfMonth()))
            val prev = runCatching { load(prevMonth.atDay(1), prevEnd) }.getOrNull()
                ?.takeIf { lastDayWithData(it) != null }
            return MonthSummary(
                month = month,
                through = through,
                complete = through == month.atEndOfMonth(),
                consumption = a.totalConsumption,
                fromCommunity = a.totalConsumptionFromCommunity,
                generation = a.totalGeneration,
                toCommunity = a.totalGenerationToCommunity,
                spendings = a.totalSpendings,
                earnings = a.totalEarnings,
                previousConsumptionShare = prev?.takeIf { it.totalConsumption > 0 }
                    ?.let { pct(it.totalConsumptionFromCommunity, it.totalConsumption) },
                previousGenerationShare = prev?.takeIf { it.totalGeneration > 0 }
                    ?.let { pct(it.totalGenerationToCommunity, it.totalGeneration) },
            )
        }
    }
}
