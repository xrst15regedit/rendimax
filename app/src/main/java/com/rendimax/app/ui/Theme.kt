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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

// ---------- Paleta Deep-Space Ice Glass (inspirada en Zayon Game Space) ----------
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
val AccentCyan = IceBlue
val AccentBlue = Color(0xFF38BDF8)
val AccentGreen = Color(0xFF22C55E)
val AccentAmber = Color(0xFFF59E0B)
val AccentRed = Color(0xFFEF4444)

// Alias para pantallas secundarias
val Neon = AccentGreen
val Cyan = IceBlue
val Violet = AccentBlue
val Pink = IceBlue
val Amber = AccentAmber
val Warn = AccentAmber
val Danger = AccentRed
val TextDim = TextSecondary
val BgTop = BgDark
val BgBottom = BgDark
val CardTop = SurfaceCard
val CardBottom = SurfaceCard

val IceButtonBrush: Brush = Brush.horizontalGradient(listOf(Color(0xFF72CFFF), Color(0xFFA8E4FF)))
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

fun Modifier.bounceClick(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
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
                onClick()
            }
        )
}

/** Tarjeta Glass oscura con borde fino azul hielo. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    title: String? = null,
    accent: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    val borderBrush = if (accent != null) {
        Brush.linearGradient(listOf(accent.copy(alpha = 0.6f), BorderSubtle))
    } else {
        Brush.linearGradient(listOf(BorderGlow.copy(alpha = 0.32f), BorderSubtle.copy(alpha = 0.7f)))
    }
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(SurfaceElevated.copy(alpha = 0.85f), SurfaceCard)))
            .border(1.dp, borderBrush, shape)
            .padding(16.dp)
            .animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (title != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(width = 3.dp, height = 14.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent ?: IceBlue)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    title.uppercase(),
                    color = TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
            }
        }
        content()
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
    Box(
        modifier
            .clip(shape)
            .border(1.5.dp, Brush.linearGradient(listOf(IceBright, BorderSubtle)), shape)
    ) {
        Image(
            painterResource(R.drawable.ic_launcher_background),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Image(
            painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = "VORTEX",
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1.38f
                    scaleY = 1.38f
                }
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

/** Botón principal estilo Zayon con animación de destello Shimmer y rebote háptico. */
@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 50.dp,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val inf = rememberInfiniteTransition(label = "shimmer")
    val shift by inf.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerShift"
    )
    Box(
        modifier
            .bounceClick(onClick = onClick)
            .height(height)
            .clip(shape)
            .background(IceButtonBrush),
        contentAlignment = Alignment.Center
    ) {
        // Destello luminoso animado recorriendo el botón
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.32f), Color.Transparent),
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
            Text(text, color = OnIce, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1)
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
 * Gráfico de línea animada en vivo (estilo Rendimiento de Zayon).
 * Muestra el historial de CPU (celeste hielo) y RAM (verde esmeralda).
 */
@Composable
fun LiveTelemetryChart(
    cpuHistory: List<Float>,
    ramHistory: List<Float>,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(130.dp)
            .clip(shape)
            .background(Color(0xFF080D15))
            .border(1.dp, BorderSubtle, shape)
            .padding(10.dp)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Líneas horizontales de referencia (25%, 50%, 75%)
            for (i in 1..3) {
                val y = h * (i / 4f)
                drawLine(
                    color = Color.White.copy(alpha = 0.06f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1f
                )
            }
            fun drawSeries(values: List<Float>, strokeColor: Color, fillArea: Boolean) {
                if (values.size < 2) return
                val path = Path()
                val stepX = w / (values.size - 1).coerceAtLeast(1)
                values.forEachIndexed { idx, v ->
                    val x = idx * stepX
                    val y = h - (v.coerceIn(0f, 1f) * (h - 8f)) - 4f
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                if (fillArea) {
                    val fillPath = Path().apply {
                        addPath(path)
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(listOf(strokeColor.copy(alpha = 0.24f), Color.Transparent))
                    )
                }
                drawPath(
                    path = path,
                    color = strokeColor,
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            drawSeries(ramHistory, AccentGreen, fillArea = false)
            drawSeries(cpuHistory, IceBlue, fillArea = true)
        }
        Row(
            Modifier.align(Alignment.TopEnd),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("● CPU", color = IceBlue, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("● RAM", color = AccentGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
            .bounceClick(enabled = !busy, onClick = onClick)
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
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .clip(shape)
            .background(Color(0xFF0A1019))
            .border(1.dp, BorderSubtle, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(label.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TextSecondary, letterSpacing = 0.8.sp)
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
            onCheckedChange = onChange,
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
                    .bounceClick { onSelect(i) }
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
