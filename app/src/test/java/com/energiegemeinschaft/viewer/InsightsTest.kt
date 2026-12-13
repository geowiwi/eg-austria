package com.energiegemeinschaft.viewer

import com.energiegemeinschaft.viewer.data.Analysis
import com.energiegemeinschaft.viewer.data.DataPoint
import com.energiegemeinschaft.viewer.data.HourStat
import com.energiegemeinschaft.viewer.data.Insights
import com.energiegemeinschaft.viewer.data.Sun
import com.energiegemeinschaft.viewer.data.Region
import com.energiegemeinschaft.viewer.data.VIENNA
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class InsightsTest {
    private fun p(d: LocalDate, h: Int, total: Double?, ec: Double?, money: Double? = null, faulty: Boolean = false) =
        DataPoint(d.atTime(h, 0).atZone(VIENNA).toInstant(), total, ec, total?.minus(ec ?: 0.0), money, faulty)

    private fun analysis(cons: List<DataPoint>, gen: List<DataPoint> = emptyList()) =
        Analysis(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, cons, gen)

    @Test fun profile_averages_per_local_hour() {
        val d1 = LocalDate.of(2026, 6, 1); val d2 = d1.plusDays(1)
        val d3 = d2.plusDays(1) // not delivered yet: zeros, must not count as a day
        val a = analysis(listOf(p(d1, 12, 2.0, 1.0), p(d2, 12, 4.0, 3.0), p(d1, 20, 1.0, 0.0), p(d2, 20, null, null),
            p(d3, 12, 0.0, 0.0), p(d3, 20, 0.0, 0.0)))
        val prof = Insights.profile(a)
        assertEquals(2, prof.days)
        assertEquals(3.0, prof.consumption[12].total, 1e-9)
        assertEquals(2.0, prof.consumption[12].community, 1e-9)
        assertEquals(0.5, prof.consumption[20].total, 1e-9) // missing day counts as 0, not as "no day"
    }

    @Test fun best_window_picks_highest_share() {
        val hours = (0 until 24).map { h -> HourStat(h, 1.0, if (h in 11..13) 0.6 else 0.05) }
        val w = Insights.bestWindow(hours)!!
        assertEquals(11, w.from); assertEquals(14, w.to)
        assertEquals("11–14 Uhr", w.label)
        assertEquals(60.0, w.share, 1e-9)
    }

    @Test fun best_window_null_when_community_negligible() {
        assertNull(Insights.bestWindow((0 until 24).map { HourStat(it, 1.0, 0.01) }))
    }

    @Test fun health_finds_gaps_delay_and_faulty() {
        val s = LocalDate.of(2026, 12, 1)
        val days = (0..6).map { s.plusDays(it.toLong()) }
        val cons = days.map { d ->
            when (d.dayOfMonth) {
                3 -> p(d, 0, null, null)
                4 -> p(d, 0, 1.0, 0.0, faulty = true)
                6 -> p(d, 0, null, null)
                7 -> p(d, 0, 0.0, 0.0, faulty = true) // portal sends 0 for days not delivered yet
                else -> p(d, 0, 1.0, 0.0)
            }
        }
        val h = Insights.health(analysis(cons), LocalDate.of(2026, 12, 7))
        assertEquals(LocalDate.of(2026, 12, 5), h.lastDay)
        assertEquals(2L, h.delayDays)
        assertEquals(listOf(LocalDate.of(2026, 12, 3)), h.missing)
        assertEquals(listOf(LocalDate.of(2026, 12, 4)), h.faulty)
    }

    @Test fun months_and_savings() {
        val m = Insights.months(analysis(
            listOf(p(LocalDate.of(2026, 11, 1), 0, 100.0, 20.0, money = 2.0)),
            listOf(p(LocalDate.of(2026, 11, 1), 0, 50.0, 10.0, money = 1.0)),
        )).single()
        assertEquals(YearMonth.of(2026, 11), m.month)
        assertEquals(20.0, m.consumptionShare, 1e-9)
        assertEquals(20.0, m.generationShare, 1e-9)
        // 20 kWh × 25 ct − 2 € = 3 €; 1 € − 10 kWh × 5 ct = 0.5 €
        val s = Insights.savings(m.fromCommunity, m.spendings, m.toCommunity, m.earnings, 25.0, 5.0)
        assertEquals(3.0, s.consumption!!, 1e-9)
        assertEquals(0.5, s.generation!!, 1e-9)
        assertEquals(3.5, s.total!!, 1e-9)
        assertNull(Insights.savings(1.0, 0.1, 0.0, 0.0, null, null).total)
    }

    @Test fun sun_times_vienna_plausible() {
        val zone = VIENNA
        val (rise, set) = Sun.times(LocalDate.of(2026, 12, 21))
        assertEquals(7, rise.atZone(zone).hour)    // ~7:40
        assertEquals(16, set.atZone(zone).hour)    // ~16:10
        val (r2, s2) = Sun.times(LocalDate.of(2026, 6, 21))
        assertEquals(5, r2.atZone(zone).hour)      // ~5:00
        assertEquals(21, s2.atZone(zone).hour)     // ~21:00
    }

    @Test fun night_splits_feed_in_and_orders_evening_first() {
        val d1 = LocalDate.of(2026, 12, 1); val d2 = d1.plusDays(1)
        val gen = listOf(d1, d2).flatMap { d ->
            listOf(p(d, 12, 4.0, 1.0), p(d, 19, 1.0, 0.8), p(d, 2, 0.5, 0.5), p(d, 16, 0.2, 0.0))
        } + p(d2.plusDays(1), 19, 0.0, 0.0) // not delivered yet
        val n = Insights.night(analysis(emptyList(), gen)) { t -> t.atZone(VIENNA).hour.let { it >= 17 || it < 7 } }
        assertEquals(2, n.days)
        assertEquals(3.0, n.night, 1e-9)
        assertEquals(2.6, n.nightCommunity, 1e-9)
        assertEquals(8.4, n.day, 1e-9)
        assertEquals(listOf(19, 2), n.hours.map { it.hour })
        assertEquals(1.0, n.hours[0].total, 1e-9) // per day
        assertEquals(1.5, n.perNight, 1e-9)
        assertEquals(2, n.bestHour!!.hour)        // 100 % vs 80 %
    }

    @Test fun night_with_real_sun_times() {
        val d = LocalDate.of(2026, 12, 7)
        val gen = listOf(p(d, 12, 2.0, 0.5), p(d, 7, 0.1, 0.0), p(d, 20, 1.0, 0.9))
        val n = Insights.night(analysis(emptyList(), gen)) { Sun.isNight(it, 60, Region.SALZBURG) }
        assertEquals(1.0, n.night, 1e-9)   // 7–8 Uhr is dawn → day
        assertEquals(90.0, n.nightShare, 1e-9)
    }

    private fun q(d: LocalDate, h: Int, m: Int, total: Double, ec: Double) =
        DataPoint(d.atTime(h, m).atZone(VIENNA).toInstant(), total, ec, total - ec, null, false)

    @Test fun night_quarter_hours_salzburg() {
        val d = LocalDate.of(2026, 12, 7) // Salzburg: sunrise ~7:45, sunset ~16:15
        val gen = listOf(q(d, 7, 0, 0.1, 0.1), q(d, 7, 45, 0.2, 0.0), q(d, 16, 0, 0.3, 0.0), q(d, 16, 30, 0.4, 0.4))
        assertEquals(15, Insights.slotMinutes(gen + q(d, 7, 15, 0.0, 0.0)))
        val n = Insights.night(analysis(emptyList(), gen)) { Sun.isNight(it, 15, Region.SALZBURG) }
        assertEquals(0.5, n.night, 1e-9)   // 7:00 and 16:30
        assertEquals(listOf(16, 7), n.hours.map { it.hour })
    }

    @Test fun regions_differ_in_sunset() {
        val d = LocalDate.of(2026, 12, 7)
        val wien = Sun.times(d, Region.WIEN).second
        val bregenz = Sun.times(d, Region.VORARLBERG).second
        // ~6.6° longitude ≈ 26 minutes later in the west
        assertEquals(26.0, java.time.Duration.between(wien, bregenz).toMinutes().toDouble(), 3.0)
    }
}
