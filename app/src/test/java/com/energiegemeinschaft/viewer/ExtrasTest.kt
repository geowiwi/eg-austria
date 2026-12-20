package com.energiegemeinschaft.viewer

import com.energiegemeinschaft.viewer.data.PartFactorChange
import com.energiegemeinschaft.viewer.data.PartFactors
import com.energiegemeinschaft.viewer.data.Parser
import com.energiegemeinschaft.viewer.data.PowerPeak
import com.energiegemeinschaft.viewer.data.PowerRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

class ExtrasTest {
    private fun peak(at: String, kw: Double) = PowerPeak(Instant.parse(at), kw)

    @Test fun pending_invoices() {
        val p = Parser.pendingInvoices(
            """{"pendingInvoices":[
              {"amount":-1.5,"isDataComplete":false,"isSufficient":true,"localMonthName":"Dezember","type":"EnergyInvoice","year":2026,"yearMonth":"2026-12"},
              {"amount":7.25,"isDataComplete":true,"isSufficient":true,"type":"EnergyInvoice","year":2026,"yearMonth":"2026-10"},
              {"amount":-30,"isDataComplete":true,"isSufficient":false,"type":"MembershipFee","year":2026,"yearMonth":"2026-11"}],
              "totalAmount":-24.25}""",
        )
        assertEquals(-24.25, p.total, 1e-9)
        assertEquals(listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 11), YearMonth.of(2026, 10)), p.items.map { it.month })
        assertFalse(p.items[0].complete)
        assertTrue(p.items[1].isMembershipFee)
        assertFalse(p.items[1].sufficient)
    }

    @Test fun power_peaks_parsed_and_sorted() {
        val list = Parser.powerPeaks(
            """[{"firstValueAt":"2025-12-31T23:00:00.000Z","memberMeteringpointId":42,"number":"AT0000","peaks":[
              {"at":"2026-03-02T17:00:00.000Z","kilowatts":11.0},{"at":"2026-12-05T10:15:00.000Z","kilowatts":13.2}]}]""",
        )
        assertEquals(42, list.single().meteringPointId)
        assertEquals(listOf(13.2, 11.0), list.single().peaks.map { it.kilowatts })
    }

    @Test fun power_rule_like_portal() {
        val peaks = listOf(peak("2026-12-05T10:15:00Z", 13.2), peak("2026-03-02T17:00:00Z", 11.0))
        assertEquals(12.1, PowerRule.secured(peaks)!!, 1e-9)
        val tip = PowerRule.tip(peaks)!!
        assertEquals(20.0, tip.examplePeak, 1e-9)
        assertEquals(15.5, tip.securedThen, 1e-9)
        assertEquals(796L, tip.euros)
        // Low peaks: the 10 kW minimum applies.
        assertEquals(10.0, PowerRule.secured(listOf(peak("2026-05-01T10:00:00Z", 6.0), peak("2026-06-01T10:00:00Z", 8.0)))!!, 1e-9)
        // Only December peaks: no example, like the portal ("fehlen noch Messwerte").
        assertNull(PowerRule.tip(listOf(peak("2026-12-01T10:00:00Z", 9.0))))
        // 31 Dec 23:30 Vienna is still December, even though it is 22:30 UTC.
        assertNull(PowerRule.tip(listOf(peak("2026-12-31T22:30:00Z", 9.0))))
        assertEquals(20.0, PowerRule.examplePeak(20.0), 1e-9)
        assertEquals(30.0, PowerRule.examplePeak(22.0), 1e-9)
        assertEquals(30.0, PowerRule.examplePeak(25.0), 1e-9)
        assertNull(PowerRule.secured(emptyList()))
    }

    @Test fun part_factor_changes() {
        val changes = Parser.partFactorChanges(
            """[{"begin":"2026-12-20","end":null,"partFactor":60},
                {"begin":"2026-12-18","end":"2026-12-19","partFactor":50},
                {"begin":"2026-11-01","end":"2026-12-17","partFactor":100}]""",
        )
        assertEquals(listOf(100.0, 50.0, 60.0), changes.map { it.factor })
        val today = LocalDate.of(2026, 12, 19)
        assertEquals(50.0, PartFactors.onDay(changes, today)!!, 1e-9)
        assertEquals(LocalDate.of(2026, 12, 18), PartFactors.currentSince(changes, today))
        assertEquals(60.0, PartFactors.upcoming(changes, today)!!.factor, 1e-9)
        assertNull(PartFactors.onDay(changes, LocalDate.of(2026, 10, 31)))
        assertEquals(1, PartFactors.changesIn(changes, today, 30))
        assertEquals(2, PartFactors.changesIn(changes, today, 60))
        assertEquals(60.0, PartFactors.onDay(changes, LocalDate.of(2027, 3, 1))!!, 1e-9)
    }

    @Test fun part_factor_gap_is_null() {
        val changes = listOf(
            PartFactorChange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 10), 80.0),
            PartFactorChange(LocalDate.of(2026, 1, 15), null, 40.0),
        )
        assertNull(PartFactors.onDay(changes, LocalDate.of(2026, 1, 12)))
        assertEquals(40.0, PartFactors.onDay(changes, LocalDate.of(2026, 1, 15))!!, 1e-9)
    }
}
