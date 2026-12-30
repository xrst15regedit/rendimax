package com.rendimax.app.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Sonidos UI audibles: genera WAV 44.1 kHz en cache y los reproduce con SoundPool por el
 * stream de MEDIA (USAGE_GAME), que es el que el usuario escucha. Respaldo AudioTrack con
 * limite de concurrencia si el SoundPool aun no termino de cargar.
 */
object SoundFx {
    @Volatile
    var enabled: Boolean = true

    private const val RATE = 44100
    @Volatile private var pool: SoundPool? = null
    private val ids = IntArray(4) // 0 click, 1 on, 2 off, 3 boost
    private val loadedIds = ConcurrentHashMap.newKeySet<Int>()
    private val activeFallbacks = AtomicInteger(0)
    @Volatile private var inited = false

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private class Spec(val ms: Int, val segs: List<Pair<Double, Double>>, val vol: Float)

    private val specs = listOf(
        Spec(85, listOf(1500.0 to 1900.0), 0.80f),
        Spec(115, listOf(780.0 to 1000.0, 1170.0 to 1500.0), 0.80f),
        Spec(105, listOf(1000.0 to 760.0, 700.0 to 520.0), 0.78f),
        Spec(240, listOf(660.0 to 680.0, 990.0 to 1020.0, 1320.0 to 1480.0), 0.85f)
    )

    fun init(context: Context) {
        synchronized(this) {
            if (inited) return
            inited = true
        }
        val appCtx = context.applicationContext
        thread(name = "vortex-sfx-init", isDaemon = true) {
            try {
                val sp = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(attrs).build()
                sp.setOnLoadCompleteListener { _, sid, status ->
                    if (status == 0) loadedIds.add(sid)
                }
                val names = listOf("click", "on", "off", "boost")
                specs.forEachIndexed { i, s ->
                    val f = File(appCtx.cacheDir, "vortex_sfx_${names[i]}_v2.wav")
                    if (!f.exists() || f.length() < 100) writeWav(f, s)
                    ids[i] = sp.load(f.absolutePath, 1)
                }
                pool = sp
            } catch (_: Throwable) {
            }
        }
    }

    fun playClick() = play(0)
    fun playToggle(on: Boolean) = play(if (on) 1 else 2)
    fun playBoost() = play(3)

    private fun play(i: Int) {
        if (!enabled) return
        val sp = pool
        val sid = ids[i]
        if (sp != null && sid != 0 && loadedIds.contains(sid)) {
            sp.play(sid, 1f, 1f, 1, 0, 1f)
        } else {
            fallback(specs[i])
        }
    }

    private fun synth(s: Spec): ShortArray {
        val n = RATE * s.ms / 1000
        val out = ShortArray(n)
        val segLen = (n / s.segs.size).coerceAtLeast(1)
        var phase = 0.0
        val attack = (RATE * 0.004).toInt().coerceAtLeast(1)
        for (i in 0 until n) {
            val si = (i / segLen).coerceAtMost(s.segs.lastIndex)
            val li = i - si * segLen
            val p = li.toDouble() / segLen
            val (f0, f1) = s.segs[si]
            phase += 2.0 * PI * (f0 + (f1 - f0) * p) / RATE
            val env = (if (i < attack) i.toDouble() / attack else 1.0) * exp(-2.6 * p)
            val w = sin(phase) * 0.7 + sin(phase * 2) * 0.2 + sin(phase * 3) * 0.1
            out[i] = (w * env * s.vol * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767).toShort()
        }
        return out
    }

    private fun writeWav(f: File, s: Spec) {
        val pcm = synth(s)
        RandomAccessFile(f, "rw").use { r ->
            r.setLength(0)
            val dataLen = pcm.size * 2
            fun i32(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())
            fun i16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
            r.writeBytes("RIFF"); r.write(i32(36 + dataLen)); r.writeBytes("WAVEfmt ")
            r.write(i32(16)); r.write(i16(1)); r.write(i16(1)); r.write(i32(RATE)); r.write(i32(RATE * 2)); r.write(i16(2)); r.write(i16(16))
            r.writeBytes("data"); r.write(i32(dataLen))
            val bb = ByteArray(dataLen)
            pcm.forEachIndexed { k, v -> bb[k * 2] = v.toByte(); bb[k * 2 + 1] = (v.toInt() shr 8).toByte() }
            r.write(bb)
        }
    }

    private fun fallback(s: Spec) {
        if (activeFallbacks.incrementAndGet() > 3) {
            activeFallbacks.decrementAndGet()
            return
        }
        thread(isDaemon = true) {
            var track: AudioTrack? = null
            try {
                val pcm = synth(s)
                track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(
                        AudioFormat.Builder().setSampleRate(RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                if (track.state != AudioTrack.STATE_INITIALIZED) return@thread
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(s.ms + 160L)
            } catch (_: Throwable) {
            } finally {
                try { track?.release() } catch (_: Throwable) {}
                activeFallbacks.decrementAndGet()
            }
        }
    }
}
