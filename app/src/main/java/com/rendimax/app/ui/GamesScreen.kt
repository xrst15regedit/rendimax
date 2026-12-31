package com.rendimax.app.ui

import android.view.MotionEvent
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rendimax.app.MainViewModel
import com.rendimax.app.UiState
import com.rendimax.app.shizuku.ShizukuStatus
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun GamesScreen(s: UiState, vm: MainViewModel) {
    var subTab by rememberSaveable { mutableIntStateOf(0) }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            Text("GAME LAB · OPTIMIZACIÓN TÁCTIL", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            GradientText("Táctil y Sensibilidad", 26.sp)
        }

        // Selector de 3 pills estilo Zayon Game Optimize
        SegmentedSelector(
            options = listOf("Sensibilidad", "Prueba Táctil", "Fix Touch"),
            selectedIndex = subTab,
            onSelect = { subTab = it }
        )

        when (subTab) {
            0 -> SensitivityCalibratorCard(s, vm)
            1 -> TouchTestLabSection(s)
            2 -> FixTouchSection(s, vm)
        }
        Spacer(Modifier.height(10.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SensitivityCalibratorCard(s: UiState, vm: MainViewModel) {
    val d = s.device
    val nativeW = d?.nativeWidth ?: 1080
    val nativeDpi = (d?.nativeDensityDpi ?: 420).coerceAtLeast(160)
    val baseDp = ((nativeW * 160f) / nativeDpi).roundToInt()

    Panel(
        title = if (s.sensActive) "Calibrador X / Y · ACTIVO" else "Calibrador Sensibilidad X / Y",
        accent = if (s.sensActive) AccentGreen else IceBlue
    ) {
        Text(
            "Calibra sensibilidad horizontal (X), vertical (Y) hasta 2000% y el DPI manual (Ancho mínimo).",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = s.sensX == 120 && s.sensY == 140,
                onClick = { vm.updateSensitivityDraft(120, 140, s.sensDpiScaling, s.manualDpWidth) },
                label = { Text("Preciso", fontSize = 11.sp) }
            )
            FilterChip(
                selected = s.sensX == 250 && s.sensY == 300,
                onClick = { vm.updateSensitivityDraft(250, 300, s.sensDpiScaling, s.manualDpWidth) },
                label = { Text("Equilibrado", fontSize = 11.sp) }
            )
            FilterChip(
                selected = s.sensX == 500 && s.sensY == 750,
                onClick = { vm.updateSensitivityDraft(500, 750, s.sensDpiScaling, s.manualDpWidth) },
                label = { Text("Alzar Mira (Y+)", fontSize = 11.sp) }
            )
            FilterChip(
                selected = s.sensX == 1200 && s.sensY == 1500,
                onClick = { vm.updateSensitivityDraft(1200, 1500, s.sensDpiScaling, s.manualDpWidth) },
                label = { Text("Insano 360°", fontSize = 11.sp) }
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Eje X · Horizontal (Giro)", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            val multX = when {
                s.sensX <= 100 -> (s.sensX / 100f).coerceIn(0.50f, 1.0f)
                s.sensX <= 400 -> (1.0f + ((s.sensX - 100) / 300f) * 1.00f).coerceIn(1.0f, 2.0f)
                else -> (2.0f + ((s.sensX - 400) / 1600f) * 1.50f).coerceIn(2.0f, 3.50f)
            }
            Text("${s.sensX}% (${"%.2f".format(java.util.Locale.US, multX)}x)", color = IceBlue, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = s.sensX.toFloat(),
            onValueChange = { vm.updateSensitivityDraft(it.roundToInt(), s.sensY, s.sensDpiScaling, s.manualDpWidth) },
            valueRange = 50f..2000f
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Eje Y · Vertical (Alzar mira)", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            val multY = when {
                s.sensY <= 100 -> (s.sensY / 100f).coerceIn(0.50f, 1.0f)
                s.sensY <= 400 -> (1.0f + ((s.sensY - 100) / 300f) * 1.00f).coerceIn(1.0f, 2.0f)
                else -> (2.0f + ((s.sensY - 400) / 1600f) * 1.50f).coerceIn(2.0f, 3.50f)
            }
            Text("${s.sensY}% (${"%.2f".format(java.util.Locale.US, multY)}x)", color = AccentGreen, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = s.sensY.toFloat(),
            onValueChange = { vm.updateSensitivityDraft(s.sensX, it.roundToInt(), s.sensDpiScaling, s.manualDpWidth) },
            valueRange = 50f..2000f
        )

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Filtro Anti-Jitter (Estabilizador)", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("Suprime micro-temblores al apuntar con sensibilidad alta", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            }
            Switch(
                checked = s.sensAntiJitter,
                onCheckedChange = vm::toggleSensAntiJitter
            )
        }

        Text("Curva de respuesta táctil", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        SegmentedSelector(
            options = listOf("Lineal (1:1)", "Progresiva (Alzar Mira)"),
            selectedIndex = s.sensCurveMode,
            onSelect = vm::setSensCurveMode
        )

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("DPI Manual (Ancho mínimo)", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("Fábrica: $baseDp dp · Elegido: ${s.manualDpWidth} dp", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            }
            Switch(
                checked = s.sensDpiScaling,
                onCheckedChange = { vm.updateSensitivityDraft(s.sensX, s.sensY, it, s.manualDpWidth) }
            )
        }

        if (s.sensDpiScaling) {
            Slider(
                value = s.manualDpWidth.toFloat().coerceIn(320f, 800f),
                onValueChange = { vm.updateSensitivityDraft(s.sensX, s.sensY, true, it.roundToInt()) },
                valueRange = 320f..800f
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { vm.updateSensitivityDraft(s.sensX, s.sensY, true, (s.manualDpWidth - 10).coerceAtLeast(320)) }) {
                    Text("-10", color = TextPrimary, fontSize = 11.sp)
                }
                OutlinedButton(onClick = { vm.updateSensitivityDraft(s.sensX, s.sensY, true, (s.manualDpWidth + 10).coerceAtMost(800)) }) {
                    Text("+10", color = TextPrimary, fontSize = 11.sp)
                }
                listOf(420, 480, 560, 650).forEach { dpPreset ->
                    FilterChip(
                        selected = s.manualDpWidth == dpPreset,
                        onClick = { vm.updateSensitivityDraft(s.sensX, s.sensY, true, dpPreset) },
                        label = { Text("$dpPreset dp", fontSize = 11.sp) }
                    )
                }
            }
        }

        PrimaryButton(
            text = "CALIBRAR Y ACTIVAR SENSIBILIDAD",
            modifier = Modifier.fillMaxWidth(),
            onClick = vm::calibrateSensitivity
        )

        if (s.sensActive || s.sensX != 100 || s.sensY != 100) {
            OutlinedButton(onClick = vm::resetSensitivity, modifier = Modifier.fillMaxWidth()) {
                Text("Restablecer sensibilidad y DPI original", color = TextPrimary)
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TouchTestLabSection(s: UiState) {
    val d = s.device
    var velX by remember { mutableIntStateOf(0) }
    var velY by remember { mutableIntStateOf(0) }
    var touchHz by remember { mutableIntStateOf(0) }
    var maxFingers by remember { mutableIntStateOf(0) }
    var activeFingers by remember { mutableIntStateOf(0) }
    var lastX by remember { mutableFloatStateOf(0f) }
    var lastY by remember { mutableFloatStateOf(0f) }
    var lastTimeMs by remember { mutableLongStateOf(0L) }
    var eventCount by remember { mutableIntStateOf(0) }
    var windowStartMs by remember { mutableLongStateOf(0L) }

    // Card "Pantalla de este teléfono" (Grid 2x2 estilo Zayon)
    Panel(title = "Pantalla de este teléfono") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SpecTile("Tasa de refresco", "${d?.maxRefreshRate?.toInt() ?: 60} Hz", Modifier.weight(1f), highlight = IceBlue)
            SpecTile("Muestreo táctil", if (touchHz > 0) "$touchHz Hz" else "Desliza abajo", Modifier.weight(1f), highlight = AccentGreen)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SpecTile("Multitáctil máx.", if (maxFingers > 0) "$maxFingers dedos" else "Prueba abajo", Modifier.weight(1f))
            SpecTile("Resolución", "${d?.nativeWidth ?: 1080}×${d?.nativeHeight ?: 2400}", Modifier.weight(1f))
        }
    }

    // Zona interactiva de prueba táctil + multitáctil
    Panel(title = "Laboratorio Táctil (Multitáctil · Hz · X/Y)") {
        Text(
            "Desliza rápido o apoya varios dedos a la vez para medir el muestreo táctil real (Hz), multitáctil y velocidad X/Y.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF090F18))
                .border(1.2.dp, IceBlue.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .pointerInteropFilter { ev ->
                    val now = ev.eventTime
                    activeFingers = if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                        0
                    } else ev.pointerCount
                    if (activeFingers > maxFingers) maxFingers = activeFingers

                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            lastX = ev.x; lastY = ev.y; lastTimeMs = now
                            windowStartMs = now; eventCount = 1
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dt = (now - lastTimeMs).coerceAtLeast(1L)
                            velX = ((abs(ev.x - lastX) * 1000f) / dt).roundToInt()
                            velY = ((abs(ev.y - lastY) * 1000f) / dt).roundToInt()
                            lastX = ev.x; lastY = ev.y; lastTimeMs = now
                            eventCount += ev.historySize + 1
                            val span = (now - windowStartMs).coerceAtLeast(1L)
                            if (span >= 120L) {
                                touchHz = ((eventCount * 1000L) / span).toInt().coerceIn(30, 1000)
                            }
                            true
                        }
                        else -> true
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("DESLIZA O APOYA VARIOS DEDOS AQUÍ", color = IceBlue, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text(
                    "Dedos: $activeFingers (Máx: $maxFingers)  ·  ${if (touchHz > 0) "$touchHz Hz" else "-- Hz"}",
                    color = TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    "X: $velX px/s   ·   Y: $velY px/s",
                    color = TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun FixTouchSection(s: UiState, vm: MainViewModel) {
    LaunchedEffect(s.shizuku) {
        if (s.shizuku == ShizukuStatus.READY && s.touchDiagnostics.isEmpty()) {
            vm.scanTouchDiagnostics()
        }
    }

    Panel(title = "Diagnóstico Fix Touch (Estilo Zayon)", accent = IceBlue) {
        Text(
            "Analiza ajustes ocultos del sistema que frenan la respuesta táctil en Free Fire y los corrige en 1 toque.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        if (s.shizuku != ShizukuStatus.READY) {
            Text("Conecta Shizuku para escanear y corregir los ajustes táctiles.", color = AccentAmber, fontSize = 13.sp)
        } else {
            if (s.touchDiagnostics.isEmpty()) {
                OutlinedButton(onClick = vm::scanTouchDiagnostics, modifier = Modifier.fillMaxWidth()) {
                    Text("Escanear pantalla táctil", color = TextPrimary)
                }
            } else {
                s.touchDiagnostics.forEach { item ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0A1019))
                            .border(
                                1.dp,
                                if (item.healthy) AccentGreen.copy(alpha = 0.35f) else AccentAmber.copy(alpha = 0.55f),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(item.title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(item.detail, color = TextSecondary, fontSize = 11.sp)
                        }
                        PillBadge(if (item.healthy) "Normal ✓" else "Corregir", if (item.healthy) AccentGreen else AccentAmber)
                    }
                }
                PrimaryButton(
                    text = "Corregir ahora",
                    icon = Icons.Filled.Bolt,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = vm::fixTouchNow
                )
            }
        }
    }
}

@Composable
private fun GamesListSection(s: UiState, vm: MainViewModel) {
    Text("Juegos vigilados por VORTEX", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    if (s.games.isEmpty()) {
        Panel { Text("No se detectaron juegos instalados.", color = TextSecondary) }
    }
    s.games.forEach { g ->
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = g.pkg in s.selectedGames, onCheckedChange = { vm.toggleGame(g.pkg) })
                Column(Modifier.weight(1f)) {
                    Text(g.label, color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text(g.pkg, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(text = "Jugar + Boost", height = 42.dp, modifier = Modifier.weight(1f)) {
                    vm.playWithBoost(g)
                }
                OutlinedButton(onClick = { vm.optimizeGame(g) }, modifier = Modifier.weight(1f).height(42.dp)) {
                    Text("Compilar AOT", color = TextPrimary, fontSize = 12.sp)
                }
            }
        }
    }
}
