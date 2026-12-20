package com.rendimax.app.core

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.view.inputmethod.InputMethodManager
import com.rendimax.app.shizuku.Shell
import com.rendimax.app.shizuku.ShellResult
import com.rendimax.app.shizuku.SHIZUKU_PACKAGE
import kotlinx.coroutines.delay
import java.util.Locale

enum class GameMode(val cmd: String) {
    STANDARD("standard"),
    PERFORMANCE("performance"),
    BATTERY("battery")
}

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
 * Todas las optimizaciones. Se ejecutan como comandos de shell mediante Shizuku
 * (equivalente a usar "adb shell" desde el propio teléfono, sin root).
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
        val shortCmd = cmd.replace('\n', ' ').take(90)
        logger(if (r.ok) "✓ $shortCmd" else "✗ $shortCmd → ${r.out.trim().take(90)}")
        return r
    }

    // ---------- Ajustes del sistema (con restauración) ----------

    private suspend fun getSetting(ns: String, key: String): String? {
        val v = shell.exec("settings get $ns $key").out.trim()
        return if (v.isEmpty() || v == "null") null else v
    }

    private suspend fun putSetting(ns: String, key: String, value: String): Boolean {
        store.saveSetting(ns, key, getSetting(ns, key))
        return sh("settings put $ns $key $value").ok
    }

    // ---------- FPS / pantalla ----------

    suspend fun setRefreshRate(min: Float, peak: Float): Boolean {
        val a = putSetting("system", "min_refresh_rate", String.format(Locale.US, "%.1f", min))
        val b = putSetting("system", "peak_refresh_rate", String.format(Locale.US, "%.1f", peak))
        return a && b
    }

    suspend fun setMaxRefresh(): Boolean {
        val max = DeviceInfoReader.maxRefreshRate(ctx)
        return setRefreshRate(max, max)
    }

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

    // ---------- Juegos ----------

    suspend fun setGameMode(pkg: String, mode: GameMode): Boolean {
        if (!pkgRegex.matches(pkg)) return false
        var r = sh("cmd game mode ${mode.cmd} --user 0 $pkg")
        if (!r.ok) {
            r = sh("cmd game set --mode ${mode.cmd} --user 0 $pkg")
        }
        if (r.ok && mode != GameMode.STANDARD) store.addToSet(RestoreStore.SET_GAME_MODES, pkg)
        return r.ok
    }

    /** Compila el juego para que abra y corra más fluido (puede tardar). */
    suspend fun optimizeGameCode(pkg: String): Boolean {
        if (!pkgRegex.matches(pkg)) return false
        return sh("cmd package compile -m speed-profile -f $pkg").ok
    }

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

    /** Apps de usuario que tienen procesos activos ahora mismo. */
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

    // ---------- Táctil ----------

    suspend fun setLongPressTimeout(ms: Int): Boolean =
        putSetting("secure", "long_press_timeout", ms.toString())

    // ---------- Boost completo ----------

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
        step("Animaciones rápidas") { setAnimations("0.5") }
        step("Rendimiento sostenido de CPU/GPU") { setFixedPerformance(true) }
        step("Desactivar ahorro de batería") { setBatterySaver(false) }
        for (g in games) {
            step("Modo rendimiento: ${g.label}") { setGameMode(g.pkg, GameMode.PERFORMANCE) }
        }
        step("Cerrar apps en segundo plano") {
            val apps = listBackgroundApps(exclude = games.map { it.pkg }.toSet())
            killed = killApps(apps.map { it.pkg })
            true
        }
        step("Limpiar caché") { trimCaches() }
        onStep("Midiendo memoria…")
        delay(1200)
        val after = DeviceInfoReader.memory(ctx).availMb
        return BoostReport(before, after, killed, steps, rate)
    }

    // ---------- Restaurar ----------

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
