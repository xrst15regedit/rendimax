package com.rendimax.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rendimax.app.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.cos
import kotlin.math.sin

// ---------- Tema Estacional y Selector de Temas Modular ----------
enum class AppSeason(val subtitle: String) {
    WINTER_HOLIDAY("GAME SPACE & PERFORMANCE"),
    STANDARD("GAME SPACE PRO")
}

enum class VortexThemePreset(
    val id: String,
    val label: String,
    val halo1: Color,
    val halo2: Color,
    val halo3: Color
) {
    WINTER_ICE("WINTER_ICE", "Invierno", Color(0xFF0EA5E9), Color(0xFFFCD34D), Color(0xFF10B981)),
    CYBER_BLUE("CYBER_BLUE", "Cyber Azul", Color(0xFF38BDF8), Color(0xFF6366F1), Color(0xFF06B6D4)),
    CRIMSON_OVERDRIVE("CRIMSON_OVERDRIVE", "Overdrive", Color(0xFFEF4444), Color(0xFFF97316), Color(0xFFA855F7)),
    EMERALD_MATRIX("EMERALD_MATRIX", "Esmeralda", Color(0xFF10B981), Color(0xFF14B8A6), Color(0xFF38BDF8));

    companion object {
        fun fromId(id: String?): VortexThemePreset = entries.firstOrNull { it.id == id } ?: WINTER_ICE
    }
}

val ActiveSeason: AppSeason = AppSeason.WINTER_HOLIDAY

// ---------- Paleta Deep-Space Frost & Holiday Gold ----------
val BgDark = Color(0xFF060A10)
val BgHalo = Color(0xFF0E2338)
val SurfaceCard = Color(0xFF0E1520)
val SurfaceElevated = Color(0xFF141E2D)
val BorderSubtle = Color(0xFF1F2D42)
val BorderGlow = Color(0xFF3E7CA6)

val TextPrimary = Color(0xFFF3F8FC)
val TextSecondary = Color(0xFF8EA4BC)
val OnIce = Color(0xFF05131E)

val IceBlue = Color(0xFF7DD3FC)
val IceBright = Color(0xFFA5E3FF)
val HolidayGold = Color(0xFFFCD34D)
val HolidayCrimson = Color(0xFFFB7185)
val HolidayFrost = Color(0xFFE0F2FE)
val AccentCyan = IceBlue
val AccentBlue = Color(0xFF38BDF8)
val AccentIndigo = Color(0xFF818CF8)
val AccentViolet = Color(0xFFA78BFA)
val AccentEmerald = Color(0xFF34D399)
val AccentGreen = Color(0xFF22C55E)
val AccentAmber = Color(0xFFF59E0B)
val AccentRed = Color(0xFFEF4444)

// Alias para pantallas secundarias
val Neon = AccentEmerald
val Cyan = IceBlue
val Violet = AccentViolet
val Pink = Color(0xFFF472B6)
val Amber = AccentAmber
val Warn = AccentAmber
val Danger = AccentRed
val TextDim = TextSecondary
val BgTop = BgDark
val BgBottom = BgDark
val CardTop = SurfaceCard
val CardBottom = SurfaceCard

val IceButtonBrush: Brush = Brush.horizontalGradient(listOf(Color(0xFF56CCF2), Color(0xFF7DD3FC), Color(0xFFA8E4FF)))
val FrostCoolBrush: Brush = Brush.horizontalGradient(listOf(Color(0xFF0284C7), Color(0xFF38BDF8), Color(0xFF67E8F9)))
val VioletProBrush: Brush = Brush.horizontalGradient(listOf(Color(0xFF6366F1), Color(0xFF8B5CF6), Color(0xFFC084FC)))
val EmeraldButtonBrush: Brush = Brush.horizontalGradient(listOf(Color(0xFF10B981), Color(0xFF34D399), Color(0xFF6EE7B7)))
val GoldButtonBrush: Brush = Brush.horizontalGradient(listOf(Color(0xFFF59E0B), Color(0xFFFCD34D), Color(0xFFFEF08A)))
val OverdriveButtonBrush: Brush = Brush.horizontalGradient(listOf(Color(0xFFEF4444), Color(0xFFF97316), Color(0xFFFCD34D)))
val PrimaryActionBrush: Brush = IceButtonBrush

private val Scheme = darkColorScheme(
    primary = IceBlue,
    onPrimary = OnIce,
    secondary = AccentBlue,
    onSecondary = OnIce,
    tertiary = AccentGreen,
    onTertiary = OnIce,
    background = BgDark,
    onBackground = TextPrimary,
    surface = SurfaceCard,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    primaryContainer = Color(0xFF132C44),
    onPrimaryContainer = IceBright,
    secondaryContainer = Color(0xFF15293E),
    onSecondaryContainer = IceBlue,
    outline = BorderSubtle,
    error = AccentRed,
    onError = Color.White
)

@Composable
fun RendiMaxTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}

fun Modifier.bounceClick(enabled: Boolean = true, playSound: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.48f, stiffness = 650f),
        label = "bounce"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interaction,
            indication = LocalIndication.current,
            enabled = enabled,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (playSound) SoundFx.playClick()
                onClick()
            }
        )
}

/** Fondo cinematográfico animado con halos radiales adaptados al tema elegido. */
@Composable
fun VortexAmbientBackground(
    theme: VortexThemePreset = VortexThemePreset.WINTER_ICE,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "ambientBg")
    val drift by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "ambientDrift"
    )
    Canvas(modifier.fillMaxSize().background(BgDark)) {
        val w = size.width
        val h = size.height
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(theme.halo1.copy(alpha = 0.24f), Color.Transparent),
                center = Offset(w * (0.18f + 0.14f * drift), h * 0.08f),
                radius = w * 0.85f
            ),
            radius = w * 0.85f,
            center = Offset(w * (0.18f + 0.14f * drift), h * 0.08f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(theme.halo2.copy(alpha = 0.16f), Color.Transparent),
                center = Offset(w * (0.88f - 0.10f * drift), h * 0.34f),
                radius = w * 0.72f
            ),
            radius = w * 0.72f,
            center = Offset(w * (0.88f - 0.10f * drift), h * 0.34f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(theme.halo3.copy(alpha = 0.14f), Color.Transparent),
                center = Offset(w * 0.25f, h * (0.86f - 0.06f * drift)),
                radius = w * 0.65f
            ),
            radius = w * 0.65f,
            center = Offset(w * 0.25f, h * (0.86f - 0.06f * drift))
        )
    }
}

private data class SnowParticle(
    val xSeed: Float,
    val ySeed: Float,
    val radiusDp: Float,
    val speed: Float,
    val swayAmp: Float,
    val swayFreq: Float,
    val phase: Float,
    val isStar: Boolean,
    val isGold: Boolean,
    val alpha: Float
)

/**
 * Animación de nieve cristalina y destellos dorados de Año Nuevo sin recomposiciones
 * (usa `withFrameNanos` directo en fase de dibujo Canvas, 0 lag en gama baja/media).
 */
@Composable
fun SnowfallOverlay(
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled || ActiveSeason != AppSeason.WINTER_HOLIDAY) return

    val particles = remember {
        List(40) { i ->
            val f = (i * 0.6180339f) % 1f
            val f2 = ((i * 1.3247179f) + 0.17f) % 1f
            val layer = i % 3
            SnowParticle(
                xSeed = f,
                ySeed = f2,
                radiusDp = when (layer) {
                    0 -> 1.6f + (i % 3) * 0.35f
                    1 -> 2.4f + (i % 3) * 0.5f
                    else -> 3.6f + (i % 2) * 0.9f
                },
                speed = when (layer) {
                    0 -> 0.022f
                    1 -> 0.038f
                    else -> 0.056f
                },
                swayAmp = 10f + layer * 8f,
                swayFreq = 0.7f + (i % 5) * 0.18f,
                phase = i * 0.9f,
                isStar = layer == 2 && i % 2 == 0,
                isGold = i % 7 == 0,
                alpha = when (layer) {
                    0 -> 0.22f
                    1 -> 0.36f
                    else -> 0.52f
                }
            )
        }
    }

    var timeSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(enabled) {
        val startNs = withFrameNanos { it }
        while (isActive) {
            val nowNs = withFrameNanos { it }
            timeSec = (nowNs - startNs) / 1_000_000_000f
        }
    }

    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val t = timeSec
        if (w <= 0f || h <= 0f) return@Canvas

        for (p in particles) {
            val yFrac = (p.ySeed + t * p.speed) % 1.08f - 0.04f
            val xBase = p.xSeed * w
            val x = (xBase + sin((t * p.swayFreq + p.phase).toDouble()).toFloat() * p.swayAmp + w) % w
            val y = yFrac * h
            val r = p.radiusDp.dp.toPx()
            val twinkle = 0.72f + 0.28f * sin((t * 2.2f + p.phase).toDouble()).toFloat()
            val col = (if (p.isGold) HolidayGold else HolidayFrost).copy(alpha = p.alpha * twinkle)

            if (p.isStar) {
                // Copo cristalino de 6 puntas
                val strokeW = (r * 0.28f).coerceAtLeast(1f)
                val rot = t * 0.45f + p.phase
                for (k in 0 until 3) {
                    val ang = rot + k * (Math.PI.toFloat() / 3f)
                    val dx = cos(ang.toDouble()).toFloat() * r * 1.45f
                    val dy = sin(ang.toDouble()).toFloat() * r * 1.45f
                    drawLine(
                        color = col,
                        start = Offset(x - dx, y - dy),
                        end = Offset(x + dx, y + dy),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round
                    )
                }
                drawCircle(color = col.copy(alpha = (p.alpha * 0.45f).coerceAtMost(1f)), radius = r * 1.7f, center = Offset(x, y))
            } else {
                drawCircle(color = col.copy(alpha = col.alpha * 0.35f), radius = r * 1.8f, center = Offset(x, y))
                drawCircle(color = col, radius = r, center = Offset(x, y))
            }
        }
    }
}

/** Tarjeta Glass oscura realista con borde iluminado y brillo especular superior. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    title: String? = null,
    accent: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    val glowAccent = accent ?: IceBlue
    val borderBrush = Brush.linearGradient(
        listOf(
            glowAccent.copy(alpha = if (accent != null) 0.72f else 0.42f),
            BorderSubtle.copy(alpha = 0.85f),
            glowAccent.copy(alpha = 0.22f)
        )
    )
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        SurfaceElevated.copy(alpha = 0.92f),
                        SurfaceCard.copy(alpha = 0.96f),
                        Color(0xFF0A1019)
                    )
                )
            )
            .border(1.dp, borderBrush, shape)
            .animateContentSize()
    ) {
        // Textura gráfica sutil estilo malla cyber-carbono en las tarjetas
        Canvas(Modifier.matchParentSize()) {
            val step = 18.dp.toPx()
            val lineCol = glowAccent.copy(alpha = 0.035f)
            var x = -size.height
            while (x < size.width + size.height) {
                drawLine(lineCol, Offset(x, 0f), Offset(x + size.height * 0.5f, size.height), strokeWidth = 1f)
                x += step
            }
        }
        // Sutil iluminación ambiental interna arriba-izquierda
        Box(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(glowAccent.copy(alpha = 0.12f), Color.Transparent)
                    )
                )
        )
        // Línea especular metálica en el borde superior
        Box(
            Modifier
                .fillMaxWidth(0.55f)
                .height(1.dp)
                .align(Alignment.TopStart)
                .padding(start = 20.dp)
                .background(Brush.horizontalGradient(listOf(Color.Transparent, glowAccent.copy(alpha = 0.65f), Color.Transparent)))
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(width = 3.5.dp, height = 15.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Brush.verticalGradient(listOf(glowAccent, glowAccent.copy(alpha = 0.45f))))
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        title.uppercase(),
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.25.sp
                    )
                }
            }
            content()
        }
    }
}

@Composable
fun KeyValue(key: String, value: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(key, color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            color = TextPrimary,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End
        )
    }
}

@Composable
fun GradientText(
    text: String,
    fontSize: TextUnit,
    fontWeight: FontWeight = FontWeight.ExtraBold
) {
    Text(
        text = text,
        color = TextPrimary,
        fontSize = fontSize,
        fontWeight = fontWeight,
        letterSpacing = (-0.4).sp
    )
}

@Composable
fun PillBadge(text: String, color: Color = IceBlue) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(text, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
    }
}

@Composable
fun AppLogo(modifier: Modifier = Modifier) {
    val shape = CircleShape
    val inf = rememberInfiniteTransition(label = "logoHalo")
    val glowAlpha by inf.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "logoGlow"
    )
    Box(
        modifier
            .clip(shape)
            .background(Color(0xFF050912))
            .border(
                2.dp,
                Brush.linearGradient(
                    listOf(
                        IceBright.copy(alpha = glowAlpha),
                        AccentViolet.copy(alpha = glowAlpha * 0.9f),
                        HolidayGold.copy(alpha = glowAlpha * 0.85f)
                    )
                ),
                shape
            )
    ) {
        Image(
            painterResource(R.drawable.vortex_logo_hd),
            contentDescription = "VORTEX",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
    }
}

@Composable
fun StatusPill(text: String, active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val accent = if (active) AccentGreen else IceBlue
    Row(
        Modifier
            .bounceClick(onClick = onClick)
            .clip(shape)
            .background(if (active) AccentGreen.copy(alpha = 0.14f) else SurfaceElevated)
            .border(1.dp, if (active) AccentGreen.copy(alpha = 0.55f) else BorderSubtle, shape)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
        Spacer(Modifier.width(7.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (active) AccentGreen else TextPrimary)
    }
}

/** Botón principal estilo Zayon con animación de destello Shimmer, brillo sutil y rebote háptico. */
@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 50.dp,
    brush: Brush = IceButtonBrush,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(15.dp)
    val inf = rememberInfiniteTransition(label = "shimmer")
    val shift by inf.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerShift"
    )
    Box(
        modifier
            .bounceClick {
                onClick()
            }
            .height(height)
            .clip(shape)
            .background(brush)
            .border(1.dp, Color.White.copy(alpha = 0.35f), shape),
        contentAlignment = Alignment.Center
    ) {
        // Destello luminoso animado recorriendo el botón
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.34f), Color.Transparent),
                        start = Offset(shift, 0f),
                        end = Offset(shift + 180f, 120f)
                    )
                )
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp)) {
            if (icon != null) {
                Icon(icon, null, tint = OnIce, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, color = OnIce, fontWeight = FontWeight.ExtraBold, fontSize = 13.5.sp, maxLines = 1)
        }
    }
}

/**
 * Botón "Mantén presionado para jugar" (exacto al del video de Zayon).
 * Se llena suavemente de 0% a 100% mientras se mantiene presionado y dispara onComplete().
 */
@Composable
fun HoldToLaunchButton(
    label: String = "Mantén presionado para jugar",
    subtitle: String = "VÍA VORTEX GAME SPACE",
    onComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var holding by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(holding) {
        if (holding) {
            progress = 0f
            val steps = 36
            for (i in 1..steps) {
                if (!holding) break
                delay(28L)
                progress = i / steps.toFloat()
            }
            if (holding && progress >= 0.99f) {
                holding = false
                onComplete()
            }
        } else {
            progress = 0f
        }
    }

    val shape = RoundedCornerShape(16.dp)
    val pct = (progress * 100).toInt()
    val filled = progress > 0.02f

    Box(
        modifier
            .fillMaxWidth()
            .height(62.dp)
            .clip(shape)
            .background(SurfaceElevated)
            .border(1.2.dp, if (filled) IceBright else BorderGlow.copy(alpha = 0.5f), shape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        holding = true
                        tryAwaitRelease()
                        holding = false
                    }
                )
            }
    ) {
        // Barra de llenado progresiva
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress)
                .background(IceButtonBrush)
        )
        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = when {
                        pct >= 100 -> "¡Iniciando!"
                        pct > 0 -> "Sigue presionando…"
                        else -> label
                    },
                    color = if (progress > 0.45f) OnIce else TextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
                Text(
                    text = subtitle,
                    color = if (progress > 0.45f) OnIce.copy(alpha = 0.75f) else TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }
            if (pct > 0) {
                Text(
                    "$pct%",
                    color = if (progress > 0.85f) OnIce else IceBright,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black,
                    fontSize = 18.sp
                )
            }
        }
    }
}

/**
 * Osciloscopio Dual-Channel realista de CPU y RAM con curvas cúbicas Bézier,
 * halo luminoso multicapa, grilla de precisión y lecturas digitales en vivo.
 */
@Composable
fun LiveTelemetryChart(
    cpuHistory: List<Float>,
    ramHistory: List<Float>,
    modifier: Modifier = Modifier,
    cpuLabel: String = "",
    ramLabel: String = "",
    tempLabel: String = ""
) {
    val shape = RoundedCornerShape(16.dp)
    val inf = rememberInfiniteTransition(label = "scopePulse")
    val pulseR by inf.animateFloat(
        initialValue = 4.5f,
        targetValue = 9.0f,
        animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulseRadius"
    )
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = 172.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF060C15), Color(0xFF04080E))))
            .border(
                1.dp,
                Brush.linearGradient(listOf(IceBlue.copy(alpha = 0.42f), BorderSubtle, AccentEmerald.copy(alpha = 0.32f))),
                shape
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Cabecera digital tipo osciloscopio profesional
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.weight(1f, fill = false),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(IceBlue))
                    Text(
                        if (cpuLabel.isNotBlank()) "CPU $cpuLabel" else "CPU",
                        color = IceBright,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(AccentEmerald))
                    Text(
                        if (ramLabel.isNotBlank()) "RAM $ramLabel" else "RAM",
                        color = AccentEmerald,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (tempLabel.isNotBlank()) {
                Spacer(Modifier.width(6.dp))
                Text(
                    tempLabel,
                    color = HolidayGold,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }

        Box(Modifier.fillMaxWidth().height(124.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val padLeft = 26.dp.toPx()
                val w = (size.width - padLeft).coerceAtLeast(10f)
                val h = size.height

                // Grilla horizontal (25, 50, 75, 100%) y vertical tenue
                for (i in 0..4) {
                    val y = h * (i / 4f)
                    drawLine(
                        color = if (i == 0 || i == 4) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.045f),
                        start = Offset(padLeft, y),
                        end = Offset(padLeft + w, y),
                        strokeWidth = 1f
                    )
                }
                val vCols = 6
                for (c in 0..vCols) {
                    val x = padLeft + w * (c.toFloat() / vCols)
                    drawLine(
                        color = Color.White.copy(alpha = 0.035f),
                        start = Offset(x, 0f),
                        end = Offset(x, h),
                        strokeWidth = 1f
                    )
                }

                fun drawBezierSeries(values: List<Float>, strokeColor: Color, fillArea: Boolean) {
                    if (values.size < 2) return
                    val stepX = w / (values.size - 1).coerceAtLeast(1)
                    val pts = values.mapIndexed { idx, v ->
                        Offset(
                            x = padLeft + idx * stepX,
                            y = h - (v.coerceIn(0.02f, 0.98f) * (h - 8f)) - 4f
                        )
                    }
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        for (i in 0 until pts.lastIndex) {
                            val p0 = pts[i]
                            val p1 = pts[i + 1]
                            val cx = (p0.x + p1.x) * 0.5f
                            cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                        }
                    }
                    if (fillArea) {
                        val fillPath = Path().apply {
                            addPath(path)
                            lineTo(pts.last().x, h)
                            lineTo(pts.first().x, h)
                            close()
                        }
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                listOf(strokeColor.copy(alpha = 0.30f), strokeColor.copy(alpha = 0.04f), Color.Transparent)
                            )
                        )
                    }
                    // Halo exterior ancho + brillo medio + núcleo nítido
                    drawPath(
                        path = path,
                        color = strokeColor.copy(alpha = 0.16f),
                        style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = path,
                        color = strokeColor.copy(alpha = 0.42f),
                        style = Stroke(width = 3.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = path,
                        color = strokeColor,
                        style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    val last = pts.last()
                    drawCircle(color = strokeColor.copy(alpha = 0.25f), radius = pulseR.dp.toPx(), center = last)
                    drawCircle(color = strokeColor, radius = 4.dp.toPx(), center = last)
                    drawCircle(color = Color.White, radius = 2.dp.toPx(), center = last)
                }

                drawBezierSeries(ramHistory, AccentEmerald, fillArea = false)
                drawBezierSeries(cpuHistory, IceBlue, fillArea = true)
            }
            // Escala vertical izquierda (100% / 50% / 0%)
            Column(
                Modifier.fillMaxHeight().width(24.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text("100", color = TextSecondary.copy(alpha = 0.65f), fontFamily = FontFamily.Monospace, fontSize = 8.sp)
                Text("50", color = TextSecondary.copy(alpha = 0.65f), fontFamily = FontFamily.Monospace, fontSize = 8.sp)
                Text("0%", color = TextSecondary.copy(alpha = 0.65f), fontFamily = FontFamily.Monospace, fontSize = 8.sp)
            }
        }
    }
}

/** Barra de espectro de color arcoíris (exacto al slider de Saturación de Zayon). */
@Composable
fun RainbowSaturationBar(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(50))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        Color(0xFF64748B),
                        Color(0xFFEF4444),
                        Color(0xFFF59E0B),
                        Color(0xFF22C55E),
                        Color(0xFF06B6D4),
                        Color(0xFF3B82F6),
                        Color(0xFFA855F7)
                    )
                )
            )
    )
}

/** Botón Maestro animado estilo Void ADB / Zayon. */
@Composable
fun VortexMasterButton(
    active: Boolean,
    busy: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(18.dp)
    val bgColor by animateColorAsState(
        targetValue = if (active) Color(0xFF0B2A22) else Color(0xFF102033),
        animationSpec = tween(350),
        label = "masterBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) AccentGreen else IceBlue,
        animationSpec = tween(350),
        label = "masterBorder"
    )
    val inf = rememberInfiniteTransition(label = "masterPulse")
    val pulse by inf.animateFloat(
        initialValue = 0.50f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulseAlpha"
    )

    Row(
        modifier
            .fillMaxWidth()
            .bounceClick(enabled = !busy, playSound = false) {
                SoundFx.playBoost()
                onClick()
            }
            .clip(shape)
            .background(bgColor)
            .border(1.2.dp, borderColor.copy(alpha = if (active) pulse else 0.65f), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(borderColor.copy(alpha = 0.16f))
                .border(1.dp, borderColor.copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = borderColor, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = when {
                    busy -> "APLICANDO CAMBIOS…"
                    active -> "VORTEX ACTIVO"
                    else -> "ACTIVAR VORTEX"
                },
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = if (active) "Toca para desactivar y restaurar todo"
                else "Toca para aplicar todas tus opciones elegidas",
                color = if (active) AccentGreen else TextSecondary,
                fontSize = 12.sp
            )
        }
        PillBadge(if (active) "ON" else "OFF", if (active) AccentGreen else IceBlue)
    }
}

@Composable
fun SpecTile(label: String, value: String, modifier: Modifier = Modifier, highlight: Color = TextPrimary) {
    val shape = RoundedCornerShape(15.dp)
    val rim = if (highlight != TextPrimary) highlight.copy(alpha = 0.35f) else BorderSubtle
    Column(
        modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF101927), Color(0xFF090E16))))
            .border(1.dp, rim, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(
                Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(if (highlight != TextPrimary) highlight else IceBlue.copy(alpha = 0.6f))
            )
            Text(label.uppercase(), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = TextSecondary, letterSpacing = 0.8.sp)
        }
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = highlight, maxLines = 1)
    }
}

@Composable
fun RingGauge(
    fraction: Float,
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
    diameter: Dp = 82.dp
) {
    val anim by animateFloatAsState(
        fraction.coerceIn(0f, 1f),
        tween(700, easing = FastOutSlowInEasing),
        label = "gauge"
    )
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 6.5.dp.toPx()
                val inset = stroke
                val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
                val topLeft = Offset(inset, inset)
                drawArc(
                    color = BorderSubtle,
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    color = color,
                    startAngle = 135f,
                    sweepAngle = 270f * anim,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
            }
            Text(value, color = TextPrimary, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 11.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun ActionTile(
    label: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .bounceClick(onClick = onClick)
            .clip(shape)
            .background(SurfaceElevated)
            .border(1.dp, BorderSubtle, shape)
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(21.dp))
        Text(
            label,
            color = TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
fun SwitchRow(
    title: String,
    desc: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    icon: ImageVector? = null,
    tint: Color = IceBlue
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (checked) tint.copy(alpha = 0.16f) else Color(0xFF0A1019))
                    .border(1.dp, if (checked) tint.copy(alpha = 0.45f) else BorderSubtle, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = if (checked) tint else TextSecondary, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(desc, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = {
                SoundFx.playToggle(it)
                onChange(it)
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = OnIce,
                checkedTrackColor = IceBlue,
                checkedBorderColor = IceBright,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = Color(0xFF0A1019),
                uncheckedBorderColor = BorderSubtle
            )
        )
    }
}

@Composable
fun SegmentedSelector(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF090E16))
            .border(1.dp, BorderSubtle, shape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { i, label ->
            val selected = i == selectedIndex
            Box(
                Modifier
                    .weight(1f)
                    .bounceClick(playSound = !selected) {
                        onSelect(i)
                    }
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) IceBlue else Color.Transparent)
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                    fontSize = 12.5.sp,
                    color = if (selected) OnIce else TextSecondary
                )
            }
        }
    }
}
