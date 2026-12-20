package com.rendimax.app

import com.rendimax.app.core.DeviceInfoReader
import com.rendimax.app.core.DeviceTier
import com.rendimax.app.core.PlayStyle
import com.rendimax.app.core.SensitivityGenerator
import com.rendimax.app.core.SocDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTests {

    @Test
    fun socDatabaseTranslatesQtiAndOemCodes() {
        // Samsung Galaxy A36 5G -> Qualcomm Snapdragon 6 Gen 3 (nunca "QTI")
        val a36 = SocDatabase.resolve("QTI", "SM6475-AB", "qcom", "")
        assertEquals("Qualcomm Snapdragon 6 Gen 3", a36)
        assertFalse(a36.contains("QTI"))

        val s24 = SocDatabase.resolve("QTI", "SM8650", "qcom", "")
        assertEquals("Qualcomm Snapdragon 8 Gen 3", s24)

        val unknownQti = SocDatabase.resolve("QTI", "SM9999", "qcom", "")
        assertTrue(unknownQti.startsWith("Qualcomm Snapdragon"))

        val helio = SocDatabase.resolve("Mediatek", "MT6789V/CD", "mt6789", "")
        assertEquals("MediaTek Helio G99 / G100", helio)

        val exynos = SocDatabase.resolve("Samsung", "s5e8845", "s5e8845", "")
        assertEquals("Samsung Exynos 1480", exynos)
    }

    @Test
    fun commercialRamDetectionHandlesCarveoutsAndSamsungRamPlus() {
        val gb = 1024L * 1024L * 1024L
        // 4 GB físico (~3.6 GiB visibles)
        assertEquals(4, DeviceInfoReader.detectCommercialRamGb((3.6 * gb).toLong()))
        // 8 GB físico estándar (~7.18 GiB visibles)
        assertEquals(8, DeviceInfoReader.detectCommercialRamGb((7.18 * gb).toLong()))
        // 8 GB físico en Samsung con carveout grande (~5.2 GiB visibles + ram_expand_size_list con "8")
        assertEquals(
            8,
            DeviceInfoReader.detectCommercialRamGb(
                totalBytes = (5.2 * gb).toLong(),
                samsungRamPlusList = "2,4,6,8"
            )
        )
        // Propiedad directa del bootloader ro.boot.ddr_size = 8GB
        assertEquals(
            8,
            DeviceInfoReader.detectCommercialRamGb(
                totalBytes = (5.2 * gb).toLong(),
                extraProps = mapOf("ro.boot.ddr_size" to "8GB")
            )
        )
        // 12 GB físico (~11.1 GiB visibles)
        assertEquals(12, DeviceInfoReader.detectCommercialRamGb((11.1 * gb).toLong()))
    }

    @Test
    fun tierForCombinesSocRamAndRefreshRate() {
        assertEquals(DeviceTier.LOW, DeviceInfoReader.tierFor(4, 60f, "MediaTek Helio G85"))
        assertEquals(DeviceTier.MID_HIGH, DeviceInfoReader.tierFor(8, 120f, "Qualcomm Snapdragon 6 Gen 3"))
        assertEquals(DeviceTier.HIGH, DeviceInfoReader.tierFor(12, 120f, "Qualcomm Snapdragon 8 Gen 3"))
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
