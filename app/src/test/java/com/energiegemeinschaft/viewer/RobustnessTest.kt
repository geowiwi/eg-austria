package com.energiegemeinschaft.viewer

import com.energiegemeinschaft.viewer.data.PowerPeak
import com.energiegemeinschaft.viewer.data.PowerRule
import com.energiegemeinschaft.viewer.ui.attempt
import com.energiegemeinschaft.viewer.ui.kw
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException

class RobustnessTest {
    @Test fun attempt_lets_cancellation_through() {
        var thrown: Throwable? = null
        try {
            attempt<Int> { throw CancellationException("Job was cancelled") }
        } catch (e: CancellationException) {
            thrown = e
        }
        assertTrue("a cancelled load must not become an error state", thrown is CancellationException)
    }

    @Test fun attempt_captures_other_failures() {
        val r = attempt<Int> { throw IOException("offline") }
        assertTrue(r.isFailure)
        assertEquals("offline", r.exceptionOrNull()?.message)
        assertEquals(3, attempt { 1 + 2 }.getOrNull())
    }

    @Test fun kw_without_trailing_zero() {
        assertEquals("15 kW", kw(15.0))
        assertEquals("15 kW", kw(14.96))   // rounds up: no "15,0 kW"
        assertEquals("14,9 kW", kw(14.85))
        assertEquals("10 kW", kw(10.0))
    }

    @Test fun secured_uses_the_two_highest_peaks() {
        fun p(kw: Double) = PowerPeak(Instant.parse("2026-03-01T10:00:00Z"), kw)
        assertEquals(15.0, PowerRule.secured(listOf(p(12.0), p(16.0), p(14.0)))!!, 1e-9)
        assertEquals(12.0, PowerRule.secured(listOf(p(12.0)))!!, 1e-9)
    }
}
