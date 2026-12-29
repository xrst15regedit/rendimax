package com.rendimax.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.BlurOff
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rendimax.app.MainViewModel
import com.rendimax.app.UiState
import com.rendimax.app.core.AnimationPreset
import com.rendimax.app.core.BatteryMode
import com.rendimax.app.core.DnsPreset
import com.rendimax.app.core.GameMode
import com.rendimax.app.core.QuickPowerProfile
import com.rendimax.app.shizuku.ShizukuStatus
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SystemResourcesScreen(s: UiState, vm: MainViewModel) {
    var section by rememberSaveable { mutableIntStateOf(0) }
    val d = s.device

    LaunchedEffect(s.shizuku) {
        if (s.shizuku == ShizukuStatus.READY && !s.bgLoaded) vm.loadBgApps()
    }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("VORTEX GAME SPACE", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                GradientText("Rendimiento", 26.sp)
            }
            PillBadge(
                String.format(Locale.US, "%.1f°C · %s", s.battery.tempC, s.battery.thermal),
                if (s.battery.tempC >= 40f) AccentAmber else AccentGreen
            )
        }

        // 4 métricas grandes arriba (exacto al video 1 de Zayon, 00:20)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SpecTile("CPU", "${s.cpu.usagePercent}%", Modifier.weight(1f), highlight = IceBlue)
            SpecTile("RAM", "${s.mem.usedPercent}%", Modifier.weight(1f), highlight = AccentGreen)
            SpecTile("PANEL", "${d?.maxRefreshRate?.toInt() ?: 60} Hz", Modifier.weight(1f))
            SpecTile("BAT", "${s.battery.level}%", Modifier.weight(0.85f))
        }

        // Gráfico de línea animado en vivo (CPU y RAM)
        Panel(title = "Monitor en Tiempo Real") {
            LiveTelemetryChart(cpuHistory = s.cpuHistory, ramHistory = s.ramHistory)
        }

        SegmentedSelector(
            options = listOf("Motor y RAM", "Batería"),
            selectedIndex = section,
            onSelect = { section = it }
        )

        if (section == 0) {
            // MODO OVERDRIVE / POTENCIA EXTREMA (Real, con aviso de calor)
            Panel(
                title = if (s.overdriveEnabled) "🔥 MODO OVERDRIVE · ACTIVO" else "🔥 Modo Overdrive (Potencia Extrema)",
                accent = if (s.overdriveEnabled) HolidayGold else AccentRed
            ) {
                Text(
                    "Desbloquea el recorte térmico software (`thermalservice`), corta sincronización en 2º plano, pone animaciones en 0x, congela procesos y libera toda la CPU/GPU para tus juegos" +
                        if (s.shizukuUid == 0) " + Gobernador ROOT Performance." else ". Aviso: puede calentar más el equipo a cambio de máxima fluidez.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                PrimaryButton(
                    text = if (s.overdriveEnabled) "DESACTIVAR OVERDRIVE" else "ACTIVAR POTENCIA EXTREMA",
                    icon = Icons.Filled.LocalFireDepartment,
                    brush = if (s.overdriveEnabled) GoldButtonBrush else OverdriveButtonBrush,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { vm.toggleOverdriveMode(!s.overdriveEnabled) }
                )
            }

            // Motor Anti-Lag Directo (1 toque — limpia RAM, caché, blurs, logs, fstrim y Wi-Fi)
            Panel(title = "Eliminar Lag y Tirones (Motor Real)", accent = AccentEmerald) {
                Text(
                    "Limpia procesos ocultos, quita blurs de GPU, activa congelador nativo de caché, baja latencia Wi-Fi y optimiza almacenamiento sin frenar tu CPU.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                PrimaryButton(
                    text = "ELIMINAR LAG AHORA",
                    icon = Icons.Filled.Bolt,
                    brush = EmeraldButtonBrush,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = vm::runQuickAntiLag
                )
            }

            // Perfil de Potencia (Batería / Balance / Máximo)
            Panel(title = "Perfil de Potencia", accent = IceBlue) {
                val profiles = QuickPowerProfile.entries
                SegmentedSelector(
                    options = profiles.map { it.label },
                    selectedIndex = profiles.indexOf(s.quickProfile).coerceAtLeast(0),
                    onSelect = { vm.selectQuickProfile(profiles[it]) }
                )
                Text(s.quickProfile.desc, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                PrimaryButton(
                    text = "Auto-Configurar (${d?.tier?.label ?: "tu gama"})",
                    icon = Icons.Filled.AutoAwesome,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = vm::autoConfigureForDevice
                )
            }

            // Limpiar RAM + Apps en segundo plano con botón rojo "Detener" individual (estilo Zayon)
            Panel(title = "Limpiar RAM · ${s.mem.availMb} MB libres") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(
                        text = "Limpiar ahora",
                        icon = Icons.Filled.CleaningServices,
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                        onClick = vm::cleanRam
                    )
                    OutlinedButton(
                        onClick = vm::loadBgApps,
                        modifier = Modifier.height(44.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Text("Escanear", color = TextPrimary, fontSize = 12.sp)
                    }
                }

                if (s.shizuku != ShizukuStatus.READY) {
                    Text("Conecta Shizuku para ver y detener apps ocultas.", color = TextSecondary, fontSize = 12.sp)
                } else if (s.bgApps.isEmpty()) {
                    Text("Sin apps pesadas en segundo plano. ¡Todo limpio!", color = AccentGreen, fontSize = 12.sp)
                } else {
                    Text("APPS ACTIVAS EN SEGUNDO PLANO", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    s.bgApps.take(8).forEach { a ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF0A1019))
                                .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(a.label, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
                                Text(a.pkg, color = TextSecondary, fontSize = 10.sp, maxLines = 1)
                            }
                            Box(
                                Modifier
                                    .bounceClick { vm.killSingleBgApp(a.pkg, a.label) }
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(AccentRed.copy(alpha = 0.16f))
                                    .border(1.dp, AccentRed.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text("Detener", color = AccentRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Opciones del Motor de Rendimiento y Red
            Panel(title = "Opciones del Sistema (Shizuku)") {
                Text("Modo de juego", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GameMode.entries.forEach { mode ->
                        FilterChip(
                            selected = s.activeGameMode == mode,
                            onClick = { vm.selectGameMode(mode) },
                            label = { Text(mode.label, fontSize = 12.sp) }
                        )
                    }
                }
                SwitchRow(
                    title = "Auto-Boost al abrir juego",
                    desc = "Activa FPS, RAM y HUD al abrir Free Fire; restaura todo al salir",
                    checked = s.autoBoostRunning,
                    onChange = { vm.toggleAutoBoost() },
                    icon = Icons.Filled.RocketLaunch,
                    tint = IceBlue
                )
                SwitchRow(
                    title = "Gráficos estilo Minecraft (0.45x Ultra FPS)",
                    desc = "Renderizado ligero 45% por Game Overlay (sin ban)",
                    checked = s.minecraftGraphics,
                    onChange = vm::toggleMinecraftGraphics,
                    icon = Icons.Filled.GridView,
                    tint = AccentGreen
                )
                SwitchRow(
                    title = "Modo de rendimiento fijo (Opcional)",
                    desc = "Fija relojes de CPU/GPU. En algunos Samsung/Snapdragon puede limitar el turbo: déjalo apagado si sientes calor.",
                    checked = s.fixedPerfEnabled,
                    onChange = vm::toggleFixedPerformance,
                    icon = Icons.Filled.Bolt,
                    tint = AccentAmber
                )
                SwitchRow(
                    title = "Desactivar blurs de ventanas",
                    desc = "Quita desenfoques de One UI / HyperOS para liberar GPU",
                    checked = s.blursDisabled,
                    onChange = vm::toggleDisableBlurs,
                    icon = Icons.Filled.BlurOff,
                    tint = IceBlue
                )
                SwitchRow(
                    title = "Bloqueo de red en 2º plano",
                    desc = "Evita picos de ping 999+ por apps en segundo plano",
                    checked = s.netRestrictEnabled,
                    onChange = vm::toggleNetRestrict,
                    icon = Icons.Filled.NetworkCheck,
                    tint = AccentGreen
                )
                SwitchRow(
                    title = "Carga Directa sin calentar (Bypass)",
                    desc = "Alimenta el teléfono directo al jugar enchufado (Samsung PD)",
                    checked = s.bypassCharging,
                    onChange = vm::toggleBypassCharging,
                    icon = Icons.Filled.BatteryChargingFull,
                    tint = AccentAmber
                )
                SwitchRow(
                    title = "Tweaks Anti-Tirones & Wi-Fi Baja Latencia",
                    desc = "Prioridad Wi-Fi gaming y menos telemetría interna",
                    checked = s.antiLagEnabled,
                    onChange = vm::toggleAntiLag,
                    icon = Icons.Filled.Dns,
                    tint = IceBlue
                )

                OutlinedButton(
                    onClick = vm::runStorageFstrim,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, IceBlue.copy(alpha = 0.45f))
                ) {
                    Icon(Icons.Filled.Storage, null, tint = IceBlue)
                    Spacer(Modifier.padding(4.dp))
                    Text("Optimizar almacenamiento interno (fstrim)", color = TextPrimary, fontSize = 13.sp)
                }

                Text("DNS Privado", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DnsPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = s.dnsPreset == preset,
                            onClick = { vm.selectDns(preset) },
                            label = { Text(preset.label, fontSize = 12.sp) }
                        )
                    }
                }
                Text("Animación del sistema", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
        } else {
            Panel(title = "Telemetría de Batería y Carga Real", accent = HolidayGold) {
                LinearProgressIndicator(
                    progress = { s.battery.level / 100f },
                    modifier = Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(50)),
                    color = if (s.battery.level <= 20) AccentRed else AccentEmerald,
                    trackColor = Color(0xFF172233)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SpecTile(
                        "Nivel",
                        "${s.battery.level}%" + if (s.battery.charging) " ⚡" else "",
                        Modifier.weight(1f),
                        highlight = if (s.battery.charging) HolidayGold else AccentEmerald
                    )
                    SpecTile(
                        "Potencia",
                        if (s.battery.watts > 0.1f) String.format(Locale.US, "%.1f W", s.battery.watts) else "—",
                        Modifier.weight(1f),
                        highlight = IceBlue
                    )
                    SpecTile(
                        "Corriente",
                        "${kotlin.math.abs(s.battery.currentMa)} mA",
                        Modifier.weight(1f)
                    )
                }
                KeyValue("Voltaje", if (s.battery.voltageV > 0f) String.format(Locale.US, "%.2f V", s.battery.voltageV) else "—")
                KeyValue("Temperatura", String.format(Locale.US, "%.1f °C", s.battery.tempC))
                KeyValue("Estado térmico", s.battery.thermal)
            }

            // Acelerador de Carga Rápida Real
            Panel(
                title = if (s.fastChargeEnabled) "⚡ Carga Rápida · ACTIVA" else "⚡ Acelerador de Carga Rápida",
                accent = HolidayGold
            ) {
                Text(
                    "Activa carga rápida/súper rápida OEM (Samsung), baja pantalla a 60 Hz y brillo bajo, apaga escaneos Wi-Fi/BT, sincronización y apps ocultas para que entre el máximo amperaje real y cargue más rápido y frío.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                PrimaryButton(
                    text = if (s.fastChargeEnabled) "DESACTIVAR CARGA RÁPIDA" else "ACELERAR CARGA RÁPIDA AHORA",
                    icon = Icons.Filled.BatteryChargingFull,
                    brush = GoldButtonBrush,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { vm.toggleFastCharge(!s.fastChargeEnabled) }
                )
            }

            // Optimizar Batería para Durar Más Horas
            Panel(
                title = if (s.batteryLongevityEnabled) "🔋 Autonomía Extendida · ACTIVA" else "🔋 Optimizar Batería (Durar Más)",
                accent = AccentEmerald
            ) {
                Text(
                    "Activa batería adaptable, 60 Hz, congelador nativo de procesos, apaga escaneos en 2º plano y duerme apps ociosas para estirar al máximo las horas de pantalla.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                PrimaryButton(
                    text = if (s.batteryLongevityEnabled) "DESACTIVAR MODO AUTONOMÍA" else "OPTIMIZAR BATERÍA AHORA",
                    icon = Icons.Filled.BatterySaver,
                    brush = EmeraldButtonBrush,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { vm.toggleBatteryLongevity(!s.batteryLongevityEnabled) }
                )
            }

            // Carga Directa sin Calentar (Bypass)
            Panel(title = "🔌 Carga Directa al Jugar (Bypass)", accent = IceBlue) {
                SwitchRow(
                    title = "Carga Directa sin calentar",
                    desc = "En Samsung con cargador rápido PD alimenta el teléfono directo sin cargar la batería mientras juegas.",
                    checked = s.bypassCharging,
                    onChange = vm::toggleBypassCharging,
                    icon = Icons.Filled.BatteryChargingFull,
                    tint = HolidayGold
                )
            }

            BatteryMode.entries.forEach { m ->
                Panel(title = m.label) {
                    Text(m.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    PrimaryButton(text = "Activar ${m.label}", height = 44.dp, modifier = Modifier.fillMaxWidth()) {
                        vm.applyBatteryMode(m)
                    }
                }
            }
        }

        if (s.restorePending) {
            OutlinedButton(
                onClick = vm::restoreAll,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.5f))
            ) {
                Icon(Icons.AutoMirrored.Filled.Undo, null, tint = AccentAmber)
                Spacer(Modifier.padding(4.dp))
                Text("Restablecer configuración original", color = TextPrimary)
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}
