package com.rendimax.app.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.rendimax.app.BuildConfig
import com.rendimax.app.IShellService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.lang.reflect.Method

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
 * Usa doble motor:
 * 1. UserService (`ShellService`) para velocidad máxima y TouchAmplifierEngine.
 * 2. Fallback directo (`Shizuku.newProcess`) cuando el fabricante (ej. Motorola G06 / gama baja)
 *    demora o bloquea el arranque del proceso `:shell`, evitando que la app se quede colgada en "Conectando…".
 */
class ShizukuManager private constructor(private val ctx: Context) : Shell {

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    /** 0 = root, 2000 = ADB/shell, -1 = desconocido. */
    @Volatile
    var uid: Int = -1
        private set

    private val service = MutableStateFlow<IShellService?>(null)
    @Volatile
    private var binding = false
    @Volatile
    private var directReady = false

    private val permissionRequestCode = 4242

    private val newProcessMethod: Method? by lazy {
        try {
            Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }
        } catch (_: Throwable) {
            null
        }
    }

    private val binderReceived = Shizuku.OnBinderReceivedListener { refresh() }
    private val binderDead = Shizuku.OnBinderDeadListener {
        service.value = null
        binding = false
        directReady = false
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
        status.value == ShizukuStatus.READY && service.value == null && directReady -> "Shizuku Directo (uid 2000)"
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
                !Shizuku.pingBinder() -> {
                    directReady = false
                    if (isInstalled()) ShizukuStatus.NOT_RUNNING else ShizukuStatus.NOT_INSTALLED
                }

                Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> {
                    directReady = false
                    ShizukuStatus.NO_PERMISSION
                }

                service.value != null -> ShizukuStatus.READY
                directReady -> {
                    bind()
                    ShizukuStatus.READY
                }
                else -> {
                    bind()
                    probeDirectFallbackAsync()
                    ShizukuStatus.CONNECTING
                }
            }
        } catch (_: Throwable) {
            directReady = false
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

    /**
     * Si el UserService tarda más de 1.2s (común en Motorola G06 / gama baja), prueba ejecución
     * directa vía `Shizuku.newProcess` para marcar READY de inmediato y no dejar colgada la UI.
     */
    private fun probeDirectFallbackAsync() {
        bgScope.launch {
            delay(1200L)
            if (service.value != null) return@launch
            if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) return@launch
            val probe = execDirect("echo ok")
            if (probe.ok) {
                directReady = true
                binding = false
                refresh()
            } else {
                // Si el bind previo se quedó colgado, limpiar y reintentar una vez
                try { Shizuku.unbindUserService(userServiceArgs, connection, true) } catch (_: Throwable) {}
                binding = false
                bind()
            }
        }
    }

    fun requestPermission() {
        try {
            if (Shizuku.pingBinder()) Shizuku.requestPermission(permissionRequestCode)
        } catch (_: Throwable) {
        }
    }

    private fun execDirect(command: String): ShellResult {
        return try {
            val m = newProcessMethod ?: return ShellResult(-1, "newProcess no disponible")
            val proc = m.invoke(null, arrayOf("sh", "-c", command), null, null) as? Process
                ?: return ShellResult(-1, "No se pudo iniciar proceso Shizuku")
            val stdout = proc.inputStream.bufferedReader().readText()
            val stderr = proc.errorStream.bufferedReader().readText()
            val code = proc.waitFor()
            val combined = if (stderr.isBlank()) stdout else if (stdout.isBlank()) stderr else "$stdout\n$stderr"
            ShellResult(code, combined)
        } catch (e: Throwable) {
            ShellResult(-1, e.cause?.message ?: e.message ?: "error directo")
        }
    }

    /**
     * Garantiza que Shizuku esté listo antes de ejecutar una tarea: intenta enlazar UserService
     * rápido (1.5s) y, si el OEM bloquea o demora `:shell`, pasa automáticamente a modo directo.
     */
    suspend fun ensureConnected(timeoutMs: Long = 1500L): Boolean = withContext(Dispatchers.IO) {
        val cur = service.value
        if (cur != null && cur.asBinder().isBinderAlive) {
            if (_status.value != ShizukuStatus.READY) refresh()
            return@withContext true
        }
        if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            directReady = false
            refresh()
            return@withContext false
        }
        service.value = null
        binding = false
        bind()
        val bound = withTimeoutOrNull(timeoutMs) { service.filterNotNull().first() }
        if (bound != null && bound.asBinder().isBinderAlive) {
            refresh()
            return@withContext true
        }
        val direct = execDirect("echo ok")
        if (direct.ok) {
            directReady = true
            binding = false
            refresh()
            return@withContext true
        }
        binding = false
        false
    }

    override suspend fun exec(command: String): ShellResult = withContext(Dispatchers.IO) {
        var s = service.value
        if (s != null && !s.asBinder().isBinderAlive) {
            service.value = null
            binding = false
            s = null
        }
        if (s != null) {
            try {
                val raw = s.exec(command)
                val nl = raw.indexOf('\n')
                return@withContext if (nl < 0) ShellResult(-1, raw)
                else ShellResult(raw.substring(0, nl).trim().toIntOrNull() ?: -1, raw.substring(nl + 1))
            } catch (_: Throwable) {
                service.value = null
                binding = false
            }
        }
        if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            return@withContext ShellResult(-1, "Shizuku no está listo")
        }
        // Fallback inmediato vía Shizuku.newProcess + intento en segundo plano de re-enlazar UserService
        bind()
        val direct = execDirect(command)
        if (direct.ok || directReady) {
            directReady = true
            return@withContext direct
        }
        val retrySvc = withTimeoutOrNull(3500L) { service.filterNotNull().first() }
            ?: return@withContext direct
        try {
            val raw = retrySvc.exec(command)
            val nl = raw.indexOf('\n')
            if (nl < 0) ShellResult(-1, raw)
            else ShellResult(raw.substring(0, nl).trim().toIntOrNull() ?: -1, raw.substring(nl + 1))
        } catch (e2: Throwable) {
            ShellResult(-1, e2.message ?: "error")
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
