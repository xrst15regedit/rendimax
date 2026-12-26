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
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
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
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.rendimax.app.R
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Menú Flotante Cyber-HUD estilo Zayon (Video 2):
 * - Disparador discreto: Línea celeste luminosa en el borde izquierdo (o Bola con logo VORTEX).
 * - Al tocarlo se abre el Cockpit Horizontal translúcido con:
 *   · Dial circular grande de FPS en tiempo real + CPU %, RAM %, Ping ms y Temp °C
 *   · Cuadrícula de botones con sub-paneles: Sensibilidad X/Y, Crosshair (círculos de color + sliders),
 *     Resolución (45% Minecraft a 100%), Limpiar RAM, Refresco Hz, Ver Toques, No Molestar y Ajustes HUD
 *   · Sliders arrastrables reales (SeekBar) de Brillo y Volumen en la parte inferior.
 */
class HudOverlayService : Service() {

    private enum class SubPanel { MAIN, SENSITIVITY, CROSSHAIR, RESOLUTION, SETTINGS }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var shizuku: ShizukuManager
    private lateinit var optimizer: Optimizer
    private var audioManager: AudioManager? = null

    private var wm: WindowManager? = null
    private var triggerView: View? = null
    private var triggerParams: WindowManager.LayoutParams? = null
    private var panelContainer: LinearLayout? = null
    private var panelParams: WindowManager.LayoutParams? = null

    private var clockText: TextView? = null
    private var fpsDial: FpsDialView? = null
    private var statsText: TextView? = null
    private var statusToast: TextView? = null

    private var mainContent: LinearLayout? = null
    private var subContent: LinearLayout? = null
    private var activeSub = SubPanel.MAIN

    // Configuración del disparador (por defecto: línea celeste lateral como Zayon)
    private var useEdgeLine = true
    private var hudAlpha = 0.92f

    // Estado Crosshair
    private var crosshairView: CrosshairCanvasView? = null
    private var crosshairEnabled = false
    private var crosshairStyle = 1
    private var crosshairColorIdx = 0
    private var crosshairSize = 50 // 10..100
    private var crosshairThickness = 50 // 10..100

    private val crosshairColors = listOf(
        Color.parseColor("#FFFFFF"),
        Color.parseColor("#22C55E"),
        Color.parseColor("#38BDF8"),
        Color.parseColor("#EF4444"),
        Color.parseColor("#FACC15"),
        Color.parseColor("#EC4899")
    )

    // Estado Sensibilidad en el HUD (0.50 .. 2.00)
    private var hudSensX = 1.20f
    private var hudSensY = 1.40f

    // Estado toggles rápidos
    private var dndActive = false
    private var showTouchesActive = false
    private var maxHzMode = true
    private var currentPingMs = -1

    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var panelOpen = false

    private var frameCount = 0
    private var lastFpsNs = 0L
    private var currentFps = 60
    private var maxDeviceHz = 60

    private val timeFormat = SimpleDateFormat("hh:mm a", Locale.getDefault())

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            frameCount++
            if (lastFpsNs == 0L) {
                lastFpsNs = frameTimeNanos
            } else {
                val elapsedNs = frameTimeNanos - lastFpsNs
                if (elapsedNs >= 1_000_000_000L) {
                    currentFps = ((frameCount * 1_000_000_000L) / elapsedNs).toInt().coerceIn(1, maxDeviceHz)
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
            updateLiveTelemetry()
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
        wm = getSystemService(WindowManager::class.java)
        maxDeviceHz = DeviceInfoReader.maxRefreshRate(this).roundToInt().coerceAtLeast(60)

        startInForeground()
        attachTriggerWindow()
        running = true
        _isRunning.value = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
        handler.post(ticker)

        scope.launch {
            while (isActive) {
                currentPingMs = measurePingMs()
                delay(3500L)
            }
        }
    }

    private fun measurePingMs(): Int = try {
        val t0 = System.nanoTime()
        Socket().use { s -> s.connect(InetSocketAddress("1.1.1.1", 53), 1200) }
        ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceIn(1, 999)
    } catch (_: Exception) {
        -1
    }

    private fun startInForeground() {
        val chId = "vortex_hud"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(chId, "VORTEX Menú Flotante", NotificationManager.IMPORTANCE_LOW)
        )
        val n = Notification.Builder(this, chId)
            .setContentTitle("VORTEX Cyber-HUD listo")
            .setContentText("Toca la línea celeste en el borde izquierdo para abrir el menú en el juego")
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setOngoing(true)
            .build()
        startForeground(1001, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    private fun boxBg(fillHex: String, strokeHex: String, radiusDp: Int = 14, strokeDp: Int = 1): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.parseColor(fillHex))
            setStroke(dp(strokeDp), Color.parseColor(strokeHex))
        }

    // ---------- 1. Disparador (Línea celeste lateral o Bola flotante con logo) ----------

    @SuppressLint("ClickableViewAccessibility")
    private fun attachTriggerWindow() {
        triggerView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }

        val holder = FrameLayout(this)
        if (useEdgeLine) {
            // Línea luminosa celeste en el borde izquierdo (exacto a Zayon)
            val line = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadii = floatArrayOf(0f, 0f, dp(6).toFloat(), dp(6).toFloat(), dp(6).toFloat(), dp(6).toFloat(), 0f, 0f)
                    setColor(Color.parseColor("#7DD3FC"))
                }
                layoutParams = FrameLayout.LayoutParams(dp(6), dp(68), Gravity.CENTER_VERTICAL or Gravity.START)
            }
            // Área táctil cómoda invisible alrededor de la línea (22dp)
            holder.setPadding(0, dp(8), dp(14), dp(8))
            holder.addView(line)
        } else {
            // Bola flotante con el logo de VORTEX
            val ball = FrameLayout(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#E60B1524"))
                    setStroke(dp(2), Color.parseColor("#7DD3FC"))
                }
                layoutParams = FrameLayout.LayoutParams(dp(44), dp(44))
            }
            val logo = ImageView(this).apply {
                setImageResource(R.drawable.ic_launcher_foreground)
                scaleType = ImageView.ScaleType.CENTER_CROP
                scaleX = 1.35f
                scaleY = 1.35f
                layoutParams = FrameLayout.LayoutParams(dp(44), dp(44))
            }
            ball.addView(logo)
            holder.addView(ball)
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (useEdgeLine) 0 else dp(10)
            y = dp(180)
        }

        var startX = 0; var startY = 0; var downX = 0f; var downY = 0f; var moved = false
        holder.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = lp.x; startY = lp.y; downX = ev.rawX; downY = ev.rawY; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downX).roundToInt()
                    val dy = (ev.rawY - downY).roundToInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    if (useEdgeLine && dx > dp(24)) {
                        openMainPanel()
                        return@setOnTouchListener true
                    }
                    lp.x = if (useEdgeLine) 0 else (startX + dx).coerceAtLeast(0)
                    lp.y = (startY + dy).coerceAtLeast(dp(30))
                    try { wm?.updateViewLayout(holder, lp) } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) openMainPanel()
                    true
                }
                else -> false
            }
        }

        wm?.addView(holder, lp)
        triggerView = holder
        triggerParams = lp
    }

    // ---------- 2. Panel Cyber-HUD Principal (Estilo Zayon Video 2) ----------

    private fun openMainPanel() {
        if (panelOpen) return
        panelOpen = true
        triggerView?.visibility = View.GONE
        activeSub = SubPanel.MAIN

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = boxBg("#EB0A1220", "#4FA8D8", 22, 1)
            setPadding(dp(14), dp(10), dp(14), dp(12))
            alpha = hudAlpha
        }

        // Barra superior: Hora centrada + botón cerrar panel
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }
        val brand = TextView(this).apply {
            text = "VORTEX"
            setTextColor(Color.parseColor("#7DD3FC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
        }
        val clk = TextView(this).apply {
            text = "• ${timeFormat.format(Date())} •"
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val hideBtn = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(2), dp(6), dp(2))
            setOnClickListener { closeMainPanel() }
        }
        topBar.addView(brand)
        topBar.addView(clk)
        topBar.addView(hideBtn)

        val toast = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#22C55E"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, 0, 0, dp(4))
        }

        // Contenedor principal (Cockpit horizontal)
        val main = buildCockpitContent()
        val sub = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }

        root.addView(topBar)
        root.addView(toast)
        root.addView(main)
        root.addView(sub)

        val screenW = resources.displayMetrics.widthPixels
        val targetW = (screenW * 0.90f).roundToInt().coerceAtMost(dp(440))
        val lp = WindowManager.LayoutParams(
            targetW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(32)
        }

        wm?.addView(root, lp)
        panelContainer = root
        panelParams = lp
        clockText = clk
        statusToast = toast
        mainContent = main
        subContent = sub
        updateLiveTelemetry()
    }

    private fun closeMainPanel() {
        panelOpen = false
        panelContainer?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        panelContainer = null
        triggerView?.visibility = View.VISIBLE
    }

    private fun showHudFeedback(msg: String) {
        handler.post {
            statusToast?.text = msg
            statusToast?.visibility = View.VISIBLE
            handler.postDelayed({ statusToast?.visibility = View.GONE }, 2000L)
        }
    }

    private fun makeHudTile(icon: String, label: String, active: Boolean = false, onClick: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = boxBg(if (active) "#1C3B57" else "#101B2B", if (active) "#7DD3FC" else "#22344D", 12)
            setPadding(dp(4), dp(7), dp(4), dp(7))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }
            addView(TextView(context).apply {
                text = icon
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                text = label
                setTextColor(if (active) Color.parseColor("#7DD3FC") else Color.parseColor("#E2E8F0"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                maxLines = 1
            })
            setOnClickListener { onClick() }
        }
    }

    private fun buildCockpitContent(): LinearLayout {
        val wrapper = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Fila central: Izquierda (2x2) + Centro (Dial FPS) + Derecha (2x2)
        val midRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        // Columna Izquierda
        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f)
        }
        val leftR1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        leftR1.addView(makeHudTile("🎯", "Sensi X/Y") { openSubPanel(SubPanel.SENSITIVITY) })
        leftR1.addView(makeHudTile("✚", "Crosshair", crosshairEnabled) { openSubPanel(SubPanel.CROSSHAIR) })
        val leftR2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        leftR2.addView(makeHudTile("📐", "Resolución") { openSubPanel(SubPanel.RESOLUTION) })
        leftR2.addView(makeHudTile("⚡", "Limpiar RAM") {
            scope.launch {
                if (shizuku.status.value == ShizukuStatus.READY) {
                    val b = DeviceInfoReader.memory(this@HudOverlayService).availMb
                    shizuku.exec("am kill-all; pm trim-caches 9999G")
                    delay(450)
                    val a = DeviceInfoReader.memory(this@HudOverlayService).availMb
                    showHudFeedback("RAM liberada: +${(a - b).coerceAtLeast(0)} MB")
                }
            }
        })
        leftCol.addView(leftR1)
        leftCol.addView(leftR2)

        // Centro: Dial Circular de FPS + CPU/RAM/Ping/Temp
        val centerCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.95f)
            setPadding(dp(4), 0, dp(4), 0)
        }
        val dial = FpsDialView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(84))
        }
        val stTxt = TextView(this).apply {
            text = "CPU --% · RAM --%\n-- ms · --°C"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
        }
        centerCol.addView(dial)
        centerCol.addView(stTxt)
        fpsDial = dial
        statsText = stTxt

        // Columna Derecha
        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f)
        }
        val rightR1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        rightR1.addView(makeHudTile("🔄", if (maxHzMode) "${maxDeviceHz} Hz" else "60 Hz", maxHzMode) {
            scope.launch {
                if (shizuku.status.value == ShizukuStatus.READY) {
                    maxHzMode = !maxHzMode
                    val t = if (maxHzMode) maxDeviceHz.toFloat() else 60f
                    optimizer.setRefreshRate(t, t)
                    showHudFeedback("Refresco: ${t.roundToInt()} Hz")
                }
            }
        })
        rightR1.addView(makeHudTile("🔕", "No Molestar", dndActive) {
            scope.launch {
                if (shizuku.status.value == ShizukuStatus.READY) {
                    dndActive = !dndActive
                    optimizer.setDoNotDisturb(dndActive)
                    showHudFeedback(if (dndActive) "No Molestar ON" else "No Molestar OFF")
                }
            }
        })
        val rightR2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        rightR2.addView(makeHudTile("👆", "Ver Toques", showTouchesActive) {
            scope.launch {
                if (shizuku.status.value == ShizukuStatus.READY) {
                    showTouchesActive = !showTouchesActive
                    shizuku.exec("settings put system show_touches ${if (showTouchesActive) "1" else "0"}")
                    showHudFeedback(if (showTouchesActive) "Ver Toques ON" else "Ver Toques OFF")
                }
            }
        })
        rightR2.addView(makeHudTile("⚙", "Ajustes") { openSubPanel(SubPanel.SETTINGS) })
        rightCol.addView(rightR1)
        rightCol.addView(rightR2)

        midRow.addView(leftCol)
        midRow.addView(centerCol)
        midRow.addView(rightCol)

        // Fila inferior: Sliders reales de Brillo (☀) y Volumen (🔊) como en el Video 2 de Zayon
        val slidersRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(10), dp(2), dp(2))
        }

        val curBright = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 140)
        val brSeek = SeekBar(this).apply {
            max = 240
            progress = (curBright - 15).coerceIn(0, 240)
            progressTintList = ColorStateList.valueOf(Color.parseColor("#7DD3FC"))
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val valB = (p + 15).coerceIn(15, 255)
                        scope.launch {
                            if (shizuku.status.value == ShizukuStatus.READY) {
                                shizuku.exec("settings put system screen_brightness_mode 0; settings put system screen_brightness $valB")
                            }
                        }
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
        val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 8
        val volSeek = SeekBar(this).apply {
            max = maxVol
            progress = curVol
            progressTintList = ColorStateList.valueOf(Color.parseColor("#7DD3FC"))
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0)
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        slidersRow.addView(TextView(this).apply { text = "☀"; setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f) })
        slidersRow.addView(brSeek)
        slidersRow.addView(TextView(this).apply { text = "  🔊"; setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f) })
        slidersRow.addView(volSeek)

        wrapper.addView(midRow)
        wrapper.addView(slidersRow)
        return wrapper
    }

    // ---------- 3. Sub-paneles interactivos (Sensibilidad, Crosshair, Resolución, Ajustes) ----------

    private fun openSubPanel(panel: SubPanel) {
        activeSub = panel
        val sub = subContent ?: return
        sub.removeAllViews()
        mainContent?.visibility = View.GONE
        sub.visibility = View.VISIBLE

        // Botón volver al menú
        val backRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        val backBtn = TextView(this).apply {
            text = "← VOLVER AL MENÚ"
            setTextColor(Color.parseColor("#7DD3FC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                sub.visibility = View.GONE
                mainContent?.visibility = View.VISIBLE
                activeSub = SubPanel.MAIN
            }
        }
        backRow.addView(backBtn)
        sub.addView(backRow)

        when (panel) {
            SubPanel.SENSITIVITY -> buildSensitivitySubPanel(sub)
            SubPanel.CROSSHAIR -> buildCrosshairSubPanel(sub)
            SubPanel.RESOLUTION -> buildResolutionSubPanel(sub)
            SubPanel.SETTINGS -> buildSettingsSubPanel(sub)
            else -> {}
        }
    }

    private fun buildSensitivitySubPanel(sub: LinearLayout) {
        val lblX = TextView(this).apply {
            text = String.format(Locale.US, "Sensibilidad X (Horizontal): %.2f", hudSensX)
            setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); typeface = Typeface.DEFAULT_BOLD
        }
        val seekX = SeekBar(this).apply {
            max = 150
            progress = ((hudSensX - 0.50f) * 100).roundToInt().coerceIn(0, 150)
            progressTintList = ColorStateList.valueOf(Color.parseColor("#7DD3FC"))
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) {
                    hudSensX = 0.50f + p / 100f
                    lblX.text = String.format(Locale.US, "Sensibilidad X (Horizontal): %.2f", hudSensX)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        val lblY = TextView(this).apply {
            text = String.format(Locale.US, "Sensibilidad Y (Vertical): %.2f", hudSensY)
            setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(6), 0, 0)
        }
        val seekY = SeekBar(this).apply {
            max = 150
            progress = ((hudSensY - 0.50f) * 100).roundToInt().coerceIn(0, 150)
            progressTintList = ColorStateList.valueOf(Color.parseColor("#22C55E"))
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) {
                    hudSensY = 0.50f + p / 100f
                    lblY.text = String.format(Locale.US, "Sensibilidad Y (Vertical): %.2f", hudSensY)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        val saveBtn = TextView(this).apply {
            text = "GUARDAR Y APLICAR"
            setTextColor(Color.parseColor("#05131E"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = boxBg("#7DD3FC", "#A5E3FF", 12)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10)
            }
            setOnClickListener {
                scope.launch {
                    if (shizuku.status.value == ShizukuStatus.READY) {
                        val avg = ((hudSensX * 0.45f + hudSensY * 0.55f) * 100).roundToInt()
                        val ptr = (((avg - 100) / 100f) * 7f).roundToInt().coerceIn(-7, 7)
                        val lp = (400 - ((hudSensY * 100 - 100) * 2f).roundToInt()).coerceIn(160, 500)
                        shizuku.exec("settings put system pointer_speed $ptr; settings put secure long_press_timeout $lp; settings put system touch_sensitivity_mode 1")
                        showHudFeedback("Sensibilidad X:${"%.2f".format(hudSensX)} Y:${"%.2f".format(hudSensY)} aplicada ✓")
                    }
                }
            }
        }
        sub.addView(lblX); sub.addView(seekX); sub.addView(lblY); sub.addView(seekY); sub.addView(saveBtn)
    }

    private fun buildCrosshairSubPanel(sub: LinearLayout) {
        val topRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val statusBtn = TextView(this).apply {
            text = if (crosshairEnabled) "Crosshair: ACTIVADO" else "Crosshair: APAGADO"
            setTextColor(if (crosshairEnabled) Color.parseColor("#05131E") else Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            background = boxBg(if (crosshairEnabled) "#7DD3FC" else "#142234", "#7DD3FC", 10)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setOnClickListener {
                crosshairEnabled = !crosshairEnabled
                syncCrosshairWindow()
                openSubPanel(SubPanel.CROSSHAIR)
            }
        }
        topRow.addView(statusBtn)
        sub.addView(topRow)

        // Estilos
        val stylesRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, dp(6)) }
        listOf("● Punto", "✚ Cruz", "◎ Círculo", "⊕ Táctica").forEachIndexed { idx, name ->
            stylesRow.addView(TextView(this).apply {
                text = name
                setTextColor(if (crosshairStyle == idx) Color.parseColor("#05131E") else Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.DEFAULT_BOLD
                background = boxBg(if (crosshairStyle == idx) "#7DD3FC" else "#101B2B", "#2B4666", 10)
                setPadding(dp(8), dp(6), dp(8), dp(6))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(2), 0, dp(2), 0) }
                gravity = Gravity.CENTER
                setOnClickListener {
                    crosshairStyle = idx
                    crosshairView?.updateConfig(crosshairStyle, crosshairColors[crosshairColorIdx], crosshairSize, crosshairThickness)
                    openSubPanel(SubPanel.CROSSHAIR)
                }
            })
        }
        sub.addView(stylesRow)

        // 6 Círculos de color reales (igual al Video 2 de Zayon!)
        val colorRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(8)) }
        crosshairColors.forEachIndexed { idx, col ->
            val circle = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(col)
                    if (crosshairColorIdx == idx) setStroke(dp(3), Color.WHITE)
                }
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply { setMargins(dp(6), 0, dp(6), 0) }
                setOnClickListener {
                    crosshairColorIdx = idx
                    crosshairView?.updateConfig(crosshairStyle, col, crosshairSize, crosshairThickness)
                    openSubPanel(SubPanel.CROSSHAIR)
                }
            }
            colorRow.addView(circle)
        }
        sub.addView(colorRow)

        // Sliders de Tamaño y Grosor
        val szSeek = SeekBar(this).apply {
            max = 90; progress = (crosshairSize - 10).coerceIn(0, 90)
            progressTintList = ColorStateList.valueOf(Color.parseColor("#7DD3FC"))
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) {
                    crosshairSize = p + 10
                    crosshairView?.updateConfig(crosshairStyle, crosshairColors[crosshairColorIdx], crosshairSize, crosshairThickness)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        sub.addView(TextView(this).apply { text = "Tamaño de mira"; setTextColor(Color.parseColor("#94A3B8")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f) })
        sub.addView(szSeek)
    }

    private fun buildResolutionSubPanel(sub: LinearLayout) {
        sub.addView(TextView(this).apply {
            text = "Escala de resolución del juego (reinicia el juego tras cambiar):"
            setTextColor(Color.parseColor("#94A3B8")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); setPadding(0, 0, 0, dp(8))
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(0.45f to "45%\nMinecraft", 0.65f to "65%\nUltra FPS", 0.80f to "80%\nFluido", 1.0f to "100%\nNativa").forEach { (sc, lbl) ->
            row.addView(TextView(this).apply {
                text = lbl; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); typeface = Typeface.DEFAULT_BOLD
                background = boxBg("#101B2B", "#3E7CA6", 12); setPadding(dp(6), dp(10), dp(6), dp(10))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), 0) }
                setOnClickListener {
                    scope.launch {
                        val fg = optimizer.getForegroundPackage()
                        val pkgs = getSharedPreferences("settings", 0).getStringSet("selected_games", emptySet()).orEmpty().toMutableSet()
                        if (fg != null && fg != packageName) pkgs += fg
                        if (pkgs.isNotEmpty()) {
                            optimizer.applyGameGraphicsIntervention(pkgs.toList(), sc, 0)
                            showHudFeedback("Resolución ${(sc * 100).roundToInt()}% aplicada ✓")
                        }
                    }
                }
            })
        }
        sub.addView(row)
    }

    private fun buildSettingsSubPanel(sub: LinearLayout) {
        val styleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(8)) }
        styleRow.addView(makeHudTile("▏", "Línea lateral", useEdgeLine) {
            useEdgeLine = true; attachTriggerWindow(); triggerView?.visibility = View.GONE; openSubPanel(SubPanel.SETTINGS)
        })
        styleRow.addView(makeHudTile("⚪", "Bola logo", !useEdgeLine) {
            useEdgeLine = false; attachTriggerWindow(); triggerView?.visibility = View.GONE; openSubPanel(SubPanel.SETTINGS)
        })
        styleRow.addView(makeHudTile("⏻", "Apagar HUD", false) { stopSelf() })
        sub.addView(styleRow)
    }

    private fun syncCrosshairWindow() {
        if (crosshairEnabled) {
            if (crosshairView == null) {
                val view = CrosshairCanvasView(this).apply {
                    updateConfig(crosshairStyle, crosshairColors[crosshairColorIdx], crosshairSize, crosshairThickness)
                }
                val lp = WindowManager.LayoutParams(
                    dp(84), dp(84),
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

    private fun updateLiveTelemetry() {
        if (!panelOpen) return
        val mem = DeviceInfoReader.memory(this)
        val cpu = DeviceInfoReader.cpu()
        val bi = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tempC = (bi?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val hot = tempC >= 42.0f
        val pingStr = if (currentPingMs > 0) "${currentPingMs} ms" else "-- ms"

        clockText?.text = "• ${timeFormat.format(Date())} •"
        fpsDial?.update(currentFps, maxDeviceHz, hot)
        statsText?.text = String.format(
            Locale.US,
            "CPU %d%% · RAM %d%%\n%s · %.1f°C%s",
            cpu.usagePercent, mem.usedPercent, pingStr, tempC, if (hot) " 🔥" else ""
        )
        statsText?.setTextColor(Color.parseColor(if (hot) "#FF6B6B" else "#94A3B8"))
    }

    override fun onDestroy() {
        running = false
        _isRunning.value = false
        scope.cancel()
        shizuku.release()
        handler.removeCallbacksAndMessages(null)
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        triggerView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        panelContainer?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        crosshairView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        super.onDestroy()
    }

    /** Dial circular de FPS en tiempo real dibujado en Canvas (igual al centro del Video 2 de Zayon). */
    private class FpsDialView(ctx: Context) : View(ctx) {
        private var fps = 60
        private var maxHz = 60
        private var hot = false
        private val bgArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = Color.parseColor("#1E3148"); strokeCap = Paint.Cap.ROUND
        }
        private val fgArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = Color.parseColor("#7DD3FC"); strokeCap = Paint.Cap.ROUND
        }
        private val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
        }
        private val lblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#7DD3FC"); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
        }
        private val rect = RectF()

        fun update(cur: Int, max: Int, isHot: Boolean) {
            fps = cur; maxHz = max.coerceAtLeast(60); hot = isHot; invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val d = resources.displayMetrics.density
            val stroke = 5.5f * d
            bgArc.strokeWidth = stroke
            fgArc.strokeWidth = stroke
            fgArc.color = Color.parseColor(if (hot) "#EF4444" else "#7DD3FC")
            rect.set(stroke, stroke, width - stroke, height - stroke)
            canvas.drawArc(rect, 135f, 270f, false, bgArc)
            val sweep = 270f * (fps.toFloat() / maxHz).coerceIn(0.05f, 1f)
            canvas.drawArc(rect, 135f, sweep, false, fgArc)

            numPaint.textSize = 22f * d
            lblPaint.textSize = 9.5f * d
            canvas.drawText("$fps", width / 2f, height / 2f + 5f * d, numPaint)
            canvas.drawText("FPS", width / 2f, height / 2f + 19f * d, lblPaint)
        }
    }

    private class CrosshairCanvasView(ctx: Context) : View(ctx) {
        private var style = 1
        private var color = Color.WHITE
        private var sizeVal = 50
        private var thickVal = 50
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

        fun updateConfig(st: Int, col: Int, sz: Int, th: Int) {
            style = st; color = col; sizeVal = sz; thickVal = th; invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f; val cy = height / 2f
            val d = resources.displayMetrics.density
            val scale = 0.55f + (sizeVal / 100f) * 1.15f
            paint.color = color
            paint.strokeWidth = (1.4f + (thickVal / 100f) * 2.2f) * d
            when (style) {
                0 -> { paint.style = Paint.Style.FILL; canvas.drawCircle(cx, cy, 3.5f * d * scale, paint) }
                1 -> {
                    paint.style = Paint.Style.STROKE
                    val arm = 11f * d * scale; val gap = 3.5f * d * scale
                    canvas.drawLine(cx - arm, cy, cx - gap, cy, paint)
                    canvas.drawLine(cx + gap, cy, cx + arm, cy, paint)
                    canvas.drawLine(cx, cy - arm, cx, cy - gap, paint)
                    canvas.drawLine(cx, cy + gap, cx, cy + arm, paint)
                }
                2 -> {
                    paint.style = Paint.Style.STROKE; canvas.drawCircle(cx, cy, 10f * d * scale, paint)
                    paint.style = Paint.Style.FILL; canvas.drawCircle(cx, cy, 2.2f * d * scale, paint)
                }
                else -> {
                    paint.style = Paint.Style.STROKE
                    val arm = 13f * d * scale; val gap = 4.5f * d * scale
                    canvas.drawCircle(cx, cy, 7.5f * d * scale, paint)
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
