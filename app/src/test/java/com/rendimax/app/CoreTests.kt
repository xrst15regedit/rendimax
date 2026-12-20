package com.rendimax.app

import com.rendimax.app.core.DeviceInfoReader
import com.rendimax.app.core.DeviceTier
import com.rendimax.app.core.PlayStyle
import com.rendimax.app.core.SensitivityGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTests {

    @Test
    fun tierForCoversAllRanges() {
        assertEquals(DeviceTier.LOW, DeviceInfoReader.tierFor(3072))
        assertEquals(DeviceTier.LOW, DeviceInfoReader.tierFor(4096))
        assertEquals(DeviceTier.MID, DeviceInfoReader.tierFor(6144))
        assertEquals(DeviceTier.MID_HIGH, DeviceInfoReader.tierFor(8192))
        assertEquals(DeviceTier.HIGH, DeviceInfoReader.tierFor(12288))
    }

    @Test
    fun sensitivityValuesStayWithinValidRange() {
        for (tier in DeviceTier.entries) {
            for (style in PlayStyle.entries) {
                val preset = SensitivityGenerator.generate(tier, style, 120f)
                assertEquals(6, preset.values.size)
                for ((_, v) in preset.values) {
                    assertTrue("Valor fuera de rango: $v", v in 10..100)
                }
            }
        }
    }
}
