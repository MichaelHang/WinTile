package com.wintile.app.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import com.wintile.core.WinResult
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// ============================================================
// Sound Engine — AudioTrack synthesis (no asset files).
// Port of src/audio/soundManager.ts: all sounds are generated
// procedurally so the app ships zero audio bytes.
// ============================================================

class AudioEngine {

    private val sampleRate = 44100
    private val masterVolume = 0.5f

    @Volatile
    private var enabled = true

    private var track: AudioTrack? = null

    private fun ensureTrack(): AudioTrack? = try {
        track ?: run {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_FLOAT,
            )
            val buf = maxOf(minBuf, sampleRate / 4) // 250ms internal buffer
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(buf * 4)
                .setSessionId(AudioManager.AUDIO_SESSION_ID_GENERATE)
                .build()
                .also { it.play(); track = it }
        }
    } catch (_: Exception) {
        null
    }

    /** Keep in sync with the mute setting. */
    fun setSoundEnabled(enabled: Boolean) {
        this.enabled = enabled
    }

    fun release() {
        track?.release()
        track = null
    }

    // ── Mix helpers ──────────────────────────────────────────
    // Each play* function renders all of its voices into one float
    // buffer (seconds → samples), then queues it on the AudioTrack.

    private fun mixBuffer(durationSec: Double): Mix = Mix(FloatArray((durationSec * sampleRate).toInt() + 1), sampleRate)

    private class Mix(val data: FloatArray, val sr: Int) {
        var writePos = 0

        /** Trim to the actual sound end (+30ms tail) so queued sounds don't drift apart. */
        fun finishAndPlay(): FloatArray {
            val end = (writePos + 0.03 * sr).toInt().coerceAtMost(data.size)
            val out = data.copyOf(end)
            for (i in out.indices) {
                out[i] = out[i].coerceIn(-1f, 1f)
            }
            return out
        }
    }

    /** Exponential envelope like WebAudio exponentialRampToValueAtTime. */
    private fun expEnv(t: Double, attackEnd: Double, attackFrom: Double, peak: Double, decayEnd: Double, decayFloor: Double): Double = when {
        t <= attackEnd -> attackFrom * Math.pow(peak / attackFrom, if (attackEnd > 0) t / attackEnd else 1.0)
        t >= decayEnd -> decayFloor
        else -> peak * Math.pow(decayFloor / peak, (t - attackEnd) / (decayEnd - attackEnd))
    }

    // ── low-level voices ─────────────────────────────────────

    private fun Mix.tone(freq: Double, start: Double, dur: Double, triangle: Boolean, peak: Double) {
        val s0 = (start * sr).toInt()
        val n = (dur * sr).toInt()
        val attackSamples = 0.008 * dur
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / sr
            val env = expEnv(t, 0.008, 0.0001, peak, dur, 0.0001)
            phase += 2 * PI * freq / sr
            val v = if (!triangle) {
                sin(phase)
            } else {
                // WebAudio-style triangle: 4*|frac(phase) - 0.5| - 1
                val frac = (phase / (2 * PI)) % 1.0
                4 * kotlin.math.abs(frac - 0.5) - 1
            }
            val idx = s0 + i
            if (idx in data.indices) data[idx] += (v * env).toFloat()
        }
        if (s0 + n > writePos) writePos = s0 + n
        attackSamples // (unused guard)
    }

    private fun Mix.toneWithVibrato(
        freq: Double,
        start: Double,
        dur: Double,
        peak: Double,
        vibratoRate: Double = 5.0,
        vibratoDepth: Double = 10.0,
    ) {
        val s0 = (start * sr).toInt()
        val n = (dur * sr).toInt()
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / sr
            val env = expEnv(t, 0.008, 0.0001, peak, dur, 0.0001)
            val fInst = freq + vibratoDepth * sin(2 * PI * vibratoRate * t)
            phase += 2 * PI * fInst / sr
            val idx = s0 + i
            if (idx in data.indices) data[idx] += (sin(phase) * env).toFloat()
        }
        if (s0 + n > writePos) writePos = s0 + n
    }

    /** A short bandpass-filtered-noise burst — the "tile on the table" clack. */
    private fun Mix.clack(start: Double, dur: Double, filterFreq: Double, peak: Double, q: Double = 1.0) {
        val s0 = (start * sr).toInt()
        val n = (dur * sr).toInt()

        // RBJ biquad bandpass (constant 0 dB peak gain)
        val w0 = 2 * PI * filterFreq / sr
        val alpha = sin(w0) / (2 * q)
        val a0 = 1 + alpha
        val b0 = alpha / a0
        val b2 = -alpha / a0
        val a1 = -2 * kotlin.math.cos(w0) / a0
        val a2 = (1 - alpha) / a0

        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0

        for (i in 0 until n) {
            val t = i.toDouble() / sr
            // WebAudio clack starts at peak and decays exponentially
            val env = peak * Math.pow(0.0001 / peak, t / dur)
            val x = Random.nextDouble() * 2 - 1
            val y = b0 * x + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x
            y2 = y1; y1 = y
            val idx = s0 + i
            if (idx in data.indices) data[idx] += (y * env).toFloat()
        }
        if (s0 + n > writePos) writePos = s0 + n
    }

    /** A soft whoosh sound for tile sliding (lowpass sweep 2000 → 500 Hz). */
    private fun Mix.whoosh(start: Double, dur: Double) {
        val s0 = (start * sr).toInt()
        val n = (dur * sr).toInt()
        var lpState = 0.0

        for (i in 0 until n) {
            val t = i.toDouble() / sr
            val env = expEnv(t, dur * 0.3, 0.0001, 0.08, dur, 0.0001)
            val fc = 2000.0 * Math.pow(500.0 / 2000.0, t / dur)
            val alpha = 1 - exp(-2 * PI * fc / sr)
            val x = Random.nextDouble() * 2 - 1
            lpState += alpha * (x - lpState)
            val idx = s0 + i
            if (idx in data.indices) data[idx] += (lpState * env).toFloat()
        }
        if (s0 + n > writePos) writePos = s0 + n
    }

    /** A rising chime for positive events. */
    private fun Mix.chime(start: Double, freq1: Double, freq2: Double) {
        val s0 = (start * sr).toInt()
        val n = (0.22 * sr).toInt()
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / sr
            val env = expEnv(t, 0.03, 0.0001, 0.15, 0.2, 0.0001)
            val fInst = if (t < 0.15) freq1 * Math.pow(freq2 / freq1, t / 0.15) else freq2
            phase += 2 * PI * fInst / sr
            val idx = s0 + i
            if (idx in data.indices) data[idx] += (sin(phase) * env).toFloat()
        }
        if (s0 + n > writePos) writePos = s0 + n
    }

    // ── game sounds ──────────────────────────────────────────

    private suspend fun play(build: (Mix) -> Unit) {
        if (!enabled) return
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                val t = ensureTrack() ?: return@withContext
                val mix = mixBuffer(2.0)
                build(mix)
                val data = mix.finishAndPlay()
                // scale by master volume
                for (i in data.indices) data[i] = data[i] * masterVolume
                t.write(data, 0, data.size, AudioTrack.WRITE_BLOCKING)
            }
        }
    }

    private val writeMutex = Mutex()

    suspend fun playDiscard() = play {
        val f = 1900.0 + Random.nextDouble() * 400 // slight pitch variety
        it.clack(0.0, 0.09, f, 0.28, 1.2)
        it.tone(170.0, 0.0, 0.07, triangle = false, peak = 0.12)
    }

    suspend fun playDraw() = play {
        it.whoosh(0.0, 0.08)
        it.clack(0.03, 0.05, 2600 + Random.nextDouble() * 300, 0.07, 1.0)
    }

    suspend fun playPong() = play {
        it.clack(0.0, 0.1, 1700.0, 0.32, 1.2)
        it.clack(0.06, 0.1, 1500.0, 0.28, 1.2)
        it.tone(200.0, 0.0, 0.1, triangle = false, peak = 0.15)
        it.chime(0.1, 800.0, 1200.0) // Rising chime for pong
    }

    suspend fun playChi() = play {
        for (i in 0 until 3) {
            it.clack(i * 0.045, 0.06, 2300.0 - i * 200, 0.22, 1.0)
        }
        it.chime(0.15, 600.0, 900.0) // Rising chime for chi
    }

    suspend fun playKong() = play {
        it.clack(0.0, 0.14, 850.0, 0.4, 0.9)
        it.tone(120.0, 0.0, 0.16, triangle = false, peak = 0.25)
        it.tone(240.0, 0.02, 0.12, triangle = true, peak = 0.12)
        // Dramatic descending tone for kong
        it.tone(400.0, 0.05, 0.2, triangle = false, peak = 0.15)
        it.tone(300.0, 0.1, 0.15, triangle = false, peak = 0.1)
    }

    suspend fun playHu() = play {
        // Grand arpeggio
        val notes = listOf(523.25, 659.25, 783.99, 1046.5) // C5 E5 G5 C6
        notes.forEachIndexed { i, n ->
            it.tone(n, i * 0.08, 0.6, triangle = false, peak = 0.22)
            it.tone(n * 2, i * 0.08, 0.3, triangle = true, peak = 0.05)
        }
        // Shimmer effect
        for (i in 0 until 4) {
            it.clack(0.32 + i * 0.05, 0.15, 5000.0 + i * 500, 0.08, 0.5)
        }
        // Final chord
        it.tone(523.25, 0.5, 0.8, triangle = false, peak = 0.18)
        it.tone(659.25, 0.5, 0.8, triangle = false, peak = 0.18)
        it.tone(783.99, 0.5, 0.8, triangle = false, peak = 0.18)
    }

    suspend fun playHuLuxury() = play {
        // Even grander arpeggio for luxury win
        val notes = listOf(523.25, 659.25, 783.99, 1046.5, 1318.51, 1567.98) // C5 to G6
        notes.forEachIndexed { i, n ->
            it.toneWithVibrato(n, i * 0.06, 0.8, peak = 0.25, vibratoRate = 6.0, vibratoDepth = 15.0)
            it.tone(n * 2, i * 0.06, 0.4, triangle = true, peak = 0.06)
        }
        // Extra sparkles
        for (i in 0 until 6) {
            it.clack(0.4 + i * 0.04, 0.2, 6000.0 + i * 300, 0.1, 0.4)
        }
        // Final chord with sustain
        it.tone(523.25, 0.65, 1.2, triangle = false, peak = 0.2)
        it.tone(659.25, 0.65, 1.2, triangle = false, peak = 0.2)
        it.tone(783.99, 0.65, 1.2, triangle = false, peak = 0.2)
        it.tone(1046.5, 0.65, 1.2, triangle = false, peak = 0.15)
    }

    suspend fun playPass() = play {
        it.tone(300.0, 0.0, 0.05, triangle = false, peak = 0.04)
    }

    suspend fun playClick() = play {
        it.clack(0.0, 0.03, 3200.0, 0.15, 1.0)
    }

    /** Round start: a short rising two-note "ready" cue. */
    suspend fun playRoundStart() = play {
        it.tone(392.0, 0.0, 0.16, triangle = false, peak = 0.16) // G4
        it.tone(587.33, 0.12, 0.22, triangle = false, peak = 0.18) // D5
        it.clack(0.12, 0.05, 3000.0, 0.06, 1.0)
    }

    /** Round end / draw: a soft, neutral low tone. */
    suspend fun playRoundEnd() = play {
        it.tone(330.0, 0.0, 0.35, triangle = false, peak = 0.14)
        it.tone(247.0, 0.04, 0.4, triangle = true, peak = 0.07)
    }

    /** 财飘 (fortune float) — an exciting bright arpeggio + sparkle. */
    suspend fun playCaiPiao() = play {
        val notes = listOf(659.25, 880.0, 1108.73, 1318.51) // E5 A5 C#6 E6
        notes.forEachIndexed { i, n ->
            it.toneWithVibrato(n, i * 0.06, 0.5, peak = 0.22, vibratoRate = 7.0, vibratoDepth = 12.0)
            it.tone(n * 2, i * 0.06, 0.25, triangle = true, peak = 0.05)
        }
        // Extra sparkle
        for (i in 0 until 3) {
            it.clack(0.3 + i * 0.04, 0.2, 6000.0 + i * 500, 0.12, 0.5)
        }
    }

    /** 杠爆 (kong + bao tou) — dramatic double hit. */
    suspend fun playGangBao() = play {
        // Kong part
        it.clack(0.0, 0.14, 850.0, 0.4, 0.9)
        it.tone(120.0, 0.0, 0.16, triangle = false, peak = 0.25)
        // Bao tou part
        it.clack(0.2, 0.1, 1700.0, 0.35, 1.2)
        it.tone(200.0, 0.2, 0.12, triangle = false, peak = 0.18)
        // Rising excitement
        it.tone(400.0, 0.35, 0.2, triangle = false, peak = 0.15)
        it.tone(600.0, 0.4, 0.25, triangle = false, peak = 0.12)
    }

    /** 清一色 (pure one suit) — elegant ascending scale. */
    suspend fun playQingYiSe() = play {
        val scale = listOf(523.25, 587.33, 659.25, 783.99, 880.0, 1046.5) // C5 to C6
        scale.forEachIndexed { i, n ->
            it.tone(n, i * 0.08, 0.4, triangle = false, peak = 0.2)
        }
        // Final chord
        it.tone(523.25, 0.5, 0.6, triangle = false, peak = 0.18)
        it.tone(659.25, 0.5, 0.6, triangle = false, peak = 0.18)
        it.tone(1046.5, 0.5, 0.6, triangle = false, peak = 0.15)
    }

    /** Map a game event kind to its sound. */
    suspend fun playForEvent(kind: String) {
        when (kind) {
            "discard" -> playDiscard()
            "draw" -> playDraw()
            "chi" -> playChi()
            "pong" -> playPong()
            "hu" -> playHu()
            "pass" -> playPass()
            "round_start" -> playRoundStart()
            "round_end" -> playRoundEnd()
            "caiPiao" -> playCaiPiao()
            "gangBao" -> playGangBao()
            "qingYiSe" -> playQingYiSe()
            "huLuxury" -> playHuLuxury()
            else -> {
                // kong / mingkong / ankong / jiagang (加杠 contains "gang", not "kong")
                if (kind == "jiagang" || kind.contains("kong")) playKong()
            }
        }
    }

    /** Play sound for specific win types. */
    suspend fun playForWinType(winResult: WinResult) {
        when {
            winResult.isLuxury -> playHuLuxury()
            winResult.isQingYiSe -> playQingYiSe()
            winResult.isGangBao -> playGangBao()
            winResult.isCaiPiao -> playCaiPiao()
            else -> playHu()
        }
    }
}
