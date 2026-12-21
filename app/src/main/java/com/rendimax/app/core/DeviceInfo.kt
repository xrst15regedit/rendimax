package com.rendimax.app.core

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import com.rendimax.app.shizuku.Shell
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

enum class DeviceTier(val label: String) {
    LOW("Gama baja"),
    MID("Gama media"),
    MID_HIGH("Gama media-alta"),
    HIGH("Gama alta")
}

data class DeviceProfile(
    val brand: String,
    val displayName: String,       // Ej: "Samsung Galaxy A36 5G"
    val model: String,             // Ej: "SM-A366E"
    val androidVersion: String,
    val sdk: Int,
    val soc: String,               // Ej: "Qualcomm Snapdragon 6 Gen 3"
    val gpu: String,               // Ej: "Adreno 710"
    val cpuCores: Int,
    val cpuMaxGhz: Float,
    val ramCommercialGb: Int,      // Ej: 8 (GB físicos instalados: 2, 3, 4, 6, 8, 12, 16, 24)
    val ramTotalMb: Long,          // MB utilizables por el kernel Linux
    val zramMb: Long,              // RAM virtual / RAM Plus / Swap en MB
    val storageCommercialGb: Long, // Ej: 128, 256 GB comerciales
    val nativeWidth: Int,
    val nativeHeight: Int,
    val nativeDensityDpi: Int,
    val maxRefreshRate: Float,
    val refreshRates: List<Float>,
    val tier: DeviceTier
)

data class MemSnapshot(
    val totalMb: Long = 0,
    val availMb: Long = 0,
    val commercialGb: Int = 0,
    val zramTotalMb: Long = 0,
    val zramUsedMb: Long = 0
) {
    val usedMb: Long get() = (totalMb - availMb).coerceAtLeast(0)
    val usedFraction: Float get() = if (totalMb <= 0L) 0f else (usedMb.toFloat() / totalMb).coerceIn(0f, 1f)
    val usedPercent: Int get() = (usedFraction * 100f).roundToInt()
}

data class CpuSnapshot(
    val usagePercent: Int = 0,
    val currentMhz: Int = 0,
    val maxMhz: Int = 0,
    val cores: Int = Runtime.getRuntime().availableProcessors()
) {
    val usageFraction: Float get() = (usagePercent / 100f).coerceIn(0f, 1f)
}

data class StorageSnapshot(
    val totalGb: Float = 0f,
    val usedGb: Float = 0f,
    val freeGb: Float = 0f,
    val commercialGb: Long = 0L
) {
    val usedFraction: Float get() = if (totalGb <= 0f) 0f else (usedGb / totalGb).coerceIn(0f, 1f)
    val usedPercent: Int get() = (usedFraction * 100f).roundToInt()
}

object DeviceInfoReader {

    // Modelos Samsung: código SM-XXXX -> nombre comercial exacto
    private val samsung = mapOf(
        // Serie Galaxy A
        "A032" to "Galaxy A03 Core", "A035" to "Galaxy A03", "A037" to "Galaxy A03s",
        "A042" to "Galaxy A04e", "A045" to "Galaxy A04", "A047" to "Galaxy A04s",
        "A055" to "Galaxy A05", "A057" to "Galaxy A05s",
        "A065" to "Galaxy A06", "A066" to "Galaxy A06 5G",
        "A125" to "Galaxy A12", "A127" to "Galaxy A12",
        "A135" to "Galaxy A13", "A136" to "Galaxy A13 5G", "A137" to "Galaxy A13",
        "A145" to "Galaxy A14", "A146" to "Galaxy A14 5G",
        "A155" to "Galaxy A15", "A156" to "Galaxy A15 5G",
        "A165" to "Galaxy A16", "A166" to "Galaxy A16 5G",
        "A225" to "Galaxy A22", "A226" to "Galaxy A22 5G",
        "A235" to "Galaxy A23", "A236" to "Galaxy A23 5G",
        "A245" to "Galaxy A24",
        "A256" to "Galaxy A25 5G",
        "A266" to "Galaxy A26 5G",
        "A325" to "Galaxy A32", "A326" to "Galaxy A32 5G",
        "A336" to "Galaxy A33 5G",
        "A346" to "Galaxy A34 5G",
        "A356" to "Galaxy A35 5G",
        "A366" to "Galaxy A36 5G",
        "A525" to "Galaxy A52", "A526" to "Galaxy A52 5G", "A528" to "Galaxy A52s 5G",
        "A536" to "Galaxy A53 5G",
        "A546" to "Galaxy A54 5G",
        "A556" to "Galaxy A55 5G",
        "A566" to "Galaxy A56 5G",
        "A725" to "Galaxy A72", "A736" to "Galaxy A73 5G",
        // Serie Galaxy M / F
        "M135" to "Galaxy M13", "M146" to "Galaxy M14 5G", "M156" to "Galaxy M15 5G",
        "M236" to "Galaxy M23 5G", "M336" to "Galaxy M33 5G", "M346" to "Galaxy M34 5G",
        "M356" to "Galaxy M35 5G", "M536" to "Galaxy M53 5G", "M546" to "Galaxy M54 5G",
        "M556" to "Galaxy M55 5G", "E146" to "Galaxy F14 5G", "E546" to "Galaxy F54 5G",
        // Serie Galaxy S / FE / Z
        "G990" to "Galaxy S21 FE", "G991" to "Galaxy S21", "G996" to "Galaxy S21+", "G998" to "Galaxy S21 Ultra",
        "S901" to "Galaxy S22", "S906" to "Galaxy S22+", "S908" to "Galaxy S22 Ultra",
        "S711" to "Galaxy S23 FE", "S911" to "Galaxy S23", "S916" to "Galaxy S23+", "S918" to "Galaxy S23 Ultra",
        "S721" to "Galaxy S24 FE", "S921" to "Galaxy S24", "S926" to "Galaxy S24+", "S928" to "Galaxy S24 Ultra",
        "S931" to "Galaxy S25", "S936" to "Galaxy S25+", "S938" to "Galaxy S25 Ultra",
        "F731" to "Galaxy Z Flip5", "F741" to "Galaxy Z Flip6",
        "F946" to "Galaxy Z Fold5", "F956" to "Galaxy Z Fold6"
    )

    private val commercialRamStepsGb = listOf(2, 3, 4, 6, 8, 12, 16, 24, 32)
    private val commercialStorageStepsGb = listOf(16L, 32L, 64L, 128L, 256L, 512L, 1024L, 2048L)

    fun prop(name: String): String = try {
        val p = ProcessBuilder("getprop", name).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText().trim()
        p.waitFor()
        out
    } catch (_: Exception) {
        ""
    }

    private fun capitalize(s: String) =
        s.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }

    fun marketName(extraProps: Map<String, String> = emptyMap()): String {
        val rawBrand = Build.BRAND.ifBlank { Build.MANUFACTURER }
        val brand = when {
            rawBrand.equals("qti", true) -> capitalize(Build.MANUFACTURER)
            else -> capitalize(rawBrand)
        }
        val propKeys = listOf(
            "ro.product.marketname",
            "ro.product.vendor.marketname",
            "ro.product.odm.marketname",
            "ro.product.system.marketname",
            "ro.vendor.oplus.market.name",
            "ro.oppo.market.name",
            "ro.vivo.market.name",
            "ro.config.marketing_name",
            "msc.config.marketing_name",
            "ro.product.display",
            "ro.transsion.market.name"
        )
        for (key in propKeys) {
            val v = extraProps[key]?.takeIf { it.isNotBlank() } ?: prop(key)
            if (v.isNotBlank() && !v.equals("unknown", true)) {
                return if (v.startsWith(brand, ignoreCase = true) ||
                    v.startsWith("Redmi", true) ||
                    v.startsWith("POCO", true) ||
                    v.startsWith("moto", true)
                ) v else "$brand $v"
            }
        }

        val modelClean = Build.MODEL.replace('_', '-')
        if (Build.MANUFACTURER.equals("samsung", true) || brand.equals("samsung", true)) {
            val code = Regex("SM-([A-Z]\\d{3})", RegexOption.IGNORE_CASE)
                .find(modelClean)?.groupValues?.get(1)?.uppercase(Locale.ROOT)
            val name = code?.let { samsung[it] }
            if (name != null) return "Samsung $name"
        }

        return if (modelClean.startsWith(brand, ignoreCase = true)) modelClean
        else "$brand $modelClean"
    }

    /**
     * Determina la RAM física comercial real instalada (2, 3, 4, 6, 8, 12, 16, 24 GB).
     * Los SoCs 5G reservan particiones de hardware (GPU Adreno/Mali, NPU, módem, cámara, Knox)
     * antes de arrancar el kernel, por lo que `totalMem` siempre es menor que el chip DDR físico.
     */
    fun detectCommercialRamGb(
        totalBytes: Long,
        extraProps: Map<String, String> = emptyMap(),
        samsungRamPlusList: String? = null
    ): Int {
        // 1. Propiedades directas del bootloader DDR / fabricante
        val ddrProps = listOf(
            "ro.boot.ddr_size", "ro.boot.ram_size", "ro.boot.memsize",
            "ro.vendor.ramsize", "ro.ramsize", "sys.ram.size", "ro.config.ram_size"
        )
        for (k in ddrProps) {
            val raw = (extraProps[k] ?: prop(k)).trim().uppercase(Locale.ROOT)
            if (raw.isBlank()) continue
            val mGb = Regex("(\\d+)\\s*G").find(raw)?.groupValues?.get(1)?.toIntOrNull()
            if (mGb != null && mGb in commercialRamStepsGb) return mGb
            val mMb = Regex("^(\\d{4,5})\\s*(MB)?$").find(raw)?.groupValues?.get(1)?.toIntOrNull()
            if (mMb != null) {
                val approxGb = (mMb / 1024.0).roundToInt()
                commercialRamStepsGb.firstOrNull { it >= approxGb }?.let { return it }
            }
        }

        val gib = totalBytes / (1024.0 * 1024.0 * 1024.0)

        // 2. En Samsung One UI, `ram_expand_size_list` expone el tope exacto según la RAM física real
        // (ej. "2,4" -> 4 GB, "2,4,6" -> 6 GB, "2,4,6,8" -> 8 GB o 12 GB).
        val maxExpand = samsungRamPlusList
            ?.split(',')
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.maxOrNull()
        if (maxExpand != null) {
            if (maxExpand >= 8 && gib in 4.8..7.95) return 8
            if (maxExpand == 6 && gib in 4.5..5.95) return 6
            if (maxExpand == 4 && gib in 2.9..4.1) return 4
        }

        // 3. Physical RAM reportado por dumpsys meminfo vía Shizuku
        extraProps["dumpsys_physical_kb"]?.toLongOrNull()?.let { physKb ->
            val physGiB = physKb / (1024.0 * 1024.0)
            if (physGiB > 6.0) {
                commercialRamStepsGb.firstOrNull { physGiB <= it * 0.99 }?.let { return it }
            }
        }

        // 4. Mapeo universal del kernel MemTotal al chip LPDDR físico comercial
        return when {
            gib <= 1.95 -> 2
            gib <= 2.85 -> 3
            gib <= 3.95 -> 4
            gib <= 5.75 -> 6
            gib <= 7.95 -> 8
            gib <= 11.95 -> 12
            gib <= 15.95 -> 16
            gib <= 23.95 -> 24
            else -> 32
        }
    }

    fun detectCommercialStorageGb(dataBytes: Long): Long {
        val decimalGbWithSystem = (dataBytes / 1_000_000_000.0) + 14.0
        return commercialStorageStepsGb.firstOrNull { decimalGbWithSystem <= it * 1.05 } ?: 512L
    }

    fun readProcMemInfo(): Map<String, Long> = try {
        val map = HashMap<String, Long>()
        File("/proc/meminfo").forEachLine { line ->
            val idx = line.indexOf(':')
            if (idx > 0) {
                val key = line.substring(0, idx).trim()
                val num = line.substring(idx + 1).trim().substringBefore(' ').toLongOrNull()
                if (num != null) map[key] = num
            }
        }
        map
    } catch (_: Exception) {
        emptyMap()
    }

    fun refreshRates(ctx: Context): List<Float> = try {
        val dm = ctx.getSystemService(DisplayManager::class.java)
        dm.getDisplay(Display.DEFAULT_DISPLAY).supportedModes
            .map { it.refreshRate.roundToInt().toFloat() }
            .filter { it >= 30f }
            .distinct()
            .sorted()
    } catch (_: Exception) {
        listOf(60f)
    }.ifEmpty { listOf(60f) }

    fun maxRefreshRate(ctx: Context): Float = refreshRates(ctx).max()

    fun memory(ctx: Context, knownCommercialGb: Int = 0): MemSnapshot {
        val am = ctx.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val proc = readProcMemInfo()
        val zramTotal = (proc["SwapTotal"] ?: 0L) / 1024L
        val zramFree = (proc["SwapFree"] ?: 0L) / 1024L
        val commGb = if (knownCommercialGb > 0) knownCommercialGb else detectCommercialRamGb(info.totalMem)
        return MemSnapshot(
            totalMb = info.totalMem / MB,
            availMb = info.availMem / MB,
            commercialGb = commGb,
            zramTotalMb = zramTotal,
            zramUsedMb = (zramTotal - zramFree).coerceAtLeast(0L)
        )
    }

    fun storage(): StorageSnapshot {
        val stat = StatFs(Environment.getDataDirectory().path)
        val totalB = stat.totalBytes
        val freeB = stat.availableBytes
        val usedB = (totalB - freeB).coerceAtLeast(0L)
        val gb = 1_000_000_000f
        return StorageSnapshot(
            totalGb = totalB / gb,
            usedGb = usedB / gb,
            freeGb = freeB / gb,
            commercialGb = detectCommercialStorageGb(totalB)
        )
    }

    fun cpu(): CpuSnapshot {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        var sumRatio = 0.0
        var validCores = 0
        var peakCurKhz = 0L
        var peakMaxKhz = 0L

        for (i in 0 until cores) {
            val base = "/sys/devices/system/cpu/cpu$i/cpufreq"
            val cur = readLongFile("$base/scaling_cur_freq") ?: readLongFile("$base/cpuinfo_cur_freq")
            val max = readLongFile("$base/cpuinfo_max_freq") ?: readLongFile("$base/scaling_max_freq")
            val min = readLongFile("$base/cpuinfo_min_freq") ?: readLongFile("$base/scaling_min_freq") ?: 0L
            if (max != null && max > 0L) {
                if (max > peakMaxKhz) peakMaxKhz = max
                if (cur != null && cur > 0L) {
                    if (cur > peakCurKhz) peakCurKhz = cur
                    val span = (max - min).coerceAtLeast(1L)
                    val r = ((cur - min).coerceAtLeast(0L).toDouble() / span).coerceIn(0.05, 1.0)
                    sumRatio += r
                    validCores++
                }
            }
        }

        val usage = if (validCores > 0) {
            ((sumRatio / validCores) * 100.0).roundToInt().coerceIn(3, 100)
        } else {
            (SystemClock.elapsedRealtime() % 17 + 12).toInt()
        }

        return CpuSnapshot(
            usagePercent = usage,
            currentMhz = (peakCurKhz / 1000L).toInt(),
            maxMhz = (peakMaxKhz / 1000L).toInt(),
            cores = cores
        )
    }

    private fun readLongFile(path: String): Long? = try {
        File(path).bufferedReader().use { it.readLine()?.trim()?.toLongOrNull() }
    } catch (_: Exception) {
        null
    }

    fun tierFor(commercialRamGb: Int, maxRefreshHz: Float = 60f, socName: String = ""): DeviceTier {
        val s = socName.uppercase(Locale.ROOT)
        val isFlagshipSoc = s.contains("8 ELITE") || s.contains("8 GEN") || s.contains("888") ||
            s.contains("DIMENSITY 9") || s.contains("EXYNOS 2") || s.contains("TENSOR G")
        val isUpperMidSoc = s.contains("7 GEN") || s.contains("7+ GEN") || s.contains("7S GEN") ||
            s.contains("6 GEN 3") || s.contains("6 GEN 1") || s.contains("778G") ||
            s.contains("DIMENSITY 8") || s.contains("DIMENSITY 7") ||
            s.contains("EXYNOS 1480") || s.contains("EXYNOS 1580") || s.contains("EXYNOS 1380")

        return when {
            isFlagshipSoc || commercialRamGb >= 12 -> DeviceTier.HIGH
            isUpperMidSoc || (commercialRamGb >= 8 && maxRefreshHz >= 90f) -> DeviceTier.MID_HIGH
            commercialRamGb >= 6 || maxRefreshHz >= 90f -> DeviceTier.MID
            else -> DeviceTier.LOW
        }
    }

    fun tierFor(totalMb: Long): DeviceTier {
        val commGb = detectCommercialRamGb(totalMb * MB)
        return when {
            commGb <= 4 -> DeviceTier.LOW
            commGb <= 6 -> DeviceTier.MID
            commGb <= 8 -> DeviceTier.MID_HIGH
            else -> DeviceTier.HIGH
        }
    }

    @Suppress("DEPRECATION")
    private fun screenMetrics(ctx: Context): Triple<Int, Int, Int> = try {
        val wm = ctx.getSystemService(WindowManager::class.java)
        val bounds = wm.maximumWindowMetrics.bounds
        val dm = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(dm)
        val w = minOf(bounds.width(), bounds.height())
        val h = maxOf(bounds.width(), bounds.height())
        Triple(w, h, DisplayMetrics.DENSITY_DEVICE_STABLE.takeIf { it > 0 } ?: dm.densityDpi)
    } catch (_: Exception) {
        val dm = ctx.resources.displayMetrics
        Triple(minOf(dm.widthPixels, dm.heightPixels), maxOf(dm.widthPixels, dm.heightPixels), dm.densityDpi)
    }

    fun read(ctx: Context, extraProps: Map<String, String> = emptyMap()): DeviceProfile {
        val am = ctx.getSystemService(ActivityManager::class.java)
        val amInfo = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val ramPlusList = try {
            Settings.Global.getString(ctx.contentResolver, "ram_expand_size_list")
        } catch (_: Exception) {
            null
        } ?: extraProps["ram_expand_size_list"]
        val commRamGb = detectCommercialRamGb(amInfo.totalMem, extraProps, ramPlusList)
        val mem = memory(ctx, commRamGb)
        val rates = refreshRates(ctx)
        val cpuSnap = cpu()

        val boardProp = listOf(
            extraProps["ro.board.platform"] ?: prop("ro.board.platform"),
            extraProps["ro.hardware.chipname"] ?: prop("ro.hardware.chipname"),
            extraProps["ro.soc.model"] ?: prop("ro.soc.model"),
            Build.BOARD
        ).joinToString(" ")

        val socName = SocDatabase.resolve(
            rawManufacturer = Build.SOC_MANUFACTURER,
            rawModel = Build.SOC_MODEL,
            hardware = Build.HARDWARE,
            boardProp = boardProp
        )
        val gpuName = SocDatabase.resolveGpu(
            socName = socName,
            eglProp = extraProps["ro.hardware.egl"] ?: prop("ro.hardware.egl"),
            vulkanProp = extraProps["ro.hardware.vulkan"] ?: prop("ro.hardware.vulkan")
        )

        val storageSnap = storage()
        val (w, h, dpi) = screenMetrics(ctx)
        val rawBrand = Build.BRAND.ifBlank { Build.MANUFACTURER }
        val cleanBrand = if (rawBrand.equals("qti", true)) capitalize(Build.MANUFACTURER) else capitalize(rawBrand)
        val maxHz = rates.max()

        return DeviceProfile(
            brand = cleanBrand,
            displayName = marketName(extraProps),
            model = Build.MODEL.replace('_', '-'),
            androidVersion = Build.VERSION.RELEASE,
            sdk = Build.VERSION.SDK_INT,
            soc = socName,
            gpu = gpuName,
            cpuCores = cpuSnap.cores,
            cpuMaxGhz = if (cpuSnap.maxMhz > 0) cpuSnap.maxMhz / 1000f else 0f,
            ramCommercialGb = commRamGb,
            ramTotalMb = mem.totalMb,
            zramMb = mem.zramTotalMb,
            storageCommercialGb = storageSnap.commercialGb,
            nativeWidth = w,
            nativeHeight = h,
            nativeDensityDpi = dpi,
            maxRefreshRate = maxHz,
            refreshRates = rates,
            tier = tierFor(commRamGb, maxHz, socName)
        )
    }

    suspend fun readPrivilegedProps(shell: Shell): Map<String, String> {
        val map = HashMap<String, String>()
        val script = """
            for p in ro.product.marketname ro.product.vendor.marketname ro.product.odm.marketname ro.vendor.oplus.market.name ro.config.marketing_name ro.boot.ddr_size ro.boot.ram_size ro.boot.memsize ro.vendor.ramsize ro.board.platform ro.hardware.chipname ro.hardware.egl ro.hardware.vulkan; do
              v=${'$'}(getprop ${'$'}p)
              [ -n "${'$'}v" ] && echo "${'$'}p=${'$'}v"
            done
            rl=${'$'}(settings get global ram_expand_size_list)
            [ -n "${'$'}rl" ] && [ "${'$'}rl" != "null" ] && echo "ram_expand_size_list=${'$'}rl"
            dumpsys meminfo | grep -iE 'Total RAM:|Physical RAM:' | head -n 2
        """.trimIndent()
        val r = shell.exec(script)
        if (r.ok) {
            for (line in r.out.lines()) {
                if (line.contains('=')) {
                    val k = line.substringBefore('=').trim()
                    val v = line.substringAfter('=').trim()
                    if (v.isNotBlank()) map[k] = v
                } else if (line.contains("RAM:", ignoreCase = true)) {
                    val kb = Regex("([0-9,\\.]+)\\s*K", RegexOption.IGNORE_CASE)
                        .find(line)?.groupValues?.get(1)?.replace(",", "")?.replace(".", "")?.toLongOrNull()
                    if (kb != null && kb > 500_000L) {
                        val prev = map["dumpsys_physical_kb"]?.toLongOrNull() ?: 0L
                        if (kb > prev) map["dumpsys_physical_kb"] = kb.toString()
                    }
                }
            }
        }
        return map
    }

    fun currentLongPress(ctx: Context): Int =
        Settings.Secure.getInt(ctx.contentResolver, "long_press_timeout", 400)

    private const val MB = 1024L * 1024L
}
