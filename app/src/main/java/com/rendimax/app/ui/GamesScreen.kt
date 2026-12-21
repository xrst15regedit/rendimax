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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rendimax.app.MainViewModel
import com.rendimax.app.UiState
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun GamesScreen(s: UiState, vm: MainViewModel) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Juegos y Sensibilidad X/Y", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Neon)
        Text(
            "Calibra la sensibilidad horizontal (X) y vertical (Y) de tu pantalla y del juego, prueba el muestreo táctil y lanza tus juegos acelerados.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SensitivityCalibratorCard(s, vm)
        TouchTestLabCard()

        Text("Tus juegos instalados", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Cyan)
        if (s.games.isEmpty()) {
            Panel {
                Text("No se detectaron juegos instalados todavía (ej. Free Fire, COD, PUBG, Roblox).")
            }
        }
        s.games.forEach { g ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = g.pkg in s.selectedGames, onCheckedChange = { vm.toggleGame(g.pkg) })
                    Column(Modifier.weight(1f)) {
                        Text(g.label, fontWeight = FontWeight.Bold)
                        Text(
                            g.pkg,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.playWithBoost(g) }, modifier = Modifier.weight(1f)) {
                        Text("Jugar con Boost")
                    }
                    OutlinedButton(onClick = { vm.optimizeGame(g) }, modifier = Modifier.weight(1f)) {
                        Text("Anti-Tirones")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SensitivityCalibratorCard(s: UiState, vm: MainViewModel) {
    val d = s.device
    val nativeW = d?.nativeWidth ?: 1080
    val nativeDpi = (d?.nativeDensityDpi ?: 420).coerceAtLeast(160)
    val baseDp = ((nativeW * 160f) / nativeDpi).roundToInt()

    val weighted = s.sensX * 0.45f + s.sensY * 0.55f
    val factor = (100f / weighted).coerceIn(0.78f, 1.20f)
    val previewDpi = (nativeDpi * factor).roundToInt()
    val previewDp = ((nativeW * 160f) / previewDpi).roundToInt()

    Panel(
        title = if (s.sensActive) "Calibrador Sensibilidad X / Y · ACTIVO" else "Calibrador Sensibilidad X / Y",
        accent = if (s.sensActive) Neon else Cyan
    ) {
        Text(
            "Ajusta directamente la velocidad de rastreo táctil del celular y el escalado DPI efectivo dentro del juego.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Presets rápidos de calibración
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

        // Eje X (Horizontal) hasta 2000%
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Eje X · Horizontal (Giro de cámara)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text("${s.sensX}%", color = Neon, fontWeight = FontWeight.ExtraBold)
        }
        Slider(
            value = s.sensX.toFloat(),
            onValueChange = { vm.updateSensitivityDraft(it.roundToInt(), s.sensY, s.sensDpiScaling, s.manualDpWidth) },
            valueRange = 50f..2000f
        )

        // Eje Y (Vertical) hasta 2000%
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Eje Y · Vertical (Alzar mira / Disparo)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text("${s.sensY}%", color = Cyan, fontWeight = FontWeight.ExtraBold)
        }
        Slider(
            value = s.sensY.toFloat(),
            onValueChange = { vm.updateSensitivityDraft(s.sensX, it.roundToInt(), s.sensDpiScaling, s.manualDpWidth) },
            valueRange = 50f..2000f
        )

        // Switch de DPI manual editable
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Cambiar DPI manual (Ancho mínimo)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(
                    "Fábrica: $baseDp dp · Actual elegido: ${s.manualDpWidth} dp",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                    Text("-10", fontSize = 11.sp)
                }
                OutlinedButton(onClick = { vm.updateSensitivityDraft(s.sensX, s.sensY, true, (s.manualDpWidth + 10).coerceAtMost(800)) }) {
                    Text("+10", fontSize = 11.sp)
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

        Button(
            onClick = vm::calibrateSensitivity,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Neon, contentColor = Color.Black)
        ) {
            Text("CALIBRAR Y ACTIVAR SENSIBILIDAD", fontWeight = FontWeight.ExtraBold)
        }

        if (s.sensActive || s.sensX != 100 || s.sensY != 100) {
            OutlinedButton(onClick = vm::resetSensitivity, modifier = Modifier.fillMaxWidth()) {
                Text("Restablecer sensibilidad original (100% / DPI fábrica)")
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TouchTestLabCard() {
    var velX by remember { mutableIntStateOf(0) }
    var velY by remember { mutableIntStateOf(0) }
    var touchHz by remember { mutableIntStateOf(0) }
    var lastX by remember { mutableFloatStateOf(0f) }
    var lastY by remember { mutableFloatStateOf(0f) }
    var lastTimeMs by remember { mutableLongStateOf(0L) }
    var eventCount by remember { mutableIntStateOf(0) }
    var windowStartMs by remember { mutableLongStateOf(0L) }

    Panel(title = "Laboratorio Táctil en Vivo (Prueba tu X / Y)") {
        Text(
            "Desliza rápido el dedo aquí abajo como si levantaras mira para medir tu respuesta horizontal (X), vertical (Y) y tasa de muestreo táctil (Hz).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp))
                .border(1.dp, Cyan.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .pointerInteropFilter { ev ->
                    val now = ev.eventTime
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            lastX = ev.x
                            lastY = ev.y
                            lastTimeMs = now
                            windowStartMs = now
                            eventCount = 1
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dt = (now - lastTimeMs).coerceAtLeast(1L)
                            velX = ((abs(ev.x - lastX) * 1000f) / dt).roundToInt()
                            velY = ((abs(ev.y - lastY) * 1000f) / dt).roundToInt()
                            lastX = ev.x
                            lastY = ev.y
                            lastTimeMs = now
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
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "DESLIZA AQUÍ PARA PROBAR",
                    fontWeight = FontWeight.Bold,
                    color = Neon,
                    fontSize = 13.sp
                )
                Text(
                    "X: $velX px/s  ·  Y: $velY px/s  ·  Muestreo: ${if (touchHz > 0) "$touchHz Hz" else "-- Hz"}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
