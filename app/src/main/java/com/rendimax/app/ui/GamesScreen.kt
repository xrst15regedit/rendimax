package com.rendimax.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rendimax.app.MainViewModel
import com.rendimax.app.UiState
import com.rendimax.app.core.DeviceTier
import com.rendimax.app.core.PlayStyle
import com.rendimax.app.core.SensitivityGenerator

@Composable
fun GamesScreen(s: UiState, vm: MainViewModel) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Juegos", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Neon)
        Text(
            "Marca los juegos que quieres acelerar con “Máximo rendimiento”. " +
                "“Jugar con boost” aplica modo rendimiento, cierra apps y abre el juego.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (s.games.isEmpty()) {
            Panel { Text("No se detectaron juegos instalados.") }
        }
        s.games.forEach { g ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = g.pkg in s.selectedGames, onCheckedChange = { vm.toggleGame(g.pkg) })
                    Column(Modifier.weight(1f)) {
                        Text(g.label, fontWeight = FontWeight.Bold)
                        Text(g.pkg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.playWithBoost(g) }, modifier = Modifier.weight(1f)) { Text("Jugar con boost") }
                    OutlinedButton(onClick = { vm.optimizeGame(g) }, modifier = Modifier.weight(1f)) { Text("Optimizar") }
                }
            }
        }

        TouchCard(s, vm)
        SensitivityCard(s)
    }
}

@Composable
private fun TouchCard(s: UiState, vm: MainViewModel) {
    var value by remember(s.longPressMs) { mutableFloatStateOf(s.longPressMs.toFloat()) }
    Panel(title = "Calibración táctil") {
        Text(
            "Tiempo de pulsación larga: ${value.toInt()} ms. Menos = el teléfono responde más rápido a tus toques.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(value = value, onValueChange = { value = it }, valueRange = 150f..800f, steps = 12)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { value = 250f }, modifier = Modifier.weight(1f)) { Text("Gamer 250") }
            OutlinedButton(onClick = { value = 400f }, modifier = Modifier.weight(1f)) { Text("Normal 400") }
        }
        Button(onClick = { vm.setTouch(value.toInt()) }, modifier = Modifier.fillMaxWidth()) { Text("Aplicar") }
    }
}

@Composable
private fun SensitivityCard(s: UiState) {
    var style by remember { mutableStateOf(PlayStyle.BALANCED) }
    val d = s.device
    Panel(title = "Sensibilidad sugerida (Free Fire)") {
        Text(
            "Valores de partida según tu equipo (${d?.tier?.label ?: DeviceTier.MID.label}). " +
                "Cópialos en Ajustes ▸ Sensibilidad dentro del juego y ajusta a tu gusto.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayStyle.entries.forEach { st ->
                FilterChip(selected = style == st, onClick = { style = st }, label = { Text(st.label) })
            }
        }
        val preset = SensitivityGenerator.generate(d?.tier ?: DeviceTier.MID, style, d?.maxRefreshRate ?: 60f)
        preset.values.forEach { (name, v) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(0.9f))
                LinearProgressIndicator(progress = { v / 100f }, modifier = Modifier.weight(1.2f), color = Neon,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant)
                Text("$v", Modifier.weight(0.3f).padding(start = 8.dp), fontWeight = FontWeight.Bold)
            }
        }
    }
}
