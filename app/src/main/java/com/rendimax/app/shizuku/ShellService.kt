package com.rendimax.app.shizuku

import android.content.Context
import com.rendimax.app.IShellService
import kotlin.system.exitProcess

/**
 * Se ejecuta dentro del proceso privilegiado de Shizuku (shell/ADB o root).
 * Shizuku la instancia por reflexión, por eso necesita constructor vacío.
 */
class ShellService() : IShellService.Stub() {

    @Suppress("unused")
    constructor(context: Context) : this()

    override fun destroy() {
        exitProcess(0)
    }

    override fun exec(command: String): String {
        return try {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText()
            val code = process.waitFor()
            "$code\n$output"
        } catch (e: Exception) {
            "-1\n${e.message}"
        }
    }
}
