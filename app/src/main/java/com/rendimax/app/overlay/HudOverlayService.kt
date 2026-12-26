package com.rendimax.app.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.rendimax.app.core.DeviceInfoReader
import com.rendimax.app.core.Optimizer
import com.rendimax.app.core.RestoreStore
import com.rendimax.app.shizuku.ShizukuManager
import com.rendimax.app.shizuku.ShizukuStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Menú Flotante Cyber-HUD In-Game (estilo Zayon Video 2):
 * - Píldora flotante arrastrable "V · 120 FPS" (con alerta roja si Temp >= 42°C).
 * - Panel expandible encima del juego con:
 *   · FPS en vivo, CPU %, RAM %, Ping (ms) y Temperatura (°C)
 *   · Acciones reales Shizuku sin salir del juego: Limpiar RAM, No Molestar (DND), Refresco Hz
 *   · Mira Flotante (Crosshair) personalizable (4 estilos, 6 colores, 3 tamaños)
 *   · Controles rápidos de Brillo y Volumen.
 */
class HudOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var shizuku: ShizukuManager
    private lateinit var optimizer: Optimizer
    private var audioManager: AudioManager? = null

    private var wm: WindowManager? = null
    private var rootContainer: LinearLayout? = null
    private var pillRow: LinearLayout? = null
    private var expandedPanel: LinearLayout? = null
    private var pillText: TextView? = null
    private var fpsBigText: TextView? = null
    private var statsSubText: TextView? = null
    private var feedbackText: TextView? = null

    private var crosshairView: CrosshairCanvasView? = null
    private var crosshairEnabled = false
    private var crosshairStyle = 1
    private var crosshairColorIdx = 0
    private var crosshairSizeIdx = 1

    private var dndActive = false
    private var maxHzMode = true
    private var currentPingMs = -1

    private val crosshairColors = listOf(
        Color.parseColor("#7DD3FC") to "Cian",
        Color.parseColor("#22C55E") to "Verde",
        Color.parseColor("#EF4444") to "Rojo",
        Color.WHITE to "Blanco",
        Color.parseColor("#FACC15") to "Amarillo",
        Color.parseColor("#F472B6") to "Rosa"
    )
    private val styleNames = listOf("Punto", "Cruz", "Círculo", "Táctica")
    private val sizeNames = listOf("S", "M", "L")

    private var expanded = false
    private val handler = Handler(Looper.getMainLooper())
    private var running = false

    private var frameCount = 0
    private var lastFpsNs = 0L
    private var currentFps = 60

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            frameCount++
            if (lastFpsNs == 0L) {
                lastFpsNs = frameTimeNanos
            } else {
                val elapsedNs = frameTimeNanos - lastFpsNs
                if (elapsedNs >= 1_000_000_000L) {
                    val maxHz = DeviceInfoReader.maxRefreshRate(this@HudOverlayService).roundToInt()
                    currentFps = ((frameCount * 1_000_000_000L) / elapsedNs).toInt().coerceIn(1, maxHz)
                    frameCount = 0
                    lastFpsNs = frameTimeNanos
                }
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            updateHudText()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        shizuku = ShizukuManager(applicationContext)
        optimizer = Optimizer(applicationContext, shizuku, RestoreStore(applicationContext))
        audioManager = getSystemService(AudioManager::class.java)

        startInForeground()
        createOverlayViews()
        running = true
        _isRunning.value = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
        handler.post(ticker)

        // Medición de Ping en vivo cada 3.5 segundos (socket TCP ligero a 1.1.1.1:53)
        scope.launch {
            while (isActive) {
                currentPingMs = measurePingMs()
                delay(3500L)
            }
        }
    }

    private fun measurePingMs(): Int = try {
        val start = System.nanoTime()
        Socket().use { s ->
            s.connect(InetSocketAddress("1.1.1.1", 53), 1200)
        }
        ((System.nanoTime() - start) / 1_000_000L).toInt().coerceIn(1, 999)
    } catch (_: Exception) {
        -1
    }

    private fun startInForeground() {
        val channelId = "vortex_hud"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(channelId, "VORTEX HUD en juego", NotificationManager.IMPORTANCE_LOW)
        )
        val notif = Notification.Builder(this, channelId)
            .setContentTitle("VORTEX Cyber-HUD activo")
            .setContentText("FPS, Ping, Temp, RAM, No Molestar y Crosshair encima del juego")
            .setSmallIcon(com.rendimax.app.R.drawable.ic_stat_bolt)
            .setOngoing(true)
            .build()
        startForeground(1001, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    private fun pillBg(fillHex: String, strokeHex: String, radiusDp: Int = 18): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.parseColor(fillHex))
            setStroke(dp(1), Color.parseColor(strokeHex))
        }

    private fun makeChipButton(
        label: String,
        bgHex: String = "#142234",
        textHex: String = "#F3F8FC",
        marginLeftDp: Int = 0,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(textHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            background = pillBg(bgHex, "#2B4666", 10)
            setPadding(dp(9), dp(6), dp(9), dp(6))
            if (marginLeftDp > 0) {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dp(marginLeftDp) }
            }
            setOnClickListener { onClick() }
        }
    }

    private fun showToastInHud(msg: String) {
        handler.post {
            feedbackText?.text = msg
            feedbackText?.visibility = View.VISIBLE
            handler.postDelayed({ feedbackText?.visibility = View.GONE }, 2500L)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createOverlayViews() {
        wm = getSystemService(WindowManager::class.java)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // 1. Píldora flotante compacta ("V · 120 FPS")
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBg("#E608111D", "#7DD3FC", 20)
            setPadding(dp(11), dp(6), dp(11), dp(6))
        }
        val vMark = TextView(this).apply {
            text = "V "
            setTextColor(Color.parseColor("#7DD3FC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
        }
        val pText = TextView(this).apply {
            text = "60 FPS"
            setTextColor(Color.parseColor("#F3F8FC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
        }
        pill.addView(vMark)
        pill.addView(pText)

        // 2. Panel Expandido estilo Cyber-HUD (Zayon Video 2)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = pillBg("#EB08101B", "#4B86B4", 18)
            setPadding(dp(14), dp(11), dp(14), dp(11))
            visibility = View.GONE
        }

        // Cabecera
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "VORTEX CYBER-HUD"
            setTextColor(Color.parseColor("#7DD3FC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val minBtn = makeChipButton("—", "#142030", "#F3F8FC") { setExpanded(false) }
        val closeBtn = makeChipButton("✕", "#3B151D", "#FF6B6B", marginLeftDp = 6) { stopSelf() }
        header.addView(title)
        header.addView(minBtn)
        header.addView(closeBtn)

        // Telemetría central (FPS + Ping + CPU + RAM + Temp)
        val bigFps = TextView(this).apply {
            text = "60 FPS · -- ms"
            setTextColor(Color.parseColor("#F3F8FC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(6), 0, dp(2))
        }
        val subStats = TextView(this).apply {
            text = "CPU --% · RAM --% · --°C"
            setTextColor(Color.parseColor("#8EA4BC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(6))
        }
        val fbText = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#22C55E"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            visibility = View.GONE
            setPadding(0, 0, 0, dp(6))
        }

        // Fila 1: Acciones rápidas in-game (RAM, No Molestar, Refresco Hz)
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2), 0, dp(8))
        }
        val ramBtn = makeChipButton("⚡ RAM") {
            scope.launch {
                if (shizuku.status.value == ShizukuStatus.READY) {
                    val before = DeviceInfoReader.memory(this@HudOverlayService).availMb
                    shizuku.exec("am kill-all; pm trim-caches 9999G")
                    delay(500)
                    val after = DeviceInfoReader.memory(this@HudOverlayService).availMb
                    val freed = (after - before).coerceAtLeast(0)
                    showToastInHud("RAM limpia ✓ (+${freed} MB)")
                } else {
                    showToastInHud("Conecta Shizuku para limpiar RAM")
                }
            }
        }
        lateinit var dndBtn: TextView
        dndBtn = makeChipButton("🔕 DND", marginLeftDp = 6) {
            scope.launch {
                if (shizuku.status.value == ShizukuStatus.READY) {
                    dndActive = !dndActive
                    optimizer.setDoNotDisturb(dndActive)
                    handler.post {
                        dndBtn.background = pillBg(if (dndActive) "#7DD3FC" else "#142234", "#7DD3FC", 10)
                        dndBtn.setTextColor(if (dndActive) Color.parseColor("#05131E") else Color.parseColor("#F3F8FC"))
                    }
                    showToastInHud(if (dndActive) "No Molestar ACTIVADO ✓" else "No Molestar desactivado")
                } else {
                    showToastInHud("Conecta Shizuku para No Molestar")
                }
            }
        }
        lateinit var hzBtn: TextView
        val maxHz = DeviceInfoReader.maxRefreshRate(this).roundToInt()
        hzBtn = makeChipButton("${maxHz} Hz", marginLeftDp = 6) {
            scope.launch {
                if (shizuku.status.value == ShizukuStatus.READY) {
                    maxHzMode = !maxHzMode
                    val target = if (maxHzMode) maxHz.toFloat() else 60f
                    optimizer.setRefreshRate(target, target)
                    handler.post { hzBtn.text = "${target.roundToInt()} Hz" }
                    showToastInHud("Pantalla fijada a ${target.roundToInt()} Hz ✓")
                } else {
                    showToastInHud("Conecta Shizuku para cambiar Hz")
                }
            }
        }
        actionRow.addView(ramBtn)
        actionRow.addView(dndBtn)
        actionRow.addView(hzBtn)

        // Fila 2: Mira Flotante (Crosshair)
        val crossTitle = TextView(this).apply {
            text = "MIRA (CROSSHAIR)"
            setTextColor(Color.parseColor("#8EA4BC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(4))
        }
        val crossRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(8))
        }
        lateinit var toggleCrossBtn: TextView
        lateinit var styleBtn: TextView
        lateinit var colorBtn: TextView
        lateinit var sizeBtn: TextView

        toggleCrossBtn = makeChipButton("OFF") {
            crosshairEnabled = !crosshairEnabled
            toggleCrossBtn.text = if (crosshairEnabled) "ON" else "OFF"
            toggleCrossBtn.background = pillBg(if (crosshairEnabled) "#7DD3FC" else "#142234", "#7DD3FC", 10)
            toggleCrossBtn.setTextColor(if (crosshairEnabled) Color.parseColor("#05131E") else Color.parseColor("#F3F8FC"))
            syncCrosshairWindow()
        }
        styleBtn = makeChipButton(styleNames[crosshairStyle], marginLeftDp = 6) {
            crosshairStyle = (crosshairStyle + 1) % styleNames.size
            styleBtn.text = styleNames[crosshairStyle]
            crosshairView?.updateConfig(crosshairStyle, crosshairColors[crosshairColorIdx].first, crosshairSizeIdx)
        }
        colorBtn = makeChipButton(crosshairColors[crosshairColorIdx].second, marginLeftDp = 6) {
            crosshairColorIdx = (crosshairColorIdx + 1) % crosshairColors.size
            colorBtn.text = crosshairColors[crosshairColorIdx].second
            crosshairView?.updateConfig(crosshairStyle, crosshairColors[crosshairColorIdx].first, crosshairSizeIdx)
        }
        sizeBtn = makeChipButton(sizeNames[crosshairSizeIdx], marginLeftDp = 6) {
            crosshairSizeIdx = (crosshairSizeIdx + 1) % sizeNames.size
            sizeBtn.text = sizeNames[crosshairSizeIdx]
            crosshairView?.updateConfig(crosshairStyle, crosshairColors[crosshairColorIdx].first, crosshairSizeIdx)
        }
        crossRow.addView(toggleCrossBtn)
        crossRow.addView(styleBtn)
        crossRow.addView(colorBtn)
        crossRow.addView(sizeBtn)

        // Fila 3: Controles rápidos de Brillo y Volumen
        val mediaRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val brDown = makeChipButton("☀ -") { adjustBrightness(-35) }
        val brUp = makeChipButton("☀ +", marginLeftDp = 6) { adjustBrightness(35) }
        val volDown = makeChipButton("🔊 -", marginLeftDp = 10) {
            audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
        }
        val volUp = makeChipButton("🔊 +", marginLeftDp = 6) {
            audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
        }
        mediaRow.addView(brDown)
        mediaRow.addView(brUp)
        mediaRow.addView(volDown)
        mediaRow.addView(volUp)

        panel.addView(header)
        panel.addView(bigFps)
        panel.addView(subStats)
        panel.addView(fbText)
        panel.addView(actionRow)
        panel.addView(crossTitle)
        panel.addView(crossRow)
        panel.addView(mediaRow)

        root.addView(pill)
        root.addView(panel)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(48)
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        pill.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = ev.rawX
                    touchY = ev.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - touchX).roundToInt()
                    val dy = (ev.rawY - touchY).roundToInt()
                    if (abs(dx) > 6 || abs(dy) > 6) moved = true
                    params.x = initialX + dx
                    params.y = initialY + dy
                    try { wm?.updateViewLayout(root, params) } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) setExpanded(true)
                    true
                }
                else -> false
            }
        }

        wm?.addView(root, params)
        rootContainer = root
        pillRow = pill
        expandedPanel = panel
        pillText = pText
        fpsBigText = bigFps
        statsSubText = subStats
        feedbackText = fbText
    }

    private fun adjustBrightness(delta: Int) {
        scope.launch {
            if (shizuku.status.value == ShizukuStatus.READY) {
                val cur = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
                val next = (cur + delta).coerceIn(15, 255)
                shizuku.exec("settings put system screen_brightness_mode 0; settings put system screen_brightness $next")
            }
        }
    }

    private fun setExpanded(open: Boolean) {
        expanded = open
        pillRow?.visibility = if (open) View.GONE else View.VISIBLE
        expandedPanel?.visibility = if (open) View.VISIBLE else View.GONE
    }

    private fun syncCrosshairWindow() {
        if (crosshairEnabled) {
            if (crosshairView == null) {
                val view = CrosshairCanvasView(this).apply {
                    updateConfig(crosshairStyle, crosshairColors[crosshairColorIdx].first, crosshairSizeIdx)
                }
                val sizePx = dp(64)
                val lp = WindowManager.LayoutParams(
                    sizePx,
                    sizePx,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply { gravity = Gravity.CENTER }
                wm?.addView(view, lp)
                crosshairView = view
            }
        } else {
            crosshairView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
            crosshairView = null
        }
    }

    private fun updateHudText() {
        val mem = DeviceInfoReader.memory(this)
        val cpu = DeviceInfoReader.cpu()
        val bi = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tempC = (bi?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val hot = tempC >= 42.0f
        val pingStr = if (currentPingMs > 0) "${currentPingMs} ms" else "-- ms"

        // Alerta visual de sobrecalentamiento en la píldora (>= 42 °C)
        pillRow?.background = pillBg("#E608111D", if (hot) "#EF4444" else "#7DD3FC", 20)
        pillText?.text = if (hot) {
            String.format(Locale.US, "%d FPS · 🔥%.0f°C", currentFps, tempC)
        } else {
            "$currentFps FPS"
        }

        fpsBigText?.text = "$currentFps FPS · $pingStr"
        statsSubText?.text = String.format(
            Locale.US,
            "CPU %d%% · RAM %d%% · %.1f°C%s",
            cpu.usagePercent, mem.usedPercent, tempC, if (hot) " 🔥CALIENTE" else ""
        )
        statsSubText?.setTextColor(Color.parseColor(if (hot) "#FF6B6B" else "#8EA4BC"))
    }

    override fun onDestroy() {
        running = false
        _isRunning.value = false
        scope.cancel()
        shizuku.release()
        handler.removeCallbacksAndMessages(null)
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        rootContainer?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        crosshairView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        rootContainer = null
        crosshairView = null
        super.onDestroy()
    }

    private class CrosshairCanvasView(ctx: Context) : View(ctx) {
        private var style = 1
        private var color = Color.CYAN
        private var sizeIdx = 1
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            style = Paint.Style.STROKE
        }

        fun updateConfig(st: Int, col: Int, sz: Int) {
            style = st; color = col; sizeIdx = sz; invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val d = resources.displayMetrics.density
            val scale = when (sizeIdx) { 0 -> 0.75f; 2 -> 1.35f; else -> 1.0f }
            paint.color = color
            paint.strokeWidth = 2.2f * d * scale
            when (style) {
                0 -> { paint.style = Paint.Style.FILL; canvas.drawCircle(cx, cy, 3.2f * d * scale, paint) }
                1 -> {
                    paint.style = Paint.Style.STROKE
                    val arm = 10f * d * scale; val gap = 3f * d * scale
                    canvas.drawLine(cx - arm, cy, cx - gap, cy, paint)
                    canvas.drawLine(cx + gap, cy, cx + arm, cy, paint)
                    canvas.drawLine(cx, cy - arm, cx, cy - gap, paint)
                    canvas.drawLine(cx, cy + gap, cx, cy + arm, paint)
                }
                2 -> {
                    paint.style = Paint.Style.STROKE; canvas.drawCircle(cx, cy, 9f * d * scale, paint)
                    paint.style = Paint.Style.FILL; canvas.drawCircle(cx, cy, 2f * d * scale, paint)
                }
                else -> {
                    paint.style = Paint.Style.STROKE
                    val arm = 12f * d * scale; val gap = 4f * d * scale
                    canvas.drawCircle(cx, cy, 7f * d * scale, paint)
                    canvas.drawLine(cx - arm, cy, cx - gap, cy, paint)
                    canvas.drawLine(cx + gap, cy, cx + arm, cy, paint)
                    canvas.drawLine(cx, cy - arm, cx, cy - gap, paint)
                    canvas.drawLine(cx, cy + gap, cx, cy + arm, paint)
                }
            }
        }
    }

    companion object {
        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, HudOverlayService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, HudOverlayService::class.java))
        }
    }
}
