package com.xunji.wear.core.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class HeartRateBandTest {
    @Test
    fun gaugeClampsOnlyItsFixedDisplayScale() {
        assertEquals(null, heartRateGaugeProgress(null))
        assertEquals(null, heartRateGaugeProgress(0))
        assertEquals(0f, heartRateGaugeProgress(30)!!, 0.0001f)
        assertEquals(0f, heartRateGaugeProgress(40)!!, 0.0001f)
        assertEquals(0.375f, heartRateGaugeProgress(100)!!, 0.0001f)
        assertEquals(1f, heartRateGaugeProgress(200)!!, 0.0001f)
        assertEquals(1f, heartRateGaugeProgress(240)!!, 0.0001f)
    }

    @Test
    fun fixedVisualBandsRespectBoundariesAndMissingReadings() {
        assertEquals(HeartRateBand.UNKNOWN, heartRateBand(null))
        assertEquals(HeartRateBand.UNKNOWN, heartRateBand(0))
        assertEquals(HeartRateBand.LOW, heartRateBand(99))
        assertEquals(HeartRateBand.MEDIUM, heartRateBand(100))
        assertEquals(HeartRateBand.MEDIUM, heartRateBand(139))
        assertEquals(HeartRateBand.HIGH, heartRateBand(140))
        assertEquals(HeartRateBand.HIGH, heartRateBand(180))
    }
}
