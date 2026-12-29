package com.rendimax.app

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rendimax.app.core.AnimationPreset
import com.rendimax.app.core.BatteryMode
import com.rendimax.app.core.BgApp
import com.rendimax.app.core.BoostReport
import com.rendimax.app.core.ColorModeOption
import com.rendimax.app.core.CpuSnapshot
import com.rendimax.app.core.DeviceInfoReader
import com.rendimax.app.core.DeviceProfile
import com.rendimax.app.core.DnsPreset
import com.rendimax.app.core.GameApp
import com.rendimax.app.core.GameDetector
import com.rendimax.app.core.GameMode
import com.rendimax.app.core.GraphicsDriverMode
import com.rendimax.app.core.MemSnapshot
import com.rendimax.app.core.Optimizer
import com.rendimax.app.core.QuickPowerProfile
import com.rendimax.app.core.RestoreStore
import com.rendimax.app.core.SensitivityResult
import com.rendimax.app.core.StorageSnapshot
import com.rendimax.app.core.SystemTurboEngine
import com.rendimax.app.core.TextureLevel
import com.rendimax.app.core.TexturePreset
import com.rendimax.app.core.TouchDiagnosticItem
import com.rendimax.app.overlay.GameWatcherService
import com.rendimax.app.overlay.HudOverlayService
import com.rendimax.app.shizuku.ShizukuManager
import com.rendimax.app.shizuku.ShizukuStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BatterySnapshot(
    val level: Int = 0,
    val tempC: Float = 0f,
    val charging: Boolean = false,
    val thermal: String = "Normal",
    val currentMa: Int = 0,
    val voltageV: Float = 0f,
    val watts: Float = 0f
)

data class UiState(
    val device: DeviceProfile? = null,
    val shizuku: ShizukuStatus = ShizukuStatus.NOT_RUNNING,
    val shizukuUid: Int = -1,
    val mem: MemSnapshot = MemSnapshot(),
    val cpu: CpuSnapshot = CpuSnapshot(),
    val cpuHistory: List<Float> = listOf(0.25f, 0.30f, 0.28f),
    val ramHistory: List<Float> = listOf(0.55f, 0.56f, 0.55f),
    val storage: StorageSnapshot = StorageSnapshot(),
    val battery: BatterySnapshot = BatterySnapshot(),
    val hudRunning: Boolean = false,
    val autoBoostRunning: Boolean = false,
    val touchDiagnostics: List<TouchDiagnosticItem> = emptyList(),
    // Juegos
    val games: List<GameApp> = emptyList(),
    val selectedGames: Set<String> = emptySet(),
    // Rendimiento
    val vortexActive: Boolean = false,
    val overdriveEnabled: Boolean = false,
    val fastChargeEnabled: Boolean = false,
    val batteryLongevityEnabled: Boolean = false,
    val snowEnabled: Boolean = true,
    val minecraftGraphics: Boolean = false,
    val quickProfile: QuickPowerProfile = QuickPowerProfile.BALANCE,
    val bypassCharging: Boolean = false,
    val activeGameMode: GameMode = GameMode.PERFORMANCE,
    val fixedPerfEnabled: Boolean = false,
    val animPreset: AnimationPreset = AnimationPreset.FAST,
    val antiLagEnabled: Boolean = false,
    val blursDisabled: Boolean = false,
    val netRestrictEnabled: Boolean = false,
    val dnsPreset: DnsPreset = DnsPreset.AUTO,
    // Gráficos
    val selectedHz: Float = 60f,
    val resolutionScale: Float = 1.0f,
    val globalResolution: Boolean = false,
    val fpsCap: Int = 0, // 0 = Máximo del dispositivo
    val saturation: Float = 1.0f,
    val saturationCompat: Boolean? = null,
    val colorMode: ColorModeOption = ColorModeOption.VIVID,
    val msaa4xEnabled: Boolean = false,
    val driverMode: GraphicsDriverMode = GraphicsDriverMode.DEFAULT,
    // Textura Ligera (Gráficos Minecraft)
    val texturePreset: TexturePreset = TexturePreset.FULL_BLOCKS,
    val textureLevel: TextureLevel = TextureLevel.BLOCKS,
    val sharpPixels: Boolean = true,
    val steppedLod: Boolean = false,
    val textureEnabled: Boolean = false,
    // Sensibilidad X / Y
    val sensX: Int = 125,
    val sensY: Int = 135,
    val sensDpiScaling: Boolean = false,
    val manualDpWidth: Int = 450,
    val sensActive: Boolean = false,
    val lastSensResult: SensitivityResult? = null,
    // Memoria y sistema
    val bgApps: List<BgApp> = emptyList(),
    val bgLoaded: Boolean = false,
    val busy: String? = null,
    val report: BoostReport? = null,
    val restorePending: Boolean = false,
    val longPressMs: Int = 400,
    val log: List<String> = emptyList()
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx = app.applicationContext
    val shizuku = ShizukuManager.getInstance(ctx)
    private val store = RestoreStore(ctx)
    private val optimizer = Optimizer(ctx, shizuku, store)
    private val turboEngine = SystemTurboEngine(optimizer)
    private val prefs = ctx.getSharedPreferences("settings", 0)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        optimizer.logger = { line ->
            _state.update { it.copy(log = (it.log + line).takeLast(140)) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val dev = DeviceInfoReader.read(ctx)
            val games = GameDetector.detect(ctx)
            val saved = prefs.getStringSet("selected_games", null)
            val selected = saved?.intersect(games.map { it.pkg }.toSet())
                ?.takeIf { it.isNotEmpty() }
                ?: games.filter { it.known }.map { it.pkg }.toSet()
                    .ifEmpty { games.map { it.pkg }.toSet() }

            _state.update {
                it.copy(
                    device = dev,
                    games = games,
                    selectedGames = selected,
                    selectedHz = dev.maxRefreshRate,
                    fixedPerfEnabled = store.getFlag(RestoreStore.FLAG_FIXED_PERF),
                    msaa4xEnabled = store.getFlag(RestoreStore.FLAG_MSAA),
                    antiLagEnabled = store.getFlag(RestoreStore.FLAG_WIFI_LOW_LATENCY),
                    sensX = prefs.getInt("sens_x", 125),
                    sensY = prefs.getInt("sens_y", 135),
                    sensDpiScaling = prefs.getBoolean("sens_dpi", false),
                    manualDpWidth = prefs.getInt("manual_dp", 450),
                    sensActive = prefs.getBoolean("sens_active", false),
                    bypassCharging = store.getFlag(RestoreStore.FLAG_BYPASS_CHARGING),
                    blursDisabled = store.getFlag(RestoreStore.FLAG_BLURS_OFF),
                    netRestrictEnabled = store.getFlag(RestoreStore.FLAG_NET_RESTRICT),
                    overdriveEnabled = store.getFlag(RestoreStore.FLAG_OVERDRIVE),
                    fastChargeEnabled = store.getFlag(RestoreStore.FLAG_FAST_CHARGE),
                    batteryLongevityEnabled = store.getFlag(RestoreStore.FLAG_BATTERY_LONGEVITY),
                    snowEnabled = prefs.getBoolean("holiday_snow", true)
                )
            }
        }
        viewModelScope.launch {
            shizuku.status.collect { st ->
                _state.update { it.copy(shizuku = st, shizukuUid = shizuku.uid) }
                if (st == ShizukuStatus.READY) {
                    // Al conectar Shizuku, lee propiedades privilegiadas del hardware para máxima precisión
                    val extra = withContext(Dispatchers.IO) { DeviceInfoReader.readPrivilegedProps(shizuku) }
                    val updatedDev = withContext(Dispatchers.IO) { DeviceInfoReader.read(ctx, extra) }
                    _state.update { cur ->
                        cur.copy(
                            device = updatedDev,
                            selectedHz = cur.selectedHz.coerceAtMost(updatedDev.maxRefreshRate)
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            HudOverlayService.isRunning.collect { running ->
                _state.update { it.copy(hudRunning = running) }
            }
        }
        viewModelScope.launch {
            GameWatcherService.isRunning.collect { running ->
                _state.update { it.copy(autoBoostRunning = running) }
            }
        }
        viewModelScope.launch {
            while (true) {
                refreshLive()
                delay(2000)
            }
        }
    }

    fun onResume() {
        shizuku.refresh()
        viewModelScope.launch { refreshLive() }
    }

    private var smoothedCpu: Float = -1f

    private suspend fun refreshLive() = withContext(Dispatchers.IO) {
        val knownGb = _state.value.device?.ramCommercialGb ?: 0
        val mem = DeviceInfoReader.memory(ctx, knownGb)
        val rawCpu = DeviceInfoReader.cpu()
        smoothedCpu = if (smoothedCpu < 0f) {
            rawCpu.usagePercent.toFloat()
        } else {
            // Suavizado exponencial para evitar saltos bruscos de 100% a 0%
            smoothedCpu * 0.65f + rawCpu.usagePercent * 0.35f
        }
        val cpu = rawCpu.copy(usagePercent = smoothedCpu.toInt().coerceIn(5, 100))
        val storage = DeviceInfoReader.storage()
        val battery = readBattery()
        _state.update {
            it.copy(
                mem = mem,
                cpu = cpu,
                cpuHistory = (it.cpuHistory + cpu.usageFraction).takeLast(24),
                ramHistory = (it.ramHistory + mem.usedFraction).takeLast(24),
                storage = storage,
                battery = battery,
                restorePending = store.hasPending(),
                fixedPerfEnabled = store.getFlag(RestoreStore.FLAG_FIXED_PERF),
                longPressMs = DeviceInfoReader.currentLongPress(ctx)
            )
        }
    }

    private fun readBattery(): BatterySnapshot {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val temp = (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val plugged = (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val voltageMv = i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val voltageV = voltageMv / 1000f
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val rawUa = try { bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0 } catch (_: Exception) { 0 }
        // Algunos fabricantes reportan µA y otros mA; normalizamos a mA reales
        val ma = if (kotlin.math.abs(rawUa) > 20_000) rawUa / 1000 else rawUa
        val watts = if (voltageV > 0f) (kotlin.math.abs(ma) * voltageV) / 1000f else 0f
        val thermal = when (ctx.getSystemService(PowerManager::class.java).currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "Normal"
            PowerManager.THERMAL_STATUS_LIGHT -> "Tibio"
            PowerManager.THERMAL_STATUS_MODERATE -> "Caliente"
            PowerManager.THERMAL_STATUS_SEVERE -> "Muy caliente"
            else -> "Crítico"
        }
        return BatterySnapshot(
            level = level * 100 / scale.coerceAtLeast(1),
            tempC = temp,
            charging = plugged,
            thermal = thermal,
            currentMa = ma,
            voltageV = voltageV,
            watts = watts
        )
    }

    private fun msg(text: String) {
        _messages.tryEmit(text)
    }

    private fun requireShizuku(): Boolean {
        if (_state.value.shizuku != ShizukuStatus.READY) {
            msg("Primero conecta Shizuku (en Inicio o pestaña Ajustes)")
            return false
        }
        return true
    }

    private fun task(label: String, block: suspend () -> Unit) {
        if (!requireShizuku() || _state.value.busy != null) return
        viewModelScope.launch {
            _state.update { it.copy(busy = label) }
            try {
                block()
            } catch (e: Exception) {
                msg("Error: ${e.message}")
            } finally {
                _state.update { it.copy(busy = null) }
                refreshLive()
            }
        }
    }

    private fun setBusy(text: String) = _state.update { it.copy(busy = text) }

    private fun targetGamePkgs(): List<String> {
        val s = _state.value
        return s.selectedGames.toList().ifEmpty { s.games.map { it.pkg } }
    }

    // ---------- Shizuku y Monitor Flotante (HUD) ----------

    fun requestShizukuPermission() = shizuku.requestPermission()

    fun toggleAutoBoost() {
        if (_state.value.autoBoostRunning) {
            GameWatcherService.stop(ctx)
            msg("Auto-Boost al abrir juego desactivado")
        } else {
            if (!requireShizuku()) return
            GameWatcherService.start(ctx)
            msg("Auto-Boost activo: optimizará al abrir tu juego y restaurará al salir")
        }
    }

    fun runStorageFstrim() = task("Optimizando almacenamiento interno (fstrim)…") {
        val ok = optimizer.runFstrim()
        msg(if (ok) "Almacenamiento optimizado (fstrim completado)" else "fstrim no disponible en este equipo")
    }

    fun scanTouchDiagnostics() = task("Analizando configuración táctil…") {
        val list = optimizer.diagnoseTouch()
        _state.update { it.copy(touchDiagnostics = list) }
        val issues = list.count { !it.healthy }
        msg(if (issues == 0) "Pantalla táctil al 100% sin problemas" else "$issues puntos mejorables encontrados")
    }

    fun fixTouchNow() = task("Corrigiendo ajustes táctiles…") {
        val fixed = optimizer.fixTouchIssues()
        val list = optimizer.diagnoseTouch()
        _state.update { it.copy(touchDiagnostics = list) }
        msg("Fix Touch completado ($fixed ajustes optimizados)")
    }

    fun toggleHudOverlay() {
        if (_state.value.hudRunning) {
            HudOverlayService.stop(ctx)
            msg("Monitor flotante desactivado")
            return
        }
        viewModelScope.launch {
            if (!Settings.canDrawOverlays(ctx) && _state.value.shizuku == ShizukuStatus.READY) {
                optimizer.grantOverlayPermission()
                delay(250)
            }
            if (Settings.canDrawOverlays(ctx)) {
                HudOverlayService.start(ctx)
                msg("Monitor flotante activo (puedes moverlo o tocarlo para compactar)")
            } else {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${ctx.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
                msg("Activa “Mostrar sobre otras apps” para RendiMax y vuelve a pulsar")
            }
        }
    }

    // ---------- Interruptor Maestro VORTEX (estilo Void ADB) ----------

    fun runDeepTurboSuite() = task("Ejecutando Motores Integrados VORTEX…") {
        val s = _state.value
        val games = s.games.filter { it.pkg in s.selectedGames }
        val before = DeviceInfoReader.memory(ctx).availMb
        val tr = turboEngine.runFullTurboSuite(
            games = games,
            memBeforeMb = before,
            readMemAfter = { DeviceInfoReader.memory(ctx).availMb },
            onStep = { setBusy(it) }
        )
        val okCount = tr.steps.count { it.ok }
        _state.update {
            it.copy(
                vortexActive = true,
                blursDisabled = true,
                netRestrictEnabled = true,
                antiLagEnabled = true,
                msaa4xEnabled = false,
                bgLoaded = false
            )
        }
        msg("Turbo Suite ON · ${tr.hibernatedCount} apps hibernadas · +${tr.freedMb} MB RAM ($okCount/${tr.steps.size})")
    }

    fun runQuickAntiLag() = task("Eliminando lag, caché y procesos pesados…") {
        val before = DeviceInfoReader.memory(ctx).availMb
        val steps = optimizer.applyAntiLagTweaks(true)
        delay(650)
        val after = DeviceInfoReader.memory(ctx).availMb
        val freed = (after - before).coerceAtLeast(0L)
        val okCount = steps.count { it.ok }
        _state.update {
            it.copy(
                antiLagEnabled = true,
                blursDisabled = true,
                bgLoaded = false
            )
        }
        msg("Anti-Lag aplicado ($okCount/${steps.size}) · +$freed MB RAM libres")
    }

    fun toggleOverdriveMode(enable: Boolean) = task(
        if (enable) "Activando MODO OVERDRIVE (Potencia Extrema)…"
        else "Desactivando Overdrive y restaurando térmico…"
    ) {
        val s = _state.value
        val games = s.games.filter { it.pkg in s.selectedGames }
        val isRoot = s.shizukuUid == 0
        val steps = optimizer.applyOverdriveMode(enable, games, isRoot)
        val okCount = steps.count { it.ok }
        _state.update {
            it.copy(
                overdriveEnabled = enable && okCount > 0,
                fastChargeEnabled = if (enable) false else it.fastChargeEnabled,
                batteryLongevityEnabled = if (enable) false else it.batteryLongevityEnabled,
                blursDisabled = if (enable) true else it.blursDisabled,
                netRestrictEnabled = enable,
                antiLagEnabled = if (enable) true else it.antiLagEnabled,
                vortexActive = if (enable) true else it.vortexActive,
                bgLoaded = false
            )
        }
        msg(
            if (enable) {
                val rootTag = if (isRoot) " + ROOT CPU/GPU" else ""
                "🔥 OVERDRIVE ACTIVO$rootTag ($okCount/${steps.size}) · Máxima potencia desbloqueada"
            } else {
                "Overdrive desactivado · Control térmico normal restaurado"
            }
        )
    }

    fun toggleFastCharge(enable: Boolean) = task(
        if (enable) "Optimizando sistema para Carga Rápida…"
        else "Restaurando ajustes tras Carga Rápida…"
    ) {
        val steps = optimizer.applyFastChargeMode(enable)
        val okCount = steps.count { it.ok }
        _state.update {
            it.copy(
                fastChargeEnabled = enable && okCount > 0,
                overdriveEnabled = if (enable) false else it.overdriveEnabled,
                bgLoaded = false
            )
        }
        msg(
            if (enable) "⚡ Carga Rápida activa ($okCount/${steps.size}) · Consumo oculto reducido al mínimo"
            else "Carga Rápida desactivada · Pantalla y sincronización restauradas"
        )
    }

    fun toggleBatteryLongevity(enable: Boolean) = task(
        if (enable) "Optimizando batería para máxima duración…"
        else "Desactivando modo autonomía extendida…"
    ) {
        val steps = optimizer.applyBatteryLongevityMode(enable)
        val okCount = steps.count { it.ok }
        _state.update {
            it.copy(
                batteryLongevityEnabled = enable && okCount > 0,
                overdriveEnabled = if (enable) false else it.overdriveEnabled,
                bgLoaded = false
            )
        }
        msg(
            if (enable) "🔋 Batería optimizada ($okCount/${steps.size}) · 60 Hz + escaneos OFF + apps dormidas"
            else "Modo batería extendida desactivado"
        )
    }

    fun toggleSnowfall(enabled: Boolean) {
        prefs.edit().putBoolean("holiday_snow", enabled).apply()
        _state.update { it.copy(snowEnabled = enabled) }
    }

    fun toggleVortexMaster() {
        val s = _state.value
        if (s.vortexActive) {
            task("Desactivando VORTEX y restaurando…") {
                val n = optimizer.restoreAll()
                _state.update {
                    it.copy(
                        vortexActive = false,
                        report = null,
                        fixedPerfEnabled = false,
                        blursDisabled = false,
                        netRestrictEnabled = false,
                        bypassCharging = false,
                        antiLagEnabled = false,
                        minecraftGraphics = false
                    )
                }
                msg("VORTEX desactivado · $n ajustes restaurados")
            }
        } else {
            task("Activando VORTEX con tus opciones…") {
                val games = s.games.filter { it.pkg in s.selectedGames }
                val report = optimizer.applyVortexMaster(
                    games = games,
                    gameMode = s.activeGameMode,
                    fixedPerf = s.fixedPerfEnabled,
                    disableBlurs = s.blursDisabled,
                    restrictNet = s.netRestrictEnabled,
                    bypassCharging = s.bypassCharging,
                    antiLag = s.antiLagEnabled,
                    minecraftGraphics = s.minecraftGraphics,
                    animScale = s.animPreset.scale,
                    dns = s.dnsPreset,
                    onStep = { setBusy(it) }
                )
                val okSteps = report.steps.count { it.ok }
                _state.update { it.copy(vortexActive = true, report = report, bgLoaded = false) }
                msg("VORTEX ACTIVO · $okSteps/${report.steps.size} aplicadas · +${report.freedMb} MB RAM")
            }
        }
    }

    fun toggleMinecraftGraphics(enable: Boolean) = task(
        if (enable) "Activando Gráficos Minecraft…" else "Restaurando resolución…"
    ) {
        val pkgs = targetGamePkgs()
        if (pkgs.isEmpty()) {
            _state.update { it.copy(minecraftGraphics = enable, resolutionScale = if (enable) 0.45f else 1.0f) }
            return@task
        }
        val scale = if (enable) 0.45f else 1.0f
        val n = optimizer.applyGameGraphicsIntervention(pkgs, scale, _state.value.fpsCap)
        _state.update { it.copy(minecraftGraphics = enable && n > 0, resolutionScale = scale) }
    }

    // ---------- Rendimiento ----------

    fun fullBoost() = task("Activando máximo rendimiento…") {
        val s = _state.value
        val games = s.games.filter { it.pkg in s.selectedGames }
        val report = optimizer.fullBoost(games) { setBusy(it) }
        _state.update {
            it.copy(
                report = report,
                bgLoaded = false,
                activeGameMode = GameMode.PERFORMANCE,
                animPreset = AnimationPreset.FAST,
                selectedHz = report.refreshRate
            )
        }
        msg("Listo: ${report.freedMb} MB liberados, ${report.killedApps} apps cerradas")
    }

    fun selectQuickProfile(profile: QuickPowerProfile) = task("Aplicando perfil ${profile.label}…") {
        val games = _state.value.games.filter { it.pkg in _state.value.selectedGames }
        optimizer.applyQuickPowerProfile(profile, games)
        _state.update {
            it.copy(
                quickProfile = profile,
                activeGameMode = when (profile) {
                    QuickPowerProfile.BATTERY -> GameMode.BATTERY
                    QuickPowerProfile.BALANCE -> GameMode.STANDARD
                    QuickPowerProfile.MAX -> GameMode.PERFORMANCE
                },
                fixedPerfEnabled = profile == QuickPowerProfile.MAX && store.getFlag(RestoreStore.FLAG_FIXED_PERF)
            )
        }
    }

    fun autoConfigureForDevice() = task("Auto-configurando para tu gama…") {
        val s = _state.value
        val tier = s.device?.tier ?: com.rendimax.app.core.DeviceTier.MID
        val games = s.games.filter { it.pkg in s.selectedGames }
        val steps = optimizer.autoConfigureByTier(tier, games)
        _state.update {
            it.copy(
                quickProfile = QuickPowerProfile.MAX,
                activeGameMode = GameMode.PERFORMANCE,
                msaa4xEnabled = false
            )
        }
        msg("Auto-Config (${tier.label}): ${steps.count { it.ok }}/${steps.size} ajustes aplicados")
    }

    fun toggleBypassCharging(enable: Boolean) = task(
        if (enable) "Activando Carga Directa…" else "Desactivando Carga Directa…"
    ) {
        val ok = optimizer.setBypassCharging(enable)
        _state.update { it.copy(bypassCharging = enable && ok) }
    }

    fun selectGameMode(mode: GameMode) = task("Aplicando modo ${mode.label}…") {
        val pkgs = targetGamePkgs()
        optimizer.setGamesMode(pkgs, mode)
        _state.update { it.copy(activeGameMode = mode) }
    }

    fun toggleFixedPerformance(enable: Boolean) = task(
        if (enable) "Activando rendimiento fijo…" else "Desactivando rendimiento fijo…"
    ) {
        val ok = optimizer.setFixedPerformance(enable)
        _state.update { it.copy(fixedPerfEnabled = enable && ok) }
    }

    fun selectAnimations(preset: AnimationPreset) = task("Ajustando animaciones…") {
        val ok = optimizer.setAnimations(preset.scale)
        if (ok) _state.update { it.copy(animPreset = preset) }
    }

    fun toggleAntiLag(enable: Boolean) = task(
        if (enable) "Aplicando Tweaks Anti-Tirones…" else "Revirtiendo tweaks…"
    ) {
        val steps = optimizer.applyAntiLagTweaks(enable)
        val okCount = steps.count { it.ok }
        _state.update { it.copy(antiLagEnabled = enable && okCount > 0) }
    }

    fun toggleDisableBlurs(disable: Boolean) = task(
        if (disable) "Desactivando blurs…" else "Restaurando blurs…"
    ) {
        val ok = optimizer.setDisableWindowBlurs(disable)
        _state.update { it.copy(blursDisabled = disable && ok) }
    }

    fun toggleNetRestrict(restrict: Boolean) = task(
        if (restrict) "Bloqueando red en 2º plano…" else "Restaurando red…"
    ) {
        val ok = optimizer.setRestrictBackgroundData(restrict)
        _state.update { it.copy(netRestrictEnabled = restrict && ok) }
    }

    fun selectDns(preset: DnsPreset) = task("Configurando DNS…") {
        val ok = optimizer.setPrivateDns(preset)
        if (ok) _state.update { it.copy(dnsPreset = preset) }
    }

    // ---------- Gráficos ----------

    fun applyRefreshRate(hz: Float) = task("Fijando ${hz.toInt()} Hz…") {
        val ok = optimizer.setRefreshRate(hz, hz)
        if (ok) _state.update { it.copy(selectedHz = hz) }
    }

    fun maxFps() {
        val max = _state.value.device?.maxRefreshRate ?: DeviceInfoReader.maxRefreshRate(ctx)
        applyRefreshRate(max)
    }

    fun updateResolutionDraft(scale: Float, globalMode: Boolean, fps: Int) {
        _state.update { it.copy(resolutionScale = scale, globalResolution = globalMode, fpsCap = fps) }
    }

    fun updateTextureDraft(
        preset: TexturePreset = _state.value.texturePreset,
        level: TextureLevel = _state.value.textureLevel,
        sharp: Boolean = _state.value.sharpPixels,
        stepped: Boolean = _state.value.steppedLod,
        enabled: Boolean = _state.value.textureEnabled
    ) {
        _state.update {
            it.copy(
                texturePreset = preset,
                textureLevel = level,
                sharpPixels = sharp,
                steppedLod = stepped,
                textureEnabled = enabled
            )
        }
    }

    fun saveTextureLightProfile(restartGame: Boolean = false) = task(
        if (restartGame) "Aplicando textura y reiniciando juego…" else "Guardando Textura Ligera…"
    ) {
        val s = _state.value
        val pkgs = targetGamePkgs()
        val level = if (s.textureEnabled) s.textureLevel else TextureLevel.ORIGINAL
        val n = optimizer.applyTextureLightProfile(pkgs, level, s.sharpPixels, s.steppedLod, s.fpsCap)
        _state.update {
            it.copy(
                minecraftGraphics = s.textureEnabled && level != TextureLevel.ORIGINAL,
                resolutionScale = level.downscale,
                msaa4xEnabled = if (level != TextureLevel.ORIGINAL) false else it.msaa4xEnabled
            )
        }
        if (restartGame && pkgs.isNotEmpty()) {
            val targetPkg = pkgs.first()
            optimizer.forceStopGame(targetPkg)
            delay(450)
            launchGame(targetPkg)
            msg("Textura ${level.label} (${(level.downscale * 100).toInt()}%) aplicada y juego reiniciado ✓")
        } else {
            msg(
                if (pkgs.isEmpty()) "Marca Free Fire en Juegos para aplicar"
                else if (level == TextureLevel.ORIGINAL) "Textura original restaurada en $n juegos"
                else "Textura ${level.label} (${(level.downscale * 100).toInt()}%) guardada. Pulsa “Guardar y Reiniciar” para verla ya."
            )
        }
    }

    fun resetTextureLightProfile() = task("Restableciendo textura original…") {
        val pkgs = targetGamePkgs()
        optimizer.applyTextureLightProfile(pkgs, TextureLevel.ORIGINAL, false, false, 0)
        _state.update {
            it.copy(
                textureEnabled = false,
                textureLevel = TextureLevel.ORIGINAL,
                texturePreset = TexturePreset.SOFT,
                sharpPixels = false,
                steppedLod = false,
                minecraftGraphics = false,
                resolutionScale = 1.0f
            )
        }
    }

    fun applyResolutionAndFps(restartGame: Boolean = false) = task(
        if (restartGame) "Aplicando resolución y reiniciando juego…" else "Aplicando resolución y límite de FPS…"
    ) {
        val s = _state.value
        val d = s.device
        val maxHz = (d?.maxRefreshRate ?: 60f)
        val targetHz = if (s.fpsCap > 0) s.fpsCap.toFloat().coerceAtMost(maxHz) else maxHz
        optimizer.setRefreshRate(targetHz, targetHz)

        if (s.globalResolution && d != null) {
            val ok = optimizer.applyGlobalScreenResolution(
                scale = s.resolutionScale,
                nativeW = d.nativeWidth,
                nativeH = d.nativeHeight,
                nativeDpi = d.nativeDensityDpi
            )
            msg(if (ok) "Resolución global al ${(s.resolutionScale * 100).toInt()}% aplicada al instante ✓" else "No se pudo cambiar wm size")
        } else {
            val pkgs = targetGamePkgs()
            val n = optimizer.applyGameGraphicsIntervention(pkgs, s.resolutionScale, s.fpsCap)
            if (pkgs.isEmpty()) {
                msg("Marca al menos un juego o activa “Resolución global instantánea”")
            } else if (restartGame) {
                val targetPkg = pkgs.first()
                optimizer.forceStopGame(targetPkg)
                delay(450)
                launchGame(targetPkg)
                msg("Resolución ${(s.resolutionScale * 100).toInt()}% aplicada y juego reiniciado ✓")
            } else {
                msg("Resolución ${(s.resolutionScale * 100).toInt()}% configurada en $n/${pkgs.size} juegos")
            }
        }
    }

    fun updateSaturationDraft(value: Float) {
        _state.update { it.copy(saturation = value) }
    }

    fun applySaturation(value: Float) = task("Aplicando saturación ${"%.1f".format(value)}x…") {
        val ok = optimizer.setColorSaturation(value)
        _state.update { it.copy(saturation = value, saturationCompat = ok) }
        msg(
            if (ok) "Saturación de color aplicada (${"%.1f".format(value)}x)"
            else "SurfaceFlinger bloqueado por el fabricante en este modelo"
        )
    }

    fun applyColorMode(mode: ColorModeOption) = task("Cambiando modo de color…") {
        val isSamsung = _state.value.device?.brand?.equals("Samsung", true) == true
        val ok = optimizer.setColorMode(mode, isSamsung)
        if (ok) _state.update { it.copy(colorMode = mode) }
    }

    fun toggleMsaa4x(enable: Boolean) = task(
        if (enable) "Activando 4x MSAA…" else "Desactivando 4x MSAA…"
    ) {
        val ok = optimizer.setForceMsaa(enable)
        _state.update { it.copy(msaa4xEnabled = enable && ok) }
    }

    fun applyGraphicsDriver(mode: GraphicsDriverMode) = task("Configurando driver…") {
        val pkgs = targetGamePkgs()
        val ok = optimizer.setGraphicsDriver(pkgs, mode)
        if (ok) _state.update { it.copy(driverMode = mode) }
    }

    // ---------- Calibrador de Sensibilidad X / Y ----------

    fun updateSensitivityDraft(x: Int, y: Int, dpiScaling: Boolean, manualDp: Int = _state.value.manualDpWidth) {
        _state.update { it.copy(sensX = x, sensY = y, sensDpiScaling = dpiScaling, manualDpWidth = manualDp) }
    }

    fun calibrateSensitivity() = task("Calibrando sensibilidad X/Y en sistema y juego…") {
        val s = _state.value
        val d = s.device
        val res = optimizer.applySensitivityCalibration(
            xPercent = s.sensX,
            yPercent = s.sensY,
            applyDpiScaling = s.sensDpiScaling,
            nativeWidthPx = d?.nativeWidth ?: 1080,
            nativeDensityDpi = d?.nativeDensityDpi ?: 420,
            manualDpWidth = if (s.sensDpiScaling) s.manualDpWidth else null
        )
        prefs.edit()
            .putInt("sens_x", s.sensX)
            .putInt("sens_y", s.sensY)
            .putBoolean("sens_dpi", s.sensDpiScaling)
            .putInt("manual_dp", s.manualDpWidth)
            .putBoolean("sens_active", res.ok)
            .apply()
        _state.update { it.copy(sensActive = res.ok, lastSensResult = res) }
        val dpiMsg = res.effectiveDpWidth?.let { " · DPI juego: ${it} dp" } ?: ""
        msg(
            if (res.ok) "Sensibilidad X:${s.sensX}% / Y:${s.sensY}% activada$dpiMsg"
            else "No se pudo calibrar la sensibilidad"
        )
    }

    fun resetSensitivity() = task("Restableciendo sensibilidad original…") {
        optimizer.resetSensitivityCalibration()
        prefs.edit().putInt("sens_x", 100).putInt("sens_y", 100).putBoolean("sens_active", false).apply()
        _state.update { it.copy(sensX = 100, sensY = 100, sensActive = false, lastSensResult = null) }
        msg("Sensibilidad y DPI restaurados al valor original")
    }

    // ---------- Memoria y Batería ----------

    fun cleanRam() = task("Liberando RAM…") {
        val before = DeviceInfoReader.memory(ctx).availMb
        val apps = optimizer.listBackgroundApps()
        optimizer.killApps(apps.map { it.pkg })
        delay(900)
        val after = DeviceInfoReader.memory(ctx).availMb
        _state.update { it.copy(bgLoaded = false) }
        msg("${apps.size} apps cerradas · ${(after - before).coerceAtLeast(0)} MB libres extra")
    }

    fun cleanCache() = task("Limpiando caché…") {
        msg(if (optimizer.trimCaches()) "Caché limpiada" else "No se pudo limpiar la caché")
    }

    fun loadBgApps() = task("Buscando apps en segundo plano…") {
        val apps = optimizer.listBackgroundApps()
        _state.update { it.copy(bgApps = apps, bgLoaded = true) }
    }

    fun toggleBgApp(pkg: String) = _state.update { s ->
        s.copy(bgApps = s.bgApps.map { if (it.pkg == pkg) it.copy(selected = !it.selected) else it })
    }

    fun killSelectedBg() = task("Cerrando apps…") {
        val sel = _state.value.bgApps.filter { it.selected }.map { it.pkg }
        val n = optimizer.killApps(sel)
        _state.update { s -> s.copy(bgApps = s.bgApps.filterNot { it.pkg in sel }) }
        msg("$n apps cerradas")
    }

    fun killSingleBgApp(pkg: String, label: String) = task("Deteniendo $label…") {
        optimizer.killApps(listOf(pkg))
        _state.update { s -> s.copy(bgApps = s.bgApps.filterNot { it.pkg == pkg }) }
        msg("$label detenida")
    }

    fun launchGameWithOptions(game: GameApp, withGameSpace: Boolean, enableHud: Boolean) {
        if (!withGameSpace) {
            launchGame(game.pkg)
            return
        }
        task("Iniciando ${game.label} vía VORTEX…") {
            val s = _state.value
            optimizer.setMaxRefresh()
            optimizer.setDisableWindowBlurs(true)
            optimizer.setAggressiveRamPolicy(true)
            optimizer.setWifiLowLatency(true)
            if (s.minecraftGraphics) {
                optimizer.applyGameGraphicsIntervention(listOf(game.pkg), s.textureLevel.downscale, s.fpsCap)
            } else {
                optimizer.setGameMode(game.pkg, GameMode.PERFORMANCE)
            }
            val apps = optimizer.listBackgroundApps(exclude = setOf(game.pkg))
            optimizer.killApps(apps.map { it.pkg })
            if (enableHud && !s.hudRunning) {
                if (!Settings.canDrawOverlays(ctx)) {
                    optimizer.grantOverlayPermission()
                    delay(200)
                }
                if (Settings.canDrawOverlays(ctx)) {
                    HudOverlayService.start(ctx)
                }
            }
            _state.update { it.copy(vortexActive = true) }
            launchGame(game.pkg)
        }
    }

    fun applyBatteryMode(mode: BatteryMode) = task("Aplicando modo ${mode.label}…") {
        val steps = optimizer.applyBatteryMode(mode)
        msg("Modo ${mode.label}: ${steps.count { it.ok }}/${steps.size} ajustes aplicados")
        _state.update { it.copy(bgLoaded = false) }
    }

    fun restoreAll() = task("Restaurando todos los ajustes originales…") {
        val n = optimizer.restoreAll()
        prefs.edit().putBoolean("sens_active", false).apply()
        _state.update {
            it.copy(
                vortexActive = false,
                overdriveEnabled = false,
                fastChargeEnabled = false,
                batteryLongevityEnabled = false,
                minecraftGraphics = false,
                report = null,
                fixedPerfEnabled = false,
                msaa4xEnabled = false,
                antiLagEnabled = false,
                blursDisabled = false,
                netRestrictEnabled = false,
                bypassCharging = false,
                dnsPreset = DnsPreset.AUTO,
                resolutionScale = 1.0f,
                saturation = 1.0f,
                sensActive = false,
                lastSensResult = null,
                driverMode = GraphicsDriverMode.DEFAULT,
                activeGameMode = GameMode.STANDARD
            )
        }
        msg("Teléfono restaurado al estado original ($n cambios revertidos)")
    }

    // ---------- Juegos ----------

    fun toggleGame(pkg: String) {
        _state.update { s ->
            val sel = if (pkg in s.selectedGames) s.selectedGames - pkg else s.selectedGames + pkg
            prefs.edit().putStringSet("selected_games", sel).apply()
            s.copy(selectedGames = sel)
        }
    }

    fun playWithBoost(game: GameApp) = task("Preparando ${game.label}…") {
        optimizer.setMaxRefresh()
        optimizer.setDisableWindowBlurs(true)
        optimizer.setAggressiveRamPolicy(true)
        optimizer.setWifiLowLatency(true)
        optimizer.setGameMode(game.pkg, GameMode.PERFORMANCE)
        val apps = optimizer.listBackgroundApps(exclude = setOf(game.pkg))
        optimizer.killApps(apps.map { it.pkg })
        optimizer.trimCaches()
        launchGame(game.pkg)
    }

    fun optimizeGame(game: GameApp) = task("Compilando ${game.label} contra tirones (puede tardar)…") {
        msg(
            if (optimizer.optimizeGameCode(game.pkg)) "${game.label} compilado para máxima fluidez"
            else "No se pudo compilar ${game.label}"
        )
    }

    fun launchGame(pkg: String) {
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(it)
        }
    }

    override fun onCleared() {
        // ShizukuManager es singleton compartido; no desconectar al cerrar la UI.
    }
}
