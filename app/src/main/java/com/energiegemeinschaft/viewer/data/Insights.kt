package com.energiegemeinschaft.viewer.data

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Average kWh per day in one clock hour. */
data class HourStat(val hour: Int, val total: Double, val community: Double) {
    val share: Double get() = if (total > 0) community / total * 100 else 0.0
}

/** Typical day over the last weeks: when energy came from / went to the community. */
data class DayProfile(val days: Int, val consumption: List<HourStat>, val generation: List<HourStat>)

/** Clock hours [from] until [to] (exclusive), with the community share in that window. */
data class TimeWindow(val from: Int, val to: Int, val share: Double) {
    val label: String get() = "$from–$to Uhr"
}

data class MonthStat(
    val month: YearMonth,
    val consumption: Double,
    val fromCommunity: Double,
    val generation: Double,
    val toCommunity: Double,
    val spendings: Double,
    val earnings: Double,
    val hasData: Boolean,
) {
    val consumptionShare: Double get() = if (consumption > 0) fromCommunity / consumption * 100 else 0.0
    val generationShare: Double get() = if (generation > 0) toCommunity / generation * 100 else 0.0
}

/** How complete the grid operator's data are. */
data class DataHealth(
    val lastDay: LocalDate?,
    /** Days between the last day with data and today. */
    val delayDays: Long?,
    /** Days before [lastDay] without any value. */
    val missing: List<LocalDate>,
    /** Days with values marked faulty / provisional. */
    val faulty: List<LocalDate>,
)

/** Money compared with having no community: positive = advantage. Null if the price is unknown. */
data class Savings(val consumption: Double?, val generation: Double?) {
    val total: Double? get() = if (consumption == null && generation == null) null else (consumption ?: 0.0) + (generation ?: 0.0)
}

/** Feed-in while the sun is down (typically from a battery), last weeks of hourly data. */
data class NightFeedIn(
    val days: Int,
    val night: Double,
    val nightCommunity: Double,
    val day: Double,
    val dayCommunity: Double,
    /** Average per day for the clock hours that are night on most days, evening first. */
    val hours: List<HourStat>,
) {
    val nightShare: Double get() = if (night > 0) nightCommunity / night * 100 else 0.0
    val dayShare: Double get() = if (day > 0) dayCommunity / day * 100 else 0.0
    val perNight: Double get() = if (days > 0) night / days else 0.0
    /** Part of all feed-in that happened at night. */
    val ofTotal: Double get() = if (night + day > 0) night / (night + day) * 100 else 0.0
    /** Night hour with the highest community share (ignoring hours with hardly any feed-in). */
    val bestHour: HourStat? get() = hours.filter { it.total >= 0.01 }.maxByOrNull { it.share }
}

object Insights {
    /** Minimum share for a time window to be worth recommending. */
    const val MIN_WINDOW_SHARE = 5.0

    /** From this many days without data, the delay counts as unusual (screen + notification). */
    const val DATA_LATE_DAYS = 4L

    /** The portal reports days not yet delivered as 0 or null; a real day has some energy. */
    private fun localDay(p: DataPoint) = p.start.atZone(VIENNA).toLocalDate()

    private fun daysWithData(points: List<DataPoint>): Set<LocalDate> =
        points.groupBy(::localDay).filterValues { ps -> ps.any { (it.total ?: 0.0) > 0.0 } }.keys

    /** Averages hourly data per clock hour (local time) over the days that have data. */
    fun profile(a: Analysis): DayProfile {
        fun hours(all: List<DataPoint>): List<HourStat> {
            val withData = daysWithData(all)
            val points = all.filter { localDay(it) in withData }
            val byHour = points.groupBy { it.start.atZone(VIENNA).hour }
            val days = withData.size
            val n = days.coerceAtLeast(1).toDouble()
            return (0 until 24).map { h ->
                val ps = byHour[h].orEmpty()
                HourStat(h, ps.sumOf { it.total ?: 0.0 } / n, ps.sumOf { it.community ?: 0.0 } / n)
            }
        }
        return DayProfile(daysWithData(a.consumption + a.generation).size, hours(a.consumption), hours(a.generation))
    }

    /**
     * Splits feed-in into night (sun down, see [Sun]) and day. Works with hourly or quarter-hour
     * data; [isNight] decides per slot, the chart groups night slots by clock hour.
     */
    fun night(a: Analysis, isNight: (java.time.Instant) -> Boolean): NightFeedIn {
        val withData = daysWithData(a.consumption + a.generation)
        val points = a.generation.filter { localDay(it) in withData }
        val (nightPts, dayPts) = points.partition { isNight(it.start) }
        val days = withData.size
        val n = days.coerceAtLeast(1).toDouble()
        val byHour = nightPts.groupBy { it.start.atZone(VIENNA).hour }
        // A clock hour belongs to the chart if it has night slots on at least half of the days.
        val hours = byHour.filterValues { ps -> ps.map(::localDay).toSet().size * 2 >= days }.keys
            .sortedBy { if (it >= 12) it - 24 else it }
            .map { h -> val ps = byHour.getValue(h); HourStat(h, ps.sumOf { it.total ?: 0.0 } / n, ps.sumOf { it.community ?: 0.0 } / n) }
        return NightFeedIn(
            days = days,
            night = nightPts.sumOf { it.total ?: 0.0 },
            nightCommunity = nightPts.sumOf { it.community ?: 0.0 },
            day = dayPts.sumOf { it.total ?: 0.0 },
            dayCommunity = dayPts.sumOf { it.community ?: 0.0 },
            hours = hours,
        )
    }

    /** Slot length of finely resolved data in minutes (15 or 60), from the spacing of the points. */
    fun slotMinutes(points: List<DataPoint>): Int {
        val starts = points.map { it.start }.distinct().sorted()
        val gap = starts.zipWithNext { x, y -> java.time.Duration.between(x, y).toMinutes() }.minOrNull() ?: 60
        return if (gap in 1..59) gap.toInt() else 60
    }

    /** Average community payment in cent/kWh from monthly data; null without community feed-in. */
    fun communityCt(months: List<MonthStat>): Double? {
        val kwh = months.sumOf { it.toCommunity }
        return if (kwh > 0.5) months.sumOf { it.earnings } / kwh * 100 else null
    }

    /**
     * The [length]-hour window between [earliest] and [latest] o'clock in which the most
     * consumption came from the community. Null if no window reaches [MIN_WINDOW_SHARE].
     */
    fun bestWindow(hours: List<HourStat>, length: Int = 3, earliest: Int = 6, latest: Int = 22): TimeWindow? {
        val byHour = hours.associateBy { it.hour }
        return (earliest..latest - length).mapNotNull { start ->
            val w = (start until start + length).mapNotNull { byHour[it] }
            val total = w.sumOf { it.total }
            if (total <= 0) null else TimeWindow(start, start + length, w.sumOf { it.community } / total * 100)
        }.maxByOrNull { it.share }?.takeIf { it.share >= MIN_WINDOW_SHARE }
    }

    /** One entry per month from monthly data. */
    fun months(a: Analysis): List<MonthStat> {
        fun key(p: DataPoint) = YearMonth.from(p.start.atZone(VIENNA))
        val cons = a.consumption.associateBy(::key)
        val gen = a.generation.associateBy(::key)
        return (cons.keys + gen.keys).sorted().map { m ->
            val c = cons[m]; val g = gen[m]
            MonthStat(
                month = m,
                consumption = c?.total ?: 0.0,
                fromCommunity = c?.community ?: 0.0,
                generation = g?.total ?: 0.0,
                toCommunity = g?.community ?: 0.0,
                spendings = c?.money ?: 0.0,
                earnings = g?.money ?: 0.0,
                hasData = c?.total != null || g?.total != null,
            )
        }
    }

    /** Checks daily data for delay, gaps and faulty values. */
    fun health(a: Analysis, today: LocalDate): DataHealth {
        val days = (a.consumption + a.generation).groupBy(::localDay)
        val withData = daysWithData(a.consumption + a.generation)
        val last = withData.maxOrNull()
        val first = withData.minOrNull()
        val missing = if (first == null || last == null) emptyList() else
            generateSequence(first) { it.plusDays(1) }.takeWhile { it.isBefore(last) }
                .filter { it !in withData }.toList()
        val faulty = days.filterKeys { it in withData }.filterValues { ps -> ps.any { it.faulty } }.keys.sorted()
        return DataHealth(last, last?.let { ChronoUnit.DAYS.between(it, today) }, missing, faulty)
    }

    /**
     * [supplierCt]: energy price of the supplier in cent/kWh; [feedInCt]: feed-in tariff in cent/kWh.
     * Community energy replaces supplier energy (consumption) or grid feed-in (generation).
     * Reduced grid fees for community energy are not included.
     */
    fun savings(fromCommunity: Double, spendings: Double, toCommunity: Double, earnings: Double,
                supplierCt: Double?, feedInCt: Double?) = Savings(
        consumption = supplierCt?.let { fromCommunity * it / 100 - spendings },
        generation = feedInCt?.let { earnings - toCommunity * it / 100 }.takeIf { toCommunity > 0 || earnings > 0 },
    )
}
