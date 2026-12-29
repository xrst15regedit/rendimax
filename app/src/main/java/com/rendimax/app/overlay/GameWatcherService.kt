package com.rendimax.app.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.provider.Settings
import com.rendimax.app.R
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

/**
 * Servicio ligero Auto-Boost:
 * Detecta vía Shizuku cuando abres uno de tus juegos seleccionados, aplica automáticamente
 * optimización + HUD flotante, y restaura el teléfono automáticamente al cerrar el juego.
 */
class GameWatcherService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var shizuku: ShizukuManager
    private lateinit var store: RestoreStore
    private lateinit var optimizer: Optimizer

    private var activeGamePkg: String? = null
    private var missCount = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        shizuku = ShizukuManager.getInstance(applicationContext)
        store = RestoreStore(applicationContext)
        optimizer = Optimizer(applicationContext, shizuku, store)
        startForegroundNotif()
        _isRunning.value = true

        scope.launch {
            while (isActive) {
                delay(3000L)
                if (shizuku.status.value != ShizukuStatus.READY) {
                    shizuku.refresh()
                    continue
                }
                val watched = getSharedPreferences("settings", 0)
                    .getStringSet("selected_games", emptySet())
                    .orEmpty()
                if (watched.isEmpty()) continue

                val fg = optimizer.getForegroundPackage() ?: continue
                if (fg in watched) {
                    missCount = 0
                    if (activeGamePkg != fg) {
                        activeGamePkg = fg
                        applyAutoBoostFor(fg)
                    }
                } else if (activeGamePkg != null && fg != packageName) {
                    missCount++
                    // Tras ~6 segundos fuera del juego, restaura automáticamente
                    if (missCount >= 2) {
                        activeGamePkg = null
                        missCount = 0
                        restoreAfterGame()
                    }
                }
            }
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
            .setContentTitle("VORTEX Auto-Boost activo")
            .setContentText("Optimiza y lanza el HUD al abrir tus juegos; restaura al salir")
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setOngoing(true)
            .build()
        startForeground(1002, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    override fun onDestroy() {
        _isRunning.value = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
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
