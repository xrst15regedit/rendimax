package com.rendimax.app.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.rendimax.app.BuildConfig
import com.rendimax.app.IShellService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

data class ShellResult(val code: Int, val out: String) {
    val ok: Boolean get() = code == 0
}

/** Abstracción para ejecutar comandos de shell con privilegios. */
interface Shell {
    suspend fun exec(command: String): ShellResult
}

enum class ShizukuStatus { NOT_INSTALLED, NOT_RUNNING, NO_PERMISSION, CONNECTING, READY }

const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
const val DHIZUKU_PACKAGE = "com.rosan.dhizuku"

/**
 * Singleton de proceso que gestiona la vinculación con Shizuku.
 * Compartido entre MainViewModel, HudOverlayService y GameWatcherService para evitar
 * colisiones de UserService o desconexiones silenciosas del HUD en juego.
 */
class ShizukuManager private constructor(private val ctx: Context) : Shell {

    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    /** 0 = root, 2000 = ADB/shell, -1 = desconocido. */
    @Volatile
    var uid: Int = -1
        private set

    private val service = MutableStateFlow<IShellService?>(null)
    @Volatile
    private var binding = false

    private val permissionRequestCode = 4242

    private val binderReceived = Shizuku.OnBinderReceivedListener { refresh() }
    private val binderDead = Shizuku.OnBinderDeadListener {
        service.value = null
        binding = false
        refresh()
    }
    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener { _, _ -> refresh() }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service.value = binder?.let { IShellService.Stub.asInterface(it) }
            binding = false
            refresh()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service.value = null
            binding = false
            refresh()
        }

        override fun onBindingDied(name: ComponentName?) {
            service.value = null
            binding = false
            refresh()
        }

        override fun onNullBinding(name: ComponentName?) {
            service.value = null
            binding = false
        }
    }

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(ctx.packageName, ShellService::class.java.name))
            .daemon(false)
            .processNameSuffix("shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    init {
        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Shizuku.addRequestPermissionResultListener(permissionListener)
        refresh()
    }

    fun isInstalled(): Boolean = try {
        ctx.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun isDhizukuInstalled(): Boolean = try {
        ctx.packageManager.getPackageInfo(DHIZUKU_PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun backendLabel(): String = when {
        status.value == ShizukuStatus.READY && uid == 0 -> "Sui / Root (uid 0)"
        status.value == ShizukuStatus.READY && isDhizukuInstalled() -> "Shizuku ADB + Dhizuku"
        status.value == ShizukuStatus.READY -> "Shizuku ADB (uid 2000)"
        isDhizukuInstalled() -> "Dhizuku detectado (inicia Shizuku)"
        else -> "Sin backend activo"
    }

    fun refresh() {
        val current = service.value
        if (current != null && !current.asBinder().isBinderAlive) {
            service.value = null
            binding = false
        }
        val newStatus = try {
            when {
                !Shizuku.pingBinder() ->
                    if (isInstalled()) ShizukuStatus.NOT_RUNNING else ShizukuStatus.NOT_INSTALLED

                Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED ->
                    ShizukuStatus.NO_PERMISSION

                service.value != null -> ShizukuStatus.READY
                else -> {
                    bind()
                    ShizukuStatus.CONNECTING
                }
            }
        } catch (_: Throwable) {
            ShizukuStatus.NOT_RUNNING
        }
        if (newStatus == ShizukuStatus.READY || newStatus == ShizukuStatus.CONNECTING) {
            uid = try { Shizuku.getUid() } catch (_: Throwable) { -1 }
        }
        _status.value = newStatus
    }

    @Synchronized
    private fun bind() {
        if (binding) return
        binding = true
        try {
            Shizuku.bindUserService(userServiceArgs, connection)
        } catch (_: Throwable) {
            binding = false
        }
    }

    fun requestPermission() {
        try {
            if (Shizuku.pingBinder()) Shizuku.requestPermission(permissionRequestCode)
        } catch (_: Throwable) {
        }
    }

    /**
     * Garantiza que el servicio privilegiado de Shizuku esté enlazado antes de ejecutar una tarea.
     * En equipos como Motorola G06, Android puede tardar unos segundos en enlazar el UserService
     * o dormirlo en segundo plano; esto lo re-enlaza automáticamente sin rechazar el toque.
     */
    suspend fun ensureConnected(timeoutMs: Long = 5000L): Boolean = withContext(Dispatchers.IO) {
        val cur = service.value
        if (cur != null && cur.asBinder().isBinderAlive) {
            if (_status.value != ShizukuStatus.READY) refresh()
            return@withContext true
        }
        service.value = null
        binding = false
        refresh()
        if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            return@withContext false
        }
        val bound = withTimeoutOrNull(timeoutMs) { service.filterNotNull().first() }
        if (bound != null && bound.asBinder().isBinderAlive) {
            refresh()
            true
        } else {
            binding = false
            false
        }
    }

    override suspend fun exec(command: String): ShellResult = withContext(Dispatchers.IO) {
        var s = service.value
        if (s != null && !s.asBinder().isBinderAlive) {
            service.value = null
            binding = false
            s = null
        }
        if (s == null) {
            refresh()
            s = withTimeoutOrNull(6000) { service.filterNotNull().first() }
        }
        if (s == null) return@withContext ShellResult(-1, "Shizuku no está listo")
        try {
            val raw = s.exec(command)
            val nl = raw.indexOf('\n')
            if (nl < 0) ShellResult(-1, raw)
            else ShellResult(raw.substring(0, nl).trim().toIntOrNull() ?: -1, raw.substring(nl + 1))
        } catch (e: Throwable) {
            // Si el servicio murió en medio de la llamada, reintentar una vez tras reconectar
            service.value = null
            binding = false
            refresh()
            val retrySvc = withTimeoutOrNull(4000) { service.filterNotNull().first() }
                ?: return@withContext ShellResult(-1, e.message ?: "error")
            try {
                val raw = retrySvc.exec(command)
                val nl = raw.indexOf('\n')
                if (nl < 0) ShellResult(-1, raw)
                else ShellResult(raw.substring(0, nl).trim().toIntOrNull() ?: -1, raw.substring(nl + 1))
            } catch (e2: Throwable) {
                ShellResult(-1, e2.message ?: "error")
            }
        }
    }

    /** Configura el amplificador tactil (corre dentro del proceso Shizuku). */
    suspend fun configureTouch(
        enabled: Boolean, areaMode: Int, sensX: Float, sensY: Float, accel: Boolean,
        cx: Int, cy: Int, r: Int, w: Int, h: Int, antiJitter: Boolean = false, curveMode: Int = 0
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val s = service.value ?: return@withContext false
            s.configureTouchAmplifier(enabled, areaMode, sensX, sensY, accel, antiJitter, curveMode, cx, cy, r, w, h)
            true
        } catch (_: Throwable) { false }
    }

    suspend fun setTouchPaused(paused: Boolean) = withContext(Dispatchers.IO) {
        try { service.value?.setTouchAmplifierPaused(paused) } catch (_: Throwable) {}
    }

    /** Mantenido por compatibilidad; el singleton vive mientras el proceso esté activo. */
    fun release() {
        // No-op: nunca desconectar el binder compartido mientras HUD o Auto-Boost puedan usarlo.
    }

    companion object {
        @Volatile
        private var INSTANCE: ShizukuManager? = null

        fun getInstance(context: Context): ShizukuManager =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: ShizukuManager(context.applicationContext).also { INSTANCE = it }
            }
    }
}
