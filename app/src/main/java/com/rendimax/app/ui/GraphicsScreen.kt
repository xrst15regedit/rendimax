package com.rendimax.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rendimax.app.MainViewModel
import com.rendimax.app.UiState
import com.rendimax.app.core.ColorModeOption
import com.rendimax.app.core.GraphicsDriverMode
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GraphicsScreen(s: UiState, vm: MainViewModel) {
    val d = s.device
    val maxHz = (d?.maxRefreshRate ?: 60f).roundToInt()
    val supportedRates = (d?.refreshRates ?: listOf(60f)).filter { it <= (d?.maxRefreshRate ?: 60f) + 0.5f }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        GradientText("Gráficos y Pantalla", 26.sp)
        Text(
            "Ajusta resolución interna del juego, límites de FPS reales para tu pantalla, color, antialiasing y driver gráfico.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // 1. Tasa de Refresco (limitada estrictamente a lo que soporta el celular)
        Panel(title = "Tasa de refresco (Límite real: $maxHz Hz)", accent = Neon) {
            Text(
                "Detectado en ${d?.displayName ?: "tu celular"}: máximo $maxHz Hz. Solo se muestran las frecuencias reales de tu panel.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                supportedRates.forEach { rate ->
                    val hzInt = rate.roundToInt()
                    val isMax = hzInt == maxHz
                    FilterChip(
                        selected = s.selectedHz.roundToInt() == hzInt,
                        onClick = { vm.applyRefreshRate(rate) },
                        label = { Text(if (isMax) "$hzInt Hz (Máx)" else "$hzInt Hz") }
                    )
                }
            }
        }

        // 2. Resolución del Juego y Límites de FPS
        Panel(title = "Resolución del Juego y Límite de FPS") {
            val scalePct = (s.resolutionScale * 100).roundToInt()
            val w = ((d?.nativeWidth ?: 1080) * s.resolutionScale).roundToInt()
            val h = ((d?.nativeHeight ?: 2400) * s.resolutionScale).roundToInt()

            Text(
                "Escala de renderizado: $scalePct% ($w × $h px)",
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            Text(
                "Bajar al 75%–85% reduce la carga de la GPU y evita bajones o tirones en combates intensos.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = s.resolutionScale.coerceIn(0.40f, 1.00f),
                onValueChange = { vm.updateResolutionDraft((it * 20).roundToInt() / 20f, s.globalResolution, s.fpsCap) },
                valueRange = 0.40f..1.00f,
                steps = 11
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    0.45f to "45% Minecraft",
                    0.65f to "65% Ultra FPS",
                    0.80f to "80% Fluido",
                    1.0f to "100% Nativa"
                ).forEach { (v, lbl) ->
                    FilterChip(
                        selected = (s.resolutionScale * 100).roundToInt() == (v * 100).roundToInt(),
                        onClick = { vm.updateResolutionDraft(v, s.globalResolution, s.fpsCap) },
                        label = { Text(lbl, fontSize = 11.sp) }
                    )
                }
            }

            // Límite de FPS filtrado por el máximo real del dispositivo
            Text(
                "Límite de FPS (según tu pantalla de $maxHz Hz)",
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
            val fpsOptions = buildList {
                add(0 to "Máximo ($maxHz FPS)")
                listOf(60, 90, 120, 144).filter { it <= maxHz }.forEach { cap ->
                    add(cap to "$cap FPS")
                }
            }.distinctBy { it.first }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fpsOptions.forEach { (cap, label) ->
                    FilterChip(
                        selected = s.fpsCap == cap,
                        onClick = { vm.updateResolutionDraft(s.resolutionScale, s.globalResolution, cap) },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Aplicar a toda la pantalla (wm size)", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "Desactivado = solo a juegos seleccionados (Game Overlay). Activado = reescala todo el sistema.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = s.globalResolution,
                    onCheckedChange = { vm.updateResolutionDraft(s.resolutionScale, it, s.fpsCap) }
                )
            }

            PrimaryButton(
                text = "Guardar Resolución y FPS",
                modifier = Modifier.fillMaxWidth(),
                onClick = vm::applyResolutionAndFps
            )
        }

        // 3. Saturación de Color y Modo de Color
        Panel(title = "Saturación y Modo de Color") {
            Text(
                "Saturación de color: ${"%.1f".format(s.saturation)}x " +
                    when {
                        s.saturation <= 1.05f -> "(Normal)"
                        s.saturation <= 1.45f -> "(Colores vivos)"
                        else -> "(Intenso para shooters)"
                    },
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            Text(
                "Resalta enemigos y entorno en Free Fire. En algunos procesadores el fabricante bloquea SurfaceFlinger.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = s.saturation,
                onValueChange = vm::updateSaturationDraft,
                valueRange = 1.0f..2.0f,
                steps = 9
            )
            RainbowSaturationBar()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1.0f to "1.0x Normal", 1.3f to "1.3x Vivo", 1.6f to "1.6x Intenso").forEach { (v, lbl) ->
                    OutlinedButton(onClick = { vm.applySaturation(v) }, modifier = Modifier.weight(1f)) {
                        Text(lbl, fontSize = 11.sp)
                    }
                }
            }
            Button(onClick = { vm.applySaturation(s.saturation) }, modifier = Modifier.fillMaxWidth()) {
                Text("Aplicar Saturación")
            }
            if (s.saturationCompat == false) {
                Text(
                    "Nota: Tu marca bloquea la saturación por SurfaceFlinger; usa las opciones de “Modo de color” abajo.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Warn
                )
            }

            Text(
                "Modo de color del panel",
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ColorModeOption.entries.forEach { opt ->
                    FilterChip(
                        selected = s.colorMode == opt,
                        onClick = { vm.applyColorMode(opt) },
                        label = { Text(opt.label, fontSize = 12.sp) }
                    )
                }
            }
        }

        // 4. Antialiasing 4x MSAA y Controlador de Gráficos
        Panel(title = "Antialiasing y Controlador Gráfico") {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Forzar Antialiasing 4x MSAA", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        "Suaviza bordes dentados en OpenGL ES 2.0. En gama baja déjalo apagado para ganar más FPS.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = s.msaa4xEnabled, onCheckedChange = vm::toggleMsaa4x)
            }

            Text(
                "Controlador de gráficos (Graphics Driver)",
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
            Text(
                "Selecciona qué controlador gráfico de Android usarán tus juegos seleccionados.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GraphicsDriverMode.entries.forEach { mode ->
                    FilterChip(
                        selected = s.driverMode == mode,
                        onClick = { vm.applyGraphicsDriver(mode) },
                        label = { Text(mode.label, fontSize = 12.sp) }
                    )
                }
            }
            Text(
                s.driverMode.desc,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
