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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
        Text(body, style = MaterialTheme.typography.bodyMedium, color = TextDim)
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
        // Cabecera con logo nuevo + HUD en vivo
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppLogo(Modifier.size(46.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GradientText("RendiMax", 22.sp)
                        PillBadge("PRO", Pink)
                    }
                    Text(
                        d?.displayName ?: "Detectando dispositivo…",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextDim
                    )
                }
            }
            StatusPill(
                text = if (s.hudRunning) "HUD ON" else "HUD",
                active = s.hudRunning,
                onClick = vm::toggleHudOverlay
            )
        }

        // Botón Orbe animado central + Auto-Configuración por gama
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            BoostOrb(busy = s.busy != null, onClick = vm::fullBoost)
        }

        GlowButton(
            text = "AUTO-CONFIGURAR (${d?.tier?.label ?: "TU GAMA"})",
            icon = Icons.Filled.AutoAwesome,
            brush = BoostBrush,
            textColor = Color.Black,
            modifier = Modifier.fillMaxWidth(),
            onClick = vm::autoConfigureForDevice
        )

        // Monitoreo en tiempo real con medidores circulares animados
        Panel(title = "Monitoreo en Tiempo Real", accent = Cyan) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                RingGauge(
                    fraction = s.mem.usedFraction,
                    label = "RAM",
                    value = "${s.mem.usedPercent}%",
                    color = if (s.mem.usedPercent > 85) Danger else Neon
                )
                RingGauge(
                    fraction = s.cpu.usageFraction,
                    label = "CPU",
                    value = "${s.cpu.usagePercent}%",
                    color = if (s.cpu.usagePercent > 85) Warn else Cyan
                )
                RingGauge(
                    fraction = s.storage.usedFraction,
                    label = "Disco",
                    value = "${s.storage.usedPercent}%",
                    color = Violet
                )
            }
            KeyValue("RAM libre", "${s.mem.availMb} MB de ${s.mem.totalMb} MB (${d?.ramCommercialGb ?: s.mem.commercialGb} GB)")
            KeyValue("Temperatura", "${"%.1f".format(s.battery.tempC)} °C · ${s.battery.thermal}")
            KeyValue("Almacenamiento", String.format(Locale.US, "%.1f GB libres de %.0f GB", s.storage.freeGb, s.storage.totalGb))
        }

        // Acciones rápidas con rebote
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ActionTile("Máx. FPS", Icons.Filled.Speed, Neon, Modifier.weight(1f), vm::maxFps)
            ActionTile("Turbo RAM", Icons.Filled.CleaningServices, Cyan, Modifier.weight(1f), vm::cleanRam)
            ActionTile("Gráficos", Icons.Filled.Tune, Pink, Modifier.weight(1f)) { goTo(Tab.Graphics) }
        }

        // Selector rápido estilo Voids ADB: Batería / Balance / Máximo
        Panel(title = "Perfil de Potencia") {
            val profiles = QuickPowerProfile.entries
            SegmentedSelector(
                options = profiles.map { it.label },
                selectedIndex = profiles.indexOf(s.quickProfile).coerceAtLeast(0),
                onSelect = { vm.selectQuickProfile(profiles[it]) }
            )
            Text(s.quickProfile.desc, style = MaterialTheme.typography.labelSmall, color = TextDim)
        }

        ShizukuCard(s, vm)

        // Tarjeta de hardware reconocido con precisión
        Panel(title = "Hardware del Dispositivo") {
            if (d != null) {
                KeyValue("Dispositivo", "${d.displayName} (${d.model})")
                KeyValue("Android", "Android ${d.androidVersion} (API ${d.sdk})")
                KeyValue("Procesador", d.soc)
                KeyValue("GPU", d.gpu)
                val zramLabel = if (d.zramMb >= 512) {
                    String.format(Locale.US, " + %.0f GB Virtual", d.zramMb / 1024f)
                } else ""
                KeyValue("Memoria RAM", "${d.ramCommercialGb} GB$zramLabel")
                KeyValue("Pantalla", "${d.nativeWidth}×${d.nativeHeight} · hasta ${d.maxRefreshRate.toInt()} Hz")
                KeyValue("Categoría", d.tier.label)
            }
        }

        // Opciones avanzadas de rendimiento
        Panel(title = "Control de Rendimiento y Tirones") {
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
            SwitchRow(
                title = "Modo de rendimiento fijo",
                desc = "Mantiene relojes altos de CPU/GPU evitando bajones de FPS",
                checked = s.fixedPerfEnabled,
                onChange = vm::toggleFixedPerformance,
                icon = Icons.Filled.Bolt,
                tint = Amber
            )
            SwitchRow(
                title = "Carga Directa sin calentar (Bypass)",
                desc = "Alimenta el equipo directo al jugar enchufado (Samsung PD)",
                checked = s.bypassCharging,
                onChange = vm::toggleBypassCharging,
                icon = Icons.Filled.BatteryChargingFull,
                tint = Neon
            )
            SwitchRow(
                title = "Regedit Anti-Tirones & Ping Boost",
                desc = "Wi-Fi baja latencia, prioridad GPU y menos logs internos",
                checked = s.antiLagEnabled,
                onChange = vm::toggleAntiLag,
                icon = Icons.Filled.NetworkCheck,
                tint = Cyan
            )
            SwitchRow(
                title = "Monitor Flotante en Juego (HUD)",
                desc = "Muestra FPS, CPU %, RAM % y °C encima del juego",
                checked = s.hudRunning,
                onChange = { vm.toggleHudOverlay() },
                icon = Icons.Filled.Layers,
                tint = Pink
            )
            Text("Animaciones del sistema", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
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
