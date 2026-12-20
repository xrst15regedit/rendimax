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
        "Xiaomi/Redmi/POCO: activa también “Depuración USB (ajustes de seguridad)” en Opciones de desarrollador y desactiva la optimización MIUI/HyperOS."
    brand.contains("samsung", true) ->
        "Samsung: Ajustes ▸ Opciones de desarrollador ▸ Depuración inalámbrica. Debes estar conectado a una red Wi-Fi."
    brand.contains("honor", true) || brand.contains("huawei", true) ->
        "Honor: activa Opciones de desarrollador y “Depuración USB”; luego usa la depuración inalámbrica."
    brand.contains("oppo", true) || brand.contains("realme", true) || brand.contains("oneplus", true) ->
        "${brand}: desactiva “Desactivar monitor de permisos” si aparece y mantén Shizuku sin restricciones de batería."
    brand.contains("vivo", true) || brand.contains("iqoo", true) ->
        "vivo: en Batería permite que Shizuku corra en segundo plano para que no se cierre."
    else -> "Activa Opciones de desarrollador y la depuración inalámbrica (Android 11+)."
}

@Composable
fun SettingsScreen(s: UiState, vm: MainViewModel) {
    val ctx = LocalContext.current
    var showLog by remember { mutableStateOf(false) }
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Ajustes", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Neon)

        ShizukuCard(s, vm)

        Panel(title = "Cómo vincular Shizuku (sin root)") {
            listOf(
                "1. Instala Shizuku (botón de abajo).",
                "2. Ajustes ▸ Acerca del teléfono: toca 7 veces “Número de compilación”.",
                "3. Opciones de desarrollador ▸ activa “Depuración inalámbrica” (con Wi-Fi).",
                "4. Abre Shizuku ▸ “Iniciar mediante depuración inalámbrica” ▸ empareja con el código.",
                "5. Vuelve a RendiMax y pulsa “Conceder permiso”."
            ).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(oemTip(Build.BRAND.ifBlank { Build.MANUFACTURER }), style = MaterialTheme.typography.bodySmall,
                color = Warn)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { downloadShizuku(ctx) }, modifier = Modifier.weight(1f)) { Text("Descargar") }
                OutlinedButton(onClick = { openDeveloperSettings(ctx) }, modifier = Modifier.weight(1f)) { Text("Desarrollador") }
            }
            Text("Después de reiniciar el teléfono debes volver a iniciar Shizuku.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Panel(title = "Restaurar") {
            Text("Devuelve FPS, animaciones, batería, modos de juego y apps dormidas a como estaban antes.",
                style = MaterialTheme.typography.bodySmall)
            Button(onClick = vm::restoreAll, modifier = Modifier.fillMaxWidth()) { Text("Restaurar ajustes originales") }
        }

        Panel(title = "Compatibilidad") {
            Text(
                "RendiMax funciona en Android 14 o superior, de cualquier marca. " +
                    "Algunas funciones dependen del fabricante (por ejemplo, el modo de juego o los Hz); " +
                    "las que tu equipo no soporte se marcan con ✗ y el resto se aplica igual. " +
                    "Una app no puede superar los Hz ni la potencia reales del hardware.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        Panel(title = "Registro de comandos") {
            TextButton(onClick = { showLog = !showLog }) { Text(if (showLog) "Ocultar" else "Mostrar (${s.log.size})") }
            if (showLog) {
                s.log.takeLast(60).forEach {
                    Text(it, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                }
            }
        }
    }
}
