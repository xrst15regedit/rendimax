package com.rendimax.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rendimax.app.MainViewModel
import com.rendimax.app.UiState
import com.rendimax.app.core.AnimationPreset
import com.rendimax.app.core.GameMode
import com.rendimax.app.core.QuickPowerProfile
import com.rendimax.app.shizuku.SHIZUKU_PACKAGE
import com.rendimax.app.shizuku.ShizukuStatus
import java.util.Locale

fun openShizuku(ctx: Context) {
    val launch = ctx.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
    if (launch != null) ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

fun downloadShizuku(ctx: Context) {
    ctx.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

fun openDeveloperSettings(ctx: Context) {
    ctx.startActivity(
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

@Composable
fun ShizukuCard(s: UiState, vm: MainViewModel) {
    val ctx = LocalContext.current
    val (title, body, color) = when (s.shizuku) {
        ShizukuStatus.READY -> Triple(
            "Shizuku vinculado",
            "Modo " + (if (s.shizukuUid == 0) "Root" else "ADB/Shell") + " · Control total activo",
            Neon
        )
        ShizukuStatus.CONNECTING -> Triple("Conectando…", "Enlazando con el servicio privilegiado de Shizuku", Cyan)
        ShizukuStatus.NO_PERMISSION -> Triple("Falta el permiso", "Shizuku está activo. Concede el permiso a RendiMax.", Warn)
        ShizukuStatus.NOT_RUNNING -> Triple("Shizuku detenido", "Ábrelo y pulsa “Iniciar” (Depuración inalámbrica).", Warn)
        ShizukuStatus.NOT_INSTALLED -> Triple("Shizuku no instalado", "Necesario para aplicar ajustes profundos sin root.", Danger)
    }
    Panel(accent = color) {
        Text(title, color = color, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when (s.shizuku) {
            ShizukuStatus.NO_PERMISSION -> Button(onClick = vm::requestShizukuPermission) { Text("Conceder permiso") }
            ShizukuStatus.NOT_RUNNING -> Button(onClick = { openShizuku(ctx) }) { Text("Abrir Shizuku") }
            ShizukuStatus.NOT_INSTALLED -> Button(onClick = { downloadShizuku(ctx) }) { Text("Descargar Shizuku") }
            else -> {}
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(s: UiState, vm: MainViewModel, goTo: (Tab) -> Unit) {
    val d = s.device
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("RendiMax PRO", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Neon)
                Text(
                    "Game Space & Optimizador Shizuku",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = vm::toggleHudOverlay,
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Filled.Layers, null, tint = if (s.hudRunning) Neon else Cyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(if (s.hudRunning) "HUD ON" else "HUD Juego", fontSize = 12.sp)
            }
        }

        // Tarjeta de hardware reconocido con precisión
        Panel(title = d?.displayName ?: "Detectando dispositivo…", accent = Cyan) {
            if (d != null) {
                KeyValue("Marca / Modelo", "${d.brand} · ${d.model}")
                KeyValue("Android", "Android ${d.androidVersion} (API ${d.sdk})")
                val cpuExtra = if (d.cpuMaxGhz > 0f) {
                    String.format(Locale.US, " · %d núcleos (%.2f GHz)", d.cpuCores, d.cpuMaxGhz)
                } else " · ${d.cpuCores} núcleos"
                KeyValue("Procesador", d.soc)
                KeyValue("GPU", d.gpu)
                KeyValue("Arquitectura CPU", cpuExtra.removePrefix(" · "))
                val zramLabel = if (d.zramMb >= 512) {
                    String.format(Locale.US, " + %.0f GB Virtual", d.zramMb / 1024f)
                } else ""
                KeyValue("Memoria RAM", "${d.ramCommercialGb} GB$zramLabel")
                KeyValue("Almacenamiento", "${d.storageCommercialGb} GB")
                KeyValue("Pantalla", "${d.nativeWidth}×${d.nativeHeight} · hasta ${d.maxRefreshRate.toInt()} Hz")
                KeyValue("Categoría", d.tier.label)
            }
        }

        ShizukuCard(s, vm)

        // Monitoreo en tiempo real (RAM %, CPU %, Almacenamiento %, Temperatura)
        Panel(title = "Monitoreo en Tiempo Real") {
            LiveMeter(
                title = "RAM",
                rightText = "${s.mem.usedPercent}% · ${s.mem.usedMb}/${s.mem.totalMb} MB (${s.mem.availMb} MB libres)",
                fraction = s.mem.usedFraction,
                color = if (s.mem.usedPercent > 85) Danger else Neon
            )
            Spacer(Modifier.height(4.dp))
            val mhzInfo = if (s.cpu.currentMhz > 0) "${s.cpu.currentMhz} MHz" else "${s.cpu.cores} núcleos"
            LiveMeter(
                title = "CPU",
                rightText = "${s.cpu.usagePercent}% · $mhzInfo · ${"%.1f".format(s.battery.tempC)} °C",
                fraction = s.cpu.usageFraction,
                color = if (s.cpu.usagePercent > 85) Warn else Cyan
            )
            Spacer(Modifier.height(4.dp))
            LiveMeter(
                title = "Almacenamiento",
                rightText = String.format(
                    Locale.US,
                    "%d%% · %.1f / %.0f GB (%.1f GB libres)",
                    s.storage.usedPercent, s.storage.usedGb, s.storage.totalGb, s.storage.freeGb
                ),
                fraction = s.storage.usedFraction,
                color = if (s.storage.usedPercent > 90) Danger else Neon
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Monitor Flotante al Jugar (HUD)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(
                        "Muestra FPS, CPU %, RAM % y °C encima de Free Fire",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = s.hudRunning, onCheckedChange = { vm.toggleHudOverlay() })
            }
        }

        // Selector rápido estilo Voids ADB: Batería / Balance / Máximo
        Panel(title = "Perfil de Potencia") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                QuickPowerProfile.entries.forEach { profile ->
                    FilterChip(
                        selected = s.quickProfile == profile,
                        onClick = { vm.selectQuickProfile(profile) },
                        label = { Text(profile.label, fontSize = 12.sp) }
                    )
                }
            }
            Text(
                s.quickProfile.desc,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Botón principal 1 toque
        Button(
            onClick = vm::fullBoost,
            modifier = Modifier.fillMaxWidth().height(68.dp),
            shape = RoundedCornerShape(20.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Neon, contentColor = Color.Black)
        ) {
            Icon(Icons.Filled.Bolt, null, Modifier.size(28.dp))
            Spacer(Modifier.size(8.dp))
            Text("ACTIVAR MÁXIMO RENDIMIENTO", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickTile("Máx. FPS", Icons.Filled.Speed, Modifier.weight(1f), vm::maxFps)
            QuickTile("Liberar RAM", Icons.Filled.CleaningServices, Modifier.weight(1f), vm::cleanRam)
            QuickTile("Gráficos", Icons.Filled.Tune, Modifier.weight(1f)) { goTo(Tab.Graphics) }
        }

        // Apartado de Rendimiento dedicado (Modo de juego, Rendimiento fijo, Animaciones, Regedit Anti-Tirones)
        Panel(title = "Perfiles y Opciones de Rendimiento") {
            Text("Modo de juego", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                GameMode.entries.forEach { mode ->
                    FilterChip(
                        selected = s.activeGameMode == mode,
                        onClick = { vm.selectGameMode(mode) },
                        label = { Text(mode.label, fontSize = 12.sp) }
                    )
                }
            }
            Text(
                s.activeGameMode.desc,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Modo de rendimiento fijo", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        "Mantiene relojes altos de CPU/GPU para evitar caídas bruscas de FPS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = s.fixedPerfEnabled, onCheckedChange = vm::toggleFixedPerformance)
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Carga Directa sin calentar (Bypass)", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        "Alimenta el celular directo al jugar enchufado (Samsung One UI con cargador rápido PD)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = s.bypassCharging, onCheckedChange = vm::toggleBypassCharging)
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Regedit Anti-Tirones & Ping Boost", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        "Activa Wi-Fi baja latencia, prioriza buffers GPU y apaga logs internos",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = s.antiLagEnabled, onCheckedChange = vm::toggleAntiLag)
            }

            Text("Animaciones del sistema", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnimationPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = s.animPreset == preset,
                        onClick = { vm.selectAnimations(preset) },
                        label = { Text(preset.label, fontSize = 12.sp) }
                    )
                }
            }
        }

        if (s.restorePending) {
            OutlinedButton(onClick = vm::restoreAll, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Undo, null)
                Spacer(Modifier.size(8.dp))
                Text("Restaurar todos los ajustes originales")
            }
        }

        s.report?.let { r ->
            Panel(title = "Último reporte de optimización", accent = Neon) {
                KeyValue("RAM libre", "${r.ramBeforeMb} MB → ${r.ramAfterMb} MB (+${r.freedMb} MB)")
                KeyValue("Apps cerradas", r.killedApps.toString())
                KeyValue("Pantalla fijada", "${r.refreshRate.toInt()} Hz")
                r.steps.forEach {
                    Text(
                        (if (it.ok) "✓ " else "✗ ") + it.name,
                        color = if (it.ok) MaterialTheme.colorScheme.onSurface else Warn,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveMeter(title: String, rightText: String, fraction: Float, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(rightText, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth().height(8.dp),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }
}

@Composable
private fun QuickTile(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.height(74.dp), shape = RoundedCornerShape(16.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = Neon)
            Text(label, fontSize = 12.sp)
        }
    }
}
