package com.rendimax.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.rendimax.app.BuildConfig
import com.rendimax.app.R
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rendimax.app.MainViewModel
import com.rendimax.app.UiState
import com.rendimax.app.core.GameApp
import com.rendimax.app.shizuku.DHIZUKU_PACKAGE
import com.rendimax.app.shizuku.SHIZUKU_PACKAGE
import com.rendimax.app.shizuku.ShizukuStatus
import java.util.Locale

fun openShizuku(ctx: Context) {
    val launch = ctx.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
    if (launch != null) ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

fun openDhizuku(ctx: Context) {
    val launch = ctx.packageManager.getLaunchIntentForPackage(DHIZUKU_PACKAGE)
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
            s.backendLabel,
            "Motor privilegiado activo · Hail, App Ops, SD Maid y GPU listos",
            AccentGreen
        )
        ShizukuStatus.CONNECTING -> Triple("Conectando…", "Enlazando con el servicio Shizuku", IceBlue)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(s: UiState, vm: MainViewModel, goTo: (Tab) -> Unit) {
    val d = s.device
    var launchTarget by remember { mutableStateOf<GameApp?>(null) }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Top Bar festivo: "Inicio" + Toggle Nieve + Estado HUD
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Inicio", color = TextPrimary, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusPill(
                    text = if (s.snowEnabled) "❄ Nieve" else "Nieve OFF",
                    active = s.snowEnabled,
                    onClick = { vm.toggleSnowfall(!s.snowEnabled) }
                )
                StatusPill(
                    text = if (s.hudRunning) "HUD ON" else "HUD",
                    active = s.hudRunning,
                    onClick = vm::toggleHudOverlay
                )
            }
        }

        // 2. Banner Hero invernal limpio con nuevo emblema V HD (sin texto navideño)
        val bannerShape = RoundedCornerShape(22.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(138.dp)
                .clip(bannerShape)
                .border(
                    1.2.dp,
                    Brush.linearGradient(listOf(HolidayGold.copy(alpha = 0.62f), IceBlue.copy(alpha = 0.72f), AccentViolet.copy(alpha = 0.45f))),
                    bannerShape
                )
        ) {
            Image(
                painter = painterResource(R.drawable.vortex_holiday_banner),
                contentDescription = "VORTEX Banner",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to Color(0xEB060B13),
                            0.55f to Color(0xBF07101C),
                            1.0f to Color(0x22060A10)
                        )
                    )
            )
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AppLogo(Modifier.size(64.dp))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        ActiveSeason.subtitle,
                        color = IceBlue,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "VORTEX",
                            color = TextPrimary,
                            fontSize = 27.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 2.2.sp
                        )
                        PillBadge("v${BuildConfig.VERSION_NAME}", IceBlue)
                    }
                    Text(
                        text = if (d != null) "${d.displayName} · ${d.soc.removePrefix("Qualcomm ")}" else "Detectando equipo…",
                        color = IceBright,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        // 3. Tarjeta Hub "Entrar a Game Space" con borde festivo cian-oro-carmesí + Botón Maestro + Overdrive
        val hubShape = RoundedCornerShape(22.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(hubShape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF122742), Color(0xFF17182E), Color(0xFF0E1522))
                    )
                )
                .border(
                    1.2.dp,
                    Brush.linearGradient(listOf(IceBlue, HolidayGold, HolidayCrimson)),
                    hubShape
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .bounceClick { goTo(Tab.System) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF1B334B))
                            .border(1.dp, HolidayGold.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.RocketLaunch, null, tint = HolidayGold, modifier = Modifier.size(22.dp))
                    }
                    Column {
                        Text("Entrar", color = TextSecondary, fontSize = 12.sp)
                        Text("Game Space", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(TextPrimary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = OnIce, modifier = Modifier.size(20.dp))
                }
            }

            // Interruptor Maestro integrado (Activar / Desactivar VORTEX)
            VortexMasterButton(
                active = s.vortexActive,
                busy = s.busy != null,
                icon = Icons.Filled.PowerSettingsNew,
                onClick = vm::toggleVortexMaster
            )

            // Motores internos integrados (Hibernación Brevent + GPU + Red + fstrim) + Eliminar Lag 1 toque
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                PrimaryButton(
                    text = "TURBO SUITE",
                    icon = Icons.Filled.RocketLaunch,
                    height = 46.dp,
                    modifier = Modifier.weight(1f),
                    onClick = vm::runDeepTurboSuite
                )
                PrimaryButton(
                    text = "ANTI-LAG",
                    icon = Icons.Filled.Bolt,
                    height = 46.dp,
                    brush = EmeraldButtonBrush,
                    modifier = Modifier.weight(0.95f),
                    onClick = vm::runQuickAntiLag
                )
            }

            // Botón MODO FRÍO ESTABLE (Anti-Tirones por Calor — Hail + App Ops sin bajar Hz)
            PrimaryButton(
                text = if (s.coolModeEnabled) "❄ MODO FRÍO ACTIVO (${s.frozenAppsCount} CONGELADAS)"
                else "❄ MODO FRÍO ESTABLE (ANTI-TIRONES)",
                icon = Icons.Filled.AcUnit,
                height = 46.dp,
                brush = if (s.coolModeEnabled) EmeraldButtonBrush else FrostCoolBrush,
                modifier = Modifier.fillMaxWidth(),
                onClick = { vm.toggleCoolStableMode(!s.coolModeEnabled) }
            )

            // Botón MODO OVERDRIVE (Potencia Extrema real — desbloquea límite térmico + CPU/GPU)
            PrimaryButton(
                text = if (s.overdriveEnabled) "🔥 OVERDRIVE ACTIVO (TOCA PARA APAGAR)"
                else if (s.shizukuUid == 0) "🔥 MODO OVERDRIVE + ROOT BOOST"
                else "🔥 MODO OVERDRIVE (POTENCIA EXTREMA)",
                icon = Icons.Filled.LocalFireDepartment,
                height = 46.dp,
                brush = if (s.overdriveEnabled) GoldButtonBrush else OverdriveButtonBrush,
                modifier = Modifier.fillMaxWidth(),
                onClick = { vm.toggleOverdriveMode(!s.overdriveEnabled) }
            )
        }

        if (s.shizuku != ShizukuStatus.READY) {
            ShizukuCard(s, vm)
        }

        // Asistente rápido de 1ra vez (solo visible si falta Shizuku o permiso HUD y no se omitió)
        val ctx = LocalContext.current
        val hasOverlay = Settings.canDrawOverlays(ctx)
        if (!s.onboardingDismissed && (s.shizuku != ShizukuStatus.READY || !hasOverlay)) {
            Panel(title = "Guía rápida (30 segundos)", accent = HolidayGold) {
                Text(
                    "1. Inicia Shizuku (Depuración inalámbrica) y concede permiso.\n" +
                        "2. Activa el permiso de Ventana Flotante para el Cyber-HUD.\n" +
                        "3. Elige tu juego abajo y pulsa Jugar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (s.shizuku != ShizukuStatus.READY) {
                        OutlinedButton(onClick = { openShizuku(ctx) }, modifier = Modifier.weight(1f)) {
                            Text("Abrir Shizuku", color = TextPrimary, fontSize = 11.5.sp)
                        }
                    }
                    if (!hasOverlay) {
                        OutlinedButton(onClick = vm::toggleHudOverlay, modifier = Modifier.weight(1f)) {
                            Text("Activar HUD", color = IceBlue, fontSize = 11.5.sp)
                        }
                    }
                    OutlinedButton(onClick = vm::dismissOnboarding) {
                        Text("Omitir", color = TextSecondary, fontSize = 11.5.sp)
                    }
                }
            }
        }

        // Resumen Post-Partida real (FPS promedio, 1% Low, Temp pico y duración)
        s.lastMatchSummary?.let { m ->
            val mins = m.durationSec / 60
            val secs = m.durationSec % 60
            Panel(title = "Última Partida · ${m.gameLabel}", accent = AccentViolet) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SpecTile("FPS Prom.", "${m.avgFps}", Modifier.weight(1f), highlight = AccentGreen)
                    SpecTile("Mín. 1%", "${m.low1PctFps}", Modifier.weight(1f), highlight = IceBlue)
                    SpecTile(
                        "Temp Pico",
                        String.format(Locale.US, "%.1f°C", m.peakTempC),
                        Modifier.weight(1f),
                        highlight = if (m.peakTempC >= 41f) AccentAmber else AccentEmerald
                    )
                    SpecTile("Tiempo", "${mins}m${secs}s", Modifier.weight(0.95f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Text(
                        "Limpiar resumen",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.bounceClick { vm.clearMatchSummary() }.padding(top = 2.dp)
                    )
                }
            }
        }

        // 4. Bento Grid de Telemetría en Tiempo Real (exacto a la Captura 4 de Zayon)
        Panel(title = "Monitoreo en Vivo") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Columna izquierda alta: RAM con barra vertical luminosa
                val ramShape = RoundedCornerShape(16.dp)
                Row(
                    Modifier
                        .weight(0.95f)
                        .fillMaxHeight()
                        .clip(ramShape)
                        .background(Color(0xFF0A1019))
                        .border(1.dp, BorderSubtle, ramShape)
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(
                        Modifier.fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("RAM", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${d?.ramCommercialGb ?: s.mem.commercialGb} GB",
                                color = IceBlue,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Column {
                            Text(
                                "${s.mem.usedPercent}%",
                                color = TextPrimary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text("${s.mem.availMb} MB lib.", color = TextSecondary, fontSize = 10.sp)
                            if (s.mem.zramTotalMb > 0L) {
                                Text(
                                    "ZRAM ${s.mem.zramUsedMb} MB",
                                    color = AccentEmerald.copy(alpha = 0.85f),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp
                                )
                            }
                        }
                    }
                    // Columna LED segmentada realista
                    Column(
                        Modifier
                            .width(16.dp)
                            .height(92.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.Bottom)
                    ) {
                        val segs = 10
                        val activeSegs = ((s.mem.usedFraction * segs) + 0.4f).toInt().coerceIn(1, segs)
                        for (idx in segs downTo 1) {
                            val lit = idx <= activeSegs
                            val segColor = when {
                                !lit -> Color(0xFF162232)
                                idx >= 9 -> AccentRed
                                idx >= 7 -> AccentAmber
                                else -> AccentEmerald
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(segColor)
                            )
                        }
                    }
                }

                // Columna derecha: 2 bloques (CPU + Disco con Limpiar Basura)
                Column(
                    Modifier.weight(1.15f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val boxShape = RoundedCornerShape(16.dp)
                    // CPU
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(boxShape)
                            .background(Color(0xFF0A1019))
                            .border(1.dp, BorderSubtle, boxShape)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("CPU · ${s.cpu.cores}c", color = TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                if (s.cpu.currentMhz > 0) String.format(Locale.US, "%.2f GHz", s.cpu.currentMhz / 1000f)
                                else "${s.cpu.usagePercent}%",
                                color = TextPrimary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        LinearProgressIndicator(
                            progress = { s.cpu.usageFraction },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                            color = IceBlue,
                            trackColor = Color(0xFF172233)
                        )
                    }

                    // Almacenamiento + acceso rápido Limpiar Basura
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(boxShape)
                            .background(Color(0xFF0A1019))
                            .border(1.dp, BorderSubtle, boxShape)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Disco", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(
                                String.format(Locale.US, "%.1f GB lib.", s.storage.freeGb),
                                color = AccentViolet,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        LinearProgressIndicator(
                            progress = { s.storage.usedFraction },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                            color = AccentViolet,
                            trackColor = Color(0xFF172233)
                        )
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .bounceClick { vm.cleanSystemJunk() }
                                .padding(top = 6.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text(
                                "🗑 Limpiar basura ›",
                                color = IceBlue,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Fila inferior: GPU · Pantalla · Temp · Batería
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SpecTile("GPU", d?.gpu ?: "—", Modifier.weight(1f))
                SpecTile(
                    "Temp",
                    String.format(Locale.US, "%.1f°C", s.battery.tempC),
                    Modifier.weight(0.75f),
                    highlight = if (s.battery.tempC >= 40f) AccentAmber else AccentGreen
                )
                SpecTile(
                    "Panel",
                    "${d?.maxRefreshRate?.toInt() ?: 60} Hz",
                    Modifier.weight(0.75f),
                    highlight = IceBlue
                )
            }
        }

        // 5. Biblioteca de Juegos (exacto al video 1 de Zayon con tarjeta destacada + Hold to Play)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Biblioteca de juegos  ${s.games.size}",
                color = TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
            PillBadge("SIN TOKENS", AccentGreen)
        }

        if (s.games.isEmpty()) {
            Panel {
                Text("No se detectaron juegos instalados aún (Free Fire, COD, PUBG, Roblox).", color = TextSecondary)
            }
        } else {
            val featured = s.games.first()
            // Tarjeta destacada "ÚLTIMA PARTIDA"
            val featShape = RoundedCornerShape(22.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(featShape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF162C46), Color(0xFF191636), Color(0xFF0B111C))
                        )
                    )
                    .border(
                        1.2.dp,
                        Brush.linearGradient(listOf(Color(0xFF38BDF8), Color(0xFFA855F7))),
                        featShape
                    )
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                    Column {
                        Text(
                            if (featured.pkg in s.savedProfilePkgs) "DESTACADO · PERFIL PROPIO ★"
                            else "DESTACADO · LISTO PARA JUGAR",
                            color = if (featured.pkg in s.savedProfilePkgs) HolidayGold else IceBlue,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(featured.label, color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                        Text(featured.pkg, color = TextSecondary, fontSize = 11.sp)
                    }
                    Box(
                        Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF193550))
                            .border(1.dp, IceBlue.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.SportsEsports, null, tint = IceBright, modifier = Modifier.size(28.dp))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { goTo(Tab.Graphics) },
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, IceBlue.copy(alpha = 0.55f))
                    ) {
                        Text("Texturas", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { vm.optimizeGame(featured) },
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, AccentViolet.copy(alpha = 0.65f))
                    ) {
                        Text("Compilar AOT", color = AccentViolet, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, maxLines = 1)
                    }
                }
                PrimaryButton(
                    text = "Jugar ${featured.label}",
                    icon = Icons.Filled.PlayArrow,
                    height = 46.dp,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { launchTarget = featured }
                )
            }

            if (s.games.size > 1) {
                Panel(title = "Otros juegos") {
                    s.games.drop(1).forEach { g ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(Modifier.weight(1f).bounceClick { launchTarget = g }) {
                                Text(g.label, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                Text(g.pkg, color = TextSecondary, fontSize = 11.sp)
                            }
                            StatusPill("AOT", active = false, onClick = { vm.optimizeGame(g) })
                            StatusPill("Jugar ▶", active = true, onClick = { launchTarget = g })
                        }
                    }
                }
            }
        }

        s.report?.let { r ->
            Panel(title = "Último Reporte VORTEX", accent = AccentGreen) {
                KeyValue("RAM liberada", "+${r.freedMb} MB (${r.ramBeforeMb} → ${r.ramAfterMb} MB)")
                KeyValue("Apps detenidas", r.killedApps.toString())
                KeyValue("Pantalla", "${r.refreshRate.toInt()} Hz")
                r.steps.forEach {
                    Text(
                        (if (it.ok) "✓ " else "✗ ") + it.name,
                        color = if (it.ok) TextPrimary else AccentAmber,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
    }

    // Hoja inferior estilo Zayon: "Mantén presionado para jugar" (video 1, 00:04 - 00:08)
    launchTarget?.let { game ->
        var useGameSpace by remember(game) { mutableStateOf(true) }
        var enableHud by remember(game) { mutableStateOf(true) }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

        ModalBottomSheet(
            onDismissRequest = { launchTarget = null },
            sheetState = sheetState,
            containerColor = SurfaceCard
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("LISTO PARA JUGAR", color = IceBlue, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(game.label, color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)

                SegmentedSelector(
                    options = listOf("Game Space", "Directo"),
                    selectedIndex = if (useGameSpace) 0 else 1,
                    onSelect = { useGameSpace = it == 0 }
                )

                if (useGameSpace) {
                    Text("FUNCIONES ACTIVAS", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill("Overlay HUD", active = enableHud, onClick = { enableHud = !enableHud })
                        StatusPill(
                            if (game.pkg in s.savedProfilePkgs) "Perfil ★" else "Guardar Perfil",
                            active = game.pkg in s.savedProfilePkgs,
                            onClick = { vm.saveProfileForGame(game.pkg, game.label) }
                        )
                        StatusPill("AOT", active = false, onClick = {
                            launchTarget = null
                            vm.optimizeGame(game)
                        })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.CheckCircle, null, tint = AccentGreen, modifier = Modifier.size(16.dp))
                        Text(
                            if (s.minecraftGraphics || s.textureEnabled) "Textura ANGLE (${s.textureLevel.label}) + Anti-Lag activo"
                            else "Modo Rendimiento + Blurs Off + Limpieza RAM",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                HoldToLaunchButton(
                    label = "Mantén presionado para jugar",
                    subtitle = if (useGameSpace) "VÍA VORTEX GAME SPACE" else "LANZAMIENTO DIRECTO",
                    onComplete = {
                        launchTarget = null
                        vm.launchGameWithOptions(game, useGameSpace, enableHud)
                    }
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
