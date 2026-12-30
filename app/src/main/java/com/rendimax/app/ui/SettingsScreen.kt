package com.rendimax.app.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rendimax.app.MainViewModel
import com.rendimax.app.UiState

private fun oemTip(brand: String): String = when {
    brand.contains("xiaomi", true) || brand.contains("redmi", true) || brand.contains("poco", true) ->
        "Xiaomi/Redmi/POCO: activa también “Depuración USB (ajustes de seguridad)” en Opciones de desarrollador."
    brand.contains("samsung", true) ->
        "Samsung: Ajustes ▸ Opciones de desarrollador ▸ Depuración inalámbrica (conectado a Wi-Fi)."
    brand.contains("honor", true) || brand.contains("huawei", true) ->
        "Honor: activa Opciones de desarrollador y “Depuración USB”; luego inicia mediante depuración inalámbrica."
    brand.contains("oppo", true) || brand.contains("realme", true) || brand.contains("oneplus", true) ->
        "${brand}: activa “Desactivar monitoreo de permisos” en Opciones de desarrollador para que Shizuku no sea bloqueado."
    brand.contains("vivo", true) || brand.contains("iqoo", true) ->
        "vivo: permite que Shizuku corra en segundo plano sin restricciones de batería."
    else -> "Activa Opciones de desarrollador y la depuración inalámbrica."
}

@Composable
fun SettingsScreen(s: UiState, vm: MainViewModel) {
    val ctx = LocalContext.current
    var showLog by remember { mutableStateOf(false) }
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        GradientText("Ajustes y Restauración", 26.sp)

        ShizukuCard(s, vm)

        Panel(title = "Backend de Privilegios (Shizuku / Sui / Dhizuku)", accent = IceBlue) {
            KeyValue("Motor activo", s.backendLabel)
            KeyValue("UID actual", if (s.shizukuUid >= 0) "${s.shizukuUid}" else "No conectado")
            KeyValue("Dhizuku instalado", if (s.dhizukuInstalled) "Detectado ✓" else "No instalado (opcional)")
            Text(
                "VORTEX detecta automáticamente Shizuku (ADB sin root), Sui (Root uid 0) y Dhizuku. Con Shizuku activo ya funcionan Hail, App Ops, SD Maid SE, Texturas 3D y Sensibilidad HUD.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            if (s.dhizukuInstalled) {
                OutlinedButton(
                    onClick = {
                        SoundFx.playClick()
                        openDhizuku(ctx)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Abrir Dhizuku", color = TextPrimary)
                }
            }
        }

        Panel(title = "Efectos Visuales y Sonido", accent = HolidayGold) {
            SwitchRow(
                title = "❄ Efecto visual de nieve",
                desc = "Copos cristalinos y destellos dorados suaves sin consumir FPS.",
                checked = s.snowEnabled,
                onChange = vm::toggleSnowfall,
                tint = HolidayGold
            )
            SwitchRow(
                title = "🔊 Sonidos al activar opciones",
                desc = "Reproduce un sonido futurista corto al tocar botones o switches.",
                checked = s.soundEnabled,
                onChange = vm::toggleSoundFx,
                tint = IceBlue
            )
        }

        Panel(title = "Restauración de fábrica (1 toque)", accent = Warn) {
            Text(
                "Revierte absolutamente todo: tasa de refresco, resolución, DPI, saturación de color, 4x MSAA, " +
                    "controlador gráfico, calibración de sensibilidad X/Y, animaciones, rendimiento fijo y modos de juego.",
                style = MaterialTheme.typography.bodySmall
            )
            PrimaryButton(
                text = "Restaurar todos los ajustes originales",
                brush = GoldButtonBrush,
                modifier = Modifier.fillMaxWidth(),
                onClick = vm::restoreAll
            )
        }

        Panel(title = "Cómo vincular Shizuku (sin root)") {
            listOf(
                "1. Instala Shizuku si aún no lo tienes.",
                "2. Ajustes ▸ Acerca del teléfono: toca 7 veces “Número de compilación”.",
                "3. Opciones de desarrollador ▸ activa “Depuración inalámbrica” (con Wi-Fi).",
                "4. Abre Shizuku ▸ “Iniciar mediante depuración inalámbrica” ▸ empareja con el código.",
                "5. Vuelve a VORTEX y pulsa “Permitir”."
            ).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(
                oemTip(Build.BRAND.ifBlank { Build.MANUFACTURER }),
                style = MaterialTheme.typography.bodySmall,
                color = Warn
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { openShizuku(ctx) }, modifier = Modifier.weight(1f)) { Text("Abrir Shizuku") }
                OutlinedButton(onClick = { openDeveloperSettings(ctx) }, modifier = Modifier.weight(1f)) { Text("Desarrollador") }
            }
            Text(
                "Al reiniciar el celular debes volver a iniciar Shizuku.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Panel(title = "Seguridad Anti-Ban y Compatibilidad") {
            Text(
                "VORTEX opera sobre Android 14+ a través de APIs oficiales del sistema mediante Shizuku " +
                    "(Game Manager, WindowManager, SurfaceFlinger, NetPolicy y Settings). No modifica ni inyecta archivos en el APK " +
                    "de Free Fire ni de ningún otro juego.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        Panel(title = "Consola de comandos ejecutados") {
            TextButton(onClick = { showLog = !showLog }) {
                Text(if (showLog) "Ocultar registro" else "Mostrar registro (${s.log.size})")
            }
            if (showLog) {
                s.log.takeLast(80).forEach {
                    Text(it, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                }
            }
        }
    }
}
