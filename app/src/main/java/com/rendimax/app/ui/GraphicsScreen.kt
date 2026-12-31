package com.rendimax.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rendimax.app.MainViewModel
import com.rendimax.app.UiState
import com.rendimax.app.core.ColorModeOption
import com.rendimax.app.core.GraphicsDriverMode
import com.rendimax.app.core.TextureLevel
import com.rendimax.app.core.TexturePreset
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GraphicsScreen(s: UiState, vm: MainViewModel) {
    val d = s.device
    val maxHz = (d?.maxRefreshRate ?: 60f).roundToInt()
    val supportedRates = (d?.refreshRates ?: listOf(60f)).filter { it <= (d?.maxRefreshRate ?: 60f) + 0.5f }
    var lightModeTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Textura, 1 = Modo Ligero

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            Text("TEXTURA LIGERA & GRÁFICOS", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            GradientText("Gráficos y Texturas", 26.sp)
        }

        // ===== MÓDULO TEXTURA LIGERA / MODO LIGERO (exacto a las Capturas 1 y 2) =====
        Panel(accent = AccentViolet) {
            SegmentedSelector(
                options = listOf("Textura (Minecraft)", "Modo Ligero"),
                selectedIndex = lightModeTab,
                onSelect = { lightModeTab = it }
            )

            AnimatedContent(
                targetState = lightModeTab,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                label = "textureTab"
            ) { tab ->
                if (tab == 0) {
                    TextureEditorContent(s, vm)
                } else {
                    LightModeEditorContent(s, vm, maxHz)
                }
            }
        }

        // ===== TASA DE REFRESCO REAL =====
        Panel(title = "Tasa de refresco (Límite real: $maxHz Hz)", accent = AccentGreen) {
            Text(
                "Detectado en ${d?.displayName ?: "tu celular"}: máximo $maxHz Hz.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                supportedRates.forEach { rate ->
                    val hzInt = rate.roundToInt()
                    val isMax = hzInt == maxHz
                    FilterChip(
                        selected = s.selectedHz.roundToInt() == hzInt,
                        onClick = { vm.applyRefreshRate(rate) },
                        label = { Text(if (isMax) "$hzInt Hz (Máx)" else "$hzInt Hz") }
                    )
                }
            }
        }

        // ===== SATURACIÓN DE COLOR CON BARRA ARCOÍRIS Y MODO DE COLOR =====
        Panel(title = "Saturación y Modo de Color") {
            Text(
                "Saturación de color: ${(s.saturation * 100).roundToInt()}%",
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            Slider(
                value = s.saturation,
                onValueChange = vm::updateSaturationDraft,
                valueRange = 1.0f..2.0f,
                steps = 9
            )
            RainbowSaturationBar()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1.0f to "100% Normal", 1.3f to "130% Vivo", 1.6f to "160% Shooter").forEach { (v, lbl) ->
                    OutlinedButton(onClick = { vm.applySaturation(v) }, modifier = Modifier.weight(1f)) {
                        Text(lbl, color = TextPrimary, fontSize = 11.sp)
                    }
                }
            }
            PrimaryButton(
                text = "Aplicar Saturación",
                height = 44.dp,
                modifier = Modifier.fillMaxWidth(),
                onClick = { vm.applySaturation(s.saturation) }
            )

            Text("Modo de color del panel", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ColorModeOption.entries.forEach { opt ->
                    FilterChip(
                        selected = s.colorMode == opt,
                        onClick = { vm.applyColorMode(opt) },
                        label = { Text(opt.label, fontSize = 12.sp) }
                    )
                }
            }
        }

        // ===== ANTIALIASING 4x MSAA Y CONTROLADOR GRÁFICO =====
        Panel(title = "Antialiasing y Controlador Gráfico") {
            SwitchRow(
                title = "Antialiasing 4x MSAA",
                desc = "Suaviza bordes en OpenGL ES. Apágalo en gama baja/media para más FPS.",
                checked = s.msaa4xEnabled,
                onChange = vm::toggleMsaa4x
            )
            Text("Controlador gráfico", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GraphicsDriverMode.entries.forEach { mode ->
                    FilterChip(
                        selected = s.driverMode == mode,
                        onClick = { vm.applyGraphicsDriver(mode) },
                        label = { Text(mode.label, fontSize = 12.sp) }
                    )
                }
            }
            Text(s.driverMode.desc, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        }
        Spacer(Modifier.height(10.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TextureEditorContent(s: UiState, vm: MainViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Indicador real de soporte Google ANGLE (sin Root, funciona en juegos Play Store)
        val (angleTxt, angleCol) = when (s.angleSupported) {
            true -> "Motor Google ANGLE compatible ✓ · Texturas 3D reales sin Root" to AccentEmerald
            false -> "ANGLE no detectado en este equipo · Usa Modo Ligero si no cambia" to AccentAmber
            null -> "Motor Google ANGLE · Conecta Shizuku para verificar soporte" to IceBlue
        }
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(angleCol.copy(alpha = 0.13f))
                .border(1.dp, angleCol.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Text(angleTxt, color = angleCol, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }

        // Comparador interactivo ANTES / DESPUÉS arrastrable con el dedo
        TextureBeforeAfterPreview(
            level = s.textureLevel,
            sharpPixels = s.sharpPixels,
            steppedLod = s.steppedLod
        )

        // PRESET RÁPIDO (6 presets reales ANGLE estilo Vyron Core + Zayon)
        Text("PRESET RÁPIDO (ANGLE)", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TexturePreset.entries.forEach { p ->
                FilterChip(
                    selected = s.texturePreset == p,
                    onClick = {
                        vm.updateTextureDraft(
                            preset = p,
                            level = p.level,
                            sharp = p.sharpPixels,
                            stepped = p.steppedLod,
                            enabled = true
                        )
                    },
                    label = { Text(p.label, fontSize = 11.5.sp) }
                )
            }
        }

        // Detalle de Textura (5 pasos: Original -> Ligero -> Retro -> Bloques -> Extremo)
        val levels = TextureLevel.entries
        val curIdx = levels.indexOf(s.textureLevel).coerceAtLeast(0)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Detalle de Textura", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(s.textureLevel.label, color = IceBlue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Slider(
            value = curIdx.toFloat(),
            onValueChange = { v ->
                val lv = levels[v.roundToInt().coerceIn(0, levels.lastIndex)]
                vm.updateTextureDraft(
                    preset = TexturePreset.CUSTOM,
                    level = lv,
                    enabled = lv != TextureLevel.ORIGINAL
                )
            },
            valueRange = 0f..(levels.lastIndex.toFloat()),
            steps = levels.size - 2
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            levels.forEach { lv ->
                Text(
                    lv.label,
                    fontSize = 10.sp,
                    color = if (lv == s.textureLevel) IceBright else TextSecondary,
                    fontWeight = if (lv == s.textureLevel) FontWeight.Bold else FontWeight.Normal
                )
            }
        }

        // Switches: Píxeles Nítidos y Distancia Escalonada
        SwitchRow(
            title = "Píxeles Nítidos",
            desc = "Bordes de textura en bloques estilo Minecraft. Desactívalo para desenfoque suave.",
            checked = s.sharpPixels,
            onChange = { vm.updateTextureDraft(preset = TexturePreset.CUSTOM, sharp = it) },
            icon = Icons.Filled.GridView,
            tint = IceBlue
        )
        SwitchRow(
            title = "Distancia Escalonada",
            desc = "El cambio de detalle de cerca a lejos se vuelve escalonado (menos carga GPU).",
            checked = s.steppedLod,
            onChange = { vm.updateTextureDraft(preset = TexturePreset.CUSTOM, stepped = it) }
        )
        SwitchRow(
            title = "Activar Textura Ligera en tus juegos",
            desc = "Texturas 3D reales estilo Minecraft/Retro. HUD y botones quedan nítidos. 0% cambio de DPI ni resolución. Reinicia el juego al cambiar el nivel.",
            checked = s.textureEnabled,
            onChange = { vm.updateTextureDraft(enabled = it) },
            tint = AccentEmerald
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = vm::resetTextureLightProfile,
                modifier = Modifier.weight(1.05f).height(46.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Icon(Icons.Filled.Refresh, null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Restablecer", color = TextPrimary, fontSize = 12.sp)
            }
            PrimaryButton(
                text = "Guardar",
                height = 46.dp,
                modifier = Modifier.weight(0.95f),
                onClick = { vm.saveTextureLightProfile(restartGame = false) }
            )
        }
        PrimaryButton(
            text = "GUARDAR Y ABRIR JUEGO (EFECTO REAL YA)",
            height = 48.dp,
            brush = EmeraldButtonBrush,
            modifier = Modifier.fillMaxWidth(),
            onClick = { vm.saveTextureLightProfile(restartGame = true) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LightModeEditorContent(s: UiState, vm: MainViewModel, maxHz: Int) {
    val scalePct = (s.resolutionScale * 100).roundToInt()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Comparador ANTES / DESPUÉS de escena de juego (exacto a Captura 1!)
        LightModeCityPreview(scale = s.resolutionScale)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Resolución del juego", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text("$scalePct%", color = IceBlue, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = s.resolutionScale.coerceIn(0.45f, 1.00f),
            onValueChange = { vm.updateResolutionDraft((it * 20).roundToInt() / 20f, s.globalResolution, s.fpsCap) },
            valueRange = 0.45f..1.00f,
            steps = 10
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("45%", color = TextSecondary, fontSize = 10.sp)
            Text("RECOMENDADO (75%)", color = IceBlue, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("100%", color = TextSecondary, fontSize = 10.sp)
        }

        Text("LÍMITE DE FPS", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        val fpsOptions = buildList {
            listOf(30, 60, 90, 120).filter { it <= maxHz }.forEach { add(it to "$it") }
            add(0 to "Máx")
        }
        SegmentedSelector(
            options = fpsOptions.map { it.second },
            selectedIndex = fpsOptions.indexOfFirst { it.first == s.fpsCap }.coerceAtLeast(fpsOptions.lastIndex),
            onSelect = { idx -> vm.updateResolutionDraft(s.resolutionScale, s.globalResolution, fpsOptions[idx].first) }
        )


        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = {
                    vm.updateResolutionDraft(1.0f, false, 0)
                    vm.applyResolutionAndFps(restartGame = false)
                },
                modifier = Modifier.weight(0.85f).height(46.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Text("Restablecer", color = TextPrimary, fontSize = 12.sp)
            }
            PrimaryButton(
                text = if (s.globalResolution) "Aplicar ya" else "Guardar",
                height = 46.dp,
                modifier = Modifier.weight(1.1f),
                onClick = { vm.applyResolutionAndFps(restartGame = false) }
            )
        }
        if (true) {
            PrimaryButton(
                text = "APLICAR Y REINICIAR JUEGO",
                height = 46.dp,
                brush = EmeraldButtonBrush,
                modifier = Modifier.fillMaxWidth(),
                onClick = { vm.applyResolutionAndFps(restartGame = true) }
            )
        }
    }
}

/** Comparador interactivo arrastrable ANTES | DESPUÉS de muro de ladrillos y suelo estilo Minecraft. */
@Composable
private fun TextureBeforeAfterPreview(level: TextureLevel, sharpPixels: Boolean, steppedLod: Boolean = false) {
    var split by remember { mutableFloatStateOf(0.5f) }
    val shape = RoundedCornerShape(16.dp)

    Box(
        Modifier
            .fillMaxWidth()
            .height(175.dp)
            .clip(shape)
            .border(1.dp, BorderGlow.copy(alpha = 0.55f), shape)
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    split = (split + dragAmount / size.width).coerceIn(0.12f, 0.88f)
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val splitX = w * split

            // Lado Izquierdo: ANTES (Textura original detallada: muro ladrillos + pasto/tierra)
            clipRect(0f, 0f, splitX, h) {
                drawRect(Color(0xFF4B3D32), Offset(0f, 0f), Size(w, h * 0.52f))
                val brickH = h * 0.13f
                val brickW = w * 0.16f
                for (row in 0..3) {
                    val offset = if (row % 2 == 0) 0f else brickW * 0.5f
                    for (col in -1..7) {
                        val bx = col * brickW + offset
                        val by = row * brickH
                        val colTone = if ((row + col) % 3 == 0) Color(0xFF6B7B4A) else Color(0xFF7D6B59)
                        drawRect(colTone, Offset(bx + 2f, by + 2f), Size(brickW - 4f, brickH - 4f))
                    }
                }
                // Suelo con pasto y tierra
                drawRect(
                    Brush.verticalGradient(listOf(Color(0xFF3E4A29), Color(0xFF5D4632))),
                    Offset(0f, h * 0.52f),
                    Size(w, h * 0.48f)
                )
                for (i in 0..18) {
                    drawRect(
                        Color(0xFF4D8A38),
                        Offset((i * 47f) % w, h * 0.58f + ((i * 29f) % (h * 0.36f))),
                        Size(18f, 6f)
                    )
                }
            }

            // Lado Derecho: DESPUÉS (Textura Ligera / Bloques estilo Minecraft)
            clipRect(splitX, 0f, w, h) {
                val cell = (level.blockSize * 2.4f).coerceAtLeast(8f)
                val cols = (w / cell).toInt() + 1
                val rows = (h / cell).toInt() + 1
                for (r in 0..rows) {
                    for (c in 0..cols) {
                        val isWall = (r * cell) < h * 0.52f
                        val baseColor = if (isWall) {
                            when ((r + c) % 4) {
                                0 -> Color(0xFF657347)
                                1 -> Color(0xFF786858)
                                2 -> Color(0xFF635446)
                                else -> Color(0xFF837260)
                            }
                        } else {
                            when ((r * 3 + c) % 3) {
                                0 -> Color(0xFF457834)
                                1 -> Color(0xFF5B4735)
                                else -> Color(0xFF4B6232)
                            }
                        }
                        val gap = if (sharpPixels && level != TextureLevel.ORIGINAL) 1.5f else 0f
                        drawRect(baseColor, Offset(c * cell, r * cell), Size(cell - gap, cell - gap))
                    }
                }
                if (!sharpPixels && level != TextureLevel.ORIGINAL) {
                    drawRect(Color(0x33101822), Offset(splitX, 0f), Size(w - splitX, h))
                }
                if (steppedLod && level != TextureLevel.ORIGINAL) {
                    drawLine(Color(0x557DD3FC), Offset(splitX, h * 0.52f), Offset(w, h * 0.52f), strokeWidth = 1.5.dp.toPx())
                    drawLine(Color(0x447DD3FC), Offset(splitX, h * 0.74f), Offset(w, h * 0.74f), strokeWidth = 1.5.dp.toPx())
                }
            }

            // Línea divisoria blanca luminosa
            drawLine(Color.White, Offset(splitX, 0f), Offset(splitX, h), strokeWidth = 2.5.dp.toPx())
        }

        // Etiquetas ANTES / DESPUÉS + círculo central ↔
        Box(
            Modifier.align(Alignment.TopStart).padding(8.dp)
                .clip(RoundedCornerShape(8.dp)).background(Color(0xAA060A10))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) { Text("ANTES", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }

        Box(
            Modifier.align(Alignment.TopEnd).padding(8.dp)
                .clip(RoundedCornerShape(8.dp)).background(Color(0xAA060A10))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) { Text("DESPUÉS · ${level.label.uppercase()}", color = IceBright, fontSize = 10.sp, fontWeight = FontWeight.Bold) }

        Box(
            Modifier.align(Alignment.Center)
                .size(32.dp).clip(CircleShape).background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.SwapHoriz, null, tint = OnIce, modifier = Modifier.size(18.dp))
        }
    }
}

/** Comparador visual para Modo Ligero (ciudad nocturna + ZONA SEGURA / HP 200). */
@Composable
private fun LightModeCityPreview(scale: Float) {
    var split by remember { mutableFloatStateOf(0.5f) }
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(155.dp)
            .clip(shape)
            .border(1.dp, BorderGlow.copy(alpha = 0.55f), shape)
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    split = (split + dragAmount / size.width).coerceIn(0.12f, 0.88f)
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height; val sx = w * split
            drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1C34), Color(0xFF1D324D))), Offset.Zero, size)
            // Edificios silueta
            val bHeights = listOf(0.55f, 0.42f, 0.65f, 0.35f, 0.58f, 0.48f, 0.62f, 0.40f)
            val bw = w / bHeights.size
            bHeights.forEachIndexed { i, bh ->
                drawRect(Color(0xFF0A1220), Offset(i * bw + 4f, h * (1f - bh)), Size(bw - 8f, h * bh))
            }
            // Carretera central
            drawRect(Color(0xFF2B3544), Offset(w * 0.25f, h * 0.55f), Size(w * 0.5f, h * 0.45f))
            // Efecto pixelado/ligero en lado derecho
            if (scale < 0.95f) {
                drawRect(Color(0x33000000), Offset(sx, 0f), Size(w - sx, h))
            }
            drawLine(Color.White, Offset(sx, 0f), Offset(sx, h), strokeWidth = 2.5.dp.toPx())
        }
        Text(
            "ZONA SEGURA 02:41",
            color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp)
        )
        Text(
            "HP 200",
            color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black,
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
        )
        Box(
            Modifier.align(Alignment.BottomEnd).padding(8.dp)
                .clip(RoundedCornerShape(8.dp)).background(Color(0xBB060A10))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) { Text("DESPUÉS ${(scale * 100).roundToInt()}%", color = IceBright, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
    }
}
