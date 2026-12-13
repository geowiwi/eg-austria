package com.energiegemeinschaft.viewer

import com.energiegemeinschaft.viewer.data.Csv
import com.energiegemeinschaft.viewer.data.Direction
import com.energiegemeinschaft.viewer.data.Parser
import com.energiegemeinschaft.viewer.data.Period
import com.energiegemeinschaft.viewer.data.PeriodKind
import com.energiegemeinschaft.viewer.data.Aggregation
import com.energiegemeinschaft.viewer.ui.niceScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class ParserTest {
    private fun res(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test fun analysis_sorted_nulls_and_flags() {
        val a = Parser.analysis(res("analysis_day.json"))
        assertEquals(3.0, a.totalConsumption, 1e-9)
        assertEquals(33.33, a.communityShare, 0.01)
        assertEquals(Instant.parse("2026-06-07T22:00:00Z"), a.consumption.first().start)
        assertTrue(a.consumption.first().faulty)
        assertNull(a.consumption.last().total)
        assertTrue(a.hasGeneration)
    }

    @Test fun session_and_locations() {
        val s = Parser.session("""{"email":"x@example.invalid","members":[{"memberId":9000001,"displayName":"A"}]}""")
        assertEquals("9000001", s.members.single().id)
        val locs = Parser.locations(
            """[{"locationId":"5","address":{"street":"Weg","houseNumber":"1"},"memberMeteringpoints":[
              {"id":1001,"number":"AT1","consumptionOrGeneration":"Generation","activations":[
                {"energyCommunityId":2001,"energyCommunityName":"X","energyCommunityType":"RC_R","status":"Active","begin":"2026-01-01","end":null,"activePartFactor":50}]}]}]""",
        )
        assertEquals("Weg 1", locs.single().label)
        assertEquals(Direction.GENERATION, locs.single().meteringPoints.single().direction)
        assertEquals(2001, locs.single().meteringPoints.single().activations.single().communityId)
    }

    @Test fun transactions_newest_first() {
        val t = Parser.transactions(
            """[{"date":"2026-01-15T00:00:00Z","amount":-2.5,"description":"a","energyCommunityShortName":null},
                {"date":"2026-03-15","amount":4.1,"description":"b","energyCommunityShortName":"EEG"}]""",
        )
        assertEquals(LocalDate.of(2026, 3, 15), t.first().date)
        assertNull(t.last().communityName)
    }

    @Test fun error_detail() {
        assertEquals("Token abgelaufen", Parser.errorDetail("""{"detail":"Token abgelaufen","message":"Token abgelaufen"}"""))
        assertNull(Parser.errorDetail("<html>"))
    }

    @Test fun periods() {
        val d = LocalDate.of(2026, 12, 3) // Thursday
        val w = Period(PeriodKind.WEEK, d)
        assertEquals(LocalDate.of(2026, 11, 30), w.start)
        assertEquals(LocalDate.of(2026, 12, 6), w.end)
        assertEquals(Aggregation.HOUR, Period(PeriodKind.DAY, d).aggregation)
        assertEquals(LocalDate.of(2026, 2, 28), Period(PeriodKind.MONTH, LocalDate.of(2026, 2, 10)).end)
        assertEquals(LocalDate.of(2025, 12, 31), Period(PeriodKind.MONTH, LocalDate.of(2026, 1, 31)).shift(-1).end)
    }

    @Test fun csv_uses_local_time_and_comma() {
        val csv = Csv.analysis(Parser.analysis(res("analysis_day.json"))).lines()
        // 22:00Z in June = 00:00 Vienna next day
        assertTrue(csv[1], csv[1].startsWith("2026-06-08 00:00;2026-06-07T22:00:00Z;1,000;0,500;0,500;0,060;5,000"))
        assertEquals(5, csv.size) // header + 3 rows + trailing empty
    }

    @Test fun nice_scale() {
        assertEquals(1.0 to 4.0, niceScale(3.7))
        assertEquals(5.0 to 25.0, niceScale(23.0))
    }
}
