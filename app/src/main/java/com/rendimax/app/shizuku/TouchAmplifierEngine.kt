package com.rendimax.app.shizuku

import android.hardware.input.InputManagerGlobal
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.view.Display
import android.view.InputDevice
import android.view.InputEvent
import android.view.InputEventReceiver
import android.view.InputMonitor
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Amplificador de sensibilidad tactil X/Y. Corre DENTRO del proceso Shizuku (shell uid 2000, que
 * posee MONITOR_INPUT e INJECT_EVENTS). Observa los toques y, cuando un dedo empieza dentro de la
 * zona elegida, reinyecta ese gesto multiplicando el desplazamiento por X/Y. Dedos fuera de zona
 * (joystick) pasan 1:1. Eventos propios (deviceId <= 0) se ignoran para evitar bucles.
 */
class TouchAmplifierEngine {
    @Volatile private var enabled = false
    @Volatile private var paused = false
    @Volatile private var areaMode = 1 // 0 izq, 1 todo, 2 der, 3 enfoque
    @Volatile private var sensX = 1f
    @Volatile private var sensY = 1f
    @Volatile private var accel = false
    @Volatile private var antiJitter = false
    @Volatile private var curveMode = 0 // 0 = Lineal, 1 = Progresiva (alzar mira)
    @Volatile private var fcx = 0
    @Volatile private var fcy = 0
    @Volatile private var fr = 0
    @Volatile private var sw = 0
    @Volatile private var sh = 0

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var monitor: InputMonitor? = null
    private var receiver: InputEventReceiver? = null

    // Estado de gesto: accedido SOLO desde el hilo looper `vortex-touch-amp`.
    private var active = false
    private var injDownTime = 0L
    private val known = BooleanArray(32)
    private val amp = BooleanArray(32)
    private val vx = FloatArray(32)
    private val vy = FloatArray(32)
    private val lx = FloatArray(32)
    private val ly = FloatArray(32)

    @Synchronized
    fun configure(
        en: Boolean, area: Int, x: Float, y: Float, acc: Boolean, jitterFilter: Boolean,
        curve: Int, cx: Int, cy: Int, r: Int, w: Int, h: Int
    ) {
        areaMode = area; sensX = x.coerceIn(0.3f, 5f); sensY = y.coerceIn(0.3f, 5f); accel = acc
        antiJitter = jitterFilter; curveMode = curve.coerceIn(0, 1)
        fcx = cx; fcy = cy; fr = r; sw = w; sh = h
        enabled = en
        if (en) start() else stop()
    }

    fun setPaused(p: Boolean) { paused = p }

    @Synchronized
    private fun start() {
        if (receiver != null) return
        try {
            val t = HandlerThread("vortex-touch-amp", Process.THREAD_PRIORITY_URGENT_DISPLAY)
            t.start()
            val h = Handler(t.looper)
            val mon = InputManagerGlobal.getInstance().monitorGestureInput("vortex_sens", Display.DEFAULT_DISPLAY)
            monitor = mon
            thread = t
            handler = h
            receiver = object : InputEventReceiver(mon.inputChannel, t.looper) {
                override fun onInputEvent(event: InputEvent) {
                    var handled = false
                    try {
                        if (event is MotionEvent) handled = handle(event)
                    } catch (_: Throwable) {
                    }
                    finishInputEvent(event, handled)
                }
            }
        } catch (_: Throwable) {
            stop()
        }
    }

    @Synchronized
    fun stop() {
        enabled = false
        val rec = receiver
        val mon = monitor
        val h = handler
        val t = thread
        receiver = null; monitor = null; handler = null; thread = null
        if (h != null && t != null && t.isAlive) {
            h.post {
                cancelActivePointersOnLooper()
                try { rec?.dispose() } catch (_: Throwable) {}
                try { mon?.dispose() } catch (_: Throwable) {}
                try { t.quitSafely() } catch (_: Throwable) {}
            }
        } else {
            try { rec?.dispose() } catch (_: Throwable) {}
            try { mon?.dispose() } catch (_: Throwable) {}
            try { t?.quitSafely() } catch (_: Throwable) {}
        }
    }

    private fun cancelActivePointersOnLooper() {
        if (!active) return
        active = false
        val now = SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(injDownTime, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        try {
            cancel.source = InputDevice.SOURCE_TOUCHSCREEN
            InputManagerGlobal.getInstance().injectInputEvent(cancel, 0)
        } catch (_: Throwable) {
        } finally {
            cancel.recycle()
        }
        java.util.Arrays.fill(known, false)
    }

    private fun inZone(x: Float, y: Float): Boolean {
        val w = sw
        return when (areaMode) {
            0 -> w <= 0 || x < w / 2f
            2 -> w <= 0 || x >= w / 2f
            3 -> hypot(x - fcx, y - fcy) <= fr
            else -> true
        }
    }

    private fun onEdge(x: Float, y: Float): Boolean {
        val m = 36f
        return x < m || y < m || (sw > 0 && x > sw - m) || (sh > 0 && y > sh - m)
    }

    private fun initPointer(ev: MotionEvent, i: Int) {
        val id = ev.getPointerId(i)
        if (id !in 0..31) return
        val x = ev.getX(i); val y = ev.getY(i)
        known[id] = true; lx[id] = x; ly[id] = y; vx[id] = x; vy[id] = y
        amp[id] = inZone(x, y) && !onEdge(x, y)
    }

    private fun updatePointer(ev: MotionEvent, i: Int) {
        val id = ev.getPointerId(i)
        if (id !in 0..31) return
        if (!known[id]) { initPointer(ev, i); amp[id] = false; return }
        val x = ev.getX(i); val y = ev.getY(i)
        if (amp[id]) {
            var dx = x - lx[id]; var dy = y - ly[id]
            if (antiJitter) {
                val dist = hypot(dx, dy)
                if (dist < 1.35f) {
                    // Suprime micro-temblores involuntarios sin mover el ancla
                    return
                } else if (dist < 3.0f) {
                    val smooth = (dist - 1.35f) / 1.65f
                    dx *= smooth
                    dy *= smooth
                }
            }
            var gx = sensX; var gy = sensY
            if (curveMode == 1) {
                // Curva progresiva: preciso en micro-movimientos, explosivo al alzar mira rápido
                val speed = hypot(dx, dy)
                val boost = 1f + min(0.55f, (speed / 55f) * (speed / 55f) * 0.45f)
                gx *= boost
                gy *= (boost * 1.08f)
            }
            if (accel) {
                gx *= 1f + min(0.5f, abs(dx) / 80f)
                gy *= 1f + min(0.5f, abs(dy) / 80f)
            }
            vx[id] = clampX(vx[id] + dx * gx)
            vy[id] = clampY(vy[id] + dy * gy)
        } else {
            vx[id] = x; vy[id] = y
        }
        lx[id] = x; ly[id] = y
    }

    private fun clampX(v: Float) = if (sw > 0) v.coerceIn(0f, (sw - 1).toFloat()) else v
    private fun clampY(v: Float) = if (sh > 0) v.coerceIn(0f, (sh - 1).toFloat()) else v

    private fun inject(ev: MotionEvent, action: Int, count: Int, downTime: Long) {
        val props = Array(count) { MotionEvent.PointerProperties() }
        val coords = Array(count) { MotionEvent.PointerCoords() }
        for (k in 0 until count) {
            ev.getPointerProperties(k, props[k])
            ev.getPointerCoords(k, coords[k])
            val id = props[k].id
            if (id in 0..31 && known[id]) { coords[k].x = vx[id]; coords[k].y = vy[id] }
        }
        val out = MotionEvent.obtain(
            downTime, ev.eventTime, action, count, props, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0
        )
        try {
            InputManagerGlobal.getInstance().injectInputEvent(out, 0)
        } finally {
            out.recycle()
        }
    }

    private fun handle(ev: MotionEvent): Boolean {
        if (ev.deviceId <= 0 || (ev.source and InputDevice.SOURCE_TOUCHSCREEN) == 0) return false
        val action = ev.actionMasked
        val ai = ev.actionIndex
        val on = enabled && !paused

        if (action == MotionEvent.ACTION_DOWN) java.util.Arrays.fill(known, false)
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) initPointer(ev, ai)
        if (action == MotionEvent.ACTION_MOVE) for (i in 0 until ev.pointerCount) updatePointer(ev, i)

        if (active && !on) {
            inject(ev, MotionEvent.ACTION_CANCEL, ev.pointerCount, injDownTime)
            active = false
            return true
        }
        if (!active) {
            val id = ev.getPointerId(ai)
            val trigger = on && (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) &&
                id in 0..31 && amp[id]
            if (!trigger) return false
            monitor?.pilferPointers()
            active = true
            injDownTime = ev.eventTime
            for (k in 0 until ev.pointerCount) {
                val a = if (k == 0) MotionEvent.ACTION_DOWN
                else MotionEvent.ACTION_POINTER_DOWN or (k shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                inject(ev, a, k + 1, injDownTime)
            }
            return true
        }

        inject(ev, ev.action, ev.pointerCount, injDownTime)
        when (action) {
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                active = false
                java.util.Arrays.fill(known, false)
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val id = ev.getPointerId(ai)
                if (id in 0..31) known[id] = false
            }
        }
        return true
    }
}
