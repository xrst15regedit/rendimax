package com.rendimax.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rendimax.app.MainViewModel

enum class Tab(val label: String, val icon: ImageVector) {
    Home("Inicio", Icons.Filled.Home),
    System("Motor", Icons.Filled.Speed),
    Graphics("Gráficos", Icons.Filled.Tune),
    Games("Táctil", Icons.Filled.SportsEsports),
    Settings("Ajustes", Icons.Filled.Settings)
}

@Composable
fun AppRoot(vm: MainViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var bannerMsg by remember { mutableStateOf<String?>(null) }
    var bannerTick by remember { mutableIntStateOf(0) }

    // Cero cola: cada nuevo aviso sobrescribe al instante el anterior
    LaunchedEffect(Unit) {
        vm.messages.collect {
            bannerMsg = it
            bannerTick++
        }
    }
    LaunchedEffect(bannerTick) {
        if (bannerMsg != null) {
            delay(2100L)
            bannerMsg = null
        }
    }

    Scaffold(
        containerColor = BgDark,
        bottomBar = {
            // Barra inferior flotante tipo cápsula (exacta al estilo Zayon)
            Box(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xEE0D1521))
                        .border(
                            1.dp,
                            Brush.horizontalGradient(
                                listOf(IceBlue.copy(alpha = 0.55f), HolidayGold.copy(alpha = 0.55f), IceBlue.copy(alpha = 0.45f))
                            ),
                            RoundedCornerShape(50)
                        )
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Tab.entries.forEach { t ->
                        val selected = tab == t
                        Row(
                            Modifier
                                .bounceClick { tab = t }
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) Color(0xFF16324C) else Color.Transparent)
                                .border(
                                    width = if (selected) 1.dp else 0.dp,
                                    color = if (selected) IceBlue.copy(alpha = 0.45f) else Color.Transparent,
                                    shape = RoundedCornerShape(50)
                                )
                                .padding(horizontal = if (selected) 14.dp else 11.dp, vertical = 9.dp)
                                .animateContentSize(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                t.icon,
                                contentDescription = t.label,
                                tint = if (selected) IceBright else TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            if (selected) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    t.label,
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { pad ->
        Box(Modifier.fillMaxSize()) {
            VortexAmbientBackground(theme = s.themePreset)
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .statusBarsPadding()
            ) {
                Crossfade(targetState = tab, animationSpec = tween(220), label = "tabAnim") { current ->
                    when (current) {
                        Tab.Home -> HomeScreen(s, vm) { tab = it }
                        Tab.System -> SystemResourcesScreen(s, vm)
                        Tab.Graphics -> GraphicsScreen(s, vm)
                        Tab.Games -> GamesScreen(s, vm)
                        Tab.Settings -> SettingsScreen(s, vm)
                    }
                }
            }
            // Nieve festiva cristalina animada sobre toda la pantalla (no bloquea toques)
            SnowfallOverlay(enabled = s.snowEnabled)

            // Banner instantáneo sin cola encima de la barra inferior
            AnimatedVisibility(
                visible = bannerMsg != null,
                enter = fadeIn(tween(140)) + slideInVertically { it / 2 },
                exit = fadeOut(tween(180)) + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 78.dp)
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xF00B1829))
                        .border(1.dp, IceBlue.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = bannerMsg.orEmpty(),
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    s.busy?.let { text ->
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            containerColor = SurfaceElevated,
            text = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(color = IceBlue)
                    Column { Text(text, color = TextPrimary) }
                }
            }
        )
    }
}
