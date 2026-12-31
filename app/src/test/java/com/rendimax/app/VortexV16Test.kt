package com.rendimax.app

import com.rendimax.app.core.AppUpdater
import com.rendimax.app.core.SessionStatsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VortexV16Test {

    @Test
    fun versionComparisonWorks() {
        assertTrue(AppUpdater.isVersionNewer("v16.1.0", "16.0.0"))
        assertTrue(AppUpdater.isVersionNewer("17.0.0", "16.9.9"))
        assertFalse(AppUpdater.isVersionNewer("v16.0.0", "16.0.0"))
        assertFalse(AppUpdater.isVersionNewer("v15.1.0", "16.0.0"))
    }

    @Test
    fun matchSummaryComputesAvgAndLow() {
        val samples = listOf(45, 58, 60, 60, 60, 60, 60, 60, 60, 60, 60, 60, 60, 60, 60, 60, 60, 60, 60, 60)
        val summary = SessionStatsStore.computeSummary(
            gamePkg = "com.dts.freefireth",
            gameLabel = "Free Fire",
            fpsSamples = samples,
            peakTempC = 39.5f,
            durationSec = 180
        )
        assertNotNull(summary)
        assertEquals(59, summary!!.avgFps)
        assertEquals(58, summary.low1PctFps)
        assertEquals(39.5f, summary.peakTempC, 0.01f)
    }

    @Test
    fun matchSummaryIgnoresTooShortSessions() {
        val summary = SessionStatsStore.computeSummary(
            gamePkg = "com.dts.freefireth",
            gameLabel = "Free Fire",
            fpsSamples = listOf(60, 60, 60),
            peakTempC = 35f,
            durationSec = 5
        )
        assertNull(summary)
    }
}
