package com.rendimax.app.ui

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Motor ligero de sonidos UI futuristas sintetizados en PCM 16-bit (sin archivos MP3 pesados).
 * Cancela cualquier tono previo para no saturar AudioFlinger y libera cada AudioTrack de forma segura.
 */
object SoundFx {
    @Volatile
    var enabled: Boolean = true

    private const val SAMPLE_RATE = 24000
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile
    private var activeJob: Job? = null

    fun playClick() {
        if (!enabled) return
        playTone(listOf(1100.0 to 1450.0), durationMs = 42, volume = 0.16f)
    }

    fun playToggle(on: Boolean) {
        if (!enabled) return
        if (on) {
            playTone(listOf(880.0 to 1360.0), durationMs = 60, volume = 0.19f)
        } else {
            playTone(listOf(900.0 to 580.0), durationMs = 55, volume = 0.16f)
        }
    }

    fun playBoost() {
        if (!enabled) return
        playTone(
            segments = listOf(660.0 to 680.0, 990.0 to 1020.0, 1320.0 to 1380.0),
            durationMs = 140,
            volume = 0.22f
        )
    }

    private fun playTone(segments: List<Pair<Double, Double>>, durationMs: Int, volume: Float) {
        if (segments.isEmpty() || durationMs <= 0) return
        activeJob?.cancel()
        activeJob = scope.launch {
            var track: AudioTrack? = null
            try {
                val totalSamples = (SAMPLE_RATE * durationMs) / 1000
                if (totalSamples <= 0) return@launch
                val samples = ShortArray(totalSamples)
                val segLen = (totalSamples / segments.size).coerceAtLeast(1)
                val attackSamples = ((SAMPLE_RATE * 4) / 1000).coerceAtLeast(1)
                var phase = 0.0

                for (i in 0 until totalSamples) {
                    val segIdx = (i / segLen).coerceAtMost(segments.lastIndex)
                    val localIdx = i - segIdx * segLen
                    val segProgress = (localIdx.toDouble() / segLen.toDouble()).coerceIn(0.0, 1.0)
                    val (fStart, fEnd) = segments[segIdx]
                    val freq = fStart + (fEnd - fStart) * segProgress
                    phase += (2.0 * PI * freq) / SAMPLE_RATE

                    val attack = if (i < attackSamples) i.toDouble() / attackSamples else 1.0
                    val decay = exp(-3.6 * (localIdx.toDouble() / segLen.toDouble()))
                    val env = attack * decay
                    val wave = sin(phase) * 0.85 + sin(phase * 2.0) * 0.15
                    val v = (wave * env * volume * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    samples[i] = v.toShort()
                }

                val byteSize = samples.size * 2
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(SAMPLE_RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(byteSize)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                if (track.state != AudioTrack.STATE_INITIALIZED) return@launch
                val written = track.write(samples, 0, samples.size)
                if (written <= 0) return@launch
                track.play()
                delay(durationMs + 60L)
            } catch (_: Throwable) {
                // Silenciar si el audio del dispositivo está bloqueado o ocupado
            } finally {
                try {
                    if (track?.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        track.stop()
                    }
                } catch (_: Throwable) {
                }
                try {
                    track?.release()
                } catch (_: Throwable) {
                }
            }
        }
    }
}
