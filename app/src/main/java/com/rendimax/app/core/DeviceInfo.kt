package com.rendimax.app.core

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.view.Display
import java.util.Locale

enum class DeviceTier(val label: String) {
    LOW("Gama baja"),
    MID("Gama media"),
    MID_HIGH("Gama media-alta"),
    HIGH("Gama alta")
}

data class DeviceProfile(
    val brand: String,
    val displayName: String,   // Ej: "Samsung Galaxy A06"
    val model: String,         // Ej: "SM-A065M"
    val androidVersion: String,
    val sdk: Int,
    val soc: String,
    val ramTotalMb: Long,
    val storageGb: Long,
    val maxRefreshRate: Float,
    val refreshRates: List<Float>,
    val tier: DeviceTier
)

data class MemSnapshot(val totalMb: Long = 0, val availMb: Long = 0) {
    val usedMb: Long get() = totalMb - availMb
    val usedFraction: Float get() = if (totalMb == 0L) 0f else usedMb.toFloat() / totalMb
}

object DeviceInfoReader {

    // Modelos Samsung más comunes: código -> nombre comercial
    private val samsung = mapOf(
        "A042" to "Galaxy A04e", "A045" to "Galaxy A04", "A047" to "Galaxy A04s",
        "A055" to "Galaxy A05", "A057" to "Galaxy A05s", "A065" to "Galaxy A06",
        "A135" to "Galaxy A13", "A145" to "Galaxy A14", "A146" to "Galaxy A14 5G",
        "A155" to "Galaxy A15", "A156" to "Galaxy A15 5G", "A165" to "Galaxy A16",
        "A166" to "Galaxy A16 5G", "A235" to "Galaxy A23", "A236" to "Galaxy A23 5G",
        "A245" to "Galaxy A24", "A256" to "Galaxy A25 5G", "A346" to "Galaxy A34 5G",
        "A356" to "Galaxy A35 5G", "A546" to "Galaxy A54 5G", "A556" to "Galaxy A55 5G",
        "A266" to "Galaxy A26 5G", "A366" to "Galaxy A36 5G", "A566" to "Galaxy A56 5G",
        "M146" to "Galaxy M14 5G", "M156" to "Galaxy M15 5G", "S911" to "Galaxy S23",
        "S916" to "Galaxy S23+", "S918" to "Galaxy S23 Ultra", "S921" to "Galaxy S24",
        "S926" to "Galaxy S24+", "S928" to "Galaxy S24 Ultra"
    )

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

    fun marketName(): String {
        val brand = capitalize(Build.BRAND.ifBlank { Build.MANUFACTURER })
        val props = listOf(
            "ro.product.marketname", "ro.product.vendor.marketname",
            "ro.product.odm.marketname", "ro.vendor.oplus.market.name",
            "ro.config.marketing_name", "ro.product.system.marketname"
        )
        props.map { prop(it) }.firstOrNull { it.isNotBlank() }?.let { name ->
            return if (name.startsWith(brand, ignoreCase = true)) name else "$brand $name"
        }
        if (Build.MANUFACTURER.equals("samsung", true)) {
            val code = Regex("SM-([A-Z]\\d{3})").find(Build.MODEL)?.groupValues?.get(1)
            val name = code?.let { samsung[it] }
            if (name != null) return "Samsung $name"
        }
        return if (Build.MODEL.startsWith(brand, ignoreCase = true)) Build.MODEL
        else "$brand ${Build.MODEL}"
    }

    fun refreshRates(ctx: Context): List<Float> = try {
        val dm = ctx.getSystemService(DisplayManager::class.java)
        dm.getDisplay(Display.DEFAULT_DISPLAY).supportedModes
            .map { Math.round(it.refreshRate).toFloat() }.distinct().sorted()
    } catch (_: Exception) {
        listOf(60f)
    }.ifEmpty { listOf(60f) }

    fun maxRefreshRate(ctx: Context): Float = refreshRates(ctx).max()

    fun memory(ctx: Context): MemSnapshot {
        val am = ctx.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return MemSnapshot(info.totalMem / MB, info.availMem / MB)
    }

    fun tierFor(totalMb: Long): DeviceTier {
        val gib = totalMb / 1024.0
        return when {
            gib < 4.6 -> DeviceTier.LOW
            gib < 6.6 -> DeviceTier.MID
            gib < 9.5 -> DeviceTier.MID_HIGH
            else -> DeviceTier.HIGH
        }
    }

    fun read(ctx: Context): DeviceProfile {
        val mem = memory(ctx)
        val rates = refreshRates(ctx)
        val soc = listOf(Build.SOC_MANUFACTURER, Build.SOC_MODEL)
            .filter { it.isNotBlank() && !it.equals("unknown", true) }
            .joinToString(" ")
            .ifBlank { Build.HARDWARE }
        val stat = StatFs(Environment.getDataDirectory().path)
        val storageGb = Math.round(stat.totalBytes / (1024.0 * 1024 * 1024) / 8) * 8L // aprox. a 8/16/32/64...
        return DeviceProfile(
            brand = capitalize(Build.BRAND.ifBlank { Build.MANUFACTURER }),
            displayName = marketName(),
            model = Build.MODEL,
            androidVersion = Build.VERSION.RELEASE,
            sdk = Build.VERSION.SDK_INT,
            soc = soc,
            ramTotalMb = mem.totalMb,
            storageGb = storageGb.coerceAtLeast(8),
            maxRefreshRate = rates.max(),
            refreshRates = rates,
            tier = tierFor(mem.totalMb)
        )
    }

    fun currentLongPress(ctx: Context): Int =
        Settings.Secure.getInt(ctx.contentResolver, "long_press_timeout", 400)

    private const val MB = 1024L * 1024L
}
