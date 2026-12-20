package com.rendimax.app.core

import java.util.Locale

enum class PlayStyle(val label: String) {
    AGGRESSIVE("Agresivo"),
    BALANCED("Equilibrado"),
    PRECISE("Preciso")
}

data class SensitivityPreset(val values: List<Pair<String, Int>>)

/**
 * Sugerencia de sensibilidad (punto de partida) para juegos de disparos como Free Fire.
 * No modifica el juego: son valores recomendados que el jugador copia en los ajustes del juego.
 */
object SensitivityGenerator {

    fun generate(tier: DeviceTier, style: PlayStyle, refreshRate: Float): SensitivityPreset {
        // Gama baja: menos FPS/respuesta táctil => sensibilidad un poco más alta.
        val base = when (tier) {
            DeviceTier.LOW -> 92
            DeviceTier.MID -> 88
            DeviceTier.MID_HIGH -> 84
            DeviceTier.HIGH -> 80
        }
        val styleAdj = when (style) {
            PlayStyle.AGGRESSIVE -> 8
            PlayStyle.BALANCED -> 0
            PlayStyle.PRECISE -> -10
        }
        // Pantallas de alta frecuencia permiten movimientos más finos.
        val hzAdj = if (refreshRate >= 120f) -3 else 0
        val general = (base + styleAdj + hzAdj).coerceIn(10, 100)
        fun v(delta: Int) = (general + delta).coerceIn(10, 100)
        val scopeAdj = if (style == PlayStyle.PRECISE) 4 else 0
        return SensitivityPreset(
            listOf(
                "General" to general,
                "Punto rojo" to v(-3 + scopeAdj),
                "Mira 2x" to v(-8 + scopeAdj),
                "Mira 4x" to v(-12 + scopeAdj),
                "Mira AWM" to (if (style == PlayStyle.AGGRESSIVE) 55 else 45),
                "Mira libre" to 60
            )
        )
    }

    fun refreshLabel(hz: Float) = String.format(Locale.US, "%.0f Hz", hz)
}
