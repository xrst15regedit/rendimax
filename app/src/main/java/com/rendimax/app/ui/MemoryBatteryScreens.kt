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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rendimax.app.MainViewModel
import com.rendimax.app.UiState
import com.rendimax.app.core.BatteryMode
import com.rendimax.app.shizuku.ShizukuStatus

@Composable
fun SystemResourcesScreen(s: UiState, vm: MainViewModel) {
    var section by rememberSaveable { mutableIntStateOf(0) }
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Memoria y Batería", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Neon)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(
                selected = section == 0,
                onClick = { section = 0 },
                label = { Text("Memoria RAM y Apps") }
            )
            FilterChip(
                selected = section == 1,
                onClick = { section = 1 },
                label = { Text("Batería y Temperatura") }
            )
        }

        if (section == 0) {
            MemorySection(s, vm)
        } else {
            BatterySection(s, vm)
        }
    }
}

@Composable
private fun MemorySection(s: UiState, vm: MainViewModel) {
    LaunchedEffect(s.shizuku) {
        if (s.shizuku == ShizukuStatus.READY && !s.bgLoaded) vm.loadBgApps()
    }
    Panel(title = "Memoria RAM (${s.device?.ramCommercialGb ?: s.mem.commercialGb} GB Físicos)") {
        LinearProgressIndicator(
            progress = { s.mem.usedFraction },
            modifier = Modifier.fillMaxWidth(),
            color = if (s.mem.usedFraction > 0.85f) Danger else Neon,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
        KeyValue("Consumo actual", "${s.mem.usedPercent}% (${s.mem.usedMb} MB usados)")
        KeyValue("Disponible para juegos", "${s.mem.availMb} MB libres de ${s.mem.totalMb} MB")
        if (s.mem.zramTotalMb > 0) {
            KeyValue("ZRAM / RAM Virtual", "${s.mem.zramUsedMb} / ${s.mem.zramTotalMb} MB")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = vm::cleanRam, modifier = Modifier.weight(1f)) { Text("Liberar RAM") }
            OutlinedButton(onClick = vm::cleanCache, modifier = Modifier.weight(1f)) { Text("Limpiar caché") }
        }
    }

    Panel(title = "Apps activas en segundo plano") {
        if (s.shizuku != ShizukuStatus.READY) {
            Text("Conecta Shizuku para detectar y cerrar procesos ocultos en segundo plano.")
        } else if (s.bgApps.isEmpty()) {
            Text(if (s.bgLoaded) "No hay apps de usuario consumiendo RAM en segundo plano. ¡Todo limpio!" else "Buscando…")
            OutlinedButton(onClick = vm::loadBgApps) { Text("Actualizar lista") }
        } else {
            s.bgApps.forEach { a ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = a.selected, onCheckedChange = { vm.toggleBgApp(a.pkg) })
                    Column(Modifier.weight(1f)) {
                        Text(a.label, fontWeight = FontWeight.Medium)
                        Text(
                            a.pkg,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = vm::killSelectedBg, modifier = Modifier.weight(1f)) { Text("Cerrar seleccionadas") }
                OutlinedButton(onClick = vm::loadBgApps, modifier = Modifier.weight(1f)) { Text("Actualizar") }
            }
        }
    }
}

@Composable
private fun BatterySection(s: UiState, vm: MainViewModel) {
    Panel(title = "Estado de Batería y Térmico") {
        LinearProgressIndicator(
            progress = { s.battery.level / 100f },
            modifier = Modifier.fillMaxWidth(),
            color = if (s.battery.level <= 20) Danger else Neon,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
        KeyValue("Nivel", "${s.battery.level}%" + if (s.battery.charging) " (cargando)" else "")
        KeyValue("Temperatura", "%.1f °C".format(s.battery.tempC))
        KeyValue("Estado térmico", s.battery.thermal)
    }
    BatteryMode.entries.forEach { m ->
        Panel(title = m.label) {
            Text(
                m.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = { vm.applyBatteryMode(m) }, modifier = Modifier.fillMaxWidth()) { Text("Activar") }
        }
    }
    if (s.restorePending) {
        OutlinedButton(onClick = vm::restoreAll, modifier = Modifier.fillMaxWidth()) {
            Text("Volver a la configuración original")
        }
    }
}
