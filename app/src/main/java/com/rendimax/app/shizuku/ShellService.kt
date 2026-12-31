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

    private val touchEngine = TouchAmplifierEngine()

    override fun configureTouchAmplifier(
        enabled: Boolean, areaMode: Int, sensX: Float, sensY: Float, accel: Boolean,
        antiJitter: Boolean, curveMode: Int, focusCx: Int, focusCy: Int, focusR: Int, screenW: Int, screenH: Int
    ) {
        touchEngine.configure(enabled, areaMode, sensX, sensY, accel, antiJitter, curveMode, focusCx, focusCy, focusR, screenW, screenH)
    }

    override fun setTouchAmplifierPaused(paused: Boolean) {
        touchEngine.setPaused(paused)
    }

    override fun destroy() {
        touchEngine.stop()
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
