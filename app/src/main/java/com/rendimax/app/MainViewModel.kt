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
import com.rendimax.app.core.AppUpdater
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
import com.rendimax.app.core.GameProfile
import com.rendimax.app.core.GraphicsDriverMode
import com.rendimax.app.core.JunkCleanReport
import com.rendimax.app.core.MatchSummary
import com.rendimax.app.core.MemSnapshot
import com.rendimax.app.core.Optimizer
import com.rendimax.app.core.PerGameProfileStore
import com.rendimax.app.core.QuickPowerProfile
import com.rendimax.app.core.RestoreStore
import com.rendimax.app.core.SensitivityResult
import com.rendimax.app.core.SessionStatsStore
import com.rendimax.app.core.StorageSnapshot
import com.rendimax.app.core.SystemTurboEngine
import com.rendimax.app.core.SystemVerification
import com.rendimax.app.core.TextureLevel
import com.rendimax.app.core.TexturePreset
import com.rendimax.app.core.TouchDiagnosticItem
import com.rendimax.app.core.UpdateInfo
import com.rendimax.app.core.VortexShareConfig
import com.rendimax.app.overlay.GameWatcherService
import com.rendimax.app.overlay.HudOverlayService
import com.rendimax.app.shizuku.ShizukuManager
import com.rendimax.app.shizuku.ShizukuStatus
import com.rendimax.app.ui.SoundFx
import com.rendimax.app.ui.VortexThemePreset
import java.util.Locale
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
    val watts: Float = 0f,
    val chargeEtaMin: Int = -1
)

data class UiState(
    val device: DeviceProfile? = null,
    val shizuku: ShizukuStatus = ShizukuStatus.NOT_RUNNING,
    val shizukuUid: Int = -1,
    val backendLabel: String = "Sin backend activo",
    val dhizukuInstalled: Boolean = false,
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
    val coolModeEnabled: Boolean = false,
    val frozenAppsCount: Int = 0,
    val appOpsLockedCount: Int = 0,
    val fastChargeEnabled: Boolean = false,
    val batteryLongevityEnabled: Boolean = false,
    val snowEnabled: Boolean = true,
    val autoRestoreOnExit: Boolean = true,
    val themePreset: VortexThemePreset = VortexThemePreset.WINTER_ICE,
    val savedProfilePkgs: Set<String> = emptySet(),
    val verification: SystemVerification? = null,
    val lastMatchSummary: MatchSummary? = null,
    val updateInfo: UpdateInfo? = null,
    val onboardingDismissed: Boolean = false,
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
    // Textura Ligera (Gráficos Minecraft vía ANGLE)
    val angleSupported: Boolean? = null,
    val texturePreset: TexturePreset = TexturePreset.FULL_BLOCKS,
    val textureLevel: TextureLevel = TextureLevel.BLOCKS,
    val sharpPixels: Boolean = true,
    val steppedLod: Boolean = false,
    val textureEnabled: Boolean = false,
    // Sensibilidad X / Y
    val sensX: Int = 125,
    val sensY: Int = 135,
    val sensDpiScaling: Boolean = false,
    val sensAntiJitter: Boolean = true,
    val sensCurveMode: Int = 0, // 0 = Lineal, 1 = Progresiva
    val manualDpWidth: Int = 450,
    val sensActive: Boolean = false,
    val lastSensResult: SensitivityResult? = null,
    // Memoria y sistema
    val bgApps: List<BgApp> = emptyList(),
    val freezableApps: List<BgApp> = emptyList(),
    val bgLoaded: Boolean = false,
    val busy: String? = null,
    val report: BoostReport? = null,
    val junkReport: JunkCleanReport? = null,
    val soundEnabled: Boolean = true,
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
    private val profileStore = PerGameProfileStore(ctx)
    private val prefs = ctx.getSharedPreferences("settings", 0)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        SoundFx.init(ctx)
        SoundFx.enabled = prefs.getBoolean("ui_sounds", true)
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
                    sensAntiJitter = prefs.getBoolean("hud_sens_antijitter", true),
                    sensCurveMode = prefs.getInt("hud_sens_curve", 0).coerceIn(0, 1),
                    manualDpWidth = prefs.getInt("manual_dp", 450),
                    sensActive = prefs.getBoolean("sens_active", false),
                    bypassCharging = store.getFlag(RestoreStore.FLAG_BYPASS_CHARGING),
                    blursDisabled = store.getFlag(RestoreStore.FLAG_BLURS_OFF),
                    netRestrictEnabled = store.getFlag(RestoreStore.FLAG_NET_RESTRICT),
                    overdriveEnabled = store.getFlag(RestoreStore.FLAG_OVERDRIVE),
                    coolModeEnabled = store.getFlag(RestoreStore.FLAG_COOL_MODE),
                    frozenAppsCount = store.getSet(RestoreStore.SET_FROZEN_APPS).size,
                    appOpsLockedCount = store.getSet(RestoreStore.SET_APPOPS_LOCKED).size,
                    freezableApps = optimizer.listFreezableUserApps(exclude = selected),
                    dhizukuInstalled = shizuku.isDhizukuInstalled(),
                    backendLabel = shizuku.backendLabel(),
                    fastChargeEnabled = store.getFlag(RestoreStore.FLAG_FAST_CHARGE),
                    batteryLongevityEnabled = store.getFlag(RestoreStore.FLAG_BATTERY_LONGEVITY),
                    snowEnabled = prefs.getBoolean("holiday_snow", true),
                    autoRestoreOnExit = prefs.getBoolean("auto_restore_on_exit", true),
                    themePreset = VortexThemePreset.fromId(prefs.getString("theme_preset", "WINTER_ICE")),
                    savedProfilePkgs = profileStore.allSavedPackages(),
                    lastMatchSummary = SessionStatsStore.loadLatest(ctx),
                    onboardingDismissed = prefs.getBoolean("onboarding_dismissed", false),
                    soundEnabled = prefs.getBoolean("ui_sounds", true),
                    globalResolution = false,
                    textureEnabled = prefs.getBoolean("texture_layer_enabled", false),
                    texturePreset = runCatching { TexturePreset.valueOf(prefs.getString("texture_preset", "FULL_BLOCKS") ?: "FULL_BLOCKS") }.getOrDefault(TexturePreset.FULL_BLOCKS),
                    textureLevel = runCatching { TextureLevel.valueOf(prefs.getString("texture_level", "BLOCKS") ?: "BLOCKS") }.getOrDefault(TextureLevel.BLOCKS),
                    sharpPixels = prefs.getBoolean("texture_sharp", true),
                    steppedLod = prefs.getBoolean("texture_stepped", false)
                )
            }
        }
        viewModelScope.launch {
            shizuku.status.collect { st ->
                _state.update {
                    it.copy(
                        shizuku = st,
                        shizukuUid = shizuku.uid,
                        dhizukuInstalled = shizuku.isDhizukuInstalled(),
                        backendLabel = shizuku.backendLabel()
                    )
                }
                if (st == ShizukuStatus.READY) {
                    // Al conectar Shizuku, lee propiedades privilegiadas del hardware y soporte ANGLE
                    val extra = withContext(Dispatchers.IO) { DeviceInfoReader.readPrivilegedProps(shizuku) }
                    val updatedDev = withContext(Dispatchers.IO) { DeviceInfoReader.read(ctx, extra) }
                    val angleOk = withContext(Dispatchers.IO) { optimizer.checkAngleSupport() }
                    _state.update { cur ->
                        cur.copy(
                            device = updatedDev,
                            angleSupported = angleOk,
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
        _state.update { it.copy(lastMatchSummary = SessionStatsStore.loadLatest(ctx)) }
        viewModelScope.launch {
            if (shizuku.status.value == ShizukuStatus.READY &&
                !prefs.getBoolean("global_res_enabled", false) &&
                store.getFlag(RestoreStore.FLAG_WM_SIZE)
            ) {
                withContext(Dispatchers.IO) {
                    val d = _state.value.device
                    optimizer.applyGlobalScreenResolution(
                        scale = 1.0f,
                        nativeW = d?.nativeWidth ?: 1080,
                        nativeH = d?.nativeHeight ?: 2400,
                        nativeDpi = d?.nativeDensityDpi ?: 420
                    )
                }
            }
            refreshLive()
        }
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
        val etaMin = try {
            val etaMs = bm?.computeChargeTimeRemaining() ?: -1L
            if (etaMs > 0L) (etaMs / 60_000L).coerceIn(1L, 24L * 60L).toInt() else -1
        } catch (_: Exception) {
            -1
        }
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
            watts = watts,
            chargeEtaMin = etaMin
        )
    }

    private fun formatFreedRam(freedMb: Long): String =
        if (freedMb >= 1024L) String.format(Locale.US, "+%.2f GB (%d MB)", freedMb / 1024f, freedMb)
        else "+$freedMb MB"

    private fun msg(text: String) {
        _messages.tryEmit(text)
    }

    private fun task(label: String, block: suspend () -> Unit) {
        if (_state.value.busy != null) return
        viewModelScope.launch {
            val needReconnect = _state.value.shizuku != ShizukuStatus.READY
            _state.update { it.copy(busy = if (needReconnect) "Conectando con Shizuku…" else label) }
            try {
                if (!shizuku.ensureConnected(5000L)) {
                    msg("Primero conecta Shizuku (en Inicio o pestaña Ajustes)")
                    return@launch
                }
                _state.update { it.copy(busy = label) }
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
        } else {
            task("Activando Auto-Boost…") {
                GameWatcherService.start(ctx)
            }
        }
    }

    fun runStorageFstrim() = task("Optimizando almacenamiento interno (fstrim)…") {
        val ok = optimizer.runFstrim()
        if (ok) SoundFx.playBoost() else msg("fstrim no disponible en este equipo")
    }

    fun scanTouchDiagnostics() = task("Analizando configuración táctil…") {
        val list = optimizer.diagnoseTouch()
        _state.update { it.copy(touchDiagnostics = list) }
    }

    fun fixTouchNow() = task("Corrigiendo ajustes táctiles…") {
        val fixed = optimizer.fixTouchIssues()
        val list = optimizer.diagnoseTouch()
        _state.update { it.copy(touchDiagnostics = list) }
        if (fixed > 0) SoundFx.playBoost() else msg("Sin cambios táctiles por aplicar")
    }

    fun toggleHudOverlay() {
        if (_state.value.hudRunning) {
            HudOverlayService.stop(ctx)
            return
        }
        viewModelScope.launch {
            if (!Settings.canDrawOverlays(ctx) && _state.value.shizuku == ShizukuStatus.READY) {
                optimizer.grantOverlayPermission()
                delay(250)
            }
            if (Settings.canDrawOverlays(ctx)) {
                HudOverlayService.start(ctx)
            } else {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${ctx.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
                msg("Activa “Mostrar sobre otras apps” para VORTEX")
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
        SoundFx.playBoost()
        msg("Turbo Suite ON · ${tr.hibernatedCount} apps · ${formatFreedRam(tr.freedMb)} ($okCount/${tr.steps.size})")
    }

    fun runQuickAntiLag() = task("Eliminando lag, caché y procesos pesados…") {
        val steps = optimizer.applyAntiLagTweaks(true)
        val (killed, freed) = optimizer.deepCleanRam(isRoot = _state.value.shizukuUid == 0)
        val okCount = steps.count { it.ok }
        _state.update {
            it.copy(
                antiLagEnabled = true,
                blursDisabled = true,
                bgLoaded = false
            )
        }
        SoundFx.playBoost()
        msg("Anti-Lag ($okCount/${steps.size}) · $killed apps · ${formatFreedRam(freed)}")
    }

    fun toggleOverdriveMode(enable: Boolean) = task(
        if (enable) "Activando MODO OVERDRIVE…"
        else "Desactivando Overdrive…"
    ) {
        val s = _state.value
        val games = s.games.filter { it.pkg in s.selectedGames }
        val isRoot = s.shizukuUid == 0
        val steps = optimizer.applyOverdriveMode(enable, games, isRoot)
        val okCount = steps.count { it.ok }
        _state.update {
            it.copy(
                overdriveEnabled = enable && okCount > 0,
                coolModeEnabled = if (enable) false else it.coolModeEnabled,
                fastChargeEnabled = if (enable) false else it.fastChargeEnabled,
                batteryLongevityEnabled = if (enable) false else it.batteryLongevityEnabled,
                blursDisabled = if (enable) true else it.blursDisabled,
                netRestrictEnabled = enable,
                antiLagEnabled = if (enable) true else it.antiLagEnabled,
                vortexActive = if (enable) true else it.vortexActive,
                bgLoaded = false
            )
        }
        if (enable) SoundFx.playBoost()
    }

    fun toggleCoolStableMode(enable: Boolean) = task(
        if (enable) "Activando Modo Frío Estable (Hail + App Ops)…"
        else "Desactivando Modo Frío y descongelando apps…"
    ) {
        val s = _state.value
        val games = s.games.filter { it.pkg in s.selectedGames }
        val steps = optimizer.applyCoolStableMode(enable, games)
        val okCount = steps.count { it.ok }
        val frozenNow = store.getSet(RestoreStore.SET_FROZEN_APPS).size
        val opsNow = store.getSet(RestoreStore.SET_APPOPS_LOCKED).size
        val updatedApps = optimizer.listFreezableUserApps(exclude = s.selectedGames)
        _state.update {
            it.copy(
                coolModeEnabled = enable && okCount > 0,
                overdriveEnabled = if (enable) false else it.overdriveEnabled,
                fixedPerfEnabled = if (enable) false else it.fixedPerfEnabled,
                blursDisabled = if (enable) true else it.blursDisabled,
                antiLagEnabled = if (enable) true else it.antiLagEnabled,
                frozenAppsCount = frozenNow,
                appOpsLockedCount = opsNow,
                freezableApps = updatedApps,
                bgLoaded = false
            )
        }
        if (enable) {
            SoundFx.playBoost()
            msg("❄ Modo Frío ON · $frozenNow congeladas · $opsNow blindadas (0 cambio Hz/DPI)")
        } else {
            msg("Modo Frío desactivado · apps descongeladas ✓")
        }
    }

    fun freezeAppsHailNow() = task("Congelando apps pesadas (Estilo Hail)…") {
        val s = _state.value
        val count = optimizer.freezeAppsHail(excludePkgs = s.selectedGames)
        val total = store.getSet(RestoreStore.SET_FROZEN_APPS).size
        val updatedApps = optimizer.listFreezableUserApps(exclude = s.selectedGames)
        _state.update { it.copy(frozenAppsCount = total, freezableApps = updatedApps, bgLoaded = false) }
        SoundFx.playBoost()
        msg(if (count > 0) "🧊 $count apps congeladas ($total en total) · no revivirán en partida" else "Todas las apps elegibles ya estaban congeladas ($total)")
    }

    fun unfreezeAllHailNow() = task("Descongelando apps suspendidas…") {
        val count = optimizer.unfreezeAllHail()
        val updatedApps = optimizer.listFreezableUserApps(exclude = _state.value.selectedGames)
        _state.update { it.copy(frozenAppsCount = 0, coolModeEnabled = false, freezableApps = updatedApps, bgLoaded = false) }
        SoundFx.playToggle(false)
        msg(if (count > 0) "✓ $count apps descongeladas y restauradas" else "No había apps congeladas")
    }

    fun toggleFreezeSingleApp(pkg: String, label: String, currentlyFrozen: Boolean) = task(
        if (currentlyFrozen) "Descongelando $label…" else "Congelando $label (Hail)…"
    ) {
        val ok = if (currentlyFrozen) optimizer.unfreezeSingleAppHail(pkg) else optimizer.freezeSingleAppHail(pkg)
        val total = store.getSet(RestoreStore.SET_FROZEN_APPS).size
        val updatedApps = optimizer.listFreezableUserApps(exclude = _state.value.selectedGames)
        _state.update { it.copy(frozenAppsCount = total, freezableApps = updatedApps, bgLoaded = false) }
        if (ok) {
            SoundFx.playToggle(!currentlyFrozen)
            msg(if (currentlyFrozen) "✓ $label descongelada" else "🧊 $label congelada (suspendida)")
        } else {
            msg("No se pudo modificar $label en este sistema")
        }
    }

    fun applyAppOpsShieldNow() = task("Aplicando Escudo App Ops (Cero Wakelocks)…") {
        val count = optimizer.applyAppOpsShield(excludePkgs = _state.value.selectedGames)
        val total = store.getSet(RestoreStore.SET_APPOPS_LOCKED).size
        _state.update { it.copy(appOpsLockedCount = total) }
        SoundFx.playBoost()
        msg("🛡 App Ops activo en $total apps (WAKE_LOCK y WIFI_SCAN bloqueados)")
    }

    fun restoreAppOpsShieldNow() = task("Restaurando permisos App Ops…") {
        val count = optimizer.restoreAppOpsShield()
        _state.update { it.copy(appOpsLockedCount = 0) }
        SoundFx.playToggle(false)
        msg("✓ Permisos App Ops restaurados ($count apps)")
    }

    fun toggleFastCharge(enable: Boolean) = task(
        if (enable) "Activando Carga Rápida Turbo…"
        else "Restaurando ajustes de carga…"
    ) {
        val steps = optimizer.applyFastChargeMode(enable)
        val okCount = steps.count { it.ok }
        _state.update {
            it.copy(
                fastChargeEnabled = enable && okCount > 0,
                bypassCharging = if (enable) false else it.bypassCharging,
                overdriveEnabled = if (enable) false else it.overdriveEnabled,
                bgLoaded = false
            )
        }
        if (enable) SoundFx.playBoost()
    }

    fun toggleBatteryLongevity(enable: Boolean) = task(
        if (enable) "Optimizando batería (Alto Rendimiento · Máx Hz)…"
        else "Restaurando ajustes de batería…"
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
        if (enable) SoundFx.playBoost()
    }

    fun toggleSnowfall(enabled: Boolean) {
        prefs.edit().putBoolean("holiday_snow", enabled).apply()
        _state.update { it.copy(snowEnabled = enabled) }
    }

    fun toggleAutoRestoreOnExit(enabled: Boolean) {
        prefs.edit().putBoolean("auto_restore_on_exit", enabled).apply()
        _state.update { it.copy(autoRestoreOnExit = enabled) }
    }

    fun toggleSoundFx(enabled: Boolean) {
        SoundFx.enabled = enabled
        prefs.edit().putBoolean("ui_sounds", enabled).apply()
        _state.update { it.copy(soundEnabled = enabled) }
        if (enabled) SoundFx.playToggle(true)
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
        if (enable) "Activando Gráficos Minecraft…" else "Restaurando texturas…"
    ) {
        val pkgs = targetGamePkgs()
        val s = _state.value
        val level = if (enable) (if (s.textureLevel == TextureLevel.ORIGINAL) TextureLevel.BLOCKS else s.textureLevel) else TextureLevel.ORIGINAL
        optimizer.applyTextureLightProfile(pkgs, level, s.sharpPixels, s.steppedLod, s.fpsCap)
        prefs.edit().putBoolean("texture_layer_enabled", enable).putString("texture_level", level.name.takeIf { enable } ?: s.textureLevel.name).apply()
        _state.update { it.copy(minecraftGraphics = enable, textureEnabled = enable, textureLevel = if (enable) level else it.textureLevel) }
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
        optimizer.autoConfigureByTier(tier, games)
        _state.update {
            it.copy(
                quickProfile = QuickPowerProfile.MAX,
                activeGameMode = GameMode.PERFORMANCE,
                msaa4xEnabled = false
            )
        }
        SoundFx.playBoost()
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
        if (restartGame) "Aplicando textura y abriendo juego…" else "Guardando Textura…"
    ) {
        val s = _state.value
        val pkgs = targetGamePkgs()
        val level = if (s.textureEnabled) s.textureLevel else TextureLevel.ORIGINAL

        val n = optimizer.applyTextureLightProfile(
            pkgs = pkgs,
            level = level,
            sharpPixels = s.sharpPixels,
            steppedLod = s.steppedLod,
            fpsCap = s.fpsCap
        )
        val layerActive = level != TextureLevel.ORIGINAL && n > 0
        prefs.edit()
            .putBoolean("texture_layer_enabled", layerActive)
            .putString("texture_preset", s.texturePreset.name)
            .putString("texture_level", s.textureLevel.name)
            .putBoolean("texture_sharp", s.sharpPixels)
            .putBoolean("texture_stepped", s.steppedLod)
            .putBoolean("per_game_scale_enabled", false)
            .apply()

        if (layerActive && !GameWatcherService.isRunning.value) {
            GameWatcherService.start(ctx)
        }
        _state.update {
            it.copy(
                minecraftGraphics = layerActive,
                msaa4xEnabled = if (layerActive) false else it.msaa4xEnabled
            )
        }
        SoundFx.playBoost()
        if (restartGame && pkgs.isNotEmpty()) {
            val targetPkg = optimizer.pickTexturePkg(pkgs) ?: pkgs.first()
            optimizer.forceStopGame(targetPkg)
            delay(450)
            launchGame(targetPkg)
            msg("Textura ${level.label} activa en partida (DPI intacto) ✓")
        } else {
            msg(
                if (pkgs.isEmpty()) "Marca Free Fire en Juegos para aplicar"
                else if (level == TextureLevel.ORIGINAL) "Textura original restaurada"
                else "Textura ${level.label} lista · reinicia el juego para verla"
            )
        }
    }

    fun resetTextureLightProfile() = task("Restableciendo gráficos (ANGLE + Overlay)…") {
        prefs.edit()
            .putBoolean("texture_layer_enabled", false)
            .putBoolean("per_game_scale_enabled", false)
            .apply()
        optimizer.resetAllGraphicsLayers(clearOverlays = true)
        _state.update {
            it.copy(
                textureEnabled = false,
                textureLevel = TextureLevel.ORIGINAL,
                texturePreset = TexturePreset.SOFT,
                sharpPixels = false,
                steppedLod = false,
                minecraftGraphics = false,
                resolutionScale = 1.0f,
                fpsCap = 0
            )
        }
        msg("Gráficos restablecidos por completo ✓ (DPI intacto · reinicia el juego)")
    }

        fun applyResolutionAndFps(restartGame: Boolean = false) = task(
        if (restartGame) "Aplicando resolución y reiniciando juego…" else "Aplicando resolución y límite de FPS…"
    ) {
        val s = _state.value
        val d = s.device
        val maxHz = (d?.maxRefreshRate ?: 60f)
        val targetHz = if (s.fpsCap > 0) s.fpsCap.toFloat().coerceAtMost(maxHz) else maxHz
        optimizer.setRefreshRate(targetHz, targetHz)
        prefs.edit().putBoolean("global_res_enabled", false).apply()

        // Resolución solo interna del juego (game_overlay): nunca wm size ni wm density.
        val pkgs = targetGamePkgs()
        val n = optimizer.applyGameGraphicsIntervention(pkgs, s.resolutionScale, s.fpsCap)
        if (pkgs.isEmpty()) {
            msg("Marca al menos un juego para aplicar la resolución")
        } else if (restartGame) {
            val targetPkg = pkgs.first()
            optimizer.forceStopGame(targetPkg)
            delay(450)
            launchGame(targetPkg)
            msg("Resolución ${(s.resolutionScale * 100).toInt()}% aplicada y juego reiniciado ✓")
        } else {
            msg("Resolución ${(s.resolutionScale * 100).toInt()}% configurada en $n/${pkgs.size} juegos · DPI intacto")
        }
    }

        fun updateSaturationDraft(value: Float) {
        _state.update { it.copy(saturation = value) }
    }

    fun applySaturation(value: Float) = task("Aplicando saturación ${"%.1f".format(value)}x…") {
        val ok = optimizer.setColorSaturation(value)
        _state.update { it.copy(saturation = value, saturationCompat = ok) }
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

    fun toggleSensAntiJitter(enable: Boolean) {
        prefs.edit().putBoolean("hud_sens_antijitter", enable).apply()
        _state.update { it.copy(sensAntiJitter = enable) }
    }

    fun setSensCurveMode(mode: Int) {
        val m = mode.coerceIn(0, 1)
        prefs.edit().putInt("hud_sens_curve", m).apply()
        _state.update { it.copy(sensCurveMode = m) }
    }

    fun selectTheme(preset: VortexThemePreset) {
        prefs.edit().putString("theme_preset", preset.id).apply()
        _state.update { it.copy(themePreset = preset) }
        SoundFx.playClick()
    }

    fun dismissOnboarding() {
        prefs.edit().putBoolean("onboarding_dismissed", true).apply()
        _state.update { it.copy(onboardingDismissed = true) }
    }

    fun clearMatchSummary() {
        SessionStatsStore.clear(ctx)
        _state.update { it.copy(lastMatchSummary = null) }
    }

    fun saveProfileForGame(pkg: String, label: String) {
        val s = _state.value
        val hudX = prefs.getFloat("hud_sens_x", 1.0f)
        val hudY = prefs.getFloat("hud_sens_y", 1.0f)
        profileStore.save(
            GameProfile(
                pkg = pkg,
                textureEnabled = s.textureEnabled || s.minecraftGraphics,
                textureLevel = s.textureLevel,
                sharpPixels = s.sharpPixels,
                steppedLod = s.steppedLod,
                sensX = hudX,
                sensY = hudY,
                antiJitter = s.sensAntiJitter,
                curveMode = s.sensCurveMode,
                resolutionScale = s.resolutionScale,
                fpsCap = s.fpsCap
            )
        )
        _state.update { it.copy(savedProfilePkgs = profileStore.allSavedPackages()) }
        SoundFx.playBoost()
        msg("Perfil guardado para $label ★")
    }

    fun verifySystemState() = task("Verificando ajustes reales en el sistema…") {
        val v = optimizer.verifyActiveState()
        _state.update { it.copy(verification = v) }
        msg(if (v.angleActive) "Verificado ✓ ANGLE activo en sistema" else "Verificación completada")
    }

    fun exportShareCode(): String {
        val s = _state.value
        return PerGameProfileStore.encodeShareCode(
            VortexShareConfig(
                textureEnabled = s.textureEnabled || s.minecraftGraphics,
                textureLevel = s.textureLevel.name,
                sharpPixels = s.sharpPixels,
                steppedLod = s.steppedLod,
                sensX = s.sensX,
                sensY = s.sensY,
                hudSensX = prefs.getFloat("hud_sens_x", 1.0f),
                hudSensY = prefs.getFloat("hud_sens_y", 1.0f),
                antiJitter = s.sensAntiJitter,
                curveMode = s.sensCurveMode,
                focusCxFrac = prefs.getFloat("hud_focus_cx_frac", 0.82f),
                focusCyFrac = prefs.getFloat("hud_focus_cy_frac", 0.50f),
                focusR = prefs.getInt("hud_focus_r", 140),
                crosshairStyle = prefs.getInt("hud_xhair_style", 1),
                crosshairColorIdx = prefs.getInt("hud_xhair_color", 0),
                crosshairSize = prefs.getInt("hud_xhair_size", 50),
                crosshairOpacity = prefs.getInt("hud_xhair_opacity", 100),
                themeId = s.themePreset.id
            )
        )
    }

    fun importShareCode(code: String) {
        val cfg = PerGameProfileStore.decodeShareCode(code)
        if (cfg == null) {
            msg("Código VORTEX inválido (debe empezar por VTX1:)")
            return
        }
        val lv = runCatching { TextureLevel.valueOf(cfg.textureLevel) }.getOrDefault(TextureLevel.BLOCKS)
        val theme = VortexThemePreset.fromId(cfg.themeId)
        prefs.edit()
            .putBoolean("texture_layer_enabled", cfg.textureEnabled)
            .putString("texture_level", lv.name)
            .putBoolean("texture_sharp", cfg.sharpPixels)
            .putBoolean("texture_stepped", cfg.steppedLod)
            .putInt("sens_x", cfg.sensX)
            .putInt("sens_y", cfg.sensY)
            .putFloat("hud_sens_x", cfg.hudSensX)
            .putFloat("hud_sens_y", cfg.hudSensY)
            .putBoolean("hud_sens_antijitter", cfg.antiJitter)
            .putInt("hud_sens_curve", cfg.curveMode)
            .putFloat("hud_focus_cx_frac", cfg.focusCxFrac)
            .putFloat("hud_focus_cy_frac", cfg.focusCyFrac)
            .putInt("hud_focus_r", cfg.focusR)
            .putInt("hud_xhair_style", cfg.crosshairStyle)
            .putInt("hud_xhair_color", cfg.crosshairColorIdx)
            .putInt("hud_xhair_size", cfg.crosshairSize)
            .putInt("hud_xhair_opacity", cfg.crosshairOpacity)
            .putString("theme_preset", theme.id)
            .apply()
        _state.update {
            it.copy(
                textureEnabled = cfg.textureEnabled,
                textureLevel = lv,
                sharpPixels = cfg.sharpPixels,
                steppedLod = cfg.steppedLod,
                sensX = cfg.sensX,
                sensY = cfg.sensY,
                sensAntiJitter = cfg.antiJitter,
                sensCurveMode = cfg.curveMode,
                themePreset = theme
            )
        }
        SoundFx.playBoost()
        msg("Configuración importada ✓ (toca Guardar en Gráficos para aplicar ANGLE)")
    }

    fun checkAppUpdates() = viewModelScope.launch {
        setBusy("Buscando actualizaciones en GitHub…")
        val info = AppUpdater.checkLatest()
        _state.update { it.copy(busy = null, updateInfo = info) }
        when {
            info == null -> msg("No se pudo leer GitHub API (abre Releases manual)")
            info.isNewer -> msg("Nueva versión ${info.latestTag} disponible ✓")
            else -> msg("Ya tienes la última versión (${BuildConfig.VERSION_NAME}) ✓")
        }
    }

    fun installAppUpdate() = viewModelScope.launch {
        val info = _state.value.updateInfo
        val url = info?.apkUrl
        if (url != null) {
            setBusy("Descargando ${info.latestTag}…")
            val ok = AppUpdater.downloadAndInstall(ctx, url)
            _state.update { it.copy(busy = null) }
            if (!ok) {
                AppUpdater.openReleasesPage(ctx, info.htmlUrl)
            }
        } else {
            AppUpdater.openReleasesPage(ctx, info?.htmlUrl ?: AppUpdater.RELEASES_PAGE)
        }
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
        // Mapear 50..2000% al multiplicador tactil real (0.50x..3.50x) y sincronizar con el HUD
        fun pctToMult(pct: Int): Float = when {
            pct <= 100 -> (pct / 100f).coerceIn(0.50f, 1.0f)
            pct <= 400 -> (1.0f + ((pct - 100) / 300f) * 1.00f).coerceIn(1.0f, 2.00f)
            else -> (2.00f + ((pct - 400) / 1600f) * 1.50f).coerceIn(2.00f, 3.50f)
        }
        val multX = pctToMult(s.sensX)
        val multY = pctToMult(s.sensY)
        prefs.edit()
            .putInt("sens_x", s.sensX)
            .putInt("sens_y", s.sensY)
            .putBoolean("sens_dpi", s.sensDpiScaling)
            .putInt("manual_dp", s.manualDpWidth)
            .putBoolean("sens_active", res.ok)
            .putBoolean("hud_sens_on", true)
            .putFloat("hud_sens_x", multX)
            .putFloat("hud_sens_y", multY)
            .apply()
        val area = prefs.getInt("hud_sens_area", 2) // Der. por defecto para no afectar joystick
        val accel = prefs.getBoolean("hud_sens_accel", true)
        val antiJitter = prefs.getBoolean("hud_sens_antijitter", true)
        val curveMode = prefs.getInt("hud_sens_curve", 0).coerceIn(0, 1)
        val cx = prefs.getInt("hud_focus_cx", 0)
        val cy = prefs.getInt("hud_focus_cy", 0)
        val fr = prefs.getInt("hud_focus_r", 140)
        shizuku.configureTouch(true, area, multX, multY, accel, cx, cy, fr, d?.nativeWidth ?: 1080, d?.nativeHeight ?: 2400, antiJitter = antiJitter, curveMode = curveMode)
        shizuku.setTouchPaused(true) // El HUD lo reanuda automáticamente al entrar al juego
        _state.update { it.copy(sensActive = res.ok, lastSensResult = res) }
        val dpiMsg = res.effectiveDpWidth?.let { " · DPI: ${it} dp" } ?: " · DPI intacto"
        SoundFx.playBoost()
        msg(
            if (res.ok) "Sensibilidad real X:${"%.2f".format(Locale.US, multX)}x / Y:${"%.2f".format(Locale.US, multY)}x lista$dpiMsg"
            else "No se pudo calibrar la sensibilidad"
        )
    }

    fun resetSensitivity() = task("Restableciendo sensibilidad original…") {
        optimizer.resetSensitivityCalibration()
        shizuku.configureTouch(false, 1, 1f, 1f, false, 0, 0, 0, 0, 0)
        prefs.edit()
            .putInt("sens_x", 100)
            .putInt("sens_y", 100)
            .putBoolean("sens_active", false)
            .putBoolean("hud_sens_on", false)
            .putFloat("hud_sens_x", 1.0f)
            .putFloat("hud_sens_y", 1.0f)
            .apply()
        _state.update { it.copy(sensX = 100, sensY = 100, sensActive = false, lastSensResult = null) }
        msg("Sensibilidad táctil y DPI restaurados al valor original")
    }

    // ---------- Memoria y Batería ----------

    fun cleanRam() = task("Liberando RAM a fondo…") {
        val (killed, freedMb) = optimizer.deepCleanRam(isRoot = _state.value.shizukuUid == 0)
        _state.update { it.copy(bgLoaded = false) }
        SoundFx.playBoost()
        msg("$killed apps cerradas · ${formatFreedRam(freedMb)} libres")
    }

    fun cleanSystemJunk() = task("Eliminando basura, cachés por app y restos (SD Maid)…") {
        val r = optimizer.cleanSystemJunk()
        _state.update { it.copy(junkReport = r) }
        SoundFx.playBoost()
        msg("SD Maid OK · ${r.appCachesCleared} apps limpias · ${r.corpsesRemoved} restos · ${formatFreedRam(r.freedMb)}")
    }

    fun cleanCache() = task("Limpiando caché…") {
        optimizer.trimCaches()
        SoundFx.playBoost()
    }

    fun loadBgApps() = task("Buscando apps en segundo plano…") {
        val exclude = _state.value.selectedGames
        val apps = optimizer.listBackgroundApps(exclude = exclude)
        val freezable = optimizer.listFreezableUserApps(exclude = exclude, runningPkgs = apps.map { it.pkg }.toSet())
        _state.update { it.copy(bgApps = apps, freezableApps = freezable, bgLoaded = true) }
    }

    fun toggleBgApp(pkg: String) = _state.update { s ->
        s.copy(bgApps = s.bgApps.map { if (it.pkg == pkg) it.copy(selected = !it.selected) else it })
    }

    fun killSelectedBg() = task("Cerrando apps…") {
        val sel = _state.value.bgApps.filter { it.selected }.map { it.pkg }
        optimizer.killApps(sel)
        _state.update { s -> s.copy(bgApps = s.bgApps.filterNot { it.pkg in sel }) }
        SoundFx.playBoost()
    }

    fun killSingleBgApp(pkg: String, label: String) = task("Deteniendo $label…") {
        optimizer.killApps(listOf(pkg))
        _state.update { s -> s.copy(bgApps = s.bgApps.filterNot { it.pkg == pkg }) }
    }

    fun launchGameWithOptions(game: GameApp, withGameSpace: Boolean, enableHud: Boolean) {
        if (!withGameSpace) {
            launchGame(game.pkg)
            return
        }
        task("Iniciando ${game.label} vía VORTEX…") {
            val s = _state.value
            val customProfile = profileStore.get(game.pkg)
            optimizer.setMaxRefresh()
            optimizer.setDisableWindowBlurs(true)
            optimizer.setAggressiveRamPolicy(true)
            optimizer.setWifiLowLatency(true)
            if (customProfile != null) {
                if (customProfile.textureEnabled && customProfile.textureLevel != TextureLevel.ORIGINAL) {
                    optimizer.applyAngleTextureProfile(listOf(game.pkg), customProfile.textureLevel, customProfile.sharpPixels, customProfile.steppedLod)
                } else {
                    optimizer.setGameMode(game.pkg, GameMode.PERFORMANCE)
                }
                if (customProfile.resolutionScale < 0.99f || customProfile.fpsCap > 0) {
                    optimizer.applyGameGraphicsIntervention(listOf(game.pkg), customProfile.resolutionScale, customProfile.fpsCap)
                }
                prefs.edit()
                    .putFloat("hud_sens_x", customProfile.sensX)
                    .putFloat("hud_sens_y", customProfile.sensY)
                    .putBoolean("hud_sens_antijitter", customProfile.antiJitter)
                    .putInt("hud_sens_curve", customProfile.curveMode)
                    .apply()
            } else if (s.minecraftGraphics || s.textureEnabled) {
                optimizer.applyAngleTextureProfile(listOf(game.pkg), if (s.textureLevel == TextureLevel.ORIGINAL) TextureLevel.BLOCKS else s.textureLevel, s.sharpPixels, s.steppedLod)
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
        optimizer.applyBatteryMode(mode)
        SoundFx.playBoost()
        _state.update { it.copy(bgLoaded = false) }
    }

    fun restoreAll() = task("Restaurando todos los ajustes originales…") {
        val n = optimizer.restoreAll()
        prefs.edit().putBoolean("sens_active", false).apply()
        _state.update {
            it.copy(
                vortexActive = false,
                overdriveEnabled = false,
                coolModeEnabled = false,
                frozenAppsCount = 0,
                appOpsLockedCount = 0,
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
        val s = _state.value
        optimizer.setMaxRefresh()
        optimizer.setDisableWindowBlurs(true)
        optimizer.setAggressiveRamPolicy(true)
        optimizer.setWifiLowLatency(true)
        if (s.minecraftGraphics || s.textureEnabled) {
            optimizer.applyAngleTextureProfile(listOf(game.pkg), if (s.textureLevel == TextureLevel.ORIGINAL) TextureLevel.BLOCKS else s.textureLevel, s.sharpPixels, s.steppedLod)
        } else {
            optimizer.setGameMode(game.pkg, GameMode.PERFORMANCE)
        }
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
