package com.rendimax.app.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import com.rendimax.app.R
import com.rendimax.app.core.DeviceInfoReader
import com.rendimax.app.core.GameMode
import com.rendimax.app.core.Optimizer
import com.rendimax.app.core.RestoreStore
import com.rendimax.app.shizuku.ShizukuManager
import com.rendimax.app.shizuku.ShizukuStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Servicio ligero Auto-Boost + Escalado Dinámico por Juego:
 * - Detecta vía Shizuku cuando abres uno de tus juegos seleccionados.
 * - Aplica automáticamente optimización, escalado real de búfer (Textura Ligera / Minecraft) y HUD flotante.
 * - Protege la pantalla de bloqueo de Samsung One UI mediante `Mutex` + verificación `isInteractive`
 *   + restauración garantizada al salir del juego, apagar pantalla o detener el servicio.
 */
class GameWatcherService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scaleMutex = Mutex()
    private lateinit var shizuku: ShizukuManager
    private lateinit var store: RestoreStore
    private lateinit var optimizer: Optimizer
    private var powerManager: PowerManager? = null

    private var activeGamePkg: String? = null
    private var missCount = 0
    @Volatile
    private var perGameScaleApplied = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                if (perGameScaleApplied || store.getFlag(RestoreStore.FLAG_WM_SIZE)) {
                    cleanupScope.launch { resetDisplayScaleSafe() }
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        shizuku = ShizukuManager.getInstance(applicationContext)
        store = RestoreStore(applicationContext)
        optimizer = Optimizer(applicationContext, shizuku, store)
        powerManager = getSystemService(PowerManager::class.java)
        registerReceiver(
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            Context.RECEIVER_NOT_EXPORTED
        )
        startForegroundNotif()
        _isRunning.value = true

        scope.launch {
            while (isActive) {
                delay(2000L)
                if (shizuku.status.value != ShizukuStatus.READY) {
                    shizuku.refresh()
                    continue
                }
                val prefs = getSharedPreferences("settings", 0)
                val watched = prefs.getStringSet("selected_games", emptySet()).orEmpty()
                if (watched.isEmpty()) continue

                val fg = optimizer.getForegroundPackage() ?: continue
                if (fg in watched) {
                    missCount = 0
                    val wantScale = prefs.getBoolean("per_game_scale_enabled", false)
                    val scaleVal = prefs.getFloat("per_game_scale_value", 1.0f)
                    val sharp = prefs.getBoolean("per_game_sharp", true)
                    if (wantScale && scaleVal < 0.99f && !perGameScaleApplied) {
                        scaleMutex.withLock {
                            if (powerManager?.isInteractive != false && !perGameScaleApplied) {
                                val dev = DeviceInfoReader.read(applicationContext)
                                if (optimizer.applyGlobalScreenResolution(
                                        scale = scaleVal,
                                        nativeW = dev.nativeWidth,
                                        nativeH = dev.nativeHeight,
                                        nativeDpi = dev.nativeDensityDpi,
                                        alignMultiple = if (sharp) 8 else 4
                                    )
                                ) {
                                    perGameScaleApplied = true
                                }
                            }
                        }
                    }
                    if (activeGamePkg != fg) {
                        activeGamePkg = fg
                        applyAutoBoostFor(fg)
                    }
                } else {
                    // Al salir del juego (incluso al volver a VORTEX), restaurar resolución nativa de inmediato
                    if (perGameScaleApplied) {
                        resetDisplayScaleSafe()
                    }
                    if (activeGamePkg != null && fg != packageName) {
                        missCount++
                        if (missCount >= 2) {
                            activeGamePkg = null
                            missCount = 0
                            restoreAfterGame()
                        }
                    }
                }
            }
        }
    }

    private suspend fun resetDisplayScaleSafe() {
        scaleMutex.withLock {
            val prefs = getSharedPreferences("settings", 0)
            if (!prefs.getBoolean("global_res_enabled", false)) {
                val dev = DeviceInfoReader.read(applicationContext)
                withTimeoutOrNull(3000L) {
                    optimizer.applyGlobalScreenResolution(
                        scale = 1.0f,
                        nativeW = dev.nativeWidth,
                        nativeH = dev.nativeHeight,
                        nativeDpi = dev.nativeDensityDpi
                    )
                }
            }
            perGameScaleApplied = false
        }
    }

    private suspend fun applyAutoBoostFor(pkg: String) {
        optimizer.setMaxRefresh()
        optimizer.setDisableWindowBlurs(true)
        optimizer.setAggressiveRamPolicy(true)
        optimizer.setWifiLowLatency(true)
        optimizer.setGameMode(pkg, GameMode.PERFORMANCE)
        val apps = optimizer.listBackgroundApps(exclude = setOf(pkg))
        optimizer.killApps(apps.map { it.pkg })
        if (!Settings.canDrawOverlays(this)) {
            optimizer.grantOverlayPermission()
            delay(200)
        }
        if (Settings.canDrawOverlays(this) && !HudOverlayService.isRunning.value) {
            HudOverlayService.start(this)
        }
    }

    private suspend fun restoreAfterGame() {
        if (HudOverlayService.isRunning.value) {
            HudOverlayService.stop(this)
        }
        optimizer.restoreAll()
    }

    private fun startForegroundNotif() {
        val chId = "vortex_autoboost"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(chId, "VORTEX Auto-Boost", NotificationManager.IMPORTANCE_LOW)
        )
        val n = Notification.Builder(this, chId)
            .setContentTitle("VORTEX Auto-Boost y Escalado activo")
            .setContentText("Aplica optimización y Textura Ligera al abrir tu juego; restaura al salir")
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setOngoing(true)
            .build()
        startForeground(1002, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    override fun onDestroy() {
        _isRunning.value = false
        try {
            unregisterReceiver(screenOffReceiver)
        } catch (_: Exception) {
        }
        if (perGameScaleApplied || store.getFlag(RestoreStore.FLAG_WM_SIZE)) {
            val prefs = getSharedPreferences("settings", 0)
            if (!prefs.getBoolean("global_res_enabled", false)) {
                cleanupScope.launch {
                    withTimeoutOrNull(3000L) {
                        val r = shizuku.exec("wm size reset; wm density reset")
                        if (r.ok) {
                            store.setFlag(RestoreStore.FLAG_WM_SIZE, false)
                            store.setFlag(RestoreStore.FLAG_WM_DENSITY, false)
                        }
                    }
                }
            }
            perGameScaleApplied = false
        }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, GameWatcherService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, GameWatcherService::class.java))
        }
    }
}
