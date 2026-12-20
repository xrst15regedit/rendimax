package com.rendimax.app.core

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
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
    GAME("Game Driver", "Driver optimizado para juegos (Adreno/Mali)"),
    SYSTEM("Sistema / Prerelease", "Driver gráfico interno del sistema")
}

data class SensitivityResult(
    val ok: Boolean,
    val pointerSpeed: Int,
    val longPressMs: Int,
    val appliedDpi: Int?,
    val effectiveDpWidth: Int?
)

data class BgApp(val pkg: String, val label: String, val selected: Boolean = true)

data class StepResult(val name: String, val ok: Boolean)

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
        return a && b
    }

    suspend fun setMaxRefresh(): Boolean {
        val max = DeviceInfoReader.maxRefreshRate(ctx)
        return setRefreshRate(max, max)
    }

    // ---------- Gráficos: Resolución del juego, FPS, Saturación, Modo Color, 4x MSAA, Driver ----------

    /**
     * Configura la resolución interna de renderizado (`downscaleFactor` de 0.60 a 1.0)
     * y el límite de FPS en los juegos seleccionados usando Android 14+ Game Overlay Interventions.
     * Solo afecta al juego al abrirlo, sin deformar el resto del celular.
     */
    suspend fun applyGameGraphicsIntervention(
        pkgs: List<String>,
        resolutionScale: Float,
        fpsCap: Int // 0 = Máximo sin límite
    ): Int {
        val safePkgs = pkgs.filter { pkgRegex.matches(it) }
        if (safePkgs.isEmpty()) return 0
        val clampedScale = resolutionScale.coerceIn(0.55f, 1.0f)
        val downscaleToken = if (clampedScale >= 0.99f) "disable"
        else String.format(Locale.US, "%.2f", clampedScale)

        val perfTokens = buildList {
            add("mode=2")
            add("downscaleFactor=$downscaleToken")
            if (fpsCap > 0) add("fps=$fpsCap")
        }.joinToString(",")

        val batteryTokens = "mode=3,downscaleFactor=0.75,fps=60"
        val overlaySpec = "$perfTokens:$batteryTokens"

        var applied = 0
        for (pkg in safePkgs) {
            val r1 = sh("device_config put game_overlay $pkg $overlaySpec")
            // En algunos dispositivos Android 14+ también existe `cmd game downscale`
            if (clampedScale < 0.99f) {
                sh("cmd game downscale ${String.format(Locale.US, "%.2f", clampedScale)} $pkg")
            } else {
                sh("cmd game downscale disable $pkg")
            }
            setGameMode(pkg, GameMode.PERFORMANCE)
            if (r1.ok) {
                store.addToSet(RestoreStore.SET_GAME_OVERLAYS, pkg)
                applied++
            }
        }
        return applied
    }

    /**
     * Escala la resolución global de pantalla (`wm size`) manteniendo proporción de DPI (`wm density`)
     * para que la GPU trabaje con menos píxeles sin desconfigurar el tamaño de los íconos.
     */
    suspend fun applyGlobalScreenResolution(
        scale: Float,
        nativeW: Int,
        nativeH: Int,
        nativeDpi: Int
    ): Boolean {
        if (scale >= 0.99f) {
            val a = sh("wm size reset").ok
            val b = sh("wm density reset").ok
            store.setFlag(RestoreStore.FLAG_WM_SIZE, false)
            return a && b
        }
        val s = scale.coerceIn(0.70f, 1.0f)
        // Alinear a múltiplos pares de 4 píxeles para el codificador de hardware
        val w = ((nativeW * s).roundToInt() / 4) * 4
        val h = ((nativeH * s).roundToInt() / 4) * 4
        val dpi = (nativeDpi * s).roundToInt().coerceAtLeast(200)
        val okSize = sh("wm size ${w}x${h}").ok
        val okDpi = sh("wm density $dpi").ok
        if (okSize) store.setFlag(RestoreStore.FLAG_WM_SIZE, true)
        if (okDpi) store.setFlag(RestoreStore.FLAG_WM_DENSITY, true)
        return okSize
    }

    /**
     * Modifica la saturación de color del compositor SurfaceFlinger (1.0 = normal, 1.5 - 2.0 = colores vivos).
     * Algunos fabricantes bloquean la transacción 1022 por SELinux; en ese caso devuelve false sin romper nada.
     */
    suspend fun setColorSaturation(saturation: Float): Boolean {
        val v = saturation.coerceIn(0.8f, 2.0f)
        val r = sh(String.format(Locale.US, "service call SurfaceFlinger 1022 f %.2f", v))
        val accepted = r.ok && !r.out.contains("Exception", ignoreCase = true) &&
            !r.out.contains("Permission denied", ignoreCase = true)
        if (accepted) {
            store.setFlag(RestoreStore.FLAG_SATURATION, v != 1.0f)
        }
        return accepted
    }

    /**
     * Cambia el modo de color de pantalla (Vívido / Mejorado / Natural) en equipos compatibles
     * (Samsung One UI `screen_mode_setting` y AOSP/Xiaomi/Motorola `display_color_mode`).
     */
    suspend fun setColorMode(option: ColorModeOption, isSamsung: Boolean): Boolean {
        return if (isSamsung) {
            putSetting("system", "screen_mode_setting", option.samsungVal)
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
        val safe = pkgs.filter { pkgRegex.matches(it) }
        val csv = safe.joinToString(",")
        return when (mode) {
            GraphicsDriverMode.DEFAULT -> {
                val a = putSetting("global", "updatable_driver_all_apps", "0")
                putSetting("global", "updatable_driver_production_opt_in_apps", "\"\"")
                putSetting("global", "updatable_driver_prerelease_opt_in_apps", "\"\"")
                putSetting("global", "updatable_driver_production_opt_out_apps", "\"\"")
                a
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
        var r = sh("cmd game mode ${mode.cmd} --user 0 $pkg")
        if (!r.ok) {
            r = sh("cmd game set --mode ${mode.cmd} --user 0 $pkg")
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

    /** Compila el juego a código nativo rápido (`speed` / `speed-profile`) para eliminar tirones al cargar. */
    suspend fun optimizeGameCode(pkg: String): Boolean {
        if (!pkgRegex.matches(pkg)) return false
        val r = sh("cmd package compile -m speed-profile -f $pkg")
        return if (r.ok) true else sh("cmd package compile -m verify -f $pkg").ok
    }

    /** Activa o desactiva el modo Wi-Fi de baja latencia para reducir el ping en partidas online. */
    suspend fun setWifiLowLatency(enabled: Boolean): Boolean {
        val arg = if (enabled) "enabled" else "disabled"
        val r = sh("cmd wifi force-low-latency-mode $arg")
        if (r.ok) store.setFlag(RestoreStore.FLAG_WIFI_LOW_LATENCY, enabled)
        return r.ok
    }

    /**
     * Tweaks profundos del sistema ("Regedit Anti-Lag"):
     * desactiva logs internos que consumen CPU, activa Wi-Fi baja latencia, prioriza renderizado GPU
     * y limpia procesos zombis.
     */
    suspend fun applyAntiLagTweaks(enable: Boolean): List<StepResult> {
        val steps = mutableListOf<StepResult>()
        suspend fun step(name: String, block: suspend () -> Boolean) {
            val ok = try { block() } catch (_: Exception) { false }
            steps += StepResult(name, ok)
        }
        if (enable) {
            step("Wi-Fi Baja Latencia (menos ping)") { setWifiLowLatency(true) }
            step("Desactivar telemetría de inicio de actividades") {
                putSetting("global", "activity_starts_logging_enabled", "0")
            }
            step("Desactivar estadísticas de Looper en CPU") {
                sh("cmd looper_stats disable").ok
            }
            step("Aceleración de renderizado GPU / HWUI") {
                putSetting("global", "gpu_debug_layers", "\"\"")
                sh("setprop debug.hwui.use_buffer_age false").ok
            }
            step("Purgar procesos en caché y liberar buffers") {
                sh("am kill-all").ok && trimCaches()
            }
        } else {
            step("Restaurar Wi-Fi estándar") { setWifiLowLatency(false) }
            step("Reactivar estadísticas estándar") { sh("cmd looper_stats enable").ok }
        }
        return steps
    }

    // ---------- Calibrador Real de Sensibilidad X (Horizontal) e Y (Vertical) ----------

    /**
     * Calibra la respuesta táctil del celular y la sensibilidad efectiva dentro del juego
     * a partir de los ejes X (50..200%) e Y (50..200%):
     * - Ajusta `pointer_speed` (-7 a +7)
     * - Activa el modo de alta sensibilidad de panel OEM (`touch_sensitivity_mode` Samsung, etc.)
     * - Calibra `long_press_timeout` y `multi_press_timeout` con el eje Y (levantamiento rápido de mira)
     * - Opcionalmente aplica escalado seguro de DPI (`wm density`) para cambiar de verdad el giro X/Y en el juego.
     */
    suspend fun applySensitivityCalibration(
        xPercent: Int,
        yPercent: Int,
        applyDpiScaling: Boolean,
        nativeWidthPx: Int,
        nativeDensityDpi: Int
    ): SensitivityResult {
        val x = xPercent.coerceIn(50, 200)
        val y = yPercent.coerceIn(50, 200)

        // Velocidad de puntero del sistema (-7..+7), ponderando X (giro) e Y (alzada de mira)
        val weighted = (x * 0.45f + y * 0.55f)
        val pointerSpeed = (((weighted - 100f) / 100f) * 7f).roundToInt().coerceIn(-7, 7)
        val okPointer = putSetting("system", "pointer_speed", pointerSpeed.toString())

        // Tiempos de reacción táctil guiados por el eje Y (a mayor Y, respuesta más instantánea al disparar y subir mira)
        val longPressMs = (400 - ((y - 100) * 2.1f).roundToInt()).coerceIn(160, 600)
        val multiPressMs = (300 - ((x - 100) * 1.2f).roundToInt()).coerceIn(140, 450)
        val okLongPress = putSetting("secure", "long_press_timeout", longPressMs.toString())
        putSetting("secure", "multi_press_timeout", multiPressMs.toString())

        // Activar alta sensibilidad del panel táctil en Samsung One UI / Xiaomi / OEMs compatibles
        val highPanelTouch = if (x > 105 || y > 105) "1" else "0"
        putSetting("system", "touch_sensitivity_mode", highPanelTouch) // Samsung One UI
        putSetting("secure", "touch_blocking_period", "0.0")

        var appliedDpi: Int? = null
        var effectiveDp: Int? = null

        if (applyDpiScaling && nativeDensityDpi > 120) {
            // A mayor sensibilidad X/Y -> menor densityDpi -> mayor "Ancho mínimo (dp)" -> giro más rápido en el juego.
            // Rango seguro: entre 0.78x y 1.20x del DPI nativo para no deformar jamás la pantalla de bloqueo.
            val factor = (100f / weighted).coerceIn(0.78f, 1.20f)
            val targetDpi = (nativeDensityDpi * factor).roundToInt().coerceIn(240, 640)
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
        val set = mutableSetOf(ctx.packageName, SHIZUKU_PACKAGE, "com.android.systemui")
        pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.ResolveInfoFlags.of(0)
        ).forEach { set += it.activityInfo.packageName }
        ctx.getSystemService(InputMethodManager::class.java)?.enabledInputMethodList
            ?.forEach { set += it.packageName }
        return set
    }

    private val updatableUserFacing = setOf(
        "com.android.chrome", "com.google.android.youtube", "com.google.android.apps.maps",
        "com.google.android.apps.photos", "com.google.android.gm", "com.google.android.apps.youtube.music"
    )

    suspend fun listBackgroundApps(exclude: Set<String> = emptySet()): List<BgApp> {
        var r = sh("ps -A -o NAME")
        val names: List<String> = if (r.ok) r.out.lines().drop(1)
        else {
            r = sh("ps -A")
            r.out.lines().map { it.trim().substringAfterLast(' ') }
        }
        val running = names.map { it.trim().substringBefore(':') }.filter { it.contains('.') }.toSet()
        val pm = ctx.packageManager
        val protectedPkgs = protectedPackages()
        val result = ArrayList<BgApp>()
        for (pkg in running) {
            if (pkg in protectedPkgs || pkg in exclude) continue
            val ai = try { pm.getApplicationInfo(pkg, 0) } catch (_: Exception) { continue }
            val isSystem = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0
            if (isSystem && pkg !in updatableUserFacing) continue
            if (pm.getLaunchIntentForPackage(pkg) == null) continue
            result += BgApp(pkg, ai.loadLabel(pm).toString())
        }
        return result.sortedBy { it.label.lowercase() }
    }

    suspend fun killApps(pkgs: List<String>): Int {
        val safe = pkgs.filter { pkgRegex.matches(it) }
        if (safe.isEmpty()) return 0
        sh(safe.joinToString("; ") { "am force-stop $it" })
        sh("am kill-all")
        return safe.size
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
        step("Animaciones rápidas (0.5x)") { setAnimations("0.5") }
        step("Modo rendimiento fijo CPU/GPU") { setFixedPerformance(true) }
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

    suspend fun restoreAll(): Int {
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
        if (store.getFlag(RestoreStore.FLAG_WM_DENSITY)) {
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
        for (pkg in store.getSet(RestoreStore.SET_GAME_OVERLAYS)) {
            sh("device_config delete game_overlay $pkg")
            sh("cmd game downscale disable $pkg")
            n++
        }
        store.clearSet(RestoreStore.SET_GAME_OVERLAYS)

        for (pkg in store.getSet(RestoreStore.SET_GAME_MODES)) {
            val ok = sh("cmd game mode standard --user 0 $pkg").ok ||
                sh("cmd game set --mode standard --user 0 $pkg").ok
            if (ok) n++
        }
        store.clearSet(RestoreStore.SET_GAME_MODES)

        for (pkg in store.getSet(RestoreStore.SET_RESTRICTED)) {
            sh("cmd appops set $pkg RUN_ANY_IN_BACKGROUND default; am set-standby-bucket $pkg working_set")
            n++
        }
        store.clearSet(RestoreStore.SET_RESTRICTED)
        return n
    }
}
