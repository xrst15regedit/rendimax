package com.rendimax.app

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rendimax.app.core.BatteryMode
import com.rendimax.app.core.BgApp
import com.rendimax.app.core.BoostReport
import com.rendimax.app.core.DeviceInfoReader
import com.rendimax.app.core.DeviceProfile
import com.rendimax.app.core.GameApp
import com.rendimax.app.core.GameDetector
import com.rendimax.app.core.GameMode
import com.rendimax.app.core.MemSnapshot
import com.rendimax.app.core.Optimizer
import com.rendimax.app.core.RestoreStore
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
    val thermal: String = "Normal"
)

data class UiState(
    val device: DeviceProfile? = null,
    val shizuku: ShizukuStatus = ShizukuStatus.NOT_RUNNING,
    val shizukuUid: Int = -1,
    val mem: MemSnapshot = MemSnapshot(),
    val battery: BatterySnapshot = BatterySnapshot(),
    val games: List<GameApp> = emptyList(),
    val selectedGames: Set<String> = emptySet(),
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
    val shizuku = ShizukuManager(ctx)
    private val store = RestoreStore(ctx)
    private val optimizer = Optimizer(ctx, shizuku, store)
    private val prefs = ctx.getSharedPreferences("settings", 0)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        optimizer.logger = { line ->
            _state.update { it.copy(log = (it.log + line).takeLast(120)) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val dev = DeviceInfoReader.read(ctx)
            val games = GameDetector.detect(ctx)
            val saved = prefs.getStringSet("selected_games", null)
            val selected = saved?.intersect(games.map { it.pkg }.toSet())
                ?: games.filter { it.known }.map { it.pkg }.toSet()
            _state.update { it.copy(device = dev, games = games, selectedGames = selected) }
        }
        viewModelScope.launch {
            shizuku.status.collect { st ->
                _state.update { it.copy(shizuku = st, shizukuUid = shizuku.uid) }
            }
        }
        viewModelScope.launch {
            while (true) {
                refreshLive()
                delay(4000)
            }
        }
    }

    fun onResume() {
        shizuku.refresh()
        viewModelScope.launch { refreshLive() }
    }

    private suspend fun refreshLive() = withContext(Dispatchers.IO) {
        val mem = DeviceInfoReader.memory(ctx)
        val battery = readBattery()
        _state.update {
            it.copy(
                mem = mem,
                battery = battery,
                restorePending = store.hasPending(),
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
        val thermal = when (ctx.getSystemService(PowerManager::class.java).currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "Normal"
            PowerManager.THERMAL_STATUS_LIGHT -> "Tibio"
            PowerManager.THERMAL_STATUS_MODERATE -> "Caliente"
            PowerManager.THERMAL_STATUS_SEVERE -> "Muy caliente"
            else -> "Crítico"
        }
        return BatterySnapshot(level * 100 / scale.coerceAtLeast(1), temp, plugged, thermal)
    }

    // ---------- Utilidades ----------

    private fun msg(text: String) {
        _messages.tryEmit(text)
    }

    private fun requireShizuku(): Boolean {
        if (_state.value.shizuku != ShizukuStatus.READY) {
            msg("Primero conecta Shizuku (pestaña Ajustes o tarjeta de Inicio)")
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

    // ---------- Shizuku ----------

    fun requestShizukuPermission() = shizuku.requestPermission()

    // ---------- Acciones ----------

    fun fullBoost() = task("Activando máximo rendimiento…") {
        val s = _state.value
        val games = s.games.filter { it.pkg in s.selectedGames }
        val report = optimizer.fullBoost(games) { setBusy(it) }
        _state.update { it.copy(report = report, bgLoaded = false) }
        msg("Listo: ${report.freedMb} MB liberados, ${report.killedApps} apps cerradas")
    }

    fun maxFps() = task("Subiendo FPS…") {
        val rate = DeviceInfoReader.maxRefreshRate(ctx).toInt()
        msg(if (optimizer.setMaxRefresh()) "Pantalla fijada a $rate Hz" else "Tu sistema rechazó el cambio de Hz")
    }

    fun cleanRam() = task("Liberando RAM…") {
        val before = DeviceInfoReader.memory(ctx).availMb
        val apps = optimizer.listBackgroundApps()
        optimizer.killApps(apps.map { it.pkg })
        delay(1000)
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

    fun applyBatteryMode(mode: BatteryMode) = task("Aplicando modo ${mode.label}…") {
        val steps = optimizer.applyBatteryMode(mode)
        msg("Modo ${mode.label}: ${steps.count { it.ok }}/${steps.size} ajustes aplicados")
        _state.update { it.copy(bgLoaded = false) }
    }

    fun setTouch(ms: Int) = task("Calibrando táctil…") {
        msg(if (optimizer.setLongPressTimeout(ms)) "Pulsación larga: $ms ms" else "No se pudo aplicar")
    }

    fun restoreAll() = task("Restaurando ajustes…") {
        val n = optimizer.restoreAll()
        _state.update { it.copy(report = null) }
        msg("Ajustes originales restaurados ($n cambios revertidos)")
    }

    // ---------- Juegos ----------

    fun toggleGame(pkg: String) {
        _state.update { s ->
            val sel = if (pkg in s.selectedGames) s.selectedGames - pkg else s.selectedGames + pkg
            prefs.edit().putStringSet("selected_games", sel).apply()
            s.copy(selectedGames = sel)
        }
    }

    /** Modo rendimiento + limpieza + abre el juego. */
    fun playWithBoost(game: GameApp) = task("Preparando ${game.label}…") {
        optimizer.setMaxRefresh()
        optimizer.setFixedPerformance(true)
        optimizer.setGameMode(game.pkg, GameMode.PERFORMANCE)
        val apps = optimizer.listBackgroundApps(exclude = setOf(game.pkg))
        optimizer.killApps(apps.map { it.pkg })
        optimizer.trimCaches()
        launchGame(game.pkg)
    }

    fun optimizeGame(game: GameApp) = task("Optimizando ${game.label} (puede tardar)…") {
        msg(
            if (optimizer.optimizeGameCode(game.pkg)) "${game.label} optimizado"
            else "No se pudo optimizar ${game.label}"
        )
    }

    fun launchGame(pkg: String) {
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(it)
        }
    }

    override fun onCleared() {
        shizuku.release()
    }
}
