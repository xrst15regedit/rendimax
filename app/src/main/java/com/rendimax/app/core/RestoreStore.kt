package com.rendimax.app.core

import android.content.Context

/**
 * Guarda el valor original de cada ajuste que la app modifica (settings, resolución,
 * DPI, saturación, game_overlay, modos de juego, rendimiento fijo, Wi-Fi baja latencia)
 * para poder restaurar el teléfono a su estado original con un solo botón.
 */
class RestoreStore(ctx: Context) {
    private val p = ctx.getSharedPreferences("restore", Context.MODE_PRIVATE)

    private val NULL = "__NULL__"

    fun saveSetting(ns: String, key: String, original: String?) {
        val k = "s|$ns|$key"
        if (!p.contains(k)) p.edit().putString(k, original ?: NULL).apply()
    }

    /** (namespace, key, valorOriginal?) */
    fun allSettings(): List<Triple<String, String, String?>> =
        p.all.filterKeys { it.startsWith("s|") }.mapNotNull { (k, v) ->
            val parts = k.split("|")
            if (parts.size != 3) null
            else Triple(parts[1], parts[2], (v as String).takeIf { it != NULL })
        }

    fun clearSettings() {
        val e = p.edit()
        p.all.keys.filter { it.startsWith("s|") }.forEach { e.remove(it) }
        e.apply()
    }

    fun addToSet(name: String, value: String) {
        val cur = p.getStringSet(name, emptySet()).orEmpty().toMutableSet()
        cur += value
        p.edit().putStringSet(name, cur).apply()
    }

    fun getSet(name: String): Set<String> = p.getStringSet(name, emptySet()).orEmpty()

    fun clearSet(name: String) = p.edit().remove(name).apply()

    fun setFlag(name: String, v: Boolean) = p.edit().putBoolean("f|$name", v).apply()
    fun getFlag(name: String): Boolean = p.getBoolean("f|$name", false)

    fun hasPending(): Boolean =
        p.all.keys.any { it.startsWith("s|") || (it.startsWith("f|") && p.getBoolean(it, false)) } ||
            getSet(SET_GAME_MODES).isNotEmpty() ||
            getSet(SET_GAME_OVERLAYS).isNotEmpty() ||
            getSet(SET_RESTRICTED).isNotEmpty() ||
            getSet(SET_FROZEN_APPS).isNotEmpty() ||
            getSet(SET_APPOPS_LOCKED).isNotEmpty()

    companion object {
        const val SET_GAME_MODES = "game_modes"
        const val SET_GAME_OVERLAYS = "game_overlays"
        const val SET_RESTRICTED = "restricted_apps"
        const val SET_FROZEN_APPS = "frozen_apps"
        const val SET_APPOPS_LOCKED = "appops_locked"
        const val FLAG_FIXED_PERF = "fixed_perf"
        const val FLAG_WM_SIZE = "wm_size"
        const val FLAG_WM_DENSITY = "wm_density"
        const val FLAG_SATURATION = "saturation"
        const val FLAG_MSAA = "msaa"
        const val FLAG_WIFI_LOW_LATENCY = "wifi_low_latency"
        const val FLAG_BYPASS_CHARGING = "bypass_charging"
        const val FLAG_NET_RESTRICT = "net_restrict"
        const val FLAG_BLURS_OFF = "blurs_off"
        const val FLAG_MAX_CACHED = "max_cached"
        const val FLAG_OVERDRIVE = "overdrive"
        const val FLAG_FAST_CHARGE = "fast_charge"
        const val FLAG_BATTERY_LONGEVITY = "battery_longevity"
        const val FLAG_DEVICE_IDLE = "device_idle"
        const val FLAG_ADRENO_CFG = "adreno_cfg"
        const val FLAG_GPU_TEXTURE_LAYER = "gpu_texture_layer"
        const val FLAG_ANGLE_TEXTURE = "angle_texture"
        const val FLAG_ROTATION_LOCK = "rotation_lock"
        const val FLAG_COOL_MODE = "cool_mode"
        const val SET_PROTECTED_APPS = "protected_apps"
    }
}
