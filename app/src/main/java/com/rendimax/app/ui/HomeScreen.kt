package com.rendimax.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BlurOff
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PowerSettingsNew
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rendimax.app.MainViewModel
import com.rendimax.app.UiState
import com.rendimax.app.core.AnimationPreset
import com.rendimax.app.core.DnsPreset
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
            "Shizuku Conectado",
            "Privilegios " + (if (s.shizukuUid == 0) "Root" else "ADB / Shell") + " activos",
            AccentGreen
        )
        ShizukuStatus.CONNECTING -> Triple("Conectando…", "Enlazando con el servicio Shizuku", AccentCyan)
        ShizukuStatus.NO_PERMISSION -> Triple("Permiso requerido", "Shizuku está activo. Concede acceso a VORTEX.", AccentAmber)
        ShizukuStatus.NOT_RUNNING -> Triple("Shizuku detenido", "Abre Shizuku y pulsa Iniciar (Depuración inalámbrica).", AccentAmber)
        ShizukuStatus.NOT_INSTALLED -> Triple("Shizuku no instalado", "Instala Shizuku para habilitar optimizaciones sin root.", AccentRed)
    }
    Panel(accent = color) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = color, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(body, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            when (s.shizuku) {
                ShizukuStatus.NO_PERMISSION -> Button(onClick = vm::requestShizukuPermission) { Text("Permitir") }
                ShizukuStatus.NOT_RUNNING -> Button(onClick = { openShizuku(ctx) }) { Text("Abrir") }
                ShizukuStatus.NOT_INSTALLED -> Button(onClick = { downloadShizuku(ctx) }) { Text("Instalar") }
                else -> PillBadge("OK", AccentGreen)
            }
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
        // Barra superior profesional: Logo VORTEX + HUD
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppLogo(Modifier.size(40.dp))
                Spacer(Modifier.width(10.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("VORTEX", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
                        PillBadge("ENGINE", AccentCyan)
                    }
                    Text("Performance & Game Optimizer", fontSize = 11.sp, color = TextSecondary)
                }
            }
            StatusPill(
                text = if (s.hudRunning) "HUD ON" else "HUD",
                active = s.hudRunning,
                onClick = vm::toggleHudOverlay
            )
        }

        // Hero Card del Dispositivo (estilo Void ADB: marca/modelo grande + cuadrícula de specs)
        Panel(accent = if (s.shizuku == ShizukuStatus.READY) AccentCyan else BorderSubtle) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        d?.displayName ?: "Detectando dispositivo…",
                        color = TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (d != null) {
                        Text(
                            "${d.model} · Android ${d.androidVersion} · ${d.tier.label}",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
                if (d != null) {
                    PillBadge("${d.maxRefreshRate.toInt()} Hz", AccentCyan)
                }
            }

            if (d != null) {
                Spacer(Modifier.height(2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SpecTile("Procesador", d.soc.removePrefix("Qualcomm "), Modifier.weight(1f))
                    SpecTile("GPU", d.gpu, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    val ramText = if (d.zramMb >= 512) {
                        String.format(Locale.US, "%d GB (+%.0fG Virt.)", d.ramCommercialGb, d.zramMb / 1024f)
                    } else "${d.ramCommercialGb} GB"
                    SpecTile("RAM", ramText, Modifier.weight(1f))
                    SpecTile("Pantalla", "${d.nativeWidth}×${d.nativeHeight}", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SpecTile(
                        "Temperatura",
                        String.format(Locale.US, "%.1f °C · %s", s.battery.tempC, s.battery.thermal),
                        Modifier.weight(1f),
                        highlight = if (s.battery.tempC >= 40f) AccentAmber else TextPrimary
                    )
                    SpecTile(
                        "Batería",
                        "${s.battery.level}%" + if (s.battery.charging) " ⚡" else "",
                        Modifier.weight(1f),
                        highlight = if (s.battery.level <= 20) AccentRed else AccentGreen
                    )
                }
            }
        }

        if (s.shizuku != ShizukuStatus.READY) {
            ShizukuCard(s, vm)
        }

        // Botón Maestro estilo Void ADB (Activar / Desactivar VORTEX con todas tus opciones)
        VortexMasterButton(
            active = s.vortexActive,
            busy = s.busy != null,
            icon = Icons.Filled.PowerSettingsNew,
            onClick = vm::toggleVortexMaster
        )

        // Perfil de Potencia (Batería / Balance / Máximo) + Auto-Configuración
        Panel(title = "Perfil de Potencia") {
            val profiles = QuickPowerProfile.entries
            SegmentedSelector(
                options = profiles.map { it.label },
                selectedIndex = profiles.indexOf(s.quickProfile).coerceAtLeast(0),
                onSelect = { vm.selectQuickProfile(profiles[it]) }
            )
            Text(s.quickProfile.desc, style = MaterialTheme.typography.labelSmall, color = TextSecondary)

            Spacer(Modifier.height(2.dp))
            OutlinedButton(
                onClick = vm::autoConfigureForDevice,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))
            ) {
                Icon(Icons.Filled.AutoAwesome, null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Auto-Configurar para ${d?.tier?.label ?: "tu gama"}",
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
        }

        // Telemetría en Tiempo Real
        Panel(title = "Telemetría en Tiempo Real") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                RingGauge(
                    fraction = s.mem.usedFraction,
                    label = "RAM",
                    value = "${s.mem.usedPercent}%",
                    color = if (s.mem.usedPercent > 85) AccentRed else AccentCyan
                )
                RingGauge(
                    fraction = s.cpu.usageFraction,
                    label = "CPU",
                    value = "${s.cpu.usagePercent}%",
                    color = if (s.cpu.usagePercent > 85) AccentAmber else AccentBlue
                )
                RingGauge(
                    fraction = s.storage.usedFraction,
                    label = "DISCO",
                    value = "${s.storage.usedPercent}%",
                    color = AccentGreen
                )
            }
            KeyValue("RAM disponible", "${s.mem.availMb} MB libres de ${s.mem.totalMb} MB")
            KeyValue("Almacenamiento libre", String.format(Locale.US, "%.1f GB de %.0f GB", s.storage.freeGb, s.storage.totalGb))
        }

        // Accesos rápidos
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ActionTile("Máx. Hz", Icons.Filled.Speed, AccentCyan, Modifier.weight(1f), vm::maxFps)
            ActionTile("Limpiar RAM", Icons.Filled.CleaningServices, AccentGreen, Modifier.weight(1f), vm::cleanRam)
            ActionTile("Gráficos", Icons.Filled.Tune, AccentBlue, Modifier.weight(1f)) { goTo(Tab.Graphics) }
        }

        // Motor Avanzado (Rendimiento, GPU y Red)
        Panel(title = "Motor de Rendimiento y Red") {
            Text("Modo de juego (Android Game API)", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
                title = "Gráficos estilo Minecraft (0.45x Ultra FPS)",
                desc = "Renderizado ligero por Game Overlay (100% sin ban). Cierra y abre el juego.",
                checked = s.minecraftGraphics,
                onChange = vm::toggleMinecraftGraphics,
                icon = Icons.Filled.GridView,
                tint = AccentGreen
            )
            SwitchRow(
                title = "Modo de rendimiento fijo",
                desc = "Mantiene relojes altos de CPU/GPU para estabilizar FPS",
                checked = s.fixedPerfEnabled,
                onChange = vm::toggleFixedPerformance,
                icon = Icons.Filled.Bolt,
                tint = AccentCyan
            )
            SwitchRow(
                title = "Desactivar blurs de ventanas",
                desc = "Elimina desenfoques de One UI / HyperOS para liberar GPU",
                checked = s.blursDisabled,
                onChange = vm::toggleDisableBlurs,
                icon = Icons.Filled.BlurOff,
                tint = AccentBlue
            )
            SwitchRow(
                title = "Bloqueo de red en 2º plano",
                desc = "Evita que otras apps suban tu ping a 999+ en partida",
                checked = s.netRestrictEnabled,
                onChange = vm::toggleNetRestrict,
                icon = Icons.Filled.NetworkCheck,
                tint = AccentGreen
            )
            SwitchRow(
                title = "Carga Directa sin calentar (Bypass)",
                desc = "Pausa la carga de batería al jugar enchufado (Samsung PD)",
                checked = s.bypassCharging,
                onChange = vm::toggleBypassCharging,
                icon = Icons.Filled.BatteryChargingFull,
                tint = AccentAmber
            )
            SwitchRow(
                title = "Tweaks Anti-Tirones & Wi-Fi Latencia",
                desc = "Wi-Fi baja latencia, prioridad GPU y menos logs de CPU",
                checked = s.antiLagEnabled,
                onChange = vm::toggleAntiLag,
                icon = Icons.Filled.Dns,
                tint = AccentCyan
            )
            SwitchRow(
                title = "Monitor Flotante en Juego (HUD)",
                desc = "FPS, CPU %, RAM % y °C encima del juego",
                checked = s.hudRunning,
                onChange = { vm.toggleHudOverlay() },
                icon = Icons.Filled.Layers,
                tint = AccentCyan
            )

            Text("DNS Privado (Baja latencia)", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DnsPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = s.dnsPreset == preset,
                        onClick = { vm.selectDns(preset) },
                        label = { Text(preset.label, fontSize = 12.sp) }
                    )
                }
            }

            Text("Animaciones del sistema", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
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
            OutlinedButton(
                onClick = vm::restoreAll,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.6f))
            ) {
                Icon(Icons.Filled.Undo, null, tint = AccentAmber)
                Spacer(Modifier.size(8.dp))
                Text("Restaurar todos los ajustes originales", color = TextPrimary)
            }
        }

        s.report?.let { r ->
            Panel(title = "Último Reporte de Optimización", accent = AccentGreen) {
                KeyValue("RAM libre", "${r.ramBeforeMb} MB → ${r.ramAfterMb} MB (+${r.freedMb} MB)")
                KeyValue("Apps cerradas", r.killedApps.toString())
                KeyValue("Pantalla fijada", "${r.refreshRate.toInt()} Hz")
                r.steps.forEach {
                    Text(
                        (if (it.ok) "✓ " else "✗ ") + it.name,
                        color = if (it.ok) TextPrimary else AccentAmber,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
