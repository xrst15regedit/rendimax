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
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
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
import com.rendimax.app.MainActivity
import com.rendimax.app.R
import com.rendimax.app.core.DeviceInfoReader
import com.rendimax.app.core.Optimizer
import com.rendimax.app.core.RestoreStore
import com.rendimax.app.shizuku.ShizukuManager
import com.rendimax.app.shizuku.ShizukuStatus
import com.rendimax.app.ui.SoundFx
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
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Menú Flotante Cyber-HUD Poligonal (diseño exacto a las capturas de Zayon):
 * - Chasis futurista con bordes biselados de 45°, brillo cian hielo y botón hexagonal rojo ✕.
 * - 12 botones hexagonales (6 izq + 6 der): RAM, Ajustes, Sensibilidad, Resolución, Crosshair,
 *   Monitor | Abrir app, Apagar, No Molestar, Refresco Hz (iluminado), Ver Toques, Captura.
 * - Centro: Dial circular de FPS con rayitas radiales + micro-barras de RAM % y CPU %.
 * - Abajo: Sliders arrastrables reales de Brillo y Volumen con lectura numérica.
 * - Sub-panel Sensibilidad de 3 columnas con botones hexagonales −/+ y sliders X/Y (0.50..2.00).
 */
class HudOverlayService : Service() {

    private enum class SubPanel { MAIN, SENSITIVITY, CROSSHAIR, RESOLUTION, SETTINGS }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var shizuku: ShizukuManager
    private lateinit var optimizer: Optimizer
    private var audioManager: AudioManager? = null

    private var wm: WindowManager? = null
    private var triggerView: View? = null
    private var panelContainer: FrameLayout? = null
    private var miniMonitorView: TextView? = null

    private var headerTitleText: TextView? = null
    private var fpsDial: FpsDialView? = null
    private var ramBarView: SegmentedMiniBar? = null
    private var cpuBarView: SegmentedMiniBar? = null
    private var statusToast: TextView? = null

    private var mainContent: LinearLayout? = null
    private var subContent: LinearLayout? = null
    private var activeSub = SubPanel.MAIN

    // Configuración HUD
    private var useEdgeLine = true
    private var monitorEnabled = true

    // Estado Crosshair
    private var crosshairView: CrosshairCanvasView? = null
    private var crosshairEnabled = false
    private var crosshairStyle = 1
    private var crosshairColorIdx = 0
    private var crosshairSize = 50
    private var crosshairThickness = 50
    private var crosshairOpacity = 100

    private val crosshairColors = listOf(
        Color.parseColor("#FFFFFF"),
        Color.parseColor("#22C55E"),
        Color.parseColor("#38BDF8"),
        Color.parseColor("#EF4444"),
        Color.parseColor("#FACC15"),
        Color.parseColor("#EC4899")
    )

    // Estado Sensibilidad (0.50 .. 5.00) + Anti-Jitter + Curva táctil
    private var sensEnabled = false
    private var touchAccel = false
    private var antiJitter = true
    private var curveMode = 0 // 0 = Lineal, 1 = Progresiva (alzar mira)
    private var sensAreaIdx = 1 // 0=Izq, 1=Todo, 2=Der, 3=Enfoque
    private var hudSensX = 1.00f
    private var hudSensY = 1.00f

    // Zona de enfoque en coordenadas relativas (%) + píxeles actuales
    private var focusCxFrac = 0.82f
    private var focusCyFrac = 0.50f
    private var focusCx = 0
    private var focusCy = 0
    private var focusR = 140
    private var screenW = 0
    private var screenH = 0
    private var ringView: FocusZoneRingView? = null
    private var ringLp: WindowManager.LayoutParams? = null
    private var editBar: View? = null
    private var focusEditing = false
    private var gameInFg = false
    private var fgTick = 0

    // Telemetría de partida (Resumen Post-Partida)
    private var sessionGamePkg: String? = null
    private var sessionStartMs: Long = 0L
    private var sessionPeakTempC: Float = 0f
    private val sessionFpsSamples = mutableListOf<Int>()

    // Toggles y estado en vivo
    private var dndActive = false
    private var showTouchesActive = false
    private var rotationLocked = false
    private var coolModeActive = false
    private var maxHzMode = true
    private var antiLagActive = false
    private var liveResScale = 1.0f
    private var gameOverlayScale = 0.65f
    private var nativeW = 1080
    private var nativeH = 2400
    private var nativeDpi = 420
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
        shizuku = ShizukuManager.getInstance(applicationContext)
        optimizer = Optimizer(applicationContext, shizuku, RestoreStore(applicationContext))
        audioManager = getSystemService(AudioManager::class.java)
        wm = getSystemService(WindowManager::class.java)
        SoundFx.init(this)
        loadSensPrefs()
        computeScreen()
        maxDeviceHz = DeviceInfoReader.maxRefreshRate(this).roundToInt().coerceAtLeast(60)
        scope.launch {
            val dev = DeviceInfoReader.read(this@HudOverlayService)
            nativeW = dev.nativeWidth
            nativeH = dev.nativeHeight
            nativeDpi = dev.nativeDensityDpi
        }

        startInForeground()
        attachTriggerWindow()
        syncMiniMonitor()
        syncCrosshairWindow()
        syncFocusRing()
        pushTouchConfig()
        refreshGameForeground()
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
            .setContentTitle("VORTEX Cyber-HUD activo")
            .setContentText("Toca o desliza la línea celeste en el borde izquierdo para abrir el menú")
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setOngoing(true)
            .build()
        startForeground(1001, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    private fun boxBg(fillHex: String, strokeHex: String, radiusDp: Int = 10): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.parseColor(fillHex))
            setStroke(dp(1), Color.parseColor(strokeHex))
        }

    // ---------- 1. Mini-Monitor superior izquierdo (FPS · Ping · °C) ----------

    private fun syncMiniMonitor() {
        if (monitorEnabled) {
            if (miniMonitorView == null) {
                val tv = TextView(this).apply {
                    text = "⚡ 60 FPS"
                    setTextColor(Color.parseColor("#E0F2FE"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    typeface = Typeface.MONOSPACE
                    setTypeface(typeface, Typeface.BOLD)
                    background = boxBg("#CC081322", "#38BDF8", 12)
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                }
                val lp = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = dp(18)
                    y = dp(10)
                }
                wm?.addView(tv, lp)
                miniMonitorView = tv
            }
        } else {
            miniMonitorView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
            miniMonitorView = null
        }
    }

    // ---------- 2. Disparador lateral celeste o Bola con logo ----------

    @SuppressLint("ClickableViewAccessibility")
    private fun attachTriggerWindow() {
        triggerView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }

        val holder = FrameLayout(this)
        if (useEdgeLine) {
            val line = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadii = floatArrayOf(0f, 0f, dp(6).toFloat(), dp(6).toFloat(), dp(6).toFloat(), dp(6).toFloat(), 0f, 0f)
                    setColor(Color.parseColor("#7DD3FC"))
                }
                layoutParams = FrameLayout.LayoutParams(dp(5), dp(68), Gravity.CENTER_VERTICAL or Gravity.START)
            }
            holder.setPadding(0, dp(8), dp(16), dp(8))
            holder.addView(line)
        } else {
            val ball = FrameLayout(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#E6081424"))
                    setStroke(dp(2), Color.parseColor("#7DD3FC"))
                }
                layoutParams = FrameLayout.LayoutParams(dp(44), dp(44))
            }
            val logo = ImageView(this).apply {
                setImageResource(R.drawable.vortex_logo_hd)
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: android.graphics.Outline) {
                        outline.setOval(0, 0, view.width, view.height)
                    }
                }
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
            y = dp(160)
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
                    if (useEdgeLine && dx > dp(22)) {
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
    }

    // ---------- 3. Panel Cyber-HUD Poligonal (exacto a las capturas) ----------

    private fun openMainPanel() {
        if (panelOpen) return
        panelOpen = true
        pauseTouch(true)
        syncFocusRing()
        triggerView?.visibility = View.GONE
        activeSub = SubPanel.MAIN

        val outerFrame = FrameLayout(this)

        val chassis = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = CyberChassisDrawable(resources.displayMetrics.density)
            setPadding(dp(18), dp(12), dp(18), dp(14))
        }

        // Cabecera centrada festiva: ❄ 01:51 AM ✦
        val hdr = TextView(this).apply {
            text = "❄  ${timeFormat.format(Date())}  ✦"
            setTextColor(Color.parseColor("#FEF3C7"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(6))
        }
        val toast = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#22C55E"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, 0, 0, dp(4))
        }

        val main = buildCockpitContent()
        val sub = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }

        chassis.addView(hdr)
        chassis.addView(toast)
        chassis.addView(main)
        chassis.addView(sub)

        val chassisLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8); rightMargin = dp(6) }
        outerFrame.addView(chassis, chassisLp)

        // Botón hexagonal rojo ✕ en esquina superior derecha (exacto a las capturas!)
        val closeHex = HexIconView(this, "✕", false, isDanger = true).apply {
            setOnClickListener { closeMainPanel() }
        }
        val closeLp = FrameLayout.LayoutParams(dp(34), dp(34), Gravity.TOP or Gravity.END)
        outerFrame.addView(closeHex, closeLp)

        val screenW = resources.displayMetrics.widthPixels
        val targetW = (screenW * 0.94f).roundToInt().coerceAtMost(dp(640))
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
            y = dp(18)
        }

        wm?.addView(outerFrame, lp)
        outerFrame.alpha = 0f
        outerFrame.scaleX = 0.88f
        outerFrame.scaleY = 0.88f
        outerFrame.translationY = -dp(14).toFloat()
        outerFrame.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(210L)
            .setInterpolator(android.view.animation.DecelerateInterpolator(1.6f))
            .start()
        panelContainer = outerFrame
        headerTitleText = hdr
        statusToast = toast
        mainContent = main
        subContent = sub
        updateLiveTelemetry()
    }

    private fun closeMainPanel() {
        panelOpen = false
        if (!focusEditing) pauseTouch(!gameInFg)
        syncFocusRing()
        panelContainer?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        panelContainer = null
        triggerView?.visibility = View.VISIBLE
    }

    private suspend fun ensureShizukuReady(): Boolean {
        shizuku.refresh()
        if (shizuku.status.value == ShizukuStatus.READY) return true
        val probe = shizuku.exec("echo ok")
        if (probe.ok) return true
        showHudFeedback("⚠ Shizuku no conectado · ábrelo y activa permiso", isError = true)
        return false
    }

    private fun showHudFeedback(msg: String, isError: Boolean = false) {
        handler.post {
            statusToast?.setTextColor(Color.parseColor(if (isError) "#F59E0B" else "#34D399"))
            statusToast?.text = msg
            statusToast?.visibility = View.VISIBLE
            handler.removeCallbacks(hideToastRunnable)
            handler.postDelayed(hideToastRunnable, 2600L)
        }
    }

    private val hideToastRunnable = Runnable {
        statusToast?.visibility = View.GONE
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun makeHexButton(
        symbol: String,
        label: String,
        active: Boolean = false,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(2), dp(3), dp(2), dp(3))
            }
            val hex = HexIconView(context, symbol, active).apply {
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            }
            val txt = TextView(context).apply {
                text = label
                setTextColor(if (active) Color.parseColor("#7DD3FC") else Color.parseColor("#E6F1FA"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(0, dp(2), 0, 0)
            }
            addView(hex)
            addView(txt)
            setOnTouchListener { v, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.90f).scaleY(0.90f).setDuration(80).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
                }
                false
            }
            setOnClickListener {
                SoundFx.playClick()
                onClick()
            }
        }
    }

    private fun buildCockpitContent(): LinearLayout {
        val wrapper = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Fila principal: Izquierda (3x2 hexágonos) + Centro (Dial FPS + RAM/CPU bars) + Derecha (3x2 hexágonos)
        val midRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        // Izquierda (3x2)
        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.35f)
        }
        val leftR1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        leftR1.addView(makeHexButton("⚡", "RAM") {
            showHudFeedback("Liberando RAM y ZRAM a fondo…")
            scope.launch {
                if (!ensureShizukuReady()) return@launch
                val fg = optimizer.getForegroundPackage()
                val (killed, freed) = optimizer.deepCleanRam(
                    excludePkgs = setOfNotNull(fg),
                    isRoot = shizuku.uid == 0
                )
                val freedTxt = if (freed >= 1024L) {
                    String.format(Locale.US, "+%.2f GB (%d MB)", freed / 1024f, freed)
                } else {
                    "+$freed MB"
                }
                handler.post { updateLiveTelemetry() }
                showHudFeedback("✓ RAM limpia: $killed apps · $freedTxt libres")
            }
        })
        leftR1.addView(makeHexButton("⚙", "Ajustes") { openSubPanel(SubPanel.SETTINGS) })
        leftR1.addView(makeHexButton("🎯", "Sensibilidad", sensEnabled) { openSubPanel(SubPanel.SENSITIVITY) })

        val leftR2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        leftR2.addView(makeHexButton("📐", "Resolución", liveResScale < 0.99f) { openSubPanel(SubPanel.RESOLUTION) })
        leftR2.addView(makeHexButton("✚", "Crosshair", crosshairEnabled) { openSubPanel(SubPanel.CROSSHAIR) })
        leftR2.addView(makeHexButton("📈", "Monitor", monitorEnabled) {
            monitorEnabled = !monitorEnabled
            saveSensPrefs()
            syncMiniMonitor()
            refreshMainCockpit()
        })
        leftCol.addView(leftR1)
        leftCol.addView(leftR2)

        // Centro: Dial circular FPS con rayitas + micro-barritas RAM y CPU
        val centerCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.05f)
            setPadding(dp(4), 0, dp(4), 0)
        }
        val dial = FpsDialView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(86), dp(86))
        }
        val barsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        }
        val ramBar = SegmentedMiniBar(this, "RAM", Color.parseColor("#34D399")).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(24), 1f).apply { rightMargin = dp(4) }
        }
        val cpuBar = SegmentedMiniBar(this, "CPU", Color.parseColor("#38BDF8")).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(24), 1f).apply { leftMargin = dp(4) }
        }
        barsRow.addView(ramBar)
        barsRow.addView(cpuBar)

        centerCol.addView(dial)
        centerCol.addView(barsRow)
        fpsDial = dial
        ramBarView = ramBar
        cpuBarView = cpuBar

        // Derecha (3x2)
        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.35f)
        }
        val rightR1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        rightR1.addView(makeHexButton("↗", "Abrir app") {
            closeMainPanel()
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        rightR1.addView(makeHexButton("⏻", "Apagar") { stopSelf() })
        rightR1.addView(makeHexButton("🔕", "No Molestar", dndActive) {
            scope.launch {
                if (!ensureShizukuReady()) return@launch
                dndActive = !dndActive
                optimizer.setDoNotDisturb(dndActive)
                showHudFeedback(if (dndActive) "No Molestar activado ✓" else "No Molestar desactivado")
                handler.post { refreshMainCockpit() }
            }
        })

        val rightR2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val curHz = if (maxHzMode) maxDeviceHz else 60
        rightR2.addView(makeHexButton("$curHz", "Refresco", maxHzMode) {
            scope.launch {
                if (!ensureShizukuReady()) return@launch
                maxHzMode = !maxHzMode
                val t = if (maxHzMode) maxDeviceHz.toFloat() else 60f
                optimizer.setRefreshRate(t, t)
                showHudFeedback("Pantalla fijada a ${t.toInt()} Hz ✓")
                handler.post { refreshMainCockpit() }
            }
        })
        rightR2.addView(makeHexButton("🔥", "Anti-Lag", antiLagActive) {
            showHudFeedback("Ejecutando Anti-Lag (RAM + Red + GPU)…")
            scope.launch {
                if (!ensureShizukuReady()) return@launch
                val fg = optimizer.getForegroundPackage()
                optimizer.setDisableWindowBlurs(true)
                optimizer.setAggressiveRamPolicy(true)
                optimizer.setWifiLowLatency(true)
                val (killed, freed) = optimizer.deepCleanRam(excludePkgs = setOfNotNull(fg))
                antiLagActive = true
                handler.post {
                    updateLiveTelemetry()
                    refreshMainCockpit()
                }
                showHudFeedback("🔥 Anti-Lag OK · $killed apps · +$freed MB · Ping bajo")
            }
        })
        rightR2.addView(makeHexButton("📷", "Captura") {
            closeMainPanel()
            scope.launch {
                delay(300)
                if (ensureShizukuReady()) {
                    val ts = System.currentTimeMillis()
                    shizuku.exec("mkdir -p /sdcard/Pictures/VORTEX && screencap -p /sdcard/Pictures/VORTEX/shot_$ts.png")
                }
            }
        })
        rightCol.addView(rightR1)
        rightCol.addView(rightR2)

        midRow.addView(leftCol)
        midRow.addView(centerCol)
        midRow.addView(rightCol)

        // Fila inferior: Sliders Brillo y Volumen con lectura numérica (exacto a la Captura 2!)
        val slidersRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(10), dp(4), dp(0))
        }

        val curBright = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 140)
        val brValTxt = TextView(this).apply {
            text = "${(curBright * 100 / 255)}"
            setTextColor(Color.parseColor("#CBD5E1")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); typeface = Typeface.MONOSPACE
            setPadding(dp(4), 0, dp(10), 0)
        }
        val brSeek = SeekBar(this).apply {
            max = 240; progress = (curBright - 15).coerceIn(0, 240)
            progressTintList = ColorStateList.valueOf(Color.parseColor("#7DD3FC"))
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = (p + 15).coerceIn(15, 255)
                    brValTxt.text = "${v * 100 / 255}"
                    if (fromUser) {
                        scope.launch {
                            shizuku.exec("settings put system screen_brightness_mode 0; settings put system screen_brightness $v")
                        }
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
        val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 8
        val volValTxt = TextView(this).apply {
            text = "${curVol * 100 / maxVol.coerceAtLeast(1)}"
            setTextColor(Color.parseColor("#CBD5E1")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); typeface = Typeface.MONOSPACE
            setPadding(dp(10), 0, dp(4), 0)
        }
        val volSeek = SeekBar(this).apply {
            max = maxVol; progress = curVol
            progressTintList = ColorStateList.valueOf(Color.parseColor("#7DD3FC"))
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    volValTxt.text = "${p * 100 / maxVol.coerceAtLeast(1)}"
                    if (fromUser) audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        slidersRow.addView(TextView(this).apply { text = "☀"; setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setTextColor(Color.WHITE) })
        slidersRow.addView(brSeek)
        slidersRow.addView(brValTxt)
        slidersRow.addView(volValTxt)
        slidersRow.addView(volSeek)
        slidersRow.addView(TextView(this).apply { text = "🔊"; setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setTextColor(Color.WHITE) })

        wrapper.addView(midRow)
        wrapper.addView(slidersRow)
        return wrapper
    }

    private fun refreshMainCockpit() {
        val parent = mainContent?.parent as? LinearLayout ?: return
        val idx = parent.indexOfChild(mainContent)
        if (idx >= 0) {
            parent.removeViewAt(idx)
            val rebuilt = buildCockpitContent()
            if (activeSub != SubPanel.MAIN) rebuilt.visibility = View.GONE
            parent.addView(rebuilt, idx)
            mainContent = rebuilt
            updateLiveTelemetry()
        }
    }

    // ---------- 4. Sub-paneles (Sensibilidad 3 columnas exacto a Captura 1, Crosshair, Resolución, Ajustes) ----------

    private fun openSubPanel(panel: SubPanel) {
        activeSub = panel
        val sub = subContent ?: return
        sub.removeAllViews()
        mainContent?.visibility = View.GONE
        sub.visibility = View.VISIBLE

        headerTitleText?.text = when (panel) {
            SubPanel.SENSITIVITY -> "❄  SENSIBILIDAD  ✦"
            SubPanel.CROSSHAIR -> "❄  CROSSHAIR  ✦"
            SubPanel.RESOLUTION -> "❄  RESOLUCIÓN  ✦"
            SubPanel.SETTINGS -> "❄  AJUSTES HUD  ✦"
            else -> "❄  ${timeFormat.format(Date())}  ✦"
        }

        val backBtn = TextView(this).apply {
            text = "<  VOLVER AL MENÚ"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(8))
            setOnClickListener {
                sub.visibility = View.GONE
                mainContent?.visibility = View.VISIBLE
                activeSub = SubPanel.MAIN
                headerTitleText?.text = "❄  ${timeFormat.format(Date())}  ✦"
                refreshMainCockpit()
            }
        }
        sub.addView(backBtn)

        when (panel) {
            SubPanel.SENSITIVITY -> buildSensitivitySubPanel(sub)
            SubPanel.CROSSHAIR -> buildCrosshairSubPanel(sub)
            SubPanel.RESOLUTION -> buildResolutionSubPanel(sub)
            SubPanel.SETTINGS -> buildSettingsSubPanel(sub)
            else -> {}
        }
    }

    private fun buildSensitivitySubPanel(sub: LinearLayout) {
        val cols = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) }
        }

        fun makeToggleCard(title: String, desc: String, state: Boolean, onTap: () -> Unit): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = boxBg(if (state) "#132D46" else "#0D1A2B", if (state) "#7DD3FC" else "#23364F", 10)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                }
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    addView(TextView(context).apply { text = title; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f); typeface = Typeface.DEFAULT_BOLD })
                    addView(TextView(context).apply { text = desc; setTextColor(Color.parseColor("#8EA4BC")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f) })
                })
                addView(TextView(context).apply {
                    text = if (state) "ON" else "OFF"
                    setTextColor(if (state) Color.parseColor("#05131E") else Color.parseColor("#94A3B8"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f); typeface = Typeface.DEFAULT_BOLD
                    background = boxBg(if (state) "#7DD3FC" else "#152336", "#7DD3FC", 6)
                    setPadding(dp(7), dp(3), dp(7), dp(3))
                })
                setOnClickListener { SoundFx.playToggle(!state); onTap() }
            }
        }

        left.addView(makeToggleCard("Activar sensibilidad", "Aplicar a toques en juego", sensEnabled) {
            sensEnabled = !sensEnabled; openSubPanel(SubPanel.SENSITIVITY)
        })
        left.addView(makeToggleCard("Aceleración táctil", "Más rápido = más lejos", touchAccel) {
            touchAccel = !touchAccel; openSubPanel(SubPanel.SENSITIVITY)
        })
        left.addView(makeToggleCard("Filtro Anti-Jitter", "Quita temblor al apuntar (alta sens.)", antiJitter) {
            antiJitter = !antiJitter; openSubPanel(SubPanel.SENSITIVITY)
        })
        left.addView(makeToggleCard("Curva Progresiva", if (curveMode == 1) "Progresiva (alzar mira rápido)" else "Lineal (1:1 constante)", curveMode == 1) {
            curveMode = if (curveMode == 1) 0 else 1; openSubPanel(SubPanel.SENSITIVITY)
        })

        // Selector de área: Izq. | Todo | Der. | Enfoque
        val areaRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(2), 0, dp(4)) }
        listOf("Izq.", "Todo", "Der.", "Enfoque").forEachIndexed { idx, name ->
            val sel = sensAreaIdx == idx
            areaRow.addView(TextView(this).apply {
                text = name; gravity = Gravity.CENTER
                setTextColor(if (sel) Color.parseColor("#05131E") else Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); typeface = Typeface.DEFAULT_BOLD
                background = boxBg(if (sel) "#7DD3FC" else "#0D1A2B", if (sel) "#E0F2FE" else "#23364F", 8)
                setPadding(dp(4), dp(6), dp(4), dp(6))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(2), 0, dp(2), 0) }
                setOnClickListener {
                    SoundFx.playClick()
                    sensAreaIdx = idx
                    openSubPanel(SubPanel.SENSITIVITY)
                }
            })
        }
        left.addView(areaRow)
        left.addView(TextView(this).apply {
            text = "ÁREA ${listOf("IZQ.", "TODO", "DER.", "ENFOQUE")[sensAreaIdx]} · Y ${"%.2f".format(Locale.US, hudSensY)} · X ${"%.2f".format(Locale.US, hudSensX)}"
            setTextColor(Color.parseColor("#7DD3FC")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f); typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(6))
        })

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(2), 0, 0) }
        btnRow.addView(TextView(this).apply {
            text = "CANCELAR"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); typeface = Typeface.DEFAULT_BOLD
            background = boxBg("#0C1624", "#64748B", 8); setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(4) }
            setOnClickListener {
                SoundFx.playClick()
                loadSensPrefs()
                sub.visibility = View.GONE; mainContent?.visibility = View.VISIBLE; activeSub = SubPanel.MAIN
            }
        })
        btnRow.addView(TextView(this).apply {
            text = "GUARDAR"; gravity = Gravity.CENTER; setTextColor(Color.parseColor("#05131E")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); typeface = Typeface.DEFAULT_BOLD
            background = boxBg("#7DD3FC", "#A5E3FF", 8); setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(4) }
            setOnClickListener {
                SoundFx.playBoost()
                saveSensPrefs()
                computeScreen()
                scope.launch {
                    if (!ensureShizukuReady()) return@launch
                    pushTouchConfig()
        refreshGameForeground()
                    handler.post { syncFocusRing() }
                    showHudFeedback(
                        if (sensEnabled) "Sensibilidad Y:${"%.2f".format(Locale.US, hudSensY)} X:${"%.2f".format(Locale.US, hudSensX)} activa en juego ✓"
                        else "Sensibilidad desactivada"
                    )
                }
            }
        })
        left.addView(btnRow)

        val right = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f).apply { leftMargin = dp(8) }
        }

        fun makeAxisRow(tag: String, label: String, getVal: () -> Float, setVal: (Float) -> Unit): LinearLayout {
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(8)) }
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val valTxt = TextView(this).apply {
                text = String.format(Locale.US, "%.2f", getVal())
                setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); typeface = Typeface.MONOSPACE; setTypeface(typeface, Typeface.BOLD)
            }
            top.addView(TextView(this).apply {
                text = " $tag "; setTextColor(Color.parseColor("#05131E")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f); typeface = Typeface.DEFAULT_BOLD
                background = boxBg("#7DD3FC", "#7DD3FC", 4)
            })
            top.addView(TextView(this).apply {
                text = "  $label"; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            top.addView(valTxt)

            val ctrl = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, 0) }
            lateinit var seek: SeekBar
            val minus = HexIconView(this, "−", false).apply {
                layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
                setOnClickListener {
                    SoundFx.playClick()
                    val nv = (getVal() - 0.05f).coerceIn(0.50f, 5.00f)
                    setVal(nv); valTxt.text = String.format(Locale.US, "%.2f", nv)
                    seek.progress = ((nv - 0.50f) * 100).roundToInt()
                }
            }
            seek = SeekBar(this).apply {
                max = 450; progress = ((getVal() - 0.50f) * 100).roundToInt().coerceIn(0, 450)
                progressTintList = ColorStateList.valueOf(Color.parseColor("#7DD3FC"))
                thumbTintList = ColorStateList.valueOf(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) {
                        if (u) {
                            val nv = 0.50f + p / 100f
                            setVal(nv); valTxt.text = String.format(Locale.US, "%.2f", nv)
                        }
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            }
            val plus = HexIconView(this, "+", false).apply {
                layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
                setOnClickListener {
                    SoundFx.playClick()
                    val nv = (getVal() + 0.05f).coerceIn(0.50f, 5.00f)
                    setVal(nv); valTxt.text = String.format(Locale.US, "%.2f", nv)
                    seek.progress = ((nv - 0.50f) * 100).roundToInt()
                }
            }
            ctrl.addView(minus); ctrl.addView(seek); ctrl.addView(plus)
            box.addView(top); box.addView(ctrl)
            return box
        }

        right.addView(makeAxisRow("Y", "Sensibilidad Y", { hudSensY }, { hudSensY = it }))
        right.addView(makeAxisRow("X", "Sensibilidad X", { hudSensX }, { hudSensX = it }))
        right.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = boxBg("#0D1A2B", "#3E7CA6", 10)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            addView(TextView(context).apply { text = "◎  Zona de enfoque  ›"; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f); typeface = Typeface.DEFAULT_BOLD })
            addView(TextView(context).apply { text = "Ajusta posición y tamaño del círculo"; setTextColor(Color.parseColor("#8EA4BC")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f) })
            setOnClickListener {
                SoundFx.playClick()
                sensAreaIdx = 3
                startFocusEdit()
            }
        })

        cols.addView(left); cols.addView(right)
        sub.addView(cols)
    }
    private fun buildCrosshairSubPanel(sub: LinearLayout) {
        val statusBtn = TextView(this).apply {
            text = if (crosshairEnabled) "Activar Crosshair: ON" else "Activar Crosshair: OFF"
            setTextColor(if (crosshairEnabled) Color.parseColor("#05131E") else Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); typeface = Typeface.DEFAULT_BOLD
            background = boxBg(if (crosshairEnabled) "#7DD3FC" else "#142234", "#7DD3FC", 10)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setOnClickListener { crosshairEnabled = !crosshairEnabled; saveSensPrefs(); syncCrosshairWindow(); openSubPanel(SubPanel.CROSSHAIR) }
        }
        sub.addView(statusBtn)

        val styles = listOf("● Punto", "✚ Cruz", "◎ Círculo", "⊕ Táctica", "◇ Diamante", "✛ Precisión")
        for (rowIdx in 0..1) {
            val stylesRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(4), 0, dp(2)) }
            for (c in 0..2) {
                val idx = rowIdx * 3 + c
                val name = styles[idx]
                stylesRow.addView(TextView(this).apply {
                    text = name; gravity = Gravity.CENTER
                    setTextColor(if (crosshairStyle == idx) Color.parseColor("#05131E") else Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); typeface = Typeface.DEFAULT_BOLD
                    background = boxBg(if (crosshairStyle == idx) "#7DD3FC" else "#101B2B", "#2B4666", 10)
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(2), 0, dp(2), 0) }
                    setOnClickListener {
                        crosshairStyle = idx
                        saveSensPrefs()
                        crosshairView?.updateConfig(crosshairStyle, crosshairColors[crosshairColorIdx], crosshairSize, crosshairThickness, crosshairOpacity)
                        openSubPanel(SubPanel.CROSSHAIR)
                    }
                })
            }
            sub.addView(stylesRow)
        }

        val colorRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(6)) }
        crosshairColors.forEachIndexed { idx, col ->
            colorRow.addView(View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(col)
                    if (crosshairColorIdx == idx) setStroke(dp(3), Color.WHITE)
                }
                layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply { setMargins(dp(6), 0, dp(6), 0) }
                setOnClickListener {
                    crosshairColorIdx = idx
                    saveSensPrefs()
                    crosshairView?.updateConfig(crosshairStyle, col, crosshairSize, crosshairThickness, crosshairOpacity)
                    openSubPanel(SubPanel.CROSSHAIR)
                }
            })
        }
        sub.addView(colorRow)

        val szSeek = SeekBar(this).apply {
            max = 90; progress = (crosshairSize - 10).coerceIn(0, 90)
            progressTintList = ColorStateList.valueOf(Color.parseColor("#7DD3FC"))
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) {
                    crosshairSize = p + 10
                    crosshairView?.updateConfig(crosshairStyle, crosshairColors[crosshairColorIdx], crosshairSize, crosshairThickness, crosshairOpacity)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) { saveSensPrefs() }
            })
        }
        val opSeek = SeekBar(this).apply {
            max = 80; progress = (crosshairOpacity - 20).coerceIn(0, 80)
            progressTintList = ColorStateList.valueOf(Color.parseColor("#7DD3FC"))
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) {
                    crosshairOpacity = p + 20
                    crosshairView?.updateConfig(crosshairStyle, crosshairColors[crosshairColorIdx], crosshairSize, crosshairThickness, crosshairOpacity)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) { saveSensPrefs() }
            })
        }
        val sliderRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val szCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(context).apply { text = "Tamaño"; setTextColor(Color.parseColor("#94A3B8")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f) })
            addView(szSeek)
        }
        val opCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(context).apply { text = "Opacidad"; setTextColor(Color.parseColor("#94A3B8")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f) })
            addView(opSeek)
        }
        sliderRow.addView(szCol); sliderRow.addView(opCol)
        sub.addView(sliderRow)
    }

    private fun buildResolutionSubPanel(sub: LinearLayout) {
        val prefs = getSharedPreferences("settings", 0)
        var lvName = prefs.getString("texture_level", "BLOCKS") ?: "BLOCKS"
        if (lvName == "ORIGINAL" && prefs.getBoolean("texture_layer_enabled", false)) lvName = "BLOCKS"
        val enabledNow = prefs.getBoolean("texture_layer_enabled", false)

        sub.addView(TextView(this).apply {
            text = "TEXTURA 3D MINECRAFT (MOTOR ANGLE) · 0% cambio de DPI"
            setTextColor(Color.parseColor("#7DD3FC")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f); typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(4))
        })
        val lvRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("ORIGINAL" to "Original", "LIGHT" to "Ligero", "RETRO" to "Retro", "BLOCKS" to "Bloques", "EXTREME" to "Extremo").forEach { (key, lbl) ->
            val selected = if (key == "ORIGINAL") !enabledNow else (enabledNow && lvName == key)
            lvRow.addView(TextView(this).apply {
                text = lbl; gravity = Gravity.CENTER
                setTextColor(if (selected) Color.parseColor("#05131E") else Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f); typeface = Typeface.DEFAULT_BOLD
                background = boxBg(if (selected) "#7DD3FC" else "#101B2B", if (selected) "#E0F2FE" else "#3E7CA6", 10)
                setPadding(dp(2), dp(8), dp(2), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(2), 0, dp(2), 0) }
                setOnClickListener {
                    SoundFx.playClick()
                    if (key == "ORIGINAL") prefs.edit().putBoolean("texture_layer_enabled", false).apply()
                    else prefs.edit().putBoolean("texture_layer_enabled", true).putString("texture_level", key).apply()
                    openSubPanel(SubPanel.RESOLUTION)
                }
            })
        }
        sub.addView(lvRow)

        fun relaunchWith(block: suspend (List<String>, String) -> Unit) {
            scope.launch {
                if (!ensureShizukuReady()) return@launch
                val fg = optimizer.getForegroundPackage()
                val pkgs = prefs.getStringSet("selected_games", emptySet()).orEmpty().toMutableSet()
                if (fg != null && fg != packageName) pkgs += fg
                if (pkgs.isEmpty()) { showHudFeedback("Abre Free Fire o marca un juego primero", isError = true); return@launch }
                val target = if (fg != null && fg != packageName) fg else (optimizer.pickTexturePkg(pkgs.toList()) ?: pkgs.first())
                block(pkgs.toList(), target)
                showHudFeedback("Reiniciando juego…")
                optimizer.forceStopGame(target)
                delay(450)
                handler.post {
                    closeMainPanel()
                    packageManager.getLaunchIntentForPackage(target)?.let {
                        it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(it)
                    }
                }
            }
        }

        val texActionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) }
        }
        texActionsRow.addView(TextView(this).apply {
            text = "↺ Restablecer"; gravity = Gravity.CENTER
            setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); typeface = Typeface.DEFAULT_BOLD
            background = boxBg("#101B2B", "#64748B", 10)
            setPadding(dp(8), dp(9), dp(8), dp(9))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f).apply { rightMargin = dp(4) }
            setOnClickListener {
                SoundFx.playClick()
                prefs.edit().putBoolean("texture_layer_enabled", false).apply()
                scope.launch {
                    if (!ensureShizukuReady()) return@launch
                    optimizer.resetAllGraphicsLayers(clearOverlays = true)
                    showHudFeedback("Gráficos restablecidos (ANGLE limpio) ✓")
                    handler.post { openSubPanel(SubPanel.RESOLUTION) }
                }
            }
        })
        texActionsRow.addView(TextView(this).apply {
            text = "↻ Aplicar textura y reiniciar juego"; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#05131E")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); typeface = Typeface.DEFAULT_BOLD
            background = boxBg("#34D399", "#A7F3D0", 10)
            setPadding(dp(8), dp(9), dp(8), dp(9))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.45f).apply { leftMargin = dp(4) }
            setOnClickListener {
                SoundFx.playBoost()
                relaunchWith { pkgs, _ ->
                    val on = prefs.getBoolean("texture_layer_enabled", false)
                    val level = if (on) runCatching { com.rendimax.app.core.TextureLevel.valueOf(prefs.getString("texture_level", "BLOCKS") ?: "BLOCKS") }
                        .getOrDefault(com.rendimax.app.core.TextureLevel.BLOCKS) else com.rendimax.app.core.TextureLevel.ORIGINAL
                    optimizer.applyTextureLightProfile(
                        pkgs, level, prefs.getBoolean("texture_sharp", true), prefs.getBoolean("texture_stepped", false), 0
                    )
                }
            }
        })
        sub.addView(texActionsRow)

        sub.addView(TextView(this).apply {
            text = "RESOLUCIÓN INTERNA DEL JUEGO (sin tocar DPI)"
            setTextColor(Color.parseColor("#A78BFA")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f); typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(10), 0, dp(4))
        })
        val gameRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(0.50f to "50%", 0.65f to "65%", 0.80f to "80%", 1.0f to "100%").forEach { (sc, lbl) ->
            val selected = abs(gameOverlayScale - sc) < 0.02f
            gameRow.addView(TextView(this).apply {
                text = lbl; gravity = Gravity.CENTER
                setTextColor(if (selected) Color.parseColor("#05131E") else Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); typeface = Typeface.DEFAULT_BOLD
                background = boxBg(if (selected) "#A78BFA" else "#101B2B", if (selected) "#EDE9FE" else "#4C3E8A", 10)
                setPadding(dp(4), dp(8), dp(4), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(2), 0, dp(2), 0) }
                setOnClickListener { SoundFx.playClick(); gameOverlayScale = sc; openSubPanel(SubPanel.RESOLUTION) }
            })
        }
        gameRow.addView(TextView(this).apply {
            text = "↻ Aplicar"; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#05131E")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f); typeface = Typeface.DEFAULT_BOLD
            background = boxBg("#A78BFA", "#EDE9FE", 10)
            setPadding(dp(4), dp(8), dp(4), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f).apply { setMargins(dp(3), 0, dp(2), 0) }
            setOnClickListener {
                SoundFx.playBoost()
                relaunchWith { pkgs, _ -> optimizer.applyGameGraphicsIntervention(pkgs, gameOverlayScale, 0) }
            }
        })
        sub.addView(gameRow)
    }
    private fun buildSettingsSubPanel(sub: LinearLayout) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(makeHexButton("▏", "Línea lateral", useEdgeLine) {
            useEdgeLine = true; saveSensPrefs(); attachTriggerWindow(); triggerView?.visibility = View.GONE; openSubPanel(SubPanel.SETTINGS)
        })
        row.addView(makeHexButton("⚪", "Bola logo", !useEdgeLine) {
            useEdgeLine = false; saveSensPrefs(); attachTriggerWindow(); triggerView?.visibility = View.GONE; openSubPanel(SubPanel.SETTINGS)
        })
        row.addView(makeHexButton("👆", "Ver Toques", showTouchesActive) {
            scope.launch {
                if (!ensureShizukuReady()) return@launch
                showTouchesActive = !showTouchesActive
                shizuku.exec("settings put system show_touches ${if (showTouchesActive) "1" else "0"}")
                handler.post { openSubPanel(SubPanel.SETTINGS) }
            }
        })
        row.addView(makeHexButton("🔒", "Rotación", rotationLocked) {
            scope.launch {
                if (!ensureShizukuReady()) return@launch
                rotationLocked = !rotationLocked
                optimizer.setRotationLock(rotationLocked)
                showHudFeedback(if (rotationLocked) "Rotación bloqueada ✓" else "Rotación automática restaurada")
                handler.post { openSubPanel(SubPanel.SETTINGS) }
            }
        })
        row.addView(makeHexButton("❄", "Modo Frío", coolModeActive) {
            showHudFeedback("Activando Modo Frío (congelando 2º plano)…")
            scope.launch {
                if (!ensureShizukuReady()) return@launch
                val fg = optimizer.getForegroundPackage()
                coolModeActive = !coolModeActive
                if (coolModeActive) {
                    optimizer.setDisableWindowBlurs(true)
                    optimizer.setAggressiveRamPolicy(true)
                    val frozen = optimizer.freezeAppsHail(excludePkgs = setOfNotNull(fg))
                    optimizer.applyAppOpsShield(excludePkgs = setOfNotNull(fg))
                    showHudFeedback("❄ Modo Frío OK · $frozen apps congeladas")
                } else {
                    optimizer.unfreezeAllHail()
                    showHudFeedback("Modo Frío desactivado")
                }
                handler.post { openSubPanel(SubPanel.SETTINGS) }
            }
        })
        row.addView(makeHexButton("⏻", "Apagar HUD", false) { stopSelf() })
        sub.addView(row)
    }

    private fun syncCrosshairWindow() {
        if (crosshairEnabled) {
            if (crosshairView == null) {
                val view = CrosshairCanvasView(this).apply {
                    updateConfig(crosshairStyle, crosshairColors[crosshairColorIdx], crosshairSize, crosshairThickness, crosshairOpacity)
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

    private fun flushMatchSessionIfNeeded() {
        val pkg = sessionGamePkg ?: return
        val durSec = ((System.currentTimeMillis() - sessionStartMs) / 1000L).toInt()
        val label = try {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        } catch (_: Exception) { pkg }
        val summary = com.rendimax.app.core.SessionStatsStore.computeSummary(
            gamePkg = pkg,
            gameLabel = label,
            fpsSamples = sessionFpsSamples.toList(),
            peakTempC = sessionPeakTempC,
            durationSec = durSec
        )
        if (summary != null) {
            com.rendimax.app.core.SessionStatsStore.save(applicationContext, summary)
        }
        sessionGamePkg = null
        sessionStartMs = 0L
        sessionPeakTempC = 0f
        sessionFpsSamples.clear()
    }

    private fun refreshGameForeground() {
        scope.launch {
            val fg = optimizer.getForegroundPackage() ?: return@launch
            val watched = getSharedPreferences("settings", 0).getStringSet("selected_games", emptySet()).orEmpty()
            val inGame = fg in watched
            if (inGame != gameInFg) {
                gameInFg = inGame
                if (inGame) {
                    sessionGamePkg = fg
                    sessionStartMs = System.currentTimeMillis()
                    sessionPeakTempC = 0f
                    sessionFpsSamples.clear()
                } else {
                    flushMatchSessionIfNeeded()
                }
                if (!panelOpen && !focusEditing) shizuku.setTouchPaused(!inGame)
                handler.post { syncFocusRing() }
            }
        }
    }

    private fun updateLiveTelemetry() {
        if (++fgTick % 3 == 0) refreshGameForeground()
        val mem = DeviceInfoReader.memory(this)
        val cpu = DeviceInfoReader.cpu()
        val bi = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tempC = (bi?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        if (gameInFg) {
            if (sessionFpsSamples.size < 7200) sessionFpsSamples.add(currentFps)
            if (tempC > sessionPeakTempC) sessionPeakTempC = tempC
        }
        val warm = tempC >= 40.0f && tempC < 42.0f
        val hot = tempC >= 42.0f
        val pingStr = if (currentPingMs > 0) "${currentPingMs}ms" else "--"

        miniMonitorView?.text = when {
            hot -> String.format(Locale.US, "⚡ %d FPS · %s · 🔥%.0f°C", currentFps, pingStr, tempC)
            warm -> String.format(Locale.US, "⚡ %d FPS · %s · ⚠%.0f°C", currentFps, pingStr, tempC)
            else -> String.format(Locale.US, "⚡ %d FPS · %s · %.0f°C", currentFps, pingStr, tempC)
        }
        miniMonitorView?.background = boxBg(
            "#CC081322",
            when {
                hot -> "#EF4444"
                warm -> "#F59E0B"
                else -> "#38BDF8"
            },
            12
        )

        if (panelOpen && activeSub == SubPanel.MAIN) {
            headerTitleText?.text = "❄  ${timeFormat.format(Date())}  ✦"
            fpsDial?.update(currentFps, maxDeviceHz, hot)
            ramBarView?.update(mem.usedPercent)
            cpuBarView?.update(cpu.usagePercent)
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        computeScreen()
        syncFocusRing()
        pushTouchConfig()
        refreshGameForeground()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val autoRestore = getSharedPreferences("settings", 0).getBoolean("auto_restore_on_exit", true)
        if (autoRestore && !gameInFg) {
            val opt = optimizer
            CoroutineScope(Dispatchers.IO).launch {
                try { opt.restoreAll(keepDpi = true) } catch (_: Throwable) {}
            }
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        flushMatchSessionIfNeeded()
        ringView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        editBar?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        val s = shizuku
        val opt = optimizer
        val unlockRot = rotationLocked
        CoroutineScope(Dispatchers.IO).launch {
            s.configureTouch(false, 1, 1f, 1f, false, 0, 0, 0, 0, 0, antiJitter = false)
            if (unlockRot) opt.setRotationLock(false)
        }
        running = false
        _isRunning.value = false
        scope.cancel()
        handler.removeCallbacksAndMessages(null)
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        triggerView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        panelContainer?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        miniMonitorView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        crosshairView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        super.onDestroy()
    }

    // ---------- Vistas Custom Canvas (Chasis Poligonal con iluminación dual, Hexágonos luminosos, Dial FPS, Mini-barras) ----------

    private class CyberChassisDrawable(private val density: Float) : Drawable() {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val outerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#4438BDF8")
            strokeWidth = 4.2f * density
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f * density
        }
        private val meshPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#147DD3FC")
            strokeWidth = 0.8f * density
        }
        private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#FCD34D")
            strokeWidth = 2.4f * density
            strokeCap = Paint.Cap.ROUND
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat(); val h = b.height().toFloat()
            if (w <= 0f || h <= 0f) return
            val cut = 18f * density
            val p = Path().apply {
                moveTo(cut, 2.5f * density)
                lineTo(w - cut, 2.5f * density)
                lineTo(w - 2.5f * density, cut)
                lineTo(w - 2.5f * density, h - cut)
                lineTo(w - cut, h - 2.5f * density)
                lineTo(cut, h - 2.5f * density)
                lineTo(2.5f * density, h - cut)
                lineTo(2.5f * density, cut)
                close()
            }
            fillPaint.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    Color.parseColor("#F00A1D35"),
                    Color.parseColor("#F2081326"),
                    Color.parseColor("#F40C1226")
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            haloPaint.shader = RadialGradient(
                w * 0.5f, 0f, (w * 0.55f).coerceAtLeast(10f),
                Color.parseColor("#3838BDF8"),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            strokePaint.shader = LinearGradient(
                0f, 0f, w, h,
                Color.parseColor("#7DD3FC"),
                Color.parseColor("#818CF8"),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(p, fillPaint)
            canvas.save()
            canvas.clipPath(p)
            canvas.drawRect(0f, 0f, w, h * 0.6f, haloPaint)
            // Textura gráfica de malla cyber-carbono diagonal
            val step = 14f * density
            var x = -h
            while (x < w + h) {
                canvas.drawLine(x, 0f, x + h * 0.6f, h, meshPaint)
                x += step
            }
            canvas.restore()
            canvas.drawPath(p, outerGlowPaint)
            canvas.drawPath(p, strokePaint)

            // Destello metálico en borde superior central y esquinas inferiores
            canvas.drawLine(w * 0.34f, 2.5f * density, w * 0.66f, 2.5f * density, cornerPaint)
            canvas.drawLine(cut, h - 2.5f * density, cut + 14f * density, h - 2.5f * density, cornerPaint)
            canvas.drawLine(w - cut - 14f * density, h - 2.5f * density, w - cut, h - 2.5f * density, cornerPaint)
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private class HexIconView(
        ctx: Context,
        private val symbol: String,
        private val active: Boolean,
        private val isDanger: Boolean = false
    ) : View(ctx) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val cx = width / 2f; val cy = height / 2f
            val r = (minOf(width, height) / 2f) - 2.5f * d
            path.reset()
            for (i in 0 until 6) {
                val angle = Math.toRadians((60 * i - 30).toDouble())
                val x = cx + (r * cos(angle)).toFloat()
                val y = cy + (r * sin(angle)).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()

            fill.shader = when {
                isDanger -> LinearGradient(0f, 0f, 0f, height.toFloat(), Color.parseColor("#EB3B1018"), Color.parseColor("#E61C080C"), Shader.TileMode.CLAMP)
                active -> LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), Color.parseColor("#7DD3FC"), Color.parseColor("#38BDF8"), Shader.TileMode.CLAMP)
                else -> LinearGradient(0f, 0f, 0f, height.toFloat(), Color.parseColor("#CC112339"), Color.parseColor("#CC091321"), Shader.TileMode.CLAMP)
            }
            if (active || isDanger) {
                glow.color = if (isDanger) Color.parseColor("#44EF4444") else Color.parseColor("#447DD3FC")
                glow.strokeWidth = 3.5f * d
                canvas.drawPath(path, glow)
            }
            stroke.color = when {
                isDanger -> Color.parseColor("#F87171")
                active -> Color.parseColor("#E0F2FE")
                else -> Color.parseColor("#5485AE")
            }
            stroke.strokeWidth = 1.4f * d
            canvas.drawPath(path, fill)
            canvas.drawPath(path, stroke)

            txt.color = when {
                isDanger -> Color.parseColor("#FCA5A5")
                active -> Color.parseColor("#04111D")
                else -> Color.WHITE
            }
            txt.textSize = (if (symbol.length >= 3) 11f else 14f) * d
            val yOff = cy - (txt.descent() + txt.ascent()) / 2f
            canvas.drawText(symbol, cx, yOff, txt)
        }
    }

    private class FpsDialView(ctx: Context) : View(ctx) {
        private var fps = 60
        private var maxHz = 60
        private var hot = false
        private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = Color.parseColor("#3B6991")
        }
        private val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
        }
        private val lblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8"); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
        }

        fun update(cur: Int, max: Int, isHot: Boolean) {
            fps = cur; maxHz = max.coerceAtLeast(60); hot = isHot; invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val cx = width / 2f; val cy = height / 2f
            val rOuter = minOf(width, height) / 2f - 2f * d
            val rInner = rOuter - 7f * d
            val ratio = (fps.toFloat() / maxHz).coerceIn(0.05f, 1f)
            val totalTicks = 28
            val activeTicks = (totalTicks * ratio).roundToInt()

            tickPaint.strokeWidth = 1.8f * d
            for (i in 0 until totalTicks) {
                val deg = 135.0 + (270.0 * i / (totalTicks - 1))
                val rad = Math.toRadians(deg)
                tickPaint.color = when {
                    i < activeTicks && hot -> Color.parseColor("#EF4444")
                    i < activeTicks -> Color.parseColor("#7DD3FC")
                    else -> Color.parseColor("#243A54")
                }
                canvas.drawLine(
                    cx + (rInner * cos(rad)).toFloat(), cy + (rInner * sin(rad)).toFloat(),
                    cx + (rOuter * cos(rad)).toFloat(), cy + (rOuter * sin(rad)).toFloat(),
                    tickPaint
                )
            }
            ringPaint.strokeWidth = 1.2f * d
            canvas.drawCircle(cx, cy, rInner - 3f * d, ringPaint)

            lblPaint.textSize = 8.5f * d
            numPaint.textSize = 20f * d
            canvas.drawText("FPS", cx, cy - 8f * d, lblPaint)
            canvas.drawText("$fps", cx, cy + 12f * d, numPaint)
        }
    }

    private class SegmentedMiniBar(
        ctx: Context,
        private val label: String,
        private val barColor: Int = Color.parseColor("#7DD3FC")
    ) : View(ctx) {
        private var pct = 0
        private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textAlign = Paint.Align.LEFT; typeface = Typeface.DEFAULT_BOLD
        }
        private val segPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        fun update(percent: Int) { pct = percent.coerceIn(0, 100); invalidate() }

        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            txt.textSize = 9.5f * d
            canvas.drawText("$label $pct%", 0f, 10f * d, txt)
            val segs = 8
            val filled = (segs * pct / 100f).roundToInt()
            val gap = 2f * d
            val segW = (width - gap * (segs - 1)) / segs
            val top = 14f * d; val bot = 18.5f * d
            val activeCol = when {
                pct >= 88 -> Color.parseColor("#EF4444")
                pct >= 75 -> Color.parseColor("#F59E0B")
                else -> barColor
            }
            for (i in 0 until segs) {
                segPaint.color = if (i < filled) activeCol else Color.parseColor("#1D3048")
                val l = i * (segW + gap)
                canvas.drawRoundRect(l, top, l + segW, bot, 1.5f * d, 1.5f * d, segPaint)
            }
        }
    }

    private class CrosshairCanvasView(ctx: Context) : View(ctx) {
        private var style = 1
        private var color = Color.WHITE
        private var sizeVal = 50
        private var thickVal = 50
        private var opacityVal = 100
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

        fun updateConfig(st: Int, col: Int, sz: Int, th: Int, op: Int = 100) {
            style = st; color = col; sizeVal = sz; thickVal = th; opacityVal = op.coerceIn(20, 100); invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f; val cy = height / 2f
            val d = resources.displayMetrics.density
            val scale = 0.55f + (sizeVal / 100f) * 1.15f
            paint.color = color
            paint.alpha = (opacityVal * 255 / 100).coerceIn(40, 255)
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
                3 -> {
                    paint.style = Paint.Style.STROKE
                    val arm = 13f * d * scale; val gap = 4.5f * d * scale
                    canvas.drawCircle(cx, cy, 7.5f * d * scale, paint)
                    canvas.drawLine(cx - arm, cy, cx - gap, cy, paint)
                    canvas.drawLine(cx + gap, cy, cx + arm, cy, paint)
                    canvas.drawLine(cx, cy - arm, cx, cy - gap, paint)
                    canvas.drawLine(cx, cy + gap, cx, cy + arm, paint)
                }
                4 -> {
                    paint.style = Paint.Style.STROKE
                    val r = 9.5f * d * scale
                    val path = Path().apply {
                        moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close()
                    }
                    canvas.drawPath(path, paint)
                    paint.style = Paint.Style.FILL; canvas.drawCircle(cx, cy, 2.0f * d * scale, paint)
                }
                else -> {
                    paint.style = Paint.Style.STROKE
                    val arm = 14f * d * scale; val gap = 2.5f * d * scale
                    canvas.drawLine(cx - arm, cy, cx - gap, cy, paint)
                    canvas.drawLine(cx + gap, cy, cx + arm, cy, paint)
                    canvas.drawLine(cx, cy - arm, cx, cy - gap, paint)
                    canvas.drawLine(cx, cy + gap, cx, cy + arm, paint)
                    paint.style = Paint.Style.FILL; canvas.drawCircle(cx, cy, 1.8f * d * scale, paint)
                }
            }
        }
    }

    // ---------- Sensibilidad real: prefs, anillo de enfoque y motor tactil ----------

    private fun loadSensPrefs() {
        val p = getSharedPreferences("settings", 0)
        sensEnabled = p.getBoolean("hud_sens_on", false)
        touchAccel = p.getBoolean("hud_sens_accel", false)
        antiJitter = p.getBoolean("hud_sens_antijitter", true)
        curveMode = p.getInt("hud_sens_curve", 0).coerceIn(0, 1)
        sensAreaIdx = p.getInt("hud_sens_area", 1)
        hudSensX = p.getFloat("hud_sens_x", 1.0f)
        hudSensY = p.getFloat("hud_sens_y", 1.0f)
        focusCxFrac = p.getFloat("hud_focus_cx_frac", -1f)
        focusCyFrac = p.getFloat("hud_focus_cy_frac", -1f)
        focusCx = p.getInt("hud_focus_cx", 0)
        focusCy = p.getInt("hud_focus_cy", 0)
        focusR = p.getInt("hud_focus_r", 140).coerceIn(20, 360)
        useEdgeLine = p.getBoolean("hud_use_edge_line", true)
        monitorEnabled = p.getBoolean("hud_monitor_on", true)
        crosshairEnabled = p.getBoolean("hud_xhair_on", false)
        crosshairStyle = p.getInt("hud_xhair_style", 1)
        crosshairColorIdx = p.getInt("hud_xhair_color", 0).coerceIn(0, crosshairColors.lastIndex)
        crosshairSize = p.getInt("hud_xhair_size", 50).coerceIn(10, 100)
        crosshairOpacity = p.getInt("hud_xhair_opacity", 100).coerceIn(20, 100)
    }

    private fun saveSensPrefs() {
        if (screenW > 0 && screenH > 0) {
            focusCxFrac = (focusCx.toFloat() / screenW.toFloat()).coerceIn(0.05f, 0.95f)
            focusCyFrac = (focusCy.toFloat() / screenH.toFloat()).coerceIn(0.05f, 0.95f)
        }
        getSharedPreferences("settings", 0).edit()
            .putBoolean("hud_sens_on", sensEnabled)
            .putBoolean("hud_sens_accel", touchAccel)
            .putBoolean("hud_sens_antijitter", antiJitter)
            .putInt("hud_sens_curve", curveMode)
            .putInt("hud_sens_area", sensAreaIdx)
            .putFloat("hud_sens_x", hudSensX)
            .putFloat("hud_sens_y", hudSensY)
            .putFloat("hud_focus_cx_frac", focusCxFrac)
            .putFloat("hud_focus_cy_frac", focusCyFrac)
            .putInt("hud_focus_cx", focusCx)
            .putInt("hud_focus_cy", focusCy)
            .putInt("hud_focus_r", focusR.coerceIn(20, 360))
            .putBoolean("hud_use_edge_line", useEdgeLine)
            .putBoolean("hud_monitor_on", monitorEnabled)
            .putBoolean("hud_xhair_on", crosshairEnabled)
            .putInt("hud_xhair_style", crosshairStyle)
            .putInt("hud_xhair_color", crosshairColorIdx)
            .putInt("hud_xhair_size", crosshairSize)
            .putInt("hud_xhair_opacity", crosshairOpacity)
            .apply()

        val activePkg = sessionGamePkg
        if (!activePkg.isNullOrBlank()) {
            val store = com.rendimax.app.core.PerGameProfileStore(applicationContext)
            val existing = store.get(activePkg) ?: com.rendimax.app.core.GameProfile(pkg = activePkg)
            store.save(
                existing.copy(
                    sensX = hudSensX,
                    sensY = hudSensY,
                    antiJitter = antiJitter,
                    curveMode = curveMode
                )
            )
        }
    }

    private fun computeScreen() {
        val b = wm?.currentWindowMetrics?.bounds
        screenW = b?.width() ?: resources.displayMetrics.widthPixels
        screenH = b?.height() ?: resources.displayMetrics.heightPixels
        focusR = if (focusR <= 0) 140 else focusR.coerceIn(20, 360)
        if (focusCxFrac in 0.05f..0.95f && focusCyFrac in 0.05f..0.95f) {
            focusCx = (screenW * focusCxFrac).roundToInt()
            focusCy = (screenH * focusCyFrac).roundToInt()
        } else if (focusCx <= 0 || focusCy <= 0) {
            focusCxFrac = 0.82f
            focusCyFrac = 0.50f
            focusCx = (screenW * focusCxFrac).roundToInt()
            focusCy = (screenH * focusCyFrac).roundToInt()
        } else {
            focusCxFrac = (focusCx.toFloat() / screenW.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
            focusCyFrac = (focusCy.toFloat() / screenH.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
        }
        focusCx = focusCx.coerceIn(0, screenW)
        focusCy = focusCy.coerceIn(0, screenH)
    }

    private fun pushTouchConfig() {
        scope.launch {
            shizuku.configureTouch(sensEnabled, sensAreaIdx, hudSensX, hudSensY, touchAccel, focusCx, focusCy, focusR, screenW, screenH, antiJitter = antiJitter, curveMode = curveMode)
            shizuku.setTouchPaused(panelOpen || focusEditing || !gameInFg)
        }
    }

    private fun pauseTouch(p: Boolean) {
        if (!sensEnabled) return
        scope.launch { shizuku.setTouchPaused(p) }
    }

    private fun syncFocusRing() {
        handler.post {
            ringView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
            ringView = null
            val show = sensEnabled && sensAreaIdx == 3 && gameInFg && (!panelOpen || focusEditing)
            if (!show && !focusEditing) return@post
            val size = focusR * 2 + dp(24)
            val view = FocusZoneRingView(this)
            val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                (if (focusEditing) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
            val lp = WindowManager.LayoutParams(
                size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = focusCx - size / 2
                y = focusCy - size / 2
            }
            view.editing = focusEditing
            if (focusEditing) {
                var sx = 0; var sy = 0; var dx0 = 0f; var dy0 = 0f
                view.setOnTouchListener { _, ev ->
                    when (ev.action) {
                        MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; dx0 = ev.rawX; dy0 = ev.rawY }
                        MotionEvent.ACTION_MOVE -> {
                            lp.x = sx + (ev.rawX - dx0).roundToInt()
                            lp.y = sy + (ev.rawY - dy0).roundToInt()
                            focusCx = (lp.x + lp.width / 2).coerceIn(0, screenW)
                            focusCy = (lp.y + lp.height / 2).coerceIn(0, screenH)
                            try { wm?.updateViewLayout(view, lp) } catch (_: Exception) {}
                        }
                        MotionEvent.ACTION_UP -> saveSensPrefs()
                    }
                    true
                }
            }
            try { wm?.addView(view, lp) } catch (_: Exception) { return@post }
            ringView = view
            ringLp = lp
        }
    }

    private fun startFocusEdit() {
        focusEditing = true
        focusR = focusR.coerceIn(20, 360)
        closeMainPanel()
        scope.launch { shizuku.setTouchPaused(true) }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = boxBg("#EE081322", "#7DD3FC", 14)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val sizeLbl = TextView(this).apply {
            text = "Enfoque: $focusR"
            setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); typeface = Typeface.MONOSPACE; setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, dp(6), 0)
        }
        lateinit var szSeek: SeekBar
        fun applyFocusRadius(newR: Int) {
            focusR = newR.coerceIn(20, 360)
            sizeLbl.text = "Enfoque: $focusR"
            saveSensPrefs()
            val rv = ringView; val rlp = ringLp
            if (rv != null && rlp != null) {
                val sz = focusR * 2 + dp(24)
                rlp.width = sz; rlp.height = sz
                rlp.x = focusCx - sz / 2; rlp.y = focusCy - sz / 2
                try { wm?.updateViewLayout(rv, rlp) } catch (_: Exception) {}
            } else {
                syncFocusRing()
            }
        }
        val minusBtn = TextView(this).apply {
            text = " − "; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); typeface = Typeface.DEFAULT_BOLD
            background = boxBg("#101B2B", "#3E7CA6", 6); setPadding(dp(6), dp(3), dp(6), dp(3))
            setOnClickListener {
                SoundFx.playClick()
                val nr = (focusR - 10).coerceIn(20, 360)
                szSeek.progress = nr - 20
                applyFocusRadius(nr)
            }
        }
        szSeek = SeekBar(this).apply {
            max = 340; progress = (focusR - 20).coerceIn(0, 340)
            progressTintList = ColorStateList.valueOf(Color.parseColor("#7DD3FC"))
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(dp(135), LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(6), 0, dp(6), 0) }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) {
                    if (u) applyFocusRadius(20 + p)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) { saveSensPrefs() }
            })
        }
        val plusBtn = TextView(this).apply {
            text = " + "; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); typeface = Typeface.DEFAULT_BOLD
            background = boxBg("#101B2B", "#3E7CA6", 6); setPadding(dp(6), dp(3), dp(6), dp(3))
            setOnClickListener {
                SoundFx.playClick()
                val nr = (focusR + 10).coerceIn(20, 360)
                szSeek.progress = nr - 20
                applyFocusRadius(nr)
            }
        }
        bar.addView(sizeLbl)
        bar.addView(minusBtn)
        bar.addView(szSeek)
        bar.addView(plusBtn)
        bar.addView(TextView(this).apply {
            text = "✓ LISTO"; setTextColor(Color.parseColor("#05131E")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); typeface = Typeface.DEFAULT_BOLD
            background = boxBg("#7DD3FC", "#E0F2FE", 8)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8) }
            setOnClickListener { SoundFx.playBoost(); endFocusEdit() }
        })
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dp(14) }
        handler.post {
            try { wm?.addView(bar, lp); editBar = bar } catch (_: Exception) {}
            syncFocusRing()
        }
    }

    private fun endFocusEdit() {
        focusEditing = false
        editBar?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        editBar = null
        sensEnabled = true
        saveSensPrefs()
        pushTouchConfig()
        refreshGameForeground()
        syncFocusRing()
        showHudFeedback("Zona de enfoque guardada ✓")
    }

    private class FocusZoneRingView(ctx: Context) : View(ctx) {
        var editing = false
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val cx = width / 2f; val cy = height / 2f
            val r = minOf(width, height) / 2f - 6f * d
            p.style = Paint.Style.FILL
            p.color = Color.parseColor(if (editing) "#337DD3FC" else "#147DD3FC")
            canvas.drawCircle(cx, cy, r, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2f * d
            p.color = Color.parseColor(if (editing) "#E67DD3FC" else "#8C7DD3FC")
            canvas.drawCircle(cx, cy, r, p)
            p.strokeWidth = 1.6f * d
            p.color = Color.parseColor(if (editing) "#CCA5E3FF" else "#667DD3FC")
            canvas.drawCircle(cx, cy, r * 0.55f, p)
            p.style = Paint.Style.FILL
            canvas.drawCircle(cx, cy, 3f * d, p)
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
