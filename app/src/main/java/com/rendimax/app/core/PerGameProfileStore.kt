package com.rendimax.app.core

import android.content.Context
import java.nio.charset.StandardCharsets
import java.util.Base64
import org.json.JSONObject

data class GameProfile(
    val pkg: String,
    val textureEnabled: Boolean = false,
    val textureLevel: TextureLevel = TextureLevel.BLOCKS,
    val sharpPixels: Boolean = true,
    val steppedLod: Boolean = false,
    val sensX: Float = 1.0f,
    val sensY: Float = 1.0f,
    val antiJitter: Boolean = true,
    val curveMode: Int = 0, // 0 = Lineal, 1 = Progresiva
    val resolutionScale: Float = 1.0f,
    val fpsCap: Int = 0
)

data class VortexShareConfig(
    val textureEnabled: Boolean,
    val textureLevel: String,
    val sharpPixels: Boolean,
    val steppedLod: Boolean,
    val sensX: Int,
    val sensY: Int,
    val hudSensX: Float,
    val hudSensY: Float,
    val antiJitter: Boolean,
    val curveMode: Int,
    val focusCxFrac: Float,
    val focusCyFrac: Float,
    val focusR: Int,
    val crosshairStyle: Int,
    val crosshairColorIdx: Int,
    val crosshairSize: Int,
    val crosshairOpacity: Int,
    val themeId: String
)

/**
 * Almacena perfiles independientes por juego (Textura ANGLE, Sensibilidad X/Y, Curva,
 * Anti-Jitter, Resolución y FPS) y permite exportar/importar la configuración completa
 * en un código compartible `VTX1:...`.
 */
class PerGameProfileStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("game_profiles", Context.MODE_PRIVATE)

    fun save(profile: GameProfile) {
        val j = JSONObject().apply {
            put("pkg", profile.pkg)
            put("texOn", profile.textureEnabled)
            put("texLv", profile.textureLevel.name)
            put("sharp", profile.sharpPixels)
            put("step", profile.steppedLod)
            put("sx", profile.sensX.toDouble())
            put("sy", profile.sensY.toDouble())
            put("aj", profile.antiJitter)
            put("cv", profile.curveMode)
            put("res", profile.resolutionScale.toDouble())
            put("fps", profile.fpsCap)
        }
        prefs.edit().putString("p_${profile.pkg}", j.toString()).apply()
    }

    fun get(pkg: String): GameProfile? {
        val raw = prefs.getString("p_$pkg", null) ?: return null
        return try {
            val j = JSONObject(raw)
            GameProfile(
                pkg = pkg,
                textureEnabled = j.optBoolean("texOn", false),
                textureLevel = runCatching { TextureLevel.valueOf(j.optString("texLv", "BLOCKS")) }
                    .getOrDefault(TextureLevel.BLOCKS),
                sharpPixels = j.optBoolean("sharp", true),
                steppedLod = j.optBoolean("step", false),
                sensX = j.optDouble("sx", 1.0).toFloat().coerceIn(0.5f, 5.0f),
                sensY = j.optDouble("sy", 1.0).toFloat().coerceIn(0.5f, 5.0f),
                antiJitter = j.optBoolean("aj", true),
                curveMode = j.optInt("cv", 0).coerceIn(0, 1),
                resolutionScale = j.optDouble("res", 1.0).toFloat().coerceIn(0.45f, 1.0f),
                fpsCap = j.optInt("fps", 0)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun allSavedPackages(): Set<String> =
        prefs.all.keys.filter { it.startsWith("p_") }.map { it.removePrefix("p_") }.toSet()

    fun delete(pkg: String) {
        prefs.edit().remove("p_$pkg").apply()
    }

    companion object {
        private const val PREFIX = "VTX1:"

        fun encodeShareCode(cfg: VortexShareConfig): String {
            val j = JSONObject().apply {
                put("te", cfg.textureEnabled)
                put("tl", cfg.textureLevel)
                put("sh", cfg.sharpPixels)
                put("st", cfg.steppedLod)
                put("sx", cfg.sensX)
                put("sy", cfg.sensY)
                put("hx", cfg.hudSensX.toDouble())
                put("hy", cfg.hudSensY.toDouble())
                put("aj", cfg.antiJitter)
                put("cv", cfg.curveMode)
                put("fx", cfg.focusCxFrac.toDouble())
                put("fy", cfg.focusCyFrac.toDouble())
                put("fr", cfg.focusR)
                put("cs", cfg.crosshairStyle)
                put("cc", cfg.crosshairColorIdx)
                put("cz", cfg.crosshairSize)
                put("co", cfg.crosshairOpacity)
                put("th", cfg.themeId)
            }
            val bytes = j.toString().toByteArray(StandardCharsets.UTF_8)
            val b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
            return "$PREFIX$b64"
        }

        fun decodeShareCode(code: String): VortexShareConfig? {
            val trimmed = code.trim()
            if (!trimmed.startsWith(PREFIX)) return null
            return try {
                val payload = trimmed.removePrefix(PREFIX)
                val jsonStr = String(Base64.getUrlDecoder().decode(payload), StandardCharsets.UTF_8)
                val j = JSONObject(jsonStr)
                VortexShareConfig(
                    textureEnabled = j.optBoolean("te", false),
                    textureLevel = j.optString("tl", "BLOCKS"),
                    sharpPixels = j.optBoolean("sh", true),
                    steppedLod = j.optBoolean("st", false),
                    sensX = j.optInt("sx", 125).coerceIn(50, 2000),
                    sensY = j.optInt("sy", 135).coerceIn(50, 2000),
                    hudSensX = j.optDouble("hx", 1.0).toFloat().coerceIn(0.5f, 5.0f),
                    hudSensY = j.optDouble("hy", 1.0).toFloat().coerceIn(0.5f, 5.0f),
                    antiJitter = j.optBoolean("aj", true),
                    curveMode = j.optInt("cv", 0).coerceIn(0, 1),
                    focusCxFrac = j.optDouble("fx", 0.82).toFloat().coerceIn(0.05f, 0.95f),
                    focusCyFrac = j.optDouble("fy", 0.50).toFloat().coerceIn(0.05f, 0.95f),
                    focusR = j.optInt("fr", 140).coerceIn(20, 360),
                    crosshairStyle = j.optInt("cs", 1).coerceIn(0, 5),
                    crosshairColorIdx = j.optInt("cc", 0).coerceIn(0, 5),
                    crosshairSize = j.optInt("cz", 50).coerceIn(10, 100),
                    crosshairOpacity = j.optInt("co", 100).coerceIn(20, 100),
                    themeId = j.optString("th", "WINTER_ICE")
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}
