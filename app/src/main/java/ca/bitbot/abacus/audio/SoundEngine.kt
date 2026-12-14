package ca.bitbot.abacus.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import ca.bitbot.abacus.core.NUM_SUBCOLS
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Procedurally synthesized tactile sounds (port of the desktop SDL sound engine).
 *
 * All clips are rendered once up front. A single mixer thread streams them through a
 * low-latency float AudioTrack, and sleeps with the track stopped while nothing plays.
 */
class SoundEngine(private val sampleRate: Int = 44_100) {

    @Volatile
    var muted: Boolean = false

    private val beadClicks: Array<FloatArray> =
        Array(NUM_SUBCOLS) { s -> synthWoodClick(640f - s * 22f, 0.045f, 0.28f) }
    private val clearThud = synthClayThud(340f, 0.042f, 0.22f)
    private val exchangeChime = synthTwoNote(523.25f, 783.99f, 0.24f)
    private val borrowChime = synthTwoNote(587.33f, 392.00f, 0.22f)
    private val radixClick = synthWoodClick(880f, 0.032f, 0.18f)

    private class Voice(val samples: FloatArray, var pos: Int = 0)

    private val lock = ReentrantLock()
    private val wake = lock.newCondition()
    private val voices = ArrayList<Voice>(MAX_VOICES)
    private var track: AudioTrack? = null
    private var thread: Thread? = null
    @Volatile
    private var running = false

    fun playBeadClick(subcol: Int) = trigger(beadClicks[subcol.coerceIn(0, NUM_SUBCOLS - 1)])
    fun playClear() = trigger(clearThud)
    fun playExchange() = trigger(exchangeChime)
    fun playBorrow() = trigger(borrowChime)
    fun playRadixMove() = trigger(radixClick)

    fun start() {
        if (running) return
        val t = try {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT,
            )
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .setBufferSizeInBytes(maxOf(minBuf, BLOCK_FRAMES * 4 * 2))
                .build()
        } catch (e: Exception) {
            Log.w(TAG, "Audio unavailable", e)
            return
        }
        if (t.state != AudioTrack.STATE_INITIALIZED) {
            t.release()
            return
        }
        track = t
        running = true
        thread = Thread(::mixLoop, "abacus-audio").apply {
            priority = Thread.MAX_PRIORITY
            isDaemon = true
            start()
        }
    }

    fun release() {
        running = false
        lock.withLock { wake.signalAll() }
        thread?.join(500)
        thread = null
        track?.release()
        track = null
    }

    private fun trigger(samples: FloatArray) {
        if (muted || !running) return
        lock.withLock {
            if (voices.size >= MAX_VOICES) voices.removeAt(0) // drop the oldest
            voices.add(Voice(samples))
            wake.signalAll()
        }
    }

    private fun mixLoop() {
        val t = track ?: return
        val block = FloatArray(BLOCK_FRAMES)
        var playing = false
        var silentBlocks = TAIL_BLOCKS // start idle
        while (running) {
            lock.withLock {
                while (running && voices.isEmpty() && silentBlocks >= TAIL_BLOCKS) {
                    if (playing) {
                        t.stop() // plays out what is buffered, then stops
                        playing = false
                    }
                    wake.awaitUninterruptibly()
                }
                block.fill(0f)
                if (muted) voices.clear()
                val it = voices.iterator()
                while (it.hasNext()) {
                    val v = it.next()
                    val n = minOf(BLOCK_FRAMES, v.samples.size - v.pos)
                    for (i in 0 until n) block[i] += v.samples[v.pos + i]
                    v.pos += n
                    if (v.pos >= v.samples.size) it.remove()
                }
                silentBlocks = if (voices.isEmpty()) silentBlocks + 1 else 0
            }
            if (!running) break
            for (i in block.indices) block[i] = block[i].coerceIn(-0.85f, 0.85f)
            if (!playing) {
                t.play()
                playing = true
            }
            t.write(block, 0, BLOCK_FRAMES, AudioTrack.WRITE_BLOCKING)
        }
        if (playing) t.stop()
    }

    // --- Synthesis (identical formulas to the desktop version) ---

    private fun synthWoodClick(baseFreq: Float, durSec: Float, amp: Float): FloatArray {
        val n = (sampleRate * durSec).toInt()
        val buf = FloatArray(n)
        var rng = 0x12345678
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            rng = rng * 1664525 + 1013904223
            val noise = (rng and 0xFFFF) / 32768f - 1f
            val click = noise * exp(-t * 320f) * 0.45f
            val body = (sin(TWO_PI * baseFreq * t) + 0.45f * sin(TWO_PI * (baseFreq * 2.18f) * t)) *
                exp(-t * 85f)
            buf[i] = amp * (click + 0.65f * body)
        }
        return buf
    }

    private fun synthClayThud(baseFreq: Float, durSec: Float, amp: Float): FloatArray {
        val n = (sampleRate * durSec).toInt()
        val buf = FloatArray(n)
        var rng = 0x9E3779B9.toInt()
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            rng = rng * 1664525 + 1013904223
            val noise = (rng and 0xFFFF) / 32768f - 1f
            val tap = noise * exp(-t * 240f) * 0.28f
            val pitch = baseFreq * (1f + 0.25f * exp(-t * 90f))
            val thud = sin(TWO_PI * pitch * t) * exp(-t * 52f)
            buf[i] = amp * (tap + 0.8f * thud)
        }
        return buf
    }

    private fun synthTwoNote(f1: Float, f2: Float, amp: Float): FloatArray {
        val n = (sampleRate * 0.13f).toInt()
        val buf = FloatArray(n)
        val split = (sampleRate * 0.048f).toInt()
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val v1 = sin(TWO_PI * f1 * t) * exp(-t * 48f)
            var v2 = 0f
            if (i >= split) {
                val t2 = (i - split).toFloat() / sampleRate
                v2 = (sin(TWO_PI * f2 * t2) + 0.25f * sin(TWO_PI * (f2 * 2f) * t2)) * exp(-t2 * 36f)
            }
            buf[i] = amp * (0.65f * v1 + 0.85f * v2)
        }
        return buf
    }

    private companion object {
        const val TAG = "SoundEngine"
        const val MAX_VOICES = 8
        const val BLOCK_FRAMES = 256
        const val TAIL_BLOCKS = 4
        const val TWO_PI = (2.0 * PI).toFloat()
    }
}
