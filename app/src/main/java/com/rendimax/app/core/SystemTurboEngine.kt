package com.rendimax.app.core

import kotlinx.coroutines.delay

data class TurboReport(
    val hibernatedCount: Int,
    val freedMb: Long,
    val steps: List<StepResult>
)

/**
 * Motor interno de optimización profunda integrado dentro de VORTEX
 * (combina técnicas estilo Brevent + Game Interventions + Red Gamer + fstrim
 * directamente vía Shizuku sin necesidad de instalar apps externas aparte).
 */
class SystemTurboEngine(
    private val optimizer: Optimizer
) {
    /**
     * Hiberna apps en segundo plano al estilo Brevent: las detiene y las mueve
     * temporalmente a standby bucket `restricted` + `RUN_ANY_IN_BACKGROUND ignore`
     * para que NO vuelvan a abrirse solas mientras juegas.
     * Al restaurar VORTEX, todas regresan a su estado normal automáticamente.
     */
    suspend fun hibernateBackgroundApps(excludePkgs: Set<String>): Int {
        val apps = optimizer.listBackgroundApps(exclude = excludePkgs)
        val pkgs = apps.map { it.pkg }
        if (pkgs.isEmpty()) return 0
        optimizer.restrictBackground(pkgs)
        optimizer.killApps(pkgs)
        return pkgs.size
    }

    /**
     * Ejecuta los 5 motores internos de VORTEX en cadena:
     * 1. Hibernador de apps en 2º plano (estilo Brevent)
     * 2. Motor GPU / Blurs off / Hz Máximos
     * 3. Motor de Red Baja Latencia (Wi-Fi + bloqueo 2º plano)
     * 4. Motor de Almacenamiento (fstrim + trim-caches)
     * 5. Motor Game Mode Performance en juegos seleccionados
     */
    suspend fun runFullTurboSuite(
        games: List<GameApp>,
        memBeforeMb: Long,
        readMemAfter: () -> Long,
        onStep: (String) -> Unit
    ): TurboReport {
        val steps = mutableListOf<StepResult>()
        val pkgs = games.map { it.pkg }
        var hibernated = 0

        suspend fun step(name: String, block: suspend () -> Boolean) {
            onStep(name)
            val ok = try { block() } catch (_: Exception) { false }
            steps += StepResult(name, ok)
        }

        step("Motor Hibernación (Brevent): congelar apps 2º plano") {
            hibernated = hibernateBackgroundApps(pkgs.toSet())
            true
        }
        step("Motor GPU: Hz máximos y blurs desactivados") {
            optimizer.setMaxRefresh() && optimizer.setDisableWindowBlurs(true)
        }
        step("Motor CPU: rendimiento fijo y procesos en caché = 4") {
            optimizer.setFixedPerformance(true) || optimizer.setAggressiveRamPolicy(true)
        }
        step("Motor Red: Wi-Fi baja latencia y bloqueo datos 2º plano") {
            optimizer.setWifiLowLatency(true) || optimizer.setRestrictBackgroundData(true)
        }
        if (pkgs.isNotEmpty()) {
            step("Motor Game API: modo Rendimiento en ${pkgs.size} juegos") {
                optimizer.setGamesMode(pkgs, GameMode.PERFORMANCE) > 0
            }
        }
        step("Motor Almacenamiento: fstrim + limpieza caché") {
            optimizer.runFstrim() || optimizer.trimCaches()
        }

        onStep("Calculando RAM liberada…")
        delay(800)
        val freed = (readMemAfter() - memBeforeMb).coerceAtLeast(0L)
        return TurboReport(hibernated, freed, steps)
    }
}
