package com.energiegemeinschaft.viewer.data

import java.time.LocalDate
import java.time.Month
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Connection power from 2027, worked out the way the member portal does it
 * ("Spartipp: Gratis mehr Leistung sichern", portal as of 16.12.2026): every connection gets at least
 * [MIN_KW]; above that, the average of the two highest quarter-hour peaks of 2026 counts.
 */
object PowerRule {
    const val MIN_KW = 10.0
    /** Expected price for more power from 2027, EUR per kW gross (portal, as of 16.12.2026). */
    const val EUR_PER_KW = 234.0
    /** Last day on which a peak still counts. */
    val DEADLINE: LocalDate = LocalDate.of(2026, 12, 31)

    /** What the 2026 peaks so far secure (average of the two highest); null without any peak. */
    fun secured(peaks: List<PowerPeak>): Double? {
        val top = peaks.sortedByDescending { it.kilowatts }.take(2)
        return if (top.isEmpty()) null else max(MIN_KW, top.sumOf { it.kilowatts } / top.size)
    }

    data class Tip(
        val securedNow: Double,
        /** A December peak used as example (rounded up to whole 5 kW, at least 20). */
        val examplePeak: Double,
        val securedThen: Double,
        val euros: Long,
    )

    /** The portal's December example; null when there is no peak outside December yet. */
    fun tip(peaks: List<PowerPeak>): Tip? {
        val (december, other) = peaks.partition { it.at.atZone(VIENNA).month == Month.DECEMBER }
        val e = other.maxOfOrNull { it.kilowatts } ?: return null
        val n = december.maxOfOrNull { it.kilowatts } ?: 0.0
        val now = secured(peaks) ?: return null
        val example = examplePeak(max(n, e))
        val then = max(now, (example + e) / 2)
        return Tip(now, example, then, ((then - now) * EUR_PER_KW).roundToLong())
    }

    internal fun examplePeak(kw: Double): Double = if (kw <= 20) 20.0 else ceil(kw / 5 + 1) * 5
}

object PartFactors {
    /** Factor valid on [day], or null when the metering point was not in the community then. */
    fun onDay(changes: List<PartFactorChange>, day: LocalDate): Double? =
        changes.lastOrNull { !it.begin.isAfter(day) && (it.end == null || !it.end.isBefore(day)) }?.factor

    /** Next change after [today], if one is already scheduled. */
    fun upcoming(changes: List<PartFactorChange>, today: LocalDate): PartFactorChange? =
        changes.firstOrNull { it.begin.isAfter(today) }

    /** Since when the current factor applies. */
    fun currentSince(changes: List<PartFactorChange>, today: LocalDate): LocalDate? =
        changes.lastOrNull { !it.begin.isAfter(today) && (it.end == null || !it.end.isBefore(today)) }?.begin

    /** Number of changes that took effect in the last [days] days up to [today]. */
    fun changesIn(changes: List<PartFactorChange>, today: LocalDate, days: Long): Int {
        val from = today.minusDays(days - 1)
        return changes.count { !it.begin.isBefore(from) && !it.begin.isAfter(today) }
    }
}
