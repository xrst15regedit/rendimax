package com.rendimax.app.ui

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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rendimax.app.R

// ---------- Paleta de marca ----------
val Neon = Color(0xFF00F5A0)
val Cyan = Color(0xFF00E5FF)
val Violet = Color(0xFF8C5CFF)
val Pink = Color(0xFFFF2E93)
val Amber = Color(0xFFFFC400)
val Warn = Color(0xFFFFB300)
val Danger = Color(0xFFFF4D6D)
val BgTop = Color(0xFF140A33)
val BgBottom = Color(0xFF04060F)
val CardTop = Color(0xFF1A1C3D)
val CardBottom = Color(0xFF0E1026)
val TextDim = Color(0xFFA3A9C7)

val BrandBrush: Brush = Brush.linearGradient(listOf(Cyan, Violet, Pink))
val BoostBrush: Brush = Brush.linearGradient(listOf(Neon, Cyan))
val FireBrush: Brush = Brush.linearGradient(listOf(Amber, Color(0xFFFF6D00), Pink))

private val Scheme = darkColorScheme(
    primary = Cyan,
    onPrimary = Color.Black,
    secondary = Violet,
    onSecondary = Color.White,
    tertiary = Pink,
    background = BgBottom,
    onBackground = Color(0xFFEDEFFF),
    surface = Color(0xFF141631),
    onSurface = Color(0xFFEDEFFF),
    surfaceVariant = Color(0xFF1F2245),
    onSurfaceVariant = TextDim,
    secondaryContainer = Color(0xFF2E2770),
    onSecondaryContainer = Color.White,
    primaryContainer = Color(0xFF0A3C4A),
    onPrimaryContainer = Color(0xFFB8F6FF),
    outline = Color(0xFF3A3E6B),
    error = Danger
)

@Composable
fun RendiMaxTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}

// ---------- Interacción: rebote al presionar ----------
fun Modifier.bounceClick(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 650f),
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
            onClick = onClick
        )
}

// ---------- Tarjeta "glass" con borde degradado ----------
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    title: String? = null,
    accent: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    val borderBrush = if (accent != null) {
        Brush.linearGradient(listOf(accent.copy(alpha = 0.85f), accent.copy(alpha = 0.10f)))
    } else {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.03f)))
    }
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(CardTop, CardBottom)))
            .border(1.dp, borderBrush, shape)
            .padding(16.dp)
            .animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (title != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(width = 4.dp, height = 18.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent?.let { SolidColor(it) } ?: BrandBrush)
                )
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
        verticalAlignment = Alignment.Top
    ) {
        Text(key, color = TextDim, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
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
    brush: Brush = BrandBrush,
    fontWeight: FontWeight = FontWeight.ExtraBold
) {
    Text(text, style = TextStyle(brush = brush, fontSize = fontSize, fontWeight = fontWeight))
}

@Composable
fun PillBadge(text: String, color: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.18f))
            .border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(text, color = color, fontSize = 10.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
fun AppLogo(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(30)
    Box(modifier.clip(shape).border(1.dp, BrandBrush, shape)) {
        Image(
            painterResource(R.drawable.ic_launcher_background),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Image(
            painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = "RendiMax",
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1.4f
                    scaleY = 1.4f
                }
        )
    }
}

@Composable
fun StatusPill(text: String, active: Boolean, onClick: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "pill")
    val alpha by inf.animateFloat(
        0.3f, 1f,
        infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "pillAlpha"
    )
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .bounceClick(onClick = onClick)
            .clip(shape)
            .background(if (active) Neon.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.06f))
            .border(1.dp, if (active) Neon else Color.White.copy(alpha = 0.15f), shape)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (active) Neon.copy(alpha = alpha) else TextDim)
        )
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (active) Neon else Color.White)
    }
}

// ---------- Botón con degradado y rebote ----------
@Composable
fun GlowButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    brush: Brush = BrandBrush,
    textColor: Color = Color.White,
    height: Dp = 52.dp,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .bounceClick(onClick = onClick)
            .height(height)
            .clip(shape)
            .background(brush),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, tint = textColor, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, color = textColor, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1)
        }
    }
}

// ---------- Indicador circular animado ----------
@Composable
fun RingGauge(
    fraction: Float,
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
    diameter: Dp = 92.dp
) {
    val anim by animateFloatAsState(
        fraction.coerceIn(0f, 1f),
        tween(900, easing = FastOutSlowInEasing),
        label = "gauge"
    )
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = this.size.minDimension * 0.09f
                val inset = stroke
                val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
                val topLeft = Offset(inset, inset)
                drawArc(
                    color = Color.White.copy(alpha = 0.08f),
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
                // Resplandor
                drawArc(
                    color = color.copy(alpha = 0.22f),
                    startAngle = 135f,
                    sweepAngle = 270f * anim,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke * 2f, cap = StrokeCap.Round)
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
            Text(value, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
        }
        Text(label, fontSize = 12.sp, color = TextDim, fontWeight = FontWeight.SemiBold)
    }
}

// ---------- Botón BOOST central animado ----------
@Composable
fun BoostOrb(busy: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "orb")
    val rotSlow by inf.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(5000, easing = LinearEasing)),
        label = "rotSlow"
    )
    val rotFast by inf.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "rotFast"
    )
    val pulse by inf.animateFloat(
        1f, 1.08f,
        infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    val rot = if (busy) rotFast else rotSlow

    Box(modifier.size(220.dp), contentAlignment = Alignment.Center) {
        // Halo pulsante
        Box(
            Modifier
                .size(210.dp)
                .graphicsLayer {
                    scaleX = pulse
                    scaleY = pulse
                }
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(Violet.copy(alpha = 0.45f), Color.Transparent)))
        )
        // Anillo giratorio
        Canvas(
            Modifier
                .size(184.dp)
                .graphicsLayer { rotationZ = rot }
        ) {
            drawCircle(
                brush = Brush.sweepGradient(listOf(Cyan, Violet, Pink, Amber, Neon, Cyan)),
                style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        // Núcleo
        Box(
            Modifier
                .bounceClick(onClick = onClick)
                .size(152.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xFF34268A), Color(0xFF0E0B26))))
                .border(2.dp, BrandBrush, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Filled.Bolt,
                    contentDescription = null,
                    tint = Amber,
                    modifier = Modifier
                        .size(54.dp)
                        .graphicsLayer {
                            scaleX = if (busy) pulse else 1f
                            scaleY = if (busy) pulse else 1f
                        }
                )
                Text(
                    if (busy) "OPTIMIZANDO" else "BOOST",
                    fontWeight = FontWeight.Black,
                    fontSize = if (busy) 15.sp else 22.sp,
                    color = Color.White,
                    letterSpacing = 2.sp
                )
                Text("Máximo rendimiento", fontSize = 10.sp, color = TextDim)
            }
        }
    }
}

// ---------- Acciones rápidas ----------
@Composable
fun ActionTile(
    label: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .bounceClick(onClick = onClick)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.20f), CardBottom)))
            .border(1.dp, tint.copy(alpha = 0.40f), shape)
            .padding(vertical = 14.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            lineHeight = 14.sp
        )
    }
}

// ---------- Fila con interruptor ----------
@Composable
fun SwitchRow(
    title: String,
    desc: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    icon: ImageVector? = null,
    tint: Color = Cyan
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
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(tint.copy(alpha = if (checked) 0.25f else 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = if (checked) tint else TextDim, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(desc, style = MaterialTheme.typography.labelSmall, color = TextDim)
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = tint,
                checkedBorderColor = tint,
                uncheckedThumbColor = Color(0xFF8A90B8),
                uncheckedTrackColor = Color(0xFF23264A),
                uncheckedBorderColor = Color(0xFF3A3E6B)
            )
        )
    }
}

// ---------- Selector segmentado ----------
@Composable
fun SegmentedSelector(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { i, label ->
            val selected = i == selectedIndex
            val alpha by animateFloatAsState(if (selected) 1f else 0f, tween(250), label = "seg$i")
            Box(
                Modifier
                    .weight(1f)
                    .bounceClick { onSelect(i) }
                    .clip(RoundedCornerShape(11.dp))
                    .background(Color.Transparent),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .matchParentSizeCompat()
                        .graphicsLayer { this.alpha = alpha }
                        .background(BrandBrush)
                )
                Text(
                    label,
                    modifier = Modifier.padding(vertical = 10.dp),
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                    fontSize = 13.sp,
                    color = if (selected) Color.White else TextDim
                )
            }
        }
    }
}

@Composable
private fun Modifier.matchParentSizeCompat(): Modifier = this.then(Modifier.fillMaxSize())
