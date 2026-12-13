package com.energiegemeinschaft.viewer

import com.energiegemeinschaft.viewer.data.Analysis
import com.energiegemeinschaft.viewer.data.DataPoint
import com.energiegemeinschaft.viewer.data.MonthSummary
import com.energiegemeinschaft.viewer.data.VIENNA
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MonthSummaryTest {
    /** Daily data: [cons] kWh/day, [ec] of it from community, for days with data up to [lastWithData]. */
    private fun days(start: LocalDate, end: LocalDate, lastWithData: LocalDate?, cons: Double = 10.0, ec: Double = 2.0): Analysis {
        val pts = generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(end) }.map { d ->
            val has = lastWithData != null && !d.isAfter(lastWithData)
            DataPoint(d.atStartOfDay(VIENNA).toInstant(), if (has) cons else null, if (has) ec else null, if (has) cons - ec else null, if (has) ec * 0.1 else null, false)
        }.toList()
        val n = pts.count { it.total != null }
        return Analysis(n * cons, n * ec, n * (cons - ec), 0.0, 0.0, 0.0, 0.0, n * ec * 0.1, pts, emptyList())
    }

    @Test fun month_so_far_with_delay_and_previous_month() = runBlocking {
        val calls = mutableListOf<Pair<LocalDate, LocalDate>>()
        val s = MonthSummary.build(LocalDate.of(2026, 12, 7)) { a, b ->
            calls += a to b
            if (a.monthValue == 12) days(a, b, LocalDate.of(2026, 12, 5)) else days(a, b, b, ec = 1.0)
        }!!
        assertEquals(LocalDate.of(2026, 12, 5), s.through)
        assertFalse(s.complete)
        assertEquals(20.0, s.consumptionShare, 1e-9)
        assertEquals(10.0, s.previousConsumptionShare!!, 1e-9)
        assertNull(s.previousGenerationShare)
        assertEquals(com.energiegemeinschaft.viewer.data.WidgetSide.CONSUMPTION, s.resolve(com.energiegemeinschaft.viewer.data.WidgetSide.AUTO))
        assertEquals(LocalDate.of(2026, 11, 1) to LocalDate.of(2026, 11, 5), calls[1]) // same days last month
    }

    @Test fun falls_back_to_last_month_early_in_month() = runBlocking {
        val s = MonthSummary.build(LocalDate.of(2026, 12, 1)) { a, b ->
            if (a.monthValue == 12) days(a, b, null) else days(a, b, b)
        }!!
        assertEquals(11, s.month.monthValue)
        assertTrue(s.complete)
    }

    @Test fun no_data_at_all() = runBlocking {
        assertNull(MonthSummary.build(LocalDate.of(2026, 12, 7)) { a, b -> days(a, b, null) })
    }
}
