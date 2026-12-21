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
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Monitor flotante en tiempo real (HUD estilo ZAYON) que se muestra encima de los juegos.
 * Mide FPS en vivo, % de RAM, % de CPU y Temperatura (°C), es arrastrable por toda la pantalla
 * y se puede minimizar a un ícono compacto con un toque.
 */
class HudOverlayService : Service() {

    private var wm: WindowManager? = null
    private var rootView: View? = null
    private var statsText: TextView? = null
    private var closeBtn: TextView? = null
    private var compact = false

    private val handler = Handler(Looper.getMainLooper())
    private var running = false

    // Medición de FPS reales del compositor / pantalla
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
            handler.postDelayed(this, 1200L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        startInForeground()
        createOverlayView()
        running = true
        _isRunning.value = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
        handler.post(ticker)
    }

    private fun startInForeground() {
        val channelId = "rendimax_hud"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(channelId, "Monitor en juego (HUD)", NotificationManager.IMPORTANCE_LOW)
        )
        val notif = Notification.Builder(this, channelId)
            .setContentTitle("RendiMax PRO HUD activo")
            .setContentText("Monitoreando FPS, CPU, RAM y Temperatura en tiempo real")
            .setSmallIcon(com.rendimax.app.R.drawable.ic_stat_bolt)
            .setOngoing(true)
            .build()
        startForeground(1001, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createOverlayView() {
        wm = getSystemService(WindowManager::class.java)
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).roundToInt()

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor("#D90B0F14"))
            setStroke(dp(1), Color.parseColor("#00E676"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bg
            setPadding(dp(12), dp(6), dp(10), dp(6))
        }

        val badge = TextView(this).apply {
            text = "⚡"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, 0, dp(6), 0)
        }

        val label = TextView(this).apply {
            text = "FPS -- · RAM --% · CPU --%"
            setTextColor(Color.parseColor("#E6EDF3"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
        }

        val close = TextView(this).apply {
            text = " ✕"
            setTextColor(Color.parseColor("#FF5252"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(dp(8), 0, dp(2), 0)
            setOnClickListener { stopSelf() }
        }

        container.addView(badge)
        container.addView(label)
        container.addView(close)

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

        container.setOnTouchListener { _, ev ->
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
                    try { wm?.updateViewLayout(container, params) } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        compact = !compact
                        close.visibility = if (compact) View.GONE else View.VISIBLE
                        updateHudText()
                    }
                    true
                }
                else -> false
            }
        }

        wm?.addView(container, params)
        rootView = container
        statsText = label
        closeBtn = close
    }

    private fun updateHudText() {
        val mem = DeviceInfoReader.memory(this)
        val cpu = DeviceInfoReader.cpu()
        val bi = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tempC = (bi?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f

        statsText?.text = if (compact) {
            "${currentFps} FPS"
        } else {
            String.format(
                Locale.US,
                "%d FPS · CPU %d%% · RAM %d%% · %.0f°C",
                currentFps, cpu.usagePercent, mem.usedPercent, tempC
            )
        }
    }

    override fun onDestroy() {
        running = false
        _isRunning.value = false
        handler.removeCallbacksAndMessages(null)
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        rootView?.let {
            try { wm?.removeView(it) } catch (_: Exception) {}
        }
        rootView = null
        super.onDestroy()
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
