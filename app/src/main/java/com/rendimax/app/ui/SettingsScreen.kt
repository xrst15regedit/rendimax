package com.rendimax.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.rendimax.app.BuildConfig
import com.rendimax.app.MainViewModel
import com.rendimax.app.UiState
import com.rendimax.app.core.AppUpdater

private fun oemTip(brand: String): String = when {
    brand.contains("xiaomi", true) || brand.contains("redmi", true) || brand.contains("poco", true) ->
        "Xiaomi/Redmi/POCO: activa también “Depuración USB (ajustes de seguridad)” en Opciones de desarrollador."
    brand.contains("samsung", true) ->
        "Samsung: Ajustes ▸ Opciones de desarrollador ▸ Depuración inalámbrica (conectado a Wi-Fi)."
    brand.contains("motorola", true) || brand.contains("moto", true) ->
        "Motorola: si en 'Dispositivos vinculados' no se borra Shizuku al tocar Olvidar, apaga y vuelve a encender 'Depuración inalámbrica' y el Wi-Fi, y pon Batería 'Sin restricciones' en Shizuku y VORTEX."
    brand.contains("honor", true) || brand.contains("huawei", true) ->
        "Honor: activa Opciones de desarrollador y “Depuración USB”; luego inicia mediante depuración inalámbrica."
    brand.contains("oppo", true) || brand.contains("realme", true) || brand.contains("oneplus", true) ->
        "${brand}: activa “Desactivar monitoreo de permisos” en Opciones de desarrollador para que Shizuku no sea bloqueado."
    brand.contains("vivo", true) || brand.contains("iqoo", true) ->
        "vivo: permite que Shizuku corra en segundo plano sin restricciones de batería."
    else -> "Activa Opciones de desarrollador y la depuración inalámbrica."
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(s: UiState, vm: MainViewModel) {
    val ctx = LocalContext.current
    var showLog by remember { mutableStateOf(false) }
    var importInput by remember { mutableStateOf("") }
    var lastExported by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        GradientText("Ajustes y Restauración", 26.sp)

        ShizukuCard(s, vm)

        // Verificación Real del Sistema (Read-Back Check)
        Panel(title = "Verificación Real en Vivo (Read-Back)", accent = AccentEmerald) {
            Text(
                "Lee directamente del sistema vía Shizuku qué optimizaciones están realmente activas ahora mismo.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            s.verification?.let { v ->
                KeyValue("Motor ANGLE", if (v.angleActive) "ACTIVO ✓ (${v.anglePkgs.take(28)})" else "Inactivo / Original")
                if (v.angleFeatures.isNotBlank()) {
                    KeyValue("Flags Vulkan", v.angleFeatures.take(42))
                }
                KeyValue("Refresco (Min/Max)", "${v.minHz.ifBlank { "auto" }} / ${v.peakHz.ifBlank { "auto" }} Hz")
                KeyValue("Congelador caché", if (v.freezerEnabled) "Activo ✓" else "Estándar")
                KeyValue("Blurs desactivados", if (v.blursDisabled) "Sí ✓" else "No")
            }
            PrimaryButton(
                text = "Verificar estado real ahora",
                height = 44.dp,
                brush = EmeraldButtonBrush,
                modifier = Modifier.fillMaxWidth(),
                onClick = vm::verifySystemState
            )
        }

        // Selector de Tema + Efectos y Sonido
        Panel(title = "Tema Visual, Efectos y Sonido", accent = HolidayGold) {
            Text("Tema de iluminación", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VortexThemePreset.entries.forEach { preset ->
                    FilterChip(
                        selected = s.themePreset == preset,
                        onClick = { vm.selectTheme(preset) },
                        label = { Text(preset.label, fontSize = 12.sp) }
                    )
                }
            }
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
            SwitchRow(
                title = "♻ Auto-Restaurar al cerrar VORTEX",
                desc = "Descongela apps y restaura ajustes temporales automáticamente al cerrar VORTEX o salir del juego. Spotify y apps de música siempre están protegidas.",
                checked = s.autoRestoreOnExit,
                onChange = vm::toggleAutoRestoreOnExit,
                tint = AccentEmerald
            )
        }

        // Exportar / Importar configuración compartible (VTX1:...)
        Panel(title = "Exportar / Importar Configuración", accent = AccentViolet) {
            Text(
                "Comparte tu configuración exacta (Textura ANGLE, Sensibilidad X/Y, Zona de Enfoque, Anti-Jitter, Curva y Crosshair) con un código corto.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PrimaryButton(
                    text = "Copiar mi código",
                    height = 42.dp,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val code = vm.exportShareCode()
                        lastExported = code
                        val cb = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cb?.setPrimaryClip(ClipData.newPlainText("VORTEX Config", code))
                        SoundFx.playBoost()
                    }
                )
            }
            lastExported?.let {
                Text(
                    "Copiado al portapapeles ✓ (${it.take(36)}…)",
                    color = AccentEmerald,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp
                )
            }
            OutlinedTextField(
                value = importInput,
                onValueChange = { importInput = it },
                label = { Text("Pega un código VTX1:… aquí", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(
                onClick = {
                    if (importInput.isNotBlank()) {
                        vm.importShareCode(importInput)
                        importInput = ""
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Importar configuración", color = TextPrimary)
            }
        }

        // Auto-Actualizador desde GitHub Releases
        Panel(title = "Actualizaciones (VORTEX v${BuildConfig.VERSION_NAME})", accent = IceBlue) {
            val info = s.updateInfo
            Text(
                when {
                    info == null -> "Comprueba si hay una nueva versión de VORTEX publicada en GitHub Releases."
                    info.isNewer -> "Nueva versión disponible: ${info.latestTag} (${info.title})"
                    else -> "Tienes instalada la versión más reciente (${BuildConfig.VERSION_NAME}) ✓"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (info?.isNewer == true) AccentEmerald else TextSecondary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = vm::checkAppUpdates,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Buscar", color = TextPrimary, fontSize = 12.sp)
                }
                PrimaryButton(
                    text = if (info?.isNewer == true) "Instalar ${info.latestTag}" else "Abrir Releases",
                    height = 42.dp,
                    modifier = Modifier.weight(1.2f),
                    onClick = {
                        if (info?.isNewer == true) vm.installAppUpdate()
                        else AppUpdater.openReleasesPage(ctx)
                    }
                )
            }
        }

        Panel(title = "Backend de Privilegios (Shizuku / Sui / Dhizuku)", accent = IceBlue) {
            KeyValue("Motor activo", s.backendLabel)
            KeyValue("UID actual", if (s.shizukuUid >= 0) "${s.shizukuUid}" else "No conectado")
            KeyValue("Dhizuku instalado", if (s.dhizukuInstalled) "Detectado ✓" else "No instalado (opcional)")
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
                    "(Google ANGLE, Game Manager, WindowManager, NetPolicy y Settings). No modifica ni inyecta archivos en el APK " +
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

