package com.rendimax.app.core

import android.content.Context
import kotlin.math.max
import kotlin.math.roundToInt

data class MatchSummary(
    val gamePkg: String,
    val gameLabel: String,
    val avgFps: Int,
    val low1PctFps: Int,
    val peakTempC: Float,
    val durationSec: Int,
    val finishedAtMs: Long
)

/**
 * Registra métricas reales de partida desde el HUD (FPS promedio, bajón mínimo 1% low,
 * temperatura pico y duración) para mostrar un Resumen Post-Partida en Inicio.
 */
object SessionStatsStore {

    fun computeSummary(
        gamePkg: String,
        gameLabel: String,
        fpsSamples: List<Int>,
        peakTempC: Float,
        durationSec: Int,
        finishedAtMs: Long = System.currentTimeMillis()
    ): MatchSummary? {
        val valid = fpsSamples.filter { it > 0 }
        if (valid.isEmpty() || durationSec < 10) return null
        val avg = valid.average().roundToInt()
        val sorted = valid.sorted()
        val lowIdx = max(0, (sorted.size * 0.05).toInt())
        val low1 = sorted[lowIdx]
        return MatchSummary(
            gamePkg = gamePkg,
            gameLabel = gameLabel,
            avgFps = avg,
            low1PctFps = low1,
            peakTempC = peakTempC,
            durationSec = durationSec,
            finishedAtMs = finishedAtMs
        )
    }

    fun save(ctx: Context, summary: MatchSummary) {
        ctx.getSharedPreferences("session_stats", Context.MODE_PRIVATE).edit()
            .putString("pkg", summary.gamePkg)
            .putString("label", summary.gameLabel)
            .putInt("avg", summary.avgFps)
            .putInt("low", summary.low1PctFps)
            .putFloat("temp", summary.peakTempC)
            .putInt("dur", summary.durationSec)
            .putLong("ts", summary.finishedAtMs)
            .apply()
    }

    fun loadLatest(ctx: Context): MatchSummary? {
        val p = ctx.getSharedPreferences("session_stats", Context.MODE_PRIVATE)
        val ts = p.getLong("ts", 0L)
        if (ts == 0L) return null
        return MatchSummary(
            gamePkg = p.getString("pkg", "") ?: "",
            gameLabel = p.getString("label", "Juego") ?: "Juego",
            avgFps = p.getInt("avg", 60),
            low1PctFps = p.getInt("low", 50),
            peakTempC = p.getFloat("temp", 36f),
            durationSec = p.getInt("dur", 0),
            finishedAtMs = ts
        )
    }

    fun clear(ctx: Context) {
        ctx.getSharedPreferences("session_stats", Context.MODE_PRIVATE).edit().clear().apply()
    }
}
