package com.energiegemeinschaft.viewer

import com.energiegemeinschaft.viewer.ui.axisLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class ChartTest {
    @Test fun axis_labels_follow_step() {
        assertEquals("0,02", axisLabel(0.02, 0.02))
        assertEquals("0,06", axisLabel(0.02 + 0.02 + 0.02, 0.02))
        assertEquals("1,5", axisLabel(1.5, 0.5))
        assertEquals("2", axisLabel(2.0, 0.5))
        assertEquals("200", axisLabel(200.0, 50.0))
        assertEquals("0", axisLabel(0.0, 0.025))
    }
}
