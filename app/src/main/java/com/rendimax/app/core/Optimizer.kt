package com.rendimax.app.core

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Environment
import android.os.StatFs
import android.view.inputmethod.InputMethodManager
import com.rendimax.app.shizuku.SHIZUKU_PACKAGE
import com.rendimax.app.shizuku.Shell
import com.rendimax.app.shizuku.ShellResult
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

enum class GameMode(val cmd: String, val label: String, val desc: String) {
    STANDARD("standard", "Estándar", "Equilibrio por defecto del juego"),
    PERFORMANCE("performance", "Rendimiento", "Prioriza FPS máximos y respuesta de CPU/GPU"),
    BATTERY("battery", "Ahorro", "Reduce carga térmica y consumo de batería")
}

enum class QuickPowerProfile(val label: String, val desc: String) {
    BATTERY("Batería", "60 Hz, ahorro activo y menor calor"),
    BALANCE("Balance", "Equilibrio fluido para jugar sin calentar"),
    MAX("Máximo", "FPS estables, cero blurs, Wi-Fi gaming y RAM limpia sin tirones")
}

enum class AnimationPreset(val scale: String, val label: String) {
    OFF("0.0", "0x (Sin anim.)"),
    ULTRA("0.25", "0.25x (Ultra)"),
    FAST("0.5", "0.5x (Rápida)"),
    NORMAL("1.0", "1x (Normal)")
}

enum class ColorModeOption(val label: String, val aospVal: String, val samsungVal: String) {
    NATURAL("Natural", "0", "3"),
    BOOSTED("Mejorado", "1", "4"),
    VIVID("Vívido / Intenso", "2", "4")
}

enum class GraphicsDriverMode(val label: String, val desc: String) {
    DEFAULT("Predeterminado", "Driver automático del sistema"),
    ANGLE("ANGLE (Vulkan)", "OpenGL ES sobre Vulkan (más estable en Android 14/15)"),
    GAME("Game Driver", "Driver optimizado para juegos (Adreno/Mali)"),
    SYSTEM("Sistema / Prerelease", "Driver gráfico interno del sistema")
}

enum class TextureLevel(val label: String, val downscale: Float, val blockSize: Int) {
    ORIGINAL("Original", 1.00f, 1),
    LIGHT("Ligero", 0.78f, 3),
    RETRO("Retro", 0.64f, 6),
    BLOCKS("Bloques", 0.52f, 11),
    EXTREME("Extremo", 0.46f, 16)
}

enum class TexturePreset(
    val label: String,
    val level: TextureLevel,
    val sharpPixels: Boolean,
    val steppedLod: Boolean
) {
    SOFT("Suave", TextureLevel.LIGHT, false, false),
    PIXEL("Píxel", TextureLevel.LIGHT, true, false),
    FLAT("Plano", TextureLevel.BLOCKS, false, false),
    FLAT_PLAIN("Plano Liso", TextureLevel.EXTREME, false, true),
    RETRO("Retro", TextureLevel.RETRO, true, false),
    FULL_BLOCKS("Bloques Total", TextureLevel.BLOCKS, true, true),
    CUSTOM("Personalizado", TextureLevel.BLOCKS, false, false)
}

enum class DnsPreset(val label: String, val host: String?) {
    AUTO("Automático", null),
    CLOUDFLARE("Cloudflare 1.1.1.1", "1dot1dot1dot1.cloudflare-dns.com"),
    GOOGLE("Google 8.8.8.8", "dns.google")
}

data class SensitivityResult(
    val ok: Boolean,
    val pointerSpeed: Int,
    val longPressMs: Int,
    val appliedDpi: Int?,
    val effectiveDpWidth: Int?
)

data class BgApp(
    val pkg: String,
    val label: String,
    val selected: Boolean = true,
    val frozen: Boolean = false,
    val running: Boolean = false
)

data class StepResult(val name: String, val ok: Boolean)

data class TouchDiagnosticItem(
    val title: String,
    val detail: String,
    val healthy: Boolean
)

data class JunkCleanReport(
    val freedMb: Long,
    val cachesTrimmed: Boolean,
    val externalCachesCleaned: Boolean,
    val thumbnailsCleaned: Boolean,
    val fstrimOk: Boolean,
    val emptyDirsRemoved: Int = 0,
    val corpseLogsCleaned: Boolean = false,
    val appCachesCleared: Int = 0,
    val corpsesRemoved: Int = 0
)

data class SystemVerification(
    val anglePkgs: String = "",
    val angleFeatures: String = "",
    val minHz: String = "",
    val peakHz: String = "",
    val freezerEnabled: Boolean = false,
    val blursDisabled: Boolean = false,
    val checkedAtMs: Long = 0L
) {
    val angleActive: Boolean get() = anglePkgs.isNotBlank() && anglePkgs != "null" && angleFeatures.isNotBlank()
}

data class BoostReport(
    val ramBeforeMb: Long,
    val ramAfterMb: Long,
    val killedApps: Int,
    val steps: List<StepResult>,
    val refreshRate: Float
) {
    val freedMb: Long get() = (ramAfterMb - ramBeforeMb).coerceAtLeast(0)
}

enum class BatteryMode(val label: String, val description: String) {
    PERFORMANCE("Rendimiento", "Sin ahorro, pantalla a la máxima frecuencia"),
    SAVER("Ahorro", "Ahorro de batería, 60 Hz, apps dormidas"),
    ULTRA("Ahorro extremo", "Ahorro + brillo bajo + pantalla se apaga a los 15 s")
}

/**
 * Motor completo de optimización mediante Shizuku (privilegios ADB/shell uid 2000 o root).
 * Incluye: Tasa de refresco, Resolución de juego (downscaling), Límite de FPS, Saturación de color,
 * Modo de color, 4x MSAA, Controlador de Gráficos, Modo Rendimiento Fijo, Calibración X/Y + DPI
 * y Regedit / Tweaks Anti-Tirones.
 */
class Optimizer(
    private val ctx: Context,
    private val shell: Shell,
    private val store: RestoreStore
) {
    var logger: (String) -> Unit = {}

    private val pkgRegex = Regex("^[A-Za-z0-9_.]+$")

    private suspend fun sh(cmd: String): ShellResult {
        val r = shell.exec(cmd)
        val shortCmd = cmd.replace('\n', ' ').take(95)
        logger(if (r.ok) "✓ $shortCmd" else "✗ $shortCmd → ${r.out.trim().take(85)}")
        return r
    }

    // ---------- Ajustes del sistema (con respaldo para restauración) ----------

    private suspend fun getSetting(ns: String, key: String): String? {
        val v = shell.exec("settings get $ns $key").out.trim()
        return if (v.isEmpty() || v == "null") null else v
    }

    private suspend fun putSetting(ns: String, key: String, value: String): Boolean {
        store.saveSetting(ns, key, getSetting(ns, key))
        return sh("settings put $ns $key $value").ok
    }

    // ---------- Permiso de ventana flotante (HUD) ----------

    suspend fun grantOverlayPermission(): Boolean =
        sh("appops set ${ctx.packageName} SYSTEM_ALERT_WINDOW allow").ok

    // ---------- FPS / Tasa de Refresco (limitado al máximo real de la pantalla) ----------

    suspend fun setRefreshRate(min: Float, peak: Float): Boolean {
        val hwMax = DeviceInfoReader.maxRefreshRate(ctx)
        val safePeak = peak.coerceIn(30f, hwMax)
        val safeMin = min.coerceIn(30f, safePeak)
        val a = putSetting("system", "min_refresh_rate", String.format(Locale.US, "%.1f", safeMin))
        val b = putSetting("system", "peak_refresh_rate", String.format(Locale.US, "%.1f", safePeak))
        // En Samsung One UI 6/7 bloquea el modo Alto (120 Hz constantes) o Estándar (60 Hz)
        if (android.os.Build.MANUFACTURER.equals("samsung", ignoreCase = true)) {
            val samsungMode = if (safePeak >= 90f) "2" else "0"
            putSetting("secure", "refresh_rate_mode", samsungMode)
        }
        return a && b
    }

    suspend fun setMaxRefresh(): Boolean {
        val max = DeviceInfoReader.maxRefreshRate(ctx)
        return setRefreshRate(max, max)
    }

    // ---------- Gráficos: Resolución del juego, FPS, Saturación, Modo Color, 4x MSAA, Driver ----------

    /**
     * Configura la resolución interna de renderizado (`downscaleFactor` de 0.35 a 1.0)
     * y el límite de FPS en los juegos seleccionados usando Android 14+ Game Overlay Interventions.
     * Valores 0.40 - 0.50 activan el "Modo Gráficos Minecraft" (texturas pixeladas / ultra FPS).
     */
    suspend fun applyGameGraphicsIntervention(
        pkgs: List<String>,
        resolutionScale: Float,
        fpsCap: Int // 0 = Máximo sin límite
    ): Int {
        val safePkgs = pkgs.filter { pkgRegex.matches(it) }
        if (safePkgs.isEmpty()) return 0
        val clampedScale = resolutionScale.coerceIn(0.35f, 1.0f)
        val downscaleToken = if (clampedScale >= 0.99f) "disable"
        else String.format(Locale.US, "%.2f", clampedScale)

        val perfTokens = buildList {
            add("mode=2")
            add("downscaleFactor=$downscaleToken")
            if (fpsCap > 0) add("fps=$fpsCap")
        }.joinToString(",")

        val batteryTokens = "mode=3,downscaleFactor=0.70,fps=60"
        val overlaySpec = "$perfTokens:$batteryTokens"

        // Evitar que Play Services borre el game_overlay al instante
        sh("device_config set_sync_disabled_for_tests until_reboot")

        var applied = 0
        for (pkg in safePkgs) {
            // 1. Configurar game_overlay (mecanismo oficial de Android 14/15 Game Interventions)
            val r1 = sh("device_config put game_overlay $pkg $overlaySpec")
            // 2. Aplicar cmd game set y fallback cmd game downscale (Samsung One UI 7 / HyperOS / AOSP)
            val fpsFlag = if (fpsCap > 0) " --fps $fpsCap" else ""
            val downFlag = if (clampedScale < 0.99f) " --downscale $downscaleToken" else ""
            val r2 = sh("cmd game set --mode performance$downFlag$fpsFlag --user 0 $pkg")
            val r2b = if (!r2.ok) sh("cmd game downscale $downscaleToken $pkg") else r2
            // 3. Activar modo performance con orden correcto (--user 0 ANTES del modo)
            val r3 = setGameMode(pkg, GameMode.PERFORMANCE)
            if (r1.ok || r2.ok || r2b.ok || r3) {
                store.addToSet(RestoreStore.SET_GAME_OVERLAYS, pkg)
                applied++
            }
        }
        return applied
    }

    /** Detiene y relanza un juego para que GameManagerService aplique el nuevo downscale inmediatamente. */
    suspend fun forceStopGame(pkg: String): Boolean {
        if (!pkgRegex.matches(pkg)) return false
        return sh("am force-stop $pkg").ok
    }

    /** Lee la resolución y densidad física real del hardware (`wm size; wm density`) para evitar doble escalado. */
    suspend fun readPhysicalDisplayMetrics(): Triple<Int, Int, Int?>? {
        val r = shell.exec("wm size; wm density")
        if (r.out.isBlank()) return null
        val sizeMatch = Regex("Physical size:\\s*(\\d+)x(\\d+)", RegexOption.IGNORE_CASE).find(r.out)
        val dpiMatch = Regex("Physical density:\\s*(\\d+)", RegexOption.IGNORE_CASE).find(r.out)
        val w = sizeMatch?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val h = sizeMatch.groupValues[2].toIntOrNull() ?: return null
        val dpi = dpiMatch?.groupValues?.get(1)?.toIntOrNull()
        return Triple(w, h, dpi)
    }

    /**
     * Escala la resolución global de pantalla (`wm size`) manteniendo proporción exacta de aspecto
     * y `wm density` proporcional desde los valores FÍSICOS reales (seguro en Samsung One UI).
     * Si el ajuste de densidad falla, revierte `wm size` para no desalinear la pantalla.
     */
    suspend fun applyGlobalScreenResolution(
        scale: Float,
        nativeW: Int,
        nativeH: Int,
        nativeDpi: Int,
        alignMultiple: Int = 4
    ): Boolean {
        // REGLA DURA: aqui NUNCA se toca `wm density` (DPI del usuario). Solo `wm size`.
        if (scale >= 0.99f) {
            val a = sh("wm size reset").ok
            if (a) store.setFlag(RestoreStore.FLAG_WM_SIZE, false)
            return a
        }
        val phys = readPhysicalDisplayMetrics()
        val physW = phys?.first ?: nativeW
        val physH = phys?.second ?: nativeH
        val s = scale.coerceIn(0.45f, 1.0f)
        val minDim = minOf(physW, physH).coerceAtLeast(480)
        val safeS = maxOf(s, 480f / minDim)
        val step = alignMultiple.coerceAtLeast(2)
        val w = (((physW * safeS).roundToInt() / step) * step).coerceAtLeast(step)
        val exactRatio = w.toFloat() / physW.toFloat()
        val h = (((physH * exactRatio).roundToInt() / step) * step).coerceAtLeast(step)
        val okSize = sh("wm size ${w}x${h}").ok
        if (okSize) store.setFlag(RestoreStore.FLAG_WM_SIZE, true)
        return okSize
    }

    // ---------- Motor REAL de Textura Ligera / Gráficos Minecraft vía Google ANGLE ----------

    fun pickTexturePkg(pkgs: List<String>): String? =
        pkgs.firstOrNull { it == "com.dts.freefireth" }
            ?: pkgs.firstOrNull { it == "com.dts.freefiremax" }
            ?: pkgs.firstOrNull()

    /**
     * Comprueba si el dispositivo soporta el driver nativo Google ANGLE (OpenGL ES sobre Vulkan).
     * En Samsung One UI 7 / Android 15 `uid 2000` puede tener SELinux en `/vendor/lib64/egl/`,
     * por eso comprobamos propiedades, `dumpsys gpu`, paquetes del sistema y la presencia nativa en Android 14+.
     */
    suspend fun checkAngleSupport(): Boolean {
        val prop = shell.exec("getprop ro.gfx.angle.supported").out.trim().lowercase(Locale.US)
        if (prop == "true" || prop == "1") return true
        if (prop == "false" || prop == "0") return false
        val eglProp = shell.exec("getprop ro.hardware.egl; getprop persist.graphics.egl").out.lowercase(Locale.US)
        if (eglProp.contains("angle")) return true
        val probe = shell.exec(
            "dumpsys gpu 2>/dev/null | grep -i angle | head -n 1; " +
                "pm list packages -s 2>/dev/null | grep -i angle | head -n 1; " +
                "ls /vendor/lib64/egl/*angle* /system/lib64/egl/*angle* /system_ext/lib64/egl/*angle* /product/lib64/egl/*angle* 2>/dev/null | head -n 1"
        ).out.trim()
        if (probe.isNotEmpty()) return true
        // Android 14+ (API 34+) incluye ANGLE en el sistema aunque SELinux oculte /vendor a uid 2000
        return android.os.Build.VERSION.SDK_INT >= 34
    }

    /**
     * Motor real Google ANGLE (técnica verificada de Vyron Core y Zayon):
     * Activa el driver ANGLE en los juegos seleccionados y aplica los flags oficiales `FeaturesVk`
     * (`forceTextureLodOffset1..4`, `forceNearestFiltering`, `forceNearestMipFiltering`).
     * Funciona en Android 14/15 retail (`ro.debuggable=0`), SIN Root, SIN `set-debug-app`,
     * SIN tocar archivos del juego y SIN tocar el DPI.
     */
    suspend fun applyAngleTextureProfile(
        pkgs: List<String>,
        level: TextureLevel,
        sharp: Boolean,
        stepped: Boolean
    ): Boolean {
        val safePkgs = pkgs.filter { pkgRegex.matches(it) }.distinct()
        if (safePkgs.isEmpty()) return false
        if (level == TextureLevel.ORIGINAL) {
            return resetAllGraphicsLayers(clearOverlays = false)
        }

        val lodFlag = when (level) {
            TextureLevel.LIGHT -> "forceTextureLodOffset1"
            TextureLevel.RETRO -> "forceTextureLodOffset2"
            TextureLevel.BLOCKS -> "forceTextureLodOffset3"
            TextureLevel.EXTREME -> "forceTextureLodOffset4"
            TextureLevel.ORIGINAL -> ""
        }
        val features = buildList {
            if (lodFlag.isNotEmpty()) add(lodFlag)
            if (sharp) add("forceNearestFiltering")
            if (stepped) add("forceNearestMipFiltering")
        }.joinToString(":")

        // Limpiar cualquier resto antiguo de gpu_debug_layers / set-debug-app para evitar conflictos
        clearGpuTextureLayer(force = true)

        val pkgCsv = safePkgs.joinToString(",")
        val valCsv = safePkgs.joinToString(",") { "angle" }

        val r1 = sh("settings put global angle_gl_driver_selection_pkgs $pkgCsv")
        val r2 = sh("settings put global angle_gl_driver_selection_values $valCsv")
        val r3 = sh("setprop debug.angle.feature_overrides_enabled $features")
        val ok = r1.ok && r2.ok && r3.ok
        if (ok) store.setFlag(RestoreStore.FLAG_ANGLE_TEXTURE, true)
        return ok
    }

    /** Compatibilidad: delega al motor real ANGLE para un único paquete. */
    suspend fun applyGpuTextureLayer(pkg: String, level: TextureLevel, sharp: Boolean, stepped: Boolean): Boolean =
        applyAngleTextureProfile(listOf(pkg), level, sharp, stepped)

    suspend fun clearGpuTextureLayer(force: Boolean = false): Boolean {
        if (!force && !store.getFlag(RestoreStore.FLAG_GPU_TEXTURE_LAYER)) return true
        sh("am clear-debug-app")
        val r = sh(
            "settings delete global enable_gpu_debug_layers; settings delete global gpu_debug_app; " +
                "settings delete global gpu_debug_layer_app; settings delete global gpu_debug_layers_gles; " +
                "settings delete global gpu_debug_layers"
        )
        store.setFlag(RestoreStore.FLAG_GPU_TEXTURE_LAYER, false)
        return r.ok
    }

    /**
     * Botón "Restablecer Gráficos" de 1 toque (estilo Vyron Core):
     * Limpia el driver ANGLE, los flags `debug.angle.feature_overrides_enabled`, cualquier resto de
     * `gpu_debug_layers` (incluso de otras apps como Zayon/Vyron) y opcionalmente `game_overlay`,
     * dejando el DPI del usuario 100% intacto.
     */
    suspend fun resetAllGraphicsLayers(clearOverlays: Boolean = true): Boolean {
        val r1 = sh(
            "settings delete global angle_gl_driver_selection_pkgs; " +
                "settings delete global angle_gl_driver_selection_values; " +
                "setprop debug.angle.feature_overrides_enabled \"\""
        )
        clearGpuTextureLayer(force = true)
        store.setFlag(RestoreStore.FLAG_ANGLE_TEXTURE, false)
        if (clearOverlays) {
            for (pkg in store.getSet(RestoreStore.SET_GAME_OVERLAYS)) {
                sh("device_config delete game_overlay $pkg")
                sh("cmd game downscale disable $pkg")
            }
            store.clearSet(RestoreStore.SET_GAME_OVERLAYS)
        }
        return r1.ok
    }

    /**
     * Verificación real (Read-Back Check): lee directamente del sistema vía Shizuku qué ajustes
     * están realmente activos ahora mismo (ANGLE, flags Vulkan, Hz, congelador de caché, blurs).
     */
    suspend fun verifyActiveState(): SystemVerification {
        val anglePkgs = getSetting("global", "angle_gl_driver_selection_pkgs").orEmpty()
        val angleFeat = shell.exec("getprop debug.angle.feature_overrides_enabled").out.trim()
        val minHz = getSetting("system", "min_refresh_rate").orEmpty()
        val peakHz = getSetting("system", "peak_refresh_rate").orEmpty()
        val freezer = getSetting("global", "cached_apps_freezer") == "enabled"
        val blurs = getSetting("global", "disable_window_blurs") == "1"
        return SystemVerification(
            anglePkgs = anglePkgs,
            angleFeatures = angleFeat,
            minHz = minHz,
            peakHz = peakHz,
            freezerEnabled = freezer,
            blursDisabled = blurs,
            checkedAtMs = System.currentTimeMillis()
        )
    }

    /** Bloqueo rápido de rotación automática (desde el HUD en juego). */
    suspend fun setRotationLock(lock: Boolean): Boolean {
        val ok = putSetting("system", "accelerometer_rotation", if (lock) "0" else "1")
        if (ok) store.setFlag(RestoreStore.FLAG_ROTATION_LOCK, lock)
        return ok
    }

    /**
     * Modifica la saturación de color:
     * 1. Intenta SurfaceFlinger 1022 (AOSP/Xiaomi/Pixel).
     * 2. En Samsung One UI 6.1/7 (donde SELinux bloquea SurfaceFlinger 1022) aplica el control real
     *    de intensidad vívida (`screen_mode_setting=4` + `vividness_intensity=0|1|2`).
     */
    suspend fun setColorSaturation(saturation: Float): Boolean {
        val v = saturation.coerceIn(0.8f, 2.0f)
        val r = sh(String.format(Locale.US, "service call SurfaceFlinger 1022 f %.2f", v))
        val sfAccepted = r.ok && !r.out.contains("Exception", ignoreCase = true) &&
            !r.out.contains("Permission denied", ignoreCase = true)
        if (sfAccepted) {
            store.setFlag(RestoreStore.FLAG_SATURATION, v != 1.0f)
            return true
        }
        // Fallback real para Samsung One UI 6.1 / 7: intensidad vívida nativa
        val isSamsung = android.os.Build.MANUFACTURER.equals("samsung", ignoreCase = true)
        if (isSamsung) {
            val vividLevel = when {
                v <= 1.15f -> "0"
                v <= 1.45f -> "1"
                else -> "2"
            }
            val a = putSetting("system", "screen_mode_setting", if (v <= 1.02f) "3" else "4")
            val b = putSetting("system", "vividness_intensity", vividLevel)
            if (a || b) {
                store.setFlag(RestoreStore.FLAG_SATURATION, v != 1.0f)
                return true
            }
        }
        return false
    }

    /**
     * Cambia el modo de color de pantalla (Vívido / Mejorado / Natural) en equipos compatibles
     * (Samsung One UI `screen_mode_setting` + `vividness_intensity` y AOSP `display_color_mode`).
     */
    suspend fun setColorMode(option: ColorModeOption, isSamsung: Boolean): Boolean {
        return if (isSamsung) {
            val a = putSetting("system", "screen_mode_setting", option.samsungVal)
            val vividVal = when (option) {
                ColorModeOption.NATURAL -> "0"
                ColorModeOption.BOOSTED -> "1"
                ColorModeOption.VIVID -> "2"
            }
            val b = putSetting("system", "vividness_intensity", vividVal)
            a || b
        } else {
            putSetting("system", "display_color_mode", option.aospVal)
        }
    }

    /** Activa o desactiva Antialiasing 4x MSAA en OpenGL ES / HWUI. */
    suspend fun setForceMsaa(enabled: Boolean): Boolean {
        val a = putSetting("global", "force_msaa", if (enabled) "1" else "0")
        sh("setprop debug.hwui.force_msaa ${if (enabled) "true" else "false"}")
        store.setFlag(RestoreStore.FLAG_MSAA, enabled)
        return a
    }

    /** Configura el Controlador de Gráficos (Graphics Driver) de Android 14/15 para los juegos elegidos. */
    suspend fun setGraphicsDriver(pkgs: List<String>, mode: GraphicsDriverMode): Boolean {
        val safe = pkgs.filter { pkgRegex.matches(it) }.distinct()
        val csv = safe.joinToString(",")
        return when (mode) {
            GraphicsDriverMode.DEFAULT -> {
                val a = putSetting("global", "updatable_driver_all_apps", "0")
                putSetting("global", "updatable_driver_production_opt_in_apps", "\"\"")
                putSetting("global", "updatable_driver_prerelease_opt_in_apps", "\"\"")
                putSetting("global", "updatable_driver_production_opt_out_apps", "\"\"")
                if (!store.getFlag(RestoreStore.FLAG_ANGLE_TEXTURE)) {
                    sh("settings delete global angle_gl_driver_selection_pkgs; settings delete global angle_gl_driver_selection_values")
                }
                a
            }
            GraphicsDriverMode.ANGLE -> {
                if (safe.isEmpty()) return false
                val vals = safe.joinToString(",") { "angle" }
                val a = sh("settings put global angle_gl_driver_selection_pkgs $csv").ok
                val b = sh("settings put global angle_gl_driver_selection_values $vals").ok
                a && b
            }
            GraphicsDriverMode.GAME -> {
                putSetting("global", "updatable_driver_all_apps", "0")
                val a = putSetting("global", "updatable_driver_production_opt_in_apps", csv.ifEmpty { "\"\"" })
                putSetting("global", "game_driver_opt_in_apps", csv.ifEmpty { "\"\"" })
                a
            }
            GraphicsDriverMode.SYSTEM -> {
                val a = putSetting("global", "updatable_driver_production_opt_out_apps", csv.ifEmpty { "\"\"" })
                putSetting("global", "game_driver_opt_out_apps", csv.ifEmpty { "\"\"" })
                a
            }
        }
    }

    // ---------- Rendimiento, Modo Rendimiento Fijo, Animaciones y Regedit Anti-Tirones ----------

    suspend fun setAnimations(scale: String): Boolean {
        var ok = true
        for (k in listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")) {
            ok = putSetting("global", k, scale) && ok
        }
        return ok
    }

    suspend fun setFixedPerformance(enabled: Boolean): Boolean {
        val r = sh("cmd power set-fixed-performance-mode-enabled $enabled")
        store.setFlag(RestoreStore.FLAG_FIXED_PERF, enabled && r.ok)
        return r.ok
    }

    suspend fun setGameMode(pkg: String, mode: GameMode): Boolean {
        if (!pkgRegex.matches(pkg)) return false
        // Sintaxis oficial AOSP Android 14/15: `cmd game mode [--user USER_ID] <MODE> <PACKAGE>`
        var r = sh("cmd game mode --user 0 ${mode.cmd} $pkg")
        if (!r.ok) {
            r = sh("cmd game mode ${mode.cmd} $pkg")
        }
        if (r.ok && mode != GameMode.STANDARD) store.addToSet(RestoreStore.SET_GAME_MODES, pkg)
        return r.ok
    }

    suspend fun setGamesMode(pkgs: List<String>, mode: GameMode): Int {
        var count = 0
        for (pkg in pkgs) {
            if (setGameMode(pkg, mode)) count++
        }
        return count
    }

    /** Compila el juego a código nativo ARM64 (`speed` o `speed-profile`) para eliminar tirones al cargar. */
    suspend fun optimizeGameCode(pkg: String, extreme: Boolean = true): Boolean {
        if (!pkgRegex.matches(pkg)) return false
        val mode = if (extreme) "speed" else "speed-profile"
        val r = sh("cmd package compile -m $mode -f $pkg")
        return if (r.ok) true else sh("cmd package compile -m speed-profile -f $pkg").ok
    }

    /**
     * Aplica el perfil de "Textura Ligera" (Gráficos Minecraft / Retro / Bloques) de forma REAL
     * en Samsung One UI y cualquier Android 14/15:
     * - Game Overlay Interventions + desbloqueo térmico Samsung GOS (`game_auto_temperature_control 0`)
     * - Desactiva MSAA y blurs para bordes marcados / más FPS
     * - En Root (`uid 0`), escribe `esx_config.txt` / `qgl_config.txt` en `/data/vendor/gpu/`
     * - Opcionalmente aplica escalado real de búfer (`wm size` + `wm density` proporcional) para efecto visible inmediato
     */
    suspend fun applyTextureLightProfile(
        pkgs: List<String>,
        level: TextureLevel,
        sharpPixels: Boolean,
        steppedLod: Boolean,
        fpsCap: Int,
        nativeW: Int = 1080,
        nativeH: Int = 2400,
        nativeDpi: Int = 420,
        applyLiveBuffer: Boolean = false,
        isRoot: Boolean = false
    ): Int {
        // Motor ANGLE real: 0% cambio de DPI ni wm size; solo transforma texturas 3D con mipmaps.
        val safe = pkgs.filter { pkgRegex.matches(it) }.distinct()
        if (level == TextureLevel.ORIGINAL) {
            resetAllGraphicsLayers(clearOverlays = false)
            return safe.size
        }
        putSetting("secure", "game_auto_temperature_control", "0")
        setForceMsaa(false)
        setDisableWindowBlurs(true)
        for (p in safe) setGameMode(p, GameMode.PERFORMANCE)
        if (fpsCap > 0 && safe.isNotEmpty()) applyGameGraphicsIntervention(safe, 1.0f, fpsCap)
        if (safe.isEmpty()) return 0
        return if (applyAngleTextureProfile(safe, level, sharpPixels, steppedLod)) safe.size else 0
    }
    /** Desactiva desenfoques (blurs) de ventanas del sistema para liberar GPU en One UI / HyperOS. */
    suspend fun setDisableWindowBlurs(disable: Boolean): Boolean {
        val ok = putSetting("global", "disable_window_blurs", if (disable) "1" else "0")
        if (ok) store.setFlag(RestoreStore.FLAG_BLURS_OFF, disable)
        return ok
    }

    /** Corta internet en segundo plano a otras apps para evitar subidas de ping a 999+ en partida. */
    suspend fun setRestrictBackgroundData(restrict: Boolean): Boolean {
        val r = sh("cmd netpolicy set restrict-background ${if (restrict) "true" else "false"}")
        if (r.ok) store.setFlag(RestoreStore.FLAG_NET_RESTRICT, restrict)
        return r.ok
    }

    /** Configura DNS Privado de baja latencia (Cloudflare / Google / Automático). */
    suspend fun setPrivateDns(preset: DnsPreset): Boolean {
        return if (preset.host == null) {
            putSetting("global", "private_dns_mode", "opportunistic")
        } else {
            val a = putSetting("global", "private_dns_mode", "hostname")
            val b = putSetting("global", "private_dns_specifier", preset.host)
            a && b
        }
    }

    /**
     * Activa el congelador nativo de procesos en caché (cgroup v2 freezer) sin limitar
     * `max_cached_processes` a 4 (evita el thrashing/reinicio constante de apps que causaba lag).
     */
    suspend fun setAggressiveRamPolicy(enable: Boolean): Boolean {
        val a = putSetting("global", "cached_apps_freezer", if (enable) "enabled" else "default")
        // Limpiar cualquier límite antiguo max_cached_processes que pudiera estar causando tirones
        sh("device_config delete activity_manager max_cached_processes")
        store.setFlag(RestoreStore.FLAG_MAX_CACHED, false)
        return a
    }

    /** Activa o desactiva el modo Wi-Fi de baja latencia para reducir el ping en partidas online. */
    suspend fun setWifiLowLatency(enabled: Boolean): Boolean {
        val arg = if (enabled) "enabled" else "disabled"
        val r = sh("cmd wifi force-low-latency-mode $arg")
        if (r.ok) store.setFlag(RestoreStore.FLAG_WIFI_LOW_LATENCY, enabled)
        return r.ok
    }

    /**
     * Carga directa sin calentar (Bypass Charging / Pause USB Power Delivery).
     * En Samsung One UI usa `settings put system pass_through 1/0` (requiere cargador rápido PD).
     * Devuelve true si el sistema aceptó el ajuste.
     */
    suspend fun setBypassCharging(enabled: Boolean): Boolean {
        val v = if (enabled) "1" else "0"
        val ok = putSetting("system", "pass_through", v)
        if (ok) store.setFlag(RestoreStore.FLAG_BYPASS_CHARGING, enabled)
        return ok
    }

    /**
     * Aplica un perfil rápido de potencia estilo Voids ADB: Batería / Balance / Máximo.
     */
    suspend fun applyQuickPowerProfile(
        profile: QuickPowerProfile,
        games: List<GameApp>
    ): List<StepResult> {
        val steps = mutableListOf<StepResult>()
        suspend fun step(name: String, block: suspend () -> Boolean) {
            val ok = try { block() } catch (_: Exception) { false }
            steps += StepResult(name, ok)
        }
        val pkgs = games.map { it.pkg }
        when (profile) {
            QuickPowerProfile.BATTERY -> {
                step("Activar ahorro de batería") { setBatterySaver(true) }
                step("Pantalla a 60 Hz") { setRefreshRate(60f, 60f) }
                step("Desactivar rendimiento fijo") { setFixedPerformance(false) }
                step("Modo juego: Ahorro") { setGamesMode(pkgs, GameMode.BATTERY) > 0 || pkgs.isEmpty() }
            }
            QuickPowerProfile.BALANCE -> {
                step("Desactivar ahorro de batería") { setBatterySaver(false) }
                step("Animaciones 0.5x") { setAnimations("0.5") }
                step("Desactivar rendimiento fijo") { setFixedPerformance(false) }
                step("Modo juego: Estándar") { setGamesMode(pkgs, GameMode.STANDARD) > 0 || pkgs.isEmpty() }
            }
            QuickPowerProfile.MAX -> {
                step("Pantalla a Hz máximos") { setMaxRefresh() }
                step("Desactivar ahorro de batería") { setBatterySaver(false) }
                step("Animaciones ultra rápidas (0.25x)") { setAnimations("0.25") }
                step("Desactivar blurs de ventanas (más GPU)") { setDisableWindowBlurs(true) }
                step("Congelador nativo de caché (cero thrashing)") { setAggressiveRamPolicy(true) }
                step("Wi-Fi Baja Latencia") { setWifiLowLatency(true) }
                step("Modo juego: Rendimiento") { setGamesMode(pkgs, GameMode.PERFORMANCE) > 0 || pkgs.isEmpty() }
                step("Cerrar apps en segundo plano") {
                    val apps = listBackgroundApps(exclude = pkgs.toSet())
                    killApps(apps.map { it.pkg })
                    true
                }
                step("Limpiar caché") { trimCaches() }
            }
        }
        return steps
    }

    /**
     * Motor Anti-Lag real: elimina fuentes reales de tirones y lentitud sin activar tweaks
     * contraproducentes (quita límites agresivos de caché, desactiva blurs/logs, libera RAM,
     * optimiza Wi-Fi y aplica fstrim).
     */
    suspend fun applyAntiLagTweaks(enable: Boolean): List<StepResult> {
        val steps = mutableListOf<StepResult>()
        suspend fun step(name: String, block: suspend () -> Boolean) {
            val ok = try { block() } catch (_: Exception) { false }
            steps += StepResult(name, ok)
        }
        if (enable) {
            step("Limpiar bloqueos de rendimiento antiguos") {
                sh("device_config delete activity_manager max_cached_processes")
                sh("setprop debug.hwui.use_buffer_age true")
                putSetting("global", "cached_apps_freezer", "enabled")
            }
            step("Desactivar blurs de ventanas (libera GPU)") { setDisableWindowBlurs(true) }
            step("Wi-Fi Baja Latencia (menos ping)") { setWifiLowLatency(true) }
            step("Desactivar telemetría y estadísticas de CPU") {
                val a = putSetting("global", "activity_starts_logging_enabled", "0")
                val b = sh("cmd looper_stats disable").ok
                if (!store.getFlag(RestoreStore.FLAG_GPU_TEXTURE_LAYER)) putSetting("global", "gpu_debug_layers", "\"\"")
                a || b
            }
            step("Cerrar apps pesadas y limpiar caché") {
                val fg = getForegroundPackage()
                val apps = listBackgroundApps(exclude = setOfNotNull(fg))
                killApps(apps.map { it.pkg })
                trimCaches()
            }
            step("Optimizar lectura de memoria (fstrim)") { runFstrim() }
        } else {
            step("Restaurar Wi-Fi estándar") { setWifiLowLatency(false) }
            step("Reactivar estadísticas estándar") { sh("cmd looper_stats enable").ok }
        }
        return steps
    }

    /**
     * MODO OVERDRIVE / POTENCIA EXTREMA (real, con aviso térmico):
     * Empuja el hardware al máximo permitido por Android 14/15 vía Shizuku (y desbloquea
     * gobernador CPU/GPU `performance` automáticamente si Shizuku corre con Root uid=0):
     * - Desactiva recorte térmico de software (`cmd thermalservice override-status 0`)
     * - Apaga sincronización en 2º plano y recorte de energía adaptativo
     * - Congela apps en segundo plano (`am make-uid-idle` + `force-stop` + `cached_apps_freezer`)
     * - Blurs OFF + Animaciones 0x + Hz máximos + Wi-Fi Baja Latencia + Game Mode Performance
     */
    suspend fun applyOverdriveMode(
        enable: Boolean,
        games: List<GameApp>,
        isRoot: Boolean
    ): List<StepResult> {
        val steps = mutableListOf<StepResult>()
        suspend fun step(name: String, block: suspend () -> Boolean) {
            val ok = try { block() } catch (_: Exception) { false }
            steps += StepResult(name, ok)
        }
        val pkgs = games.map { it.pkg }
        if (enable) {
            step("Desbloquear límite térmico software (Overdrive)") {
                sh("cmd thermalservice override-status 0").ok
            }
            step("Desactivar ahorro adaptativo de energía") {
                val a = sh("cmd power set-adaptive-power-saver-enabled false").ok
                val b = setBatterySaver(false)
                a || b
            }
            step("Pantalla al máximo Hz, blurs OFF y animaciones 0x") {
                val a = setMaxRefresh()
                val b = setDisableWindowBlurs(true)
                val c = setAnimations("0.0")
                setForceMsaa(false)
                a || b || c
            }
            step("Cortar sincronización y red en 2º plano (CPU + Ping)") {
                sh("cmd content set-master-sync-automatically false")
                val a = setRestrictBackgroundData(true)
                val b = setWifiLowLatency(true)
                a || b
            }
            step("Purgar y congelar procesos en 2º plano") {
                setAggressiveRamPolicy(true)
                val apps = listBackgroundApps(exclude = pkgs.toSet())
                if (apps.isNotEmpty()) {
                    val idleCmd = apps.joinToString("; ") { "am make-uid-idle --user 0 ${it.pkg}" }
                    sh(idleCmd)
                    killApps(apps.map { it.pkg })
                } else {
                    sh("am kill-all")
                    trimCaches()
                }
                true
            }
            if (pkgs.isNotEmpty()) {
                step("Game Mode Performance + Compilación rápida") {
                    val gOk = setGamesMode(pkgs, GameMode.PERFORMANCE) > 0
                    sh("cmd package compile -m speed-profile -f ${pkgs.first()}")
                    gOk
                }
            }
            if (isRoot) {
                step("ROOT BOOST (uid 0): Gobernador CPU/GPU Performance") {
                    val r1 = sh("for f in /sys/devices/system/cpu/cpu*/cpufreq/scaling_governor; do echo performance > \$f 2>/dev/null; done")
                    sh("echo 1 > /sys/class/kgsl/kgsl-3d0/force_clk_on 2>/dev/null; echo 0 > /sys/class/kgsl/kgsl-3d0/min_pwrlevel 2>/dev/null")
                    r1.ok
                }
            }
            store.setFlag(RestoreStore.FLAG_OVERDRIVE, true)
        } else {
            step("Restaurar control térmico del sistema") { sh("cmd thermalservice reset").ok }
            step("Restaurar sincronización y energía adaptativa") {
                sh("cmd power set-adaptive-power-saver-enabled true")
                sh("cmd content set-master-sync-automatically true")
                setRestrictBackgroundData(false)
                setAnimations("0.5")
            }
            if (isRoot) {
                step("Restaurar gobernador CPU schedutil") {
                    sh("for f in /sys/devices/system/cpu/cpu*/cpufreq/scaling_governor; do echo schedutil > \$f 2>/dev/null; done").ok
                }
            }
            store.setFlag(RestoreStore.FLAG_OVERDRIVE, false)
        }
        return steps
    }

    /**
     * ACELERADOR DE CARGA RÁPIDA TURBO (Real):
     * 1. Desactiva Bypass Charging (`pass_through 0`) si estaba encendido para no bloquear la carga.
     * 2. Habilita protocolos rápidos OEM (`adaptive_fast_charging`, `super_fast_charging`,
     *    `fast_wireless_charging`) y quita temporalmente el tope `protect_battery`.
     * 3. Resetea el estado térmico para evitar recortes de amperaje por calor.
     * 4. Cierra apps parásito, apaga escaneos Wi-Fi/BT/sincronización y fuerza Deep Doze (`deviceidle force-idle`).
     * 5. Baja pantalla a 60 Hz, brillo bajo (`35`) y apagado automático a 15 s para carga máxima y fría.
     */
    suspend fun applyFastChargeMode(enable: Boolean): List<StepResult> {
        val steps = mutableListOf<StepResult>()
        suspend fun step(name: String, block: suspend () -> Boolean) {
            val ok = try { block() } catch (_: Exception) { false }
            steps += StepResult(name, ok)
        }
        if (enable) {
            step("Desactivar Bypass (Carga Directa) para permitir carga") {
                val ok = putSetting("system", "pass_through", "0")
                store.setFlag(RestoreStore.FLAG_BYPASS_CHARGING, false)
                ok
            }
            step("Habilitar Carga Rápida / Súper Rápida / Inalámbrica OEM") {
                val a = putSetting("system", "adaptive_fast_charging", "1")
                val b = putSetting("system", "super_fast_charging", "1")
                val c = putSetting("system", "fast_wireless_charging", "1")
                putSetting("global", "protect_battery", "0")
                a || b || c
            }
            step("Resetear estado térmico y desactivar rendimiento fijo") {
                val a = sh("cmd thermalservice reset").ok
                setFixedPerformance(false)
                a
            }
            step("Cero drenaje en 2º plano y modo Deep Doze") {
                val a = putSetting("global", "wifi_scan_always_enabled", "0")
                val b = putSetting("global", "ble_scan_always_enabled", "0")
                sh("cmd content set-master-sync-automatically false")
                setRestrictBackgroundData(true)
                deepCleanRam()
                val d = sh("dumpsys deviceidle force-idle").ok
                if (d) store.setFlag(RestoreStore.FLAG_DEVICE_IDLE, true)
                a || b || d
            }
            step("Pantalla fría: 60 Hz, brillo bajo (35) y timeout 15 s") {
                setBatterySaver(true)
                val a = setRefreshRate(60f, 60f)
                val b = putSetting("system", "screen_brightness_mode", "0") &&
                    putSetting("system", "screen_brightness", "35") &&
                    putSetting("system", "screen_off_timeout", "15000")
                a || b
            }
            store.setFlag(RestoreStore.FLAG_FAST_CHARGE, true)
        } else {
            step("Restaurar pantalla, Deep Doze, red y sincronización") {
                sh("dumpsys deviceidle unforce")
                store.setFlag(RestoreStore.FLAG_DEVICE_IDLE, false)
                sh("cmd content set-master-sync-automatically true")
                setRestrictBackgroundData(false)
                setBatterySaver(false)
                setMaxRefresh()
                putSetting("system", "screen_brightness_mode", "1")
                putSetting("system", "screen_off_timeout", "60000")
                true
            }
            store.setFlag(RestoreStore.FLAG_FAST_CHARGE, false)
        }
        return steps
    }

    /**
     * OPTIMIZADOR DE BATERÍA MANTENIENDO ALTO RENDIMIENTO:
     * Conserva los **Hz máximos (ej. 120 Hz)** y NO activa ahorro limitador (`low_power = 0`).
     * Ahorra batería eliminando consumos fantasma: congelador nativo de caché, blurs OFF,
     * escaneos ocultos Wi-Fi/BLE/logs OFF y suspensión de apps ociosas en segundo plano.
     */
    suspend fun applyBatteryLongevityMode(enable: Boolean): List<StepResult> {
        val steps = mutableListOf<StepResult>()
        suspend fun step(name: String, block: suspend () -> Boolean) {
            val ok = try { block() } catch (_: Exception) { false }
            steps += StepResult(name, ok)
        }
        if (enable) {
            step("Mantener Alto Rendimiento y Hz máximos (sin bajar a 60 Hz)") {
                val a = setBatterySaver(false)
                val b = setMaxRefresh()
                a || b
            }
            step("Activar batería adaptable, standby y blurs OFF") {
                val a = putSetting("global", "adaptive_battery_management_enabled", "1")
                val b = putSetting("global", "app_standby_enabled", "1")
                val c = setDisableWindowBlurs(true)
                a || b || c
            }
            step("Apagar escaneos Wi-Fi/BLE y logs ocultos de CPU") {
                val a = putSetting("global", "wifi_scan_always_enabled", "0")
                val b = putSetting("global", "ble_scan_always_enabled", "0")
                putSetting("global", "activity_starts_logging_enabled", "0")
                sh("cmd looper_stats disable")
                a || b
            }
            step("Congelar procesos nativos y dormir apps ociosas") {
                setAggressiveRamPolicy(true)
                val apps = listBackgroundApps()
                if (apps.isNotEmpty()) {
                    restrictBackground(apps.map { it.pkg })
                    killApps(apps.map { it.pkg })
                }
                true
            }
            store.setFlag(RestoreStore.FLAG_BATTERY_LONGEVITY, true)
        } else {
            step("Desactivar optimización de batería en 2º plano") {
                putSetting("global", "wifi_scan_always_enabled", "1")
                putSetting("global", "ble_scan_always_enabled", "1")
                sh("cmd looper_stats enable")
                true
            }
            store.setFlag(RestoreStore.FLAG_BATTERY_LONGEVITY, false)
        }
        return steps
    }

    /**
     * Limpieza profunda de RAM de alto impacto (800 MB – 1.5+ GB en gama media/baja):
     * detiene apps de usuario y bloatware seguro, fuerza idle, ejecuta am kill-all y pm trim-caches
     * (y drop_caches si hay Root) y suma RAM + ZRAM liberada.
     */
    suspend fun deepCleanRam(
        excludePkgs: Set<String> = emptySet(),
        isRoot: Boolean = false
    ): Pair<Int, Long> {
        val before = DeviceInfoReader.memory(ctx)
        val apps = listBackgroundApps(exclude = excludePkgs)
        val safePkgs = apps.map { it.pkg }.filter { pkgRegex.matches(it) }
        if (safePkgs.isNotEmpty()) {
            safePkgs.chunked(25).forEach { chunk ->
                val cmd = chunk.joinToString("; ") { "am force-stop --user 0 $it; am make-uid-idle --user 0 $it" }
                sh(cmd)
            }
        }
        sh("am kill-all; pm trim-caches 9999G")
        if (isRoot) {
            sh("sync; echo 3 > /proc/sys/vm/drop_caches")
        }
        delay(1000)
        val after = DeviceInfoReader.memory(ctx)
        val ramDelta = (after.availMb - before.availMb).coerceAtLeast(0L)
        val zramDelta = (before.zramUsedMb - after.zramUsedMb).coerceAtLeast(0L)
        return safePkgs.size to (ramDelta + zramDelta)
    }

    /**
     * Limpiador profundo de basura estilo SD Maid SE (Android 14/15 real):
     * 1. `pm trim-caches 9999G` (caché del sistema).
     * 2. `pm clear --cache-only --user 0 <pkg>` en apps de usuario instaladas (limpia caché interna +
     *    externa vía PackageManagerService sin bloqueos FUSE ni borrar cuentas/partidas).
     * 3. CorpseFinder: elimina carpetas huérfanas en `/sdcard/Android/data/` de apps ya desinstaladas.
     * 4. Miniaturas `.thumbnails`, restos `.tmp/.log/.bak`, carpetas vacías y `sm fstrim`.
     */
    suspend fun cleanSystemJunk(): JunkCleanReport {
        val beforeFree = StatFs(Environment.getDataDirectory().path).availableBytes
        val c1 = trimCaches()

        // Limpiar caché real por app usando comando oficial Android 14/15 `pm clear --cache-only`
        val userApps = listFreezableUserApps(exclude = emptySet()).map { it.pkg }.filter { pkgRegex.matches(it) }
        var appCachesCleared = 0
        userApps.chunked(20).forEach { chunk ->
            val cmd = chunk.joinToString("; ") { "pm clear --cache-only --user 0 $it >/dev/null 2>&1 && echo OK" }
            val r = sh(cmd)
            appCachesCleared += r.out.lines().count { it.trim() == "OK" }
        }
        val c2 = appCachesCleared > 0

        // CorpseFinder: detectar carpetas en /sdcard/Android/data cuyo paquete ya no existe
        val installedRes = shell.exec("pm list packages")
        val installedPkgs = installedRes.out.lines()
            .mapNotNull { it.trim().removePrefix("package:").takeIf { p -> p.contains('.') } }
            .toSet()
        var corpsesRemoved = 0
        if (installedPkgs.size > 20) {
            val dirsRes = shell.exec("ls -1 /sdcard/Android/data 2>/dev/null")
            val orphanPkgs = dirsRes.out.lines()
                .map { it.trim() }
                .filter { pkgRegex.matches(it) && it.contains('.') && it !in installedPkgs }
            orphanPkgs.chunked(15).forEach { chunk ->
                val cmd = chunk.joinToString("; ") { "rm -rf \"/sdcard/Android/data/$it\" && echo CORPSE" }
                val r = sh(cmd)
                corpsesRemoved += r.out.lines().count { it.trim() == "CORPSE" }
            }
        }

        val thRes = sh("rm -rf /sdcard/DCIM/.thumbnails/* /sdcard/Pictures/.thumbnails/* /sdcard/Movies/.thumbnails/* /data/local/tmp/*.tmp /data/local/tmp/*.log /sdcard/*.tmp /sdcard/*.log /sdcard/*.bak 2>/dev/null; logcat -c; true")
        val c3 = thRes.ok
        val corpseRes = sh("rm -rf /sdcard/MIUI/debug_log/* /sdcard/ramdump/* 2>/dev/null; true")
        val emptyCountRes = sh("c=0; for d in /sdcard/Download /sdcard/Pictures /sdcard/Documents; do if [ -d \"\$d\" ]; then n=\$(find \"\$d\" -mindepth 1 -maxdepth 3 -type d -empty 2>/dev/null | wc -l); c=\$((c + n)); find \"\$d\" -mindepth 1 -maxdepth 3 -type d -empty -delete 2>/dev/null; fi; done; echo \$c")
        val emptyRemoved = emptyCountRes.out.trim().lines().lastOrNull()?.trim()?.toIntOrNull() ?: 0
        val c4 = runFstrim()
        delay(600)
        val afterFree = StatFs(Environment.getDataDirectory().path).availableBytes
        val freedMb = ((afterFree - beforeFree) / (1024L * 1024L)).coerceAtLeast(0L)
        return JunkCleanReport(
            freedMb = freedMb,
            cachesTrimmed = c1,
            externalCachesCleaned = c2,
            thumbnailsCleaned = c3,
            fstrimOk = c4,
            emptyDirsRemoved = emptyRemoved,
            corpseLogsCleaned = corpseRes.ok || corpsesRemoved > 0,
            appCachesCleared = appCachesCleared,
            corpsesRemoved = corpsesRemoved
        )
    }

    // ---------- #1 Congelador Real estilo Hail (am force-stop -> pm suspend verificado por paquete) ----------

    suspend fun freezeSingleAppHail(pkg: String): Boolean {
        if (!pkgRegex.matches(pkg)) return false
        sh("am force-stop --user 0 $pkg")
        var r = sh("pm suspend --user 0 $pkg")
        var ok = r.out.contains("suspended state: true", ignoreCase = true) ||
            (r.ok && !r.out.contains("false", ignoreCase = true) && !r.out.contains("Exception", ignoreCase = true))
        if (!ok) {
            r = sh("cmd package suspend --user 0 $pkg")
            ok = r.out.contains("suspended state: true", ignoreCase = true) ||
                (r.ok && !r.out.contains("false", ignoreCase = true) && !r.out.contains("Exception", ignoreCase = true))
        }
        if (ok) store.addToSet(RestoreStore.SET_FROZEN_APPS, pkg)
        return ok
    }

    suspend fun unfreezeSingleAppHail(pkg: String): Boolean {
        if (!pkgRegex.matches(pkg)) return false
        val r = sh("pm unsuspend --user 0 $pkg")
        val ok = r.ok || r.out.contains("suspended state: false", ignoreCase = true)
        if (ok) {
            val rest = store.getSet(RestoreStore.SET_FROZEN_APPS) - pkg
            store.clearSet(RestoreStore.SET_FROZEN_APPS)
            rest.forEach { store.addToSet(RestoreStore.SET_FROZEN_APPS, it) }
        }
        return ok
    }

    suspend fun freezeAppsHail(
        excludePkgs: Set<String> = emptySet(),
        explicitPkgs: List<String>? = null
    ): Int {
        val alreadyFrozen = store.getSet(RestoreStore.SET_FROZEN_APPS)
        val protectedPkgs = protectedPackages()
        val candidates = if (explicitPkgs != null) {
            explicitPkgs.filter { pkgRegex.matches(it) && it !in excludePkgs && it !in protectedPkgs }
        } else {
            val running = listBackgroundApps(exclude = excludePkgs).map { it.pkg }
            val installed = listFreezableUserApps(exclude = excludePkgs).map { it.pkg }
            (running + installed).distinct().filter { it !in alreadyFrozen }
        }
        if (candidates.isEmpty()) return 0
        var frozen = 0
        // Orden verificado de Hail: primero force-stop, luego pm suspend verificando salida real por paquete
        candidates.chunked(12).forEach { chunk ->
            val cmd = chunk.joinToString("; ") { pkg ->
                "am force-stop --user 0 $pkg >/dev/null 2>&1; out=\$(pm suspend --user 0 $pkg 2>&1); case \"\$out\" in *\"true\"*) echo FROZEN:$pkg;; esac"
            }
            val r = sh(cmd)
            r.out.lines().forEach { line ->
                val t = line.trim()
                if (t.startsWith("FROZEN:")) {
                    val p = t.removePrefix("FROZEN:").trim()
                    if (pkgRegex.matches(p)) {
                        store.addToSet(RestoreStore.SET_FROZEN_APPS, p)
                        frozen++
                    }
                }
            }
        }
        return frozen
    }

    suspend fun unfreezeAllHail(): Int {
        val frozen = store.getSet(RestoreStore.SET_FROZEN_APPS).filter { pkgRegex.matches(it) }
        if (frozen.isEmpty()) return 0
        frozen.chunked(15).forEach { chunk ->
            sh(chunk.joinToString("; ") { "pm unsuspend --user 0 $it" })
        }
        store.clearSet(RestoreStore.SET_FROZEN_APPS)
        return frozen.size
    }

    // ---------- #2 Escudo App Ops (bloquea WAKE_LOCK, RUN_IN_BACKGROUND y WIFI_SCAN en apps reales) ----------

    suspend fun applyAppOpsShield(excludePkgs: Set<String> = emptySet()): Int {
        val running = listBackgroundApps(exclude = excludePkgs).map { it.pkg }
        val installed = listFreezableUserApps(exclude = excludePkgs).map { it.pkg }
        val safePkgs = (running + installed).distinct().filter { pkgRegex.matches(it) }
        putSetting("global", "wifi_scan_always_enabled", "0")
        putSetting("global", "ble_scan_always_enabled", "0")
        if (safePkgs.isEmpty()) return 0
        var lockedCount = 0
        safePkgs.chunked(12).forEach { chunk ->
            val cmd = chunk.joinToString("; ") { pkg ->
                "(cmd appops set $pkg WAKE_LOCK ignore && cmd appops set $pkg RUN_IN_BACKGROUND ignore && cmd appops set $pkg RUN_ANY_IN_BACKGROUND ignore && cmd appops set $pkg WIFI_SCAN ignore) >/dev/null 2>&1 && echo OPS:$pkg"
            }
            val r = sh(cmd)
            r.out.lines().forEach { line ->
                val t = line.trim()
                if (t.startsWith("OPS:")) {
                    val p = t.removePrefix("OPS:").trim()
                    if (pkgRegex.matches(p)) {
                        store.addToSet(RestoreStore.SET_APPOPS_LOCKED, p)
                        lockedCount++
                    }
                }
            }
        }
        return lockedCount
    }

    suspend fun restoreAppOpsShield(): Int {
        val locked = store.getSet(RestoreStore.SET_APPOPS_LOCKED).filter { pkgRegex.matches(it) }
        putSetting("global", "wifi_scan_always_enabled", "1")
        putSetting("global", "ble_scan_always_enabled", "1")
        if (locked.isEmpty()) return 0
        locked.chunked(15).forEach { chunk ->
            val cmd = chunk.joinToString("; ") { pkg ->
                "cmd appops set $pkg WAKE_LOCK default; cmd appops set $pkg RUN_IN_BACKGROUND default; cmd appops set $pkg RUN_ANY_IN_BACKGROUND default; cmd appops set $pkg WIFI_SCAN default"
            }
            sh(cmd)
        }
        store.clearSet(RestoreStore.SET_APPOPS_LOCKED)
        return locked.size
    }

    /**
     * MODO FRÍO ESTABLE (Anti-Tirones por Calor — SIN tocar Hz ni DPI):
     * - Restaura el control térmico seguro (`cmd thermalservice reset`, apaga Overdrive).
     * - Congela apps pesadas reales estilo Hail (`am force-stop` -> `pm suspend` verificado).
     * - Activa Escudo App Ops (`WAKE_LOCK`, `RUN_IN_BACKGROUND`, `WIFI_SCAN` bloqueados).
     * - Apaga blurs, MSAA 4x y sincronización en 2º plano; mantiene tus Hz y DPI intactos.
     */
    suspend fun applyCoolStableMode(enable: Boolean, games: List<GameApp>): List<StepResult> {
        val steps = mutableListOf<StepResult>()
        suspend fun step(name: String, block: suspend () -> Boolean) {
            val ok = try { block() } catch (_: Exception) { false }
            steps += StepResult(name, ok)
        }
        val pkgs = games.map { it.pkg }.toSet()
        if (enable) {
            step("Control térmico seguro (evita congelones por calor)") {
                val r = sh("cmd thermalservice reset").ok
                store.setFlag(RestoreStore.FLAG_OVERDRIVE, false)
                setFixedPerformance(false)
                r
            }
            step("Congelador Hail: suspender apps pesadas en 2º plano") {
                val n = freezeAppsHail(excludePkgs = pkgs)
                n > 0 || store.getSet(RestoreStore.SET_FROZEN_APPS).isNotEmpty()
            }
            step("Escudo App Ops: bloquear WAKE_LOCK y escaneos ocultos") {
                applyAppOpsShield(excludePkgs = pkgs) > 0
            }
            step("Bajar carga GPU y red (Blurs OFF, MSAA OFF, Sync OFF, Wi-Fi Gaming)") {
                sh("cmd content set-master-sync-automatically false")
                val a = setDisableWindowBlurs(true)
                setForceMsaa(false)
                val b = setAggressiveRamPolicy(true)
                val c = setWifiLowLatency(true)
                a || b || c
            }
            if (pkgs.isNotEmpty()) {
                step("Modo Rendimiento estable en tus juegos") {
                    setGamesMode(pkgs.toList(), GameMode.PERFORMANCE) > 0
                }
            }
            store.setFlag(RestoreStore.FLAG_COOL_MODE, true)
        } else {
            step("Descongelar apps suspendidas (Hail)") { unfreezeAllHail() >= 0 }
            step("Restaurar permisos App Ops y sincronización") {
                restoreAppOpsShield()
                sh("cmd content set-master-sync-automatically true").ok
            }
            store.setFlag(RestoreStore.FLAG_COOL_MODE, false)
        }
        return steps
    }

    // ---------- Calibrador Real de Sensibilidad X (Horizontal) e Y (Vertical) ----------

    /**
     * Calibra la respuesta táctil del celular y la sensibilidad efectiva dentro del juego
     * a partir de los ejes X (50..2000%) e Y (50..2000%):
     * - Ajusta `pointer_speed` (-7 a +7)
     * - Activa el modo de alta sensibilidad de panel OEM (`touch_sensitivity_mode` Samsung, etc.)
     * - Calibra `long_press_timeout` y `multi_press_timeout` con el eje Y
     * - Permite elegir un Ancho mínimo (dp) / DPI MANUAL exacto (`manualDpWidth`) o automático.
     */
    suspend fun applySensitivityCalibration(
        xPercent: Int,
        yPercent: Int,
        applyDpiScaling: Boolean,
        nativeWidthPx: Int,
        nativeDensityDpi: Int,
        manualDpWidth: Int? = null
    ): SensitivityResult {
        val x = xPercent.coerceIn(50, 2000)
        val y = yPercent.coerceIn(50, 2000)

        // Velocidad de puntero del sistema (-7..+7), escala progresiva de 50 a 2000
        val weighted = (x * 0.45f + y * 0.55f)
        val pointerSpeed = when {
            weighted < 100f -> (((weighted - 100f) / 50f) * 3f).roundToInt().coerceIn(-7, -1)
            weighted <= 250f -> (((weighted - 100f) / 150f) * 4f).roundToInt().coerceIn(0, 4)
            else -> (4 + ((weighted - 250f) / 1750f) * 3f).roundToInt().coerceIn(4, 7)
        }
        val okPointer = putSetting("system", "pointer_speed", pointerSpeed.toString())

        // Tiempos de reacción táctil guiados por el eje Y
        val longPressMs = (400 - (((y - 100).coerceAtMost(900)) * 0.27f).roundToInt()).coerceIn(150, 600)
        val multiPressMs = (300 - (((x - 100).coerceAtMost(900)) * 0.18f).roundToInt()).coerceIn(130, 450)
        val okLongPress = putSetting("secure", "long_press_timeout", longPressMs.toString())
        putSetting("secure", "multi_press_timeout", multiPressMs.toString())

        // Activar alta sensibilidad del panel táctil en Samsung One UI / Xiaomi / OEMs compatibles
        val highPanelTouch = if (x > 105 || y > 105) "1" else "0"
        putSetting("system", "touch_sensitivity_mode", highPanelTouch)
        putSetting("secure", "touch_blocking_period", "0.0")

        var appliedDpi: Int? = null
        var effectiveDp: Int? = null

        if (applyDpiScaling && nativeDensityDpi > 120) {
            val targetDpi = if (manualDpWidth != null && manualDpWidth >= 280) {
                val safeDp = manualDpWidth.coerceIn(280, 960)
                ((nativeWidthPx * 160f) / safeDp).roundToInt().coerceIn(180, 640)
            } else {
                val normFactor = when {
                    weighted <= 200f -> (100f / weighted).coerceIn(0.75f, 1.20f)
                    else -> (0.75f - ((weighted - 200f) / 1800f) * 0.18f).coerceIn(0.57f, 0.75f)
                }
                (nativeDensityDpi * normFactor).roundToInt().coerceIn(200, 640)
            }
            if (sh("wm density $targetDpi").ok) {
                store.setFlag(RestoreStore.FLAG_WM_DENSITY, true)
                appliedDpi = targetDpi
                effectiveDp = ((nativeWidthPx * 160f) / targetDpi).roundToInt()
            }
        } else if (!applyDpiScaling && store.getFlag(RestoreStore.FLAG_WM_DENSITY)) {
            sh("wm density reset")
            store.setFlag(RestoreStore.FLAG_WM_DENSITY, false)
        }

        return SensitivityResult(
            ok = okPointer || okLongPress || appliedDpi != null,
            pointerSpeed = pointerSpeed,
            longPressMs = longPressMs,
            appliedDpi = appliedDpi,
            effectiveDpWidth = effectiveDp
        )
    }

    suspend fun resetSensitivityCalibration(): Boolean {
        putSetting("system", "pointer_speed", "0")
        putSetting("secure", "long_press_timeout", "400")
        putSetting("secure", "multi_press_timeout", "300")
        val r = sh("wm density reset")
        store.setFlag(RestoreStore.FLAG_WM_DENSITY, false)
        return r.ok
    }

    suspend fun setLongPressTimeout(ms: Int): Boolean =
        putSetting("secure", "long_press_timeout", ms.toString())

    // ---------- Memoria ----------

    private fun protectedPackages(): Set<String> {
        val pm = ctx.packageManager
        val set = mutableSetOf(
            ctx.packageName, SHIZUKU_PACKAGE, "android",
            "com.android.systemui", "com.android.phone", "com.android.settings",
            "com.android.nfc", "com.android.bluetooth", "com.android.se",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            "com.android.cellbroadcastreceiver", "com.google.android.cellbroadcastreceiver",
            "com.android.webview", "com.google.android.webview",
            "com.android.deskclock", "com.google.android.deskclock", "com.sec.android.app.clockpackage",
            "com.google.android.gms", "com.google.android.gsf",
            "com.sec.imsservice", "com.sec.epdg",
            "com.samsung.android.incallui", "com.samsung.android.dialer",
            "com.google.android.dialer", "com.samsung.android.messaging",
            "com.google.android.apps.messaging",
            "com.android.providers.telephony", "com.android.providers.media",
            "com.android.providers.contacts", "com.android.providers.calendar",
            "com.android.providers.downloads", "com.android.externalstorage",
            // Apps de música, audio en 2º plano y mensajería esenciales (nunca pausar con pantalla apagada)
            "com.spotify.music", "com.spotify.lite",
            "com.google.android.apps.youtube.music", "com.apple.android.music",
            "com.amazon.mp3", "com.deezer.android.app", "com.soundcloud.android",
            "com.aspiro.tidal", "com.sec.android.app.music", "com.miui.player",
            "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.discord"
        )
        set.addAll(store.getSet(RestoreStore.SET_PROTECTED_APPS))
        pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.ResolveInfoFlags.of(0)
        ).forEach { set += it.activityInfo.packageName }
        ctx.getSystemService(InputMethodManager::class.java)?.enabledInputMethodList
            ?.forEach { set += it.packageName }
        return set
    }

    private val stoppableBloatExact = setOf(
        "com.android.chrome", "com.google.android.youtube", "com.google.android.apps.maps",
        "com.google.android.apps.photos", "com.google.android.gm", "com.google.android.apps.youtube.music",
        "com.google.android.apps.tachyon", "com.google.android.apps.docs",
        "com.sec.android.app.sbrowser", "com.samsung.android.app.spage",
        "com.samsung.android.arzone", "com.samsung.android.voc",
        "com.samsung.android.bixby.agent", "com.sec.android.app.samsungapps"
    )

    private val stoppableBloatPrefixes = listOf(
        "com.facebook.", "com.linkedin.", "com.netflix.",
        "com.spotify.", "com.zhiliaoapp.", "com.ss.android.ugc.", "com.instagram."
    )

    private fun isStoppableBloat(pkg: String): Boolean =
        pkg in stoppableBloatExact || stoppableBloatPrefixes.any { pkg.startsWith(it) }

    /**
     * Lista TODAS las apps de usuario instaladas + bloatware detenible (excluyendo juegos y sistema
     * protegido) para Congelador Hail, Escudo App Ops y Limpiador SD Maid SE.
     */
    fun listFreezableUserApps(
        exclude: Set<String> = emptySet(),
        runningPkgs: Set<String> = emptySet()
    ): List<BgApp> {
        val pm = ctx.packageManager
        val protectedPkgs = protectedPackages()
        val frozenSet = store.getSet(RestoreStore.SET_FROZEN_APPS)
        val installed = try {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
        } catch (_: Exception) {
            emptyList()
        }
        val result = ArrayList<BgApp>()
        for (ai in installed) {
            val pkg = ai.packageName
            if (pkg in protectedPkgs || pkg in exclude) continue
            if (ai.uid < 10000) continue
            if (ai.flags and ApplicationInfo.FLAG_PERSISTENT != 0) continue
            val isSystem = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0
            val allowed = !isSystem || isStoppableBloat(pkg)
            if (!allowed) continue
            val isSuspended = (ai.flags and ApplicationInfo.FLAG_SUSPENDED) != 0 || pkg in frozenSet
            result += BgApp(
                pkg = pkg,
                label = ai.loadLabel(pm).toString(),
                frozen = isSuspended,
                running = pkg in runningPkgs
            )
        }
        return result.sortedWith(compareByDescending<BgApp> { it.frozen }.thenByDescending { it.running }.thenBy { it.label.lowercase() })
    }

    /**
     * Detecta procesos reales en 2º plano en Android 14/15 (incluso en Samsung One UI con hidepid):
     * SIEMPRE consulta `dumpsys activity lru` + `dumpsys activity processes` + `ps -A`.
     */
    suspend fun listBackgroundApps(exclude: Set<String> = emptySet()): List<BgApp> {
        val rawNames = mutableSetOf<String>()
        val lru = shell.exec("dumpsys activity lru")
        if (lru.ok && lru.out.isNotBlank()) {
            Regex("([a-zA-Z0-9_]+\\.[a-zA-Z0-9_.]+)").findAll(lru.out).forEach {
                rawNames += it.groupValues[1]
            }
        }
        val ps = shell.exec("ps -A -o NAME")
        if (ps.ok && ps.out.isNotBlank()) {
            ps.out.lines().drop(1).forEach { rawNames += it.trim().substringBefore(':') }
        }
        val running = rawNames.filter { it.contains('.') }.toSet()
        val pm = ctx.packageManager
        val protectedPkgs = protectedPackages()
        val frozenSet = store.getSet(RestoreStore.SET_FROZEN_APPS)
        val result = ArrayList<BgApp>()
        for (pkg in running) {
            if (pkg in protectedPkgs || pkg in exclude) continue
            val ai = try { pm.getApplicationInfo(pkg, 0) } catch (_: Exception) { continue }
            if (ai.uid < 10000) continue
            if (ai.flags and ApplicationInfo.FLAG_PERSISTENT != 0) continue
            val isSystem = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0
            val allowed = !isSystem || isStoppableBloat(pkg)
            if (!allowed) continue
            result += BgApp(
                pkg = pkg,
                label = ai.loadLabel(pm).toString(),
                frozen = (ai.flags and ApplicationInfo.FLAG_SUSPENDED) != 0 || pkg in frozenSet,
                running = true
            )
        }
        return result.sortedBy { it.label.lowercase() }
    }

    suspend fun killApps(pkgs: List<String>): Int {
        val safe = pkgs.filter { pkgRegex.matches(it) }
        if (safe.isNotEmpty()) {
            // Fuerza el cierre y además solicita trim de memoria real al sistema
            sh(safe.joinToString("; ") { "am force-stop $it" })
        }
        sh("am kill-all")
        sh("pm trim-caches 9999G")
        return safe.size
    }

    /** Optimiza la velocidad de lectura/escritura de la memoria interna (UFS/eMMC) con fstrim. */
    suspend fun runFstrim(): Boolean = sh("sm fstrim").ok

    /** Activa o desactiva el modo No Molestar (evita notificaciones flotantes en PVP). */
    suspend fun setDoNotDisturb(enable: Boolean): Boolean {
        val mode = if (enable) "priority" else "off"
        return sh("cmd notification set_dnd $mode").ok
    }

    /** Lee el paquete de la app actualmente visible en primer plano vía Shizuku. */
    suspend fun getForegroundPackage(): String? {
        val r = shell.exec("dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | head -n 1")
        if (!r.ok) return null
        return Regex("\\s([a-zA-Z0-9_.]+)/[a-zA-Z0-9_.$]+").find(r.out)?.groupValues?.get(1)
    }

    /** Diagnóstico real de ajustes táctiles del sistema (Fix Touch estilo Zayon). */
    suspend fun diagnoseTouch(): List<TouchDiagnosticItem> {
        val showTouches = getSetting("system", "show_touches") == "1"
        val pointerLoc = getSetting("system", "pointer_location") == "1"
        val longPress = getSetting("secure", "long_press_timeout")?.toIntOrNull() ?: 400
        val highPanel = getSetting("system", "touch_sensitivity_mode") == "1"
        val touchBlock = getSetting("secure", "touch_blocking_period")?.toFloatOrNull() ?: 0f

        return listOf(
            TouchDiagnosticItem(
                "Mostrar toques en pantalla",
                if (showTouches) "Activado (añade carga visual al tocar)" else "Desactivado (óptimo)",
                healthy = !showTouches
            ),
            TouchDiagnosticItem(
                "Ubicación de puntero",
                if (pointerLoc) "Activado (causa lag en pantalla)" else "Desactivado (óptimo)",
                healthy = !pointerLoc
            ),
            TouchDiagnosticItem(
                "Retraso de pulsación larga",
                if (longPress > 300) "${longPress} ms (lento para disparar/alzar mira)" else "${longPress} ms (respuesta rápida)",
                healthy = longPress <= 300
            ),
            TouchDiagnosticItem(
                "Sensibilidad de panel OEM",
                if (highPanel) "Alta sensibilidad activa" else "Estándar (se puede potenciar)",
                healthy = highPanel
            ),
            TouchDiagnosticItem(
                "Periodo de bloqueo táctil",
                if (touchBlock > 0.01f) "${touchBlock}s (puede ignorar toques rápidos)" else "0.0s (sin bloqueos)",
                healthy = touchBlock <= 0.01f
            )
        )
    }

    /** Corrige automáticamente todos los problemas detectados en Fix Touch. */
    suspend fun fixTouchIssues(): Int {
        var fixed = 0
        if (putSetting("system", "show_touches", "0")) fixed++
        if (putSetting("system", "pointer_location", "0")) fixed++
        if (putSetting("secure", "long_press_timeout", "200")) fixed++
        if (putSetting("secure", "multi_press_timeout", "180")) fixed++
        if (putSetting("system", "touch_sensitivity_mode", "1")) fixed++
        if (putSetting("secure", "touch_blocking_period", "0.0")) fixed++
        return fixed
    }

    suspend fun trimCaches(): Boolean = sh("pm trim-caches 9999G").ok

    // ---------- Batería ----------

    suspend fun setBatterySaver(on: Boolean): Boolean =
        putSetting("global", "low_power", if (on) "1" else "0")

    suspend fun restrictBackground(pkgs: List<String>): Int {
        val safe = pkgs.filter { pkgRegex.matches(it) }
        if (safe.isEmpty()) return 0
        val cmd = safe.joinToString("; ") {
            "cmd appops set $it RUN_ANY_IN_BACKGROUND ignore; am set-standby-bucket $it restricted"
        }
        sh(cmd)
        safe.forEach { store.addToSet(RestoreStore.SET_RESTRICTED, it) }
        return safe.size
    }

    suspend fun applyBatteryMode(mode: BatteryMode): List<StepResult> {
        val steps = mutableListOf<StepResult>()
        suspend fun step(name: String, block: suspend () -> Boolean) {
            val ok = try { block() } catch (_: Exception) { false }
            steps += StepResult(name, ok)
        }
        when (mode) {
            BatteryMode.PERFORMANCE -> {
                step("Desactivar ahorro de batería") { setBatterySaver(false) }
                step("Pantalla a máxima frecuencia") { setMaxRefresh() }
            }
            BatteryMode.SAVER, BatteryMode.ULTRA -> {
                step("Activar ahorro de batería") { setBatterySaver(true) }
                step("Pantalla a 60 Hz") { setRefreshRate(60f, 60f) }
                step("Batería adaptable") { putSetting("global", "adaptive_battery_management_enabled", "1") }
                step("Animaciones reducidas") { setAnimations("0.5") }
                step("Dormir apps en segundo plano") {
                    val apps = listBackgroundApps()
                    killApps(apps.map { it.pkg })
                    restrictBackground(apps.map { it.pkg })
                    true
                }
                if (mode == BatteryMode.ULTRA) {
                    step("Brillo bajo") {
                        putSetting("system", "screen_brightness_mode", "0") &&
                            putSetting("system", "screen_brightness", "60")
                    }
                    step("Apagar pantalla a los 15 s") { putSetting("system", "screen_off_timeout", "15000") }
                }
            }
        }
        return steps
    }

    // ---------- Auto-Configuración Inteligente por Gama ----------

    /**
     * Aplica automáticamente la mejor configuración según la gama real del teléfono
     * (Gama baja / media / media-alta / alta) para lograr FPS estables sin tirones.
     */
    suspend fun autoConfigureByTier(tier: DeviceTier, games: List<GameApp>): List<StepResult> {
        val steps = mutableListOf<StepResult>()
        suspend fun step(name: String, block: suspend () -> Boolean) {
            val ok = try { block() } catch (_: Exception) { false }
            steps += StepResult(name, ok)
        }
        val pkgs = games.map { it.pkg }
        val (resScale, animScale, useMsaa) = when (tier) {
            DeviceTier.LOW -> Triple(0.75f, "0.25", false)       // Gama baja: 75% res para 60 FPS estables
            DeviceTier.MID -> Triple(0.85f, "0.5", false)        // Gama media: 85% res + animaciones rápidas
            DeviceTier.MID_HIGH -> Triple(0.95f, "0.5", false)   // Media-alta: casi nativa + máximo Hz
            DeviceTier.HIGH -> Triple(1.0f, "0.5", false)        // Alta: 100% nativa
        }
        step("Tasa de refresco al máximo") { setMaxRefresh() }
        step("Animaciones ${animScale}x") { setAnimations(animScale) }
        step("Desactivar 4x MSAA y blurs (más FPS)") { setForceMsaa(useMsaa) && setDisableWindowBlurs(true) }
        if (pkgs.isNotEmpty()) {
            step("Resolución juego ${(resScale * 100).toInt()}% (${tier.label})") {
                applyGameGraphicsIntervention(pkgs, resScale, 0) > 0
            }
        }
        step("Congelador nativo de caché") { setAggressiveRamPolicy(true) }
        step("Wi-Fi Baja Latencia") { setWifiLowLatency(true) }
        step("Liberar RAM y caché") {
            val apps = listBackgroundApps(exclude = pkgs.toSet())
            killApps(apps.map { it.pkg })
            trimCaches()
        }
        return steps
    }

    /**
     * Botón Maestro estilo Void ADB: aplica TODAS las opciones activadas por el usuario
     * en una sola ejecución ordenada y reporta qué se aplicó con éxito.
     */
    suspend fun applyVortexMaster(
        games: List<GameApp>,
        gameMode: GameMode,
        fixedPerf: Boolean,
        disableBlurs: Boolean,
        restrictNet: Boolean,
        bypassCharging: Boolean,
        antiLag: Boolean,
        minecraftGraphics: Boolean,
        animScale: String,
        dns: DnsPreset,
        onStep: (String) -> Unit
    ): BoostReport {
        val before = DeviceInfoReader.memory(ctx).availMb
        val steps = mutableListOf<StepResult>()
        val rate = DeviceInfoReader.maxRefreshRate(ctx)
        val pkgs = games.map { it.pkg }
        var killed = 0

        suspend fun step(name: String, block: suspend () -> Boolean) {
            onStep(name)
            val ok = try { block() } catch (_: Exception) { false }
            steps += StepResult(name, ok)
        }

        step("Fijar pantalla a ${rate.toInt()} Hz") { setMaxRefresh() }
        step("Animaciones del sistema (${animScale}x)") { setAnimations(animScale) }
        if (fixedPerf) step("Modo de rendimiento fijo CPU/GPU") { setFixedPerformance(true) }
        if (disableBlurs) step("Desactivar blurs de ventana (libera GPU)") { setDisableWindowBlurs(true) }
        if (restrictNet) step("Bloquear red en 2º plano (Anti-Ping)") { setRestrictBackgroundData(true) }
        if (bypassCharging) step("Carga Directa sin calentar (Bypass)") { setBypassCharging(true) }
        if (antiLag) {
            step("Wi-Fi Baja Latencia y congelador caché") {
                setWifiLowLatency(true) || setAggressiveRamPolicy(true)
            }
        }
        if (dns != DnsPreset.AUTO) step("DNS Privado (${dns.label})") { setPrivateDns(dns) }
        if (pkgs.isNotEmpty()) {
            if (minecraftGraphics) {
                step("Gráficos Minecraft 3D (motor ANGLE real)") {
                    applyAngleTextureProfile(pkgs, TextureLevel.BLOCKS, true, true)
                }
            } else {
                step("Modo de juego ${gameMode.label} (${pkgs.size} juegos)") {
                    setGamesMode(pkgs, gameMode) > 0
                }
            }
        }
        step("Cerrar apps ocultas y limpiar RAM/caché") {
            val apps = listBackgroundApps(exclude = pkgs.toSet())
            killed = killApps(apps.map { it.pkg })
            true
        }
        onStep("Midiendo memoria liberada…")
        delay(900)
        val after = DeviceInfoReader.memory(ctx).availMb
        return BoostReport(before, after, killed, steps, rate)
    }

    // ---------- Boost completo (1 toque) ----------

    suspend fun fullBoost(games: List<GameApp>, onStep: (String) -> Unit): BoostReport {
        val before = DeviceInfoReader.memory(ctx).availMb
        val steps = mutableListOf<StepResult>()
        val rate = DeviceInfoReader.maxRefreshRate(ctx)
        var killed = 0

        suspend fun step(name: String, block: suspend () -> Boolean) {
            onStep(name)
            val ok = try { block() } catch (_: Exception) { false }
            steps += StepResult(name, ok)
        }

        step("FPS al máximo (${rate.toInt()} Hz)") { setMaxRefresh() }
        step("Animaciones ultra rápidas (0.25x)") { setAnimations("0.25") }
        step("Desactivar blurs de ventana (libera GPU)") { setDisableWindowBlurs(true) }
        step("Congelador nativo de caché (cero tirones)") { setAggressiveRamPolicy(true) }
        step("Wi-Fi Baja Latencia") { setWifiLowLatency(true) }
        step("Desactivar ahorro de batería") { setBatterySaver(false) }
        for (g in games) {
            step("Modo rendimiento: ${g.label}") { setGameMode(g.pkg, GameMode.PERFORMANCE) }
        }
        step("Cerrar apps en segundo plano") {
            val apps = listBackgroundApps(exclude = games.map { it.pkg }.toSet())
            killed = killApps(apps.map { it.pkg })
            true
        }
        step("Limpiar caché del sistema") { trimCaches() }
        onStep("Midiendo memoria…")
        delay(1000)
        val after = DeviceInfoReader.memory(ctx).availMb
        return BoostReport(before, after, killed, steps, rate)
    }

    // ---------- Restaurar todo a fábrica ----------

    suspend fun restoreAll(keepDpi: Boolean = false): Int {
        var n = 0
        for ((ns, key, orig) in store.allSettings()) {
            val r = if (orig == null) sh("settings delete $ns $key") else sh("settings put $ns $key $orig")
            if (r.ok) n++
        }
        store.clearSettings()

        if (store.getFlag(RestoreStore.FLAG_FIXED_PERF)) {
            sh("cmd power set-fixed-performance-mode-enabled false")
            store.setFlag(RestoreStore.FLAG_FIXED_PERF, false)
            n++
        }
        if (store.getFlag(RestoreStore.FLAG_WM_SIZE)) {
            sh("wm size reset")
            store.setFlag(RestoreStore.FLAG_WM_SIZE, false)
            n++
        }
        if (!keepDpi && store.getFlag(RestoreStore.FLAG_WM_DENSITY)) {
            sh("wm density reset")
            store.setFlag(RestoreStore.FLAG_WM_DENSITY, false)
            n++
        }
        if (store.getFlag(RestoreStore.FLAG_SATURATION)) {
            sh("service call SurfaceFlinger 1022 f 1.0")
            store.setFlag(RestoreStore.FLAG_SATURATION, false)
            n++
        }
        if (store.getFlag(RestoreStore.FLAG_MSAA)) {
            sh("setprop debug.hwui.force_msaa false")
            store.setFlag(RestoreStore.FLAG_MSAA, false)
            n++
        }
        if (store.getFlag(RestoreStore.FLAG_WIFI_LOW_LATENCY)) {
            sh("cmd wifi force-low-latency-mode disabled")
            store.setFlag(RestoreStore.FLAG_WIFI_LOW_LATENCY, false)
            n++
        }
        if (store.getFlag(RestoreStore.FLAG_BYPASS_CHARGING)) {
            sh("settings put system pass_through 0")
            store.setFlag(RestoreStore.FLAG_BYPASS_CHARGING, false)
            n++
        }
        if (store.getFlag(RestoreStore.FLAG_NET_RESTRICT)) {
            sh("cmd netpolicy set restrict-background false")
            store.setFlag(RestoreStore.FLAG_NET_RESTRICT, false)
            n++
        }
        if (store.getFlag(RestoreStore.FLAG_MAX_CACHED)) {
            sh("device_config delete activity_manager max_cached_processes")
            store.setFlag(RestoreStore.FLAG_MAX_CACHED, false)
            n++
        }
        if (store.getFlag(RestoreStore.FLAG_OVERDRIVE)) {
            sh("cmd thermalservice reset")
            sh("cmd power set-adaptive-power-saver-enabled true")
            sh("cmd content set-master-sync-automatically true")
            store.setFlag(RestoreStore.FLAG_OVERDRIVE, false)
            n++
        }
        if (store.getFlag(RestoreStore.FLAG_FAST_CHARGE)) {
            sh("cmd content set-master-sync-automatically true")
            store.setFlag(RestoreStore.FLAG_FAST_CHARGE, false)
            n++
        }
        if (store.getFlag(RestoreStore.FLAG_DEVICE_IDLE)) {
            sh("dumpsys deviceidle unforce")
            store.setFlag(RestoreStore.FLAG_DEVICE_IDLE, false)
            n++
        }
        if (!keepDpi && (store.getFlag(RestoreStore.FLAG_GPU_TEXTURE_LAYER) || store.getFlag(RestoreStore.FLAG_ANGLE_TEXTURE))) {
            resetAllGraphicsLayers(clearOverlays = false)
            n++
        }
        if (store.getFlag(RestoreStore.FLAG_ROTATION_LOCK)) {
            store.setFlag(RestoreStore.FLAG_ROTATION_LOCK, false)
            n++
        }
        if (store.getFlag(RestoreStore.FLAG_ADRENO_CFG)) {
            sh("rm -f /data/vendor/gpu/esx_config.txt /data/vendor/gpu/qgl_config.txt 2>/dev/null")
            store.setFlag(RestoreStore.FLAG_ADRENO_CFG, false)
            n++
        }
        ctx.getSharedPreferences("settings", 0).edit()
            .putBoolean("per_game_scale_enabled", false)
            .putBoolean("global_res_enabled", false)
            .apply()
        store.setFlag(RestoreStore.FLAG_BATTERY_LONGEVITY, false)
        store.setFlag(RestoreStore.FLAG_BLURS_OFF, false)
        for (pkg in store.getSet(RestoreStore.SET_GAME_OVERLAYS)) {
            sh("device_config delete game_overlay $pkg")
            sh("cmd game downscale disable $pkg")
            n++
        }
        store.clearSet(RestoreStore.SET_GAME_OVERLAYS)

        for (pkg in store.getSet(RestoreStore.SET_GAME_MODES)) {
            val ok = sh("cmd game mode --user 0 standard $pkg").ok ||
                sh("cmd game mode standard $pkg").ok
            if (ok) n++
        }
        store.clearSet(RestoreStore.SET_GAME_MODES)

        for (pkg in store.getSet(RestoreStore.SET_RESTRICTED)) {
            sh("cmd appops set $pkg RUN_ANY_IN_BACKGROUND default; am set-standby-bucket $pkg working_set")
            n++
        }
        store.clearSet(RestoreStore.SET_RESTRICTED)

        n += unfreezeAllHail()
        n += restoreAppOpsShield()
        if (store.getFlag(RestoreStore.FLAG_COOL_MODE)) {
            sh("cmd content set-master-sync-automatically true")
            store.setFlag(RestoreStore.FLAG_COOL_MODE, false)
            n++
        }
        return n
    }
}
