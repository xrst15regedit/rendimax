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

/**
 * Gestiona la vinculación con Shizuku: detecta si está instalado/activo,
 * pide el permiso y conecta el servicio privilegiado que ejecuta comandos.
 */
class ShizukuManager(private val ctx: Context) : Shell {

    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    /** 0 = root, 2000 = ADB/shell, -1 = desconocido. */
    @Volatile
    var uid: Int = -1
        private set

    private val service = MutableStateFlow<IShellService?>(null)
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

    fun refresh() {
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

    override suspend fun exec(command: String): ShellResult = withContext(Dispatchers.IO) {
        var s = service.value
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
            ShellResult(-1, e.message ?: "error")
        }
    }

    fun release() {
        Shizuku.removeBinderReceivedListener(binderReceived)
        Shizuku.removeBinderDeadListener(binderDead)
        Shizuku.removeRequestPermissionResultListener(permissionListener)
    }
}
