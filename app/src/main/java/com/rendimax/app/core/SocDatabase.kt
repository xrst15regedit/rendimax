package com.rendimax.app.core

import java.util.Locale

/**
 * Traduce códigos internos de hardware (ej. "QTI SM6475-AB", "MT6789", "s5e8845")
 * al nombre comercial real del procesador (Snapdragon, MediaTek, Exynos, Unisoc, Tensor, Kirin).
 */
object SocDatabase {

    private val snapdragon = mapOf(
        // Snapdragon 8 Series
        "SM8750" to "Snapdragon 8 Elite",
        "SM8650" to "Snapdragon 8 Gen 3",
        "SM8635" to "Snapdragon 8s Gen 3",
        "SM8550" to "Snapdragon 8 Gen 2",
        "SM8475" to "Snapdragon 8+ Gen 1",
        "SM8450" to "Snapdragon 8 Gen 1",
        "SM8350" to "Snapdragon 888",
        "SM8250" to "Snapdragon 865 / 870",
        "SM8150" to "Snapdragon 855",
        "SDM845" to "Snapdragon 845",
        // Snapdragon 7 Series
        "SM7675" to "Snapdragon 7+ Gen 3",
        "SM7635" to "Snapdragon 7s Gen 3",
        "SM7550" to "Snapdragon 7 Gen 3",
        "SM7475" to "Snapdragon 7+ Gen 2",
        "SM7450" to "Snapdragon 7 Gen 1",
        "SM7435" to "Snapdragon 7s Gen 2",
        "SM7325" to "Snapdragon 778G",
        "SM7250" to "Snapdragon 765G / 750G",
        "SM7225" to "Snapdragon 750G",
        "SM7150" to "Snapdragon 732G / 730G",
        "SM7125" to "Snapdragon 720G",
        "SDM712" to "Snapdragon 712",
        "SDM710" to "Snapdragon 710",
        // Snapdragon 6 Series (incluye Galaxy A36 5G = SM6475 / Snapdragon 6 Gen 3)
        "SM6475" to "Snapdragon 6 Gen 3",
        "SM6450" to "Snapdragon 6 Gen 1",
        "SM6375" to "Snapdragon 695 / 6s Gen 3",
        "SM6350" to "Snapdragon 690",
        "SM6225" to "Snapdragon 680 / 685",
        "SM6150" to "Snapdragon 675 / 678",
        "SM6125" to "Snapdragon 665",
        "SM6115" to "Snapdragon 662",
        "SDM660" to "Snapdragon 660",
        "SDM636" to "Snapdragon 636",
        "SDM632" to "Snapdragon 632",
        // Snapdragon 4 Series
        "SM4450" to "Snapdragon 4 Gen 2",
        "SM4375" to "Snapdragon 4 Gen 1",
        "SM4350" to "Snapdragon 480",
        "SM4250" to "Snapdragon 460",
        "SDM450" to "Snapdragon 450",
        "SDM439" to "Snapdragon 439"
    )

    private val mediatek = mapOf(
        // Dimensity
        "MT6991" to "MediaTek Dimensity 9400",
        "MT6989" to "MediaTek Dimensity 9300",
        "MT6985" to "MediaTek Dimensity 9200",
        "MT6983" to "MediaTek Dimensity 9000",
        "MT6897" to "MediaTek Dimensity 8300",
        "MT6896" to "MediaTek Dimensity 8200",
        "MT6895" to "MediaTek Dimensity 8100",
        "MT6886" to "MediaTek Dimensity 7200",
        "MT6878" to "MediaTek Dimensity 7300",
        "MT6877" to "MediaTek Dimensity 1080 / 7050",
        "MT6865" to "MediaTek Dimensity 7020",
        "MT6855" to "MediaTek Dimensity 930 / 7025",
        "MT6853" to "MediaTek Dimensity 720 / 800U",
        "MT6835" to "MediaTek Dimensity 6100+ / 6300",
        "MT6833" to "MediaTek Dimensity 700 / 6020",
        // Helio G / P
        "MT6789" to "MediaTek Helio G99 / G100",
        "MT6785" to "MediaTek Helio G90T / G95",
        "MT6781" to "MediaTek Helio G96",
        "MT6769" to "MediaTek Helio G80 / G85 / G88 / G91",
        "MT6768" to "MediaTek Helio G70 / G85",
        "MT6765" to "MediaTek Helio G35 / G37 / P35",
        "MT6762" to "MediaTek Helio P22 / G25",
        "MT6761" to "MediaTek Helio A22"
    )

    private val exynos = mapOf(
        "S5E9945" to "Samsung Exynos 2400",
        "S5E9925" to "Samsung Exynos 2200",
        "S5E9840" to "Samsung Exynos 2100",
        "S5E8855" to "Samsung Exynos 1580",
        "S5E8845" to "Samsung Exynos 1480",
        "S5E8835" to "Samsung Exynos 1380",
        "S5E8825" to "Samsung Exynos 1280",
        "S5E8535" to "Samsung Exynos 1330",
        "S5E3830" to "Samsung Exynos 850",
        "EXYNOS850" to "Samsung Exynos 850",
        "EXYNOS1280" to "Samsung Exynos 1280",
        "EXYNOS1330" to "Samsung Exynos 1330",
        "EXYNOS1380" to "Samsung Exynos 1380",
        "EXYNOS1480" to "Samsung Exynos 1480"
    )

    private val unisoc = mapOf(
        "UMS9620" to "Unisoc T820 / T765",
        "UMS9230" to "Unisoc Tiger T606 / T616",
        "UMS512" to "Unisoc Tiger T610 / T618",
        "SC9863A" to "Unisoc SC9863A",
        "T606" to "Unisoc Tiger T606",
        "T612" to "Unisoc Tiger T612",
        "T616" to "Unisoc Tiger T616",
        "T760" to "Unisoc T760"
    )

    private val tensor = mapOf(
        "ZUMA PRO" to "Google Tensor G4",
        "ZUMAPRO" to "Google Tensor G4",
        "ZUMA" to "Google Tensor G3",
        "GS201" to "Google Tensor G2",
        "GS101" to "Google Tensor"
    )

    fun resolve(rawManufacturer: String, rawModel: String, hardware: String, boardProp: String): String {
        val mfg = rawManufacturer.trim()
        val mdl = rawModel.trim()
        val upperModel = mdl.uppercase(Locale.ROOT)
        val upperHw = hardware.trim().uppercase(Locale.ROOT)
        val upperBoard = boardProp.trim().uppercase(Locale.ROOT)

        // Limpiar sufijos como SM6475-AB -> SM6475, MT6789V/CD -> MT6789
        val cleanSnap = Regex("(SM\\d{4}|SDM\\d{3}|MSM\\d{4})").find("$upperModel $upperHw $upperBoard")?.value
        if (cleanSnap != null) {
            snapdragon[cleanSnap]?.let { return "Qualcomm $it" }
            return "Qualcomm Snapdragon ($cleanSnap)"
        }

        val cleanMtk = Regex("(MT\\d{4})").find("$upperModel $upperHw $upperBoard")?.value
        if (cleanMtk != null) {
            mediatek[cleanMtk]?.let { return it }
            return "MediaTek ($cleanMtk)"
        }

        val cleanExynos = Regex("(S5E\\d{4}|EXYNOS\\d{3,4})").find("$upperModel $upperHw $upperBoard")?.value
        if (cleanExynos != null) {
            exynos[cleanExynos]?.let { return it }
            return "Samsung Exynos ($cleanExynos)"
        }

        for ((k, v) in unisoc) {
            if (upperModel.contains(k) || upperHw.contains(k) || upperBoard.contains(k)) return v
        }

        for ((k, v) in tensor) {
            if (upperModel.contains(k) || upperHw.contains(k) || upperBoard.contains(k)) return v
        }

        if (upperModel.contains("KIRIN") || upperHw.contains("KIRIN")) {
            return "HiSilicon ${mdl.ifBlank { hardware }}"
        }

        // Si el fabricante vino como "QTI", siempre mostrar Qualcomm Snapdragon
        val friendlyMfg = when {
            mfg.equals("QTI", true) || mfg.contains("qualcomm", true) -> "Qualcomm Snapdragon"
            mfg.contains("mediatek", true) -> "MediaTek"
            mfg.contains("samsung", true) -> "Samsung Exynos"
            mfg.contains("unisoc", true) || mfg.contains("spreadtrum", true) -> "Unisoc"
            mfg.contains("hisilicon", true) -> "HiSilicon Kirin"
            mfg.equals("unknown", true) -> ""
            else -> mfg
        }

        return listOf(friendlyMfg, mdl.takeUnless { it.equals("unknown", true) }.orEmpty())
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { hardware.ifBlank { "Procesador ARM64" } }
    }

    /**
     * Estima/identifica la GPU comercial a partir del SoC o las propiedades EGL/Vulkan.
     */
    fun resolveGpu(socName: String, eglProp: String = "", vulkanProp: String = ""): String {
        val s = socName.uppercase(Locale.ROOT)
        val e = "$eglProp $vulkanProp".uppercase(Locale.ROOT)

        return when {
            // Qualcomm Adreno
            s.contains("8 ELITE") -> "Adreno 830"
            s.contains("8 GEN 3") -> "Adreno 750"
            s.contains("8S GEN 3") -> "Adreno 735"
            s.contains("8 GEN 2") -> "Adreno 740"
            s.contains("8+ GEN 1") || s.contains("8 GEN 1") -> "Adreno 730"
            s.contains("888") -> "Adreno 660"
            s.contains("865") || s.contains("870") -> "Adreno 650"
            s.contains("7+ GEN 3") -> "Adreno 732"
            s.contains("7S GEN 3") -> "Adreno 810"
            s.contains("7 GEN 3") -> "Adreno 720"
            s.contains("7+ GEN 2") -> "Adreno 725"
            s.contains("7S GEN 2") -> "Adreno 710"
            s.contains("778G") -> "Adreno 642L"
            s.contains("6 GEN 3") -> "Adreno 710"
            s.contains("6 GEN 1") -> "Adreno 710"
            s.contains("695") || s.contains("6S GEN 3") -> "Adreno 619"
            s.contains("680") || s.contains("685") -> "Adreno 610"
            s.contains("4 GEN 2") -> "Adreno 613"
            s.contains("SNAPDRAGON") -> "Qualcomm Adreno"
            // Samsung Exynos
            s.contains("EXYNOS 2400") -> "Xclipse 940"
            s.contains("EXYNOS 2200") -> "Xclipse 920"
            s.contains("EXYNOS 1580") -> "Xclipse 540"
            s.contains("EXYNOS 1480") -> "Xclipse 530"
            s.contains("EXYNOS 1380") || s.contains("EXYNOS 1330") || s.contains("EXYNOS 1280") -> "ARM Mali-G68"
            s.contains("EXYNOS 850") -> "ARM Mali-G52"
            // MediaTek Dimensity / Helio
            s.contains("DIMENSITY 9400") -> "Immortalis-G925"
            s.contains("DIMENSITY 9300") -> "Immortalis-G720"
            s.contains("DIMENSITY 9200") -> "Immortalis-G715"
            s.contains("DIMENSITY 8300") -> "ARM Mali-G615"
            s.contains("DIMENSITY 7300") -> "ARM Mali-G615"
            s.contains("DIMENSITY 7200") -> "ARM Mali-G610"
            s.contains("DIMENSITY 6100") || s.contains("DIMENSITY 6300") -> "ARM Mali-G57 MC2"
            s.contains("HELIO G99") || s.contains("HELIO G100") -> "ARM Mali-G57 MC2"
            s.contains("HELIO G96") -> "ARM Mali-G57 MC2"
            s.contains("HELIO G90") || s.contains("HELIO G95") -> "ARM Mali-G76 MC4"
            s.contains("HELIO G80") || s.contains("HELIO G85") || s.contains("HELIO G88") || s.contains("HELIO G91") -> "ARM Mali-G52 MC2"
            s.contains("HELIO G35") || s.contains("HELIO G37") || s.contains("HELIO P35") -> "PowerVR GE8320"
            s.contains("T606") || s.contains("T612") || s.contains("T616") -> "ARM Mali-G57"
            s.contains("TENSOR") -> "ARM Immortalis / Mali"
            e.contains("ADRENO") -> "Qualcomm Adreno"
            e.contains("MALI") -> "ARM Mali"
            e.contains("POWERVR") -> "PowerVR"
            e.contains("XCLIPSE") -> "Samsung Xclipse"
            else -> "GPU Integrada"
        }
    }
}
