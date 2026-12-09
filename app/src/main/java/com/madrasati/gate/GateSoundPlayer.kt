package com.madrasati.gate

import android.media.*
import java.util.concurrent.Executors
import kotlin.math.*

object GateSoundPlayer {
    private val exec = Executors.newSingleThreadExecutor()
    @Volatile private var lastErr = 0L
    private data class Step(val hz: Double, val ms: Int, val vol: Double)

    fun playStepTick() = exec.execute { play(listOf(Step(659.25, 70, 0.20)), 0) }
    fun playSuccess() = exec.execute {
        play(listOf(Step(523.25, 120, 0.28), Step(783.99, 220, 0.30)), 25)
    }

    fun playError() {
        val now = System.currentTimeMillis()
        if (now - lastErr < 900L) return
        lastErr = now
        exec.execute { play(listOf(Step(329.63, 130, 0.26), Step(261.63, 210, 0.26)), 35) }
    }
    private fun play(steps: List<Step>, gapMs: Int) {
        val sr = 24000; val gap = sr * gapMs / 1000
        val pcm = ShortArray(steps.sumOf { sr * it.ms / 1000 } + gap * (steps.size - 1).coerceAtLeast(0))
        var off = 0
        steps.forEachIndexed { idx, s ->
            val n = sr * s.ms / 1000; val atk = (sr * 0.012).toInt().coerceAtLeast(1)
            for (i in 0 until n) {
                val t = i.toDouble() / sr
                val env = (if (i < atk) i.toDouble() / atk else 1.0) * exp(-3.2 * i / n)
                val w = 0.85 * sin(2.0 * PI * s.hz * t) + 0.15 * sin(4.0 * PI * s.hz * t)
                pcm[off + i] = (w * env * s.vol * 32767.0).toInt().coerceIn(-32767, 32767).toShort()
            }
            off += n + if (idx < steps.lastIndex) gap else 0
        }
        var tr: AudioTrack? = null
        try {
            val a = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            val f = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
            tr = AudioTrack(a, f, pcm.size * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE)
            tr.write(pcm, 0, pcm.size); tr.play(); Thread.sleep((pcm.size * 1000L / sr) + 60L)
        } catch (_: Throwable) {
        } finally { try { tr?.stop(); tr?.release() } catch (_: Throwable) {} }
    }
}
