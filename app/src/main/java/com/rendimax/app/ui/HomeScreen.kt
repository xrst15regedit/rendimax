package com.rendimax.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import com.rendimax.app.shizuku.SHIZUKU_PACKAGE
import com.rendimax.app.shizuku.ShizukuStatus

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
    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
fun ShizukuCard(s: UiState, vm: MainViewModel) {
    val ctx = LocalContext.current
    val (title, body, color) = when (s.shizuku) {
        ShizukuStatus.READY -> Triple(
            "Shizuku conectado",
            "Modo " + (if (s.shizukuUid == 0) "root" else "ADB/shell") + " · todas las funciones activas",
            Neon
        )
        ShizukuStatus.CONNECTING -> Triple("Conectando…", "Enlazando con el servicio de Shizuku", Cyan)
        ShizukuStatus.NO_PERMISSION -> Triple("Falta el permiso", "Shizuku está activo. Concede el permiso a RendiMax.", Warn)
        ShizukuStatus.NOT_RUNNING -> Triple("Shizuku no está activo", "Ábrelo y pulsa “Iniciar” (necesita depuración inalámbrica).", Warn)
        ShizukuStatus.NOT_INSTALLED -> Triple("Shizuku no instalado", "Es necesario para aplicar los ajustes avanzados sin root.", Danger)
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

@Composable
fun HomeScreen(s: UiState, vm: MainViewModel, goTo: (Tab) -> Unit) {
    val d = s.device
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("RendiMax", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Neon)

        Panel(title = d?.displayName ?: "Detectando dispositivo…") {
            if (d != null) {
                KeyValue("Marca / modelo", "${d.brand} · ${d.model}")
                KeyValue("Android", "${d.androidVersion} (API ${d.sdk})")
                KeyValue("Procesador", d.soc)
                KeyValue("RAM", "%.1f GB".format(d.ramTotalMb / 1024.0))
                KeyValue("Pantalla", "hasta ${d.maxRefreshRate.toInt()} Hz")
                KeyValue("Categoría", d.tier.label)
            }
        }

        ShizukuCard(s, vm)

        Panel(title = "Memoria RAM") {
            LinearProgressIndicator(
                progress = { s.mem.usedFraction },
                modifier = Modifier.fillMaxWidth().height(10.dp),
                color = if (s.mem.usedFraction > 0.85f) Danger else Neon,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
            Text("${s.mem.usedMb} MB en uso de ${s.mem.totalMb} MB · ${s.mem.availMb} MB libres",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // Botón principal
        Button(
            onClick = vm::fullBoost,
            modifier = Modifier.fillMaxWidth().height(72.dp),
            shape = RoundedCornerShape(20.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Neon, contentColor = Color.Black)
        ) {
            Icon(Icons.Filled.Bolt, null, Modifier.size(30.dp))
            Spacer(Modifier.size(8.dp))
            Text("MÁXIMO RENDIMIENTO", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickTile("Máx. FPS", Icons.Filled.Speed, Modifier.weight(1f), vm::maxFps)
            QuickTile("Liberar RAM", Icons.Filled.CleaningServices, Modifier.weight(1f), vm::cleanRam)
            QuickTile("Limpiar caché", Icons.Filled.CleaningServices, Modifier.weight(1f), vm::cleanCache)
        }

        if (s.restorePending) {
            OutlinedButton(onClick = vm::restoreAll, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Undo, null)
                Spacer(Modifier.size(8.dp))
                Text("Restaurar ajustes originales")
            }
        }

        s.report?.let { r ->
            Panel(title = "Último resultado", accent = Neon) {
                KeyValue("RAM libre", "${r.ramBeforeMb} MB → ${r.ramAfterMb} MB")
                KeyValue("Apps cerradas", r.killedApps.toString())
                KeyValue("Pantalla", "${r.refreshRate.toInt()} Hz")
                r.steps.forEach {
                    Text((if (it.ok) "✓ " else "✗ ") + it.name,
                        color = if (it.ok) MaterialTheme.colorScheme.onSurface else Warn,
                        style = MaterialTheme.typography.bodySmall)
                }
                if (r.steps.any { !it.ok }) {
                    Text("Los ✗ no son compatibles con tu marca/versión; el resto sí se aplicó.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun QuickTile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.height(80.dp), shape = RoundedCornerShape(16.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = Neon)
            Text(label, fontSize = 12.sp)
        }
    }
}
