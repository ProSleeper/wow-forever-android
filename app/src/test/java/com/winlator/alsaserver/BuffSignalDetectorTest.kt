package com.winlator.alsaserver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.sin

/**
 * The BuffQuit add-on's signal (buffquit/signal.wav, a copy of the add-on's tools/signal.wav, 44.1 kHz mono),
 * played the way the add-on does: 1 s of silence, then once every 2 seconds. Mirrors `tests()` in bqsignal.py.
 */
class BuffSignalDetectorTest {
    private val rate = 44100

    private fun signalWav(): FloatArray {
        val bytes = javaClass.classLoader!!.getResourceAsStream("buffquit/signal.wav")!!.use { it.readBytes() }
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(rate, b.getInt(24))
        assertEquals(1, b.getShort(22).toInt())
        var p = 12
        while (p + 8 <= bytes.size) {
            val id = String(bytes, p, 4, Charsets.US_ASCII)
            val size = b.getInt(p + 4)
            if (id == "data") return FloatArray(size / 2) { b.getShort(p + 8 + it * 2) / 32768f }
            p += 8 + size
        }
        error("no data chunk")
    }

    private fun addonStream(sig: FloatArray, r: Int, repeats: Int = 3, gain: Float = 1f): FloatArray {
        val out = FloatArray((r * (1.0 + 2.0 * repeats + 1)).toInt())
        for (k in 0 until repeats) {
            val s = (r * (1.0 + 2.0 * k)).toInt()
            for (i in sig.indices) out[s + i] += gain * sig[i]
        }
        return out
    }

    /** Linear resampling, enough to check other output rates. */
    private fun resample(x: FloatArray, from: Int, to: Int): FloatArray = FloatArray((x.size.toLong() * to / from).toInt()) {
        val pos = it.toDouble() * from / to
        val i = pos.toInt()
        val f = (pos - i).toFloat()
        if (i + 1 < x.size) x[i] * (1 - f) + x[i + 1] * f else x[x.size - 1]
    }

    private data class Result(val fired: Boolean, val signals: Int, val at: Double?)

    private fun run(x: FloatArray, r: Int, chunk: Int = 480): Result {
        val d = BuffSignalDetector(r)
        var i = 0
        while (i < x.size) {
            val n = minOf(chunk, x.size - i)
            if (d.feed(x, i, n)) return Result(true, d.signals(), d.seconds())
            i += n
        }
        return Result(false, d.signals(), null)
    }

    @Test
    fun theAddonsSignalTwiceQuitsAtTheSameMomentAsThePythonReference() {
        val r = run(addonStream(signalWav(), rate), rate)
        assertTrue(r.fired)
        assertEquals(2, r.signals)
        // python bqsignal.py's Detector on the same input (chunks of 480) fires at t = 3.61 s.
        assertEquals(3.61, r.at!!, 0.005)
    }

    @Test
    fun aSingleSignalNeverQuits() {
        val r = run(addonStream(signalWav(), rate, repeats = 1), rate)
        assertFalse(r.fired)
        assertEquals(1, r.signals)
    }

    @Test
    fun quietSignalAtFivePercentStillQuits() {
        assertTrue(run(addonStream(signalWav(), rate, gain = 0.05f), rate).fired)
    }

    @Test
    fun otherSampleRatesAndOddChunkSizesWork() {
        val sig = signalWav()
        for (to in listOf(48000, 22050)) {
            val s = resample(sig, rate, to)
            assertTrue("$to Hz", run(addonStream(s, to), to, chunk = 1031).fired)
            assertFalse("$to Hz once", run(addonStream(s, to, repeats = 1), to, chunk = 1031).fired)
        }
    }

    @Test
    fun signalUnderNoiseAndMusicStillQuits() {
        val rnd = Random(1)
        val s = addonStream(signalWav(), rate)
        val noisy = FloatArray(s.size) { s[it] + (rnd.nextGaussian() * 0.05).toFloat() }
        assertTrue(run(noisy, rate).fired)
        val notes = doubleArrayOf(220.0, 330.0, 440.0, 523.0, 660.0, 880.0, 1046.0)
        val music = s.copyOf()
        var k = 0
        while (k < s.size) {
            val fs = DoubleArray(3) { notes[rnd.nextInt(notes.size)] }
            for (i in k until minOf(k + rate / 4, s.size)) {
                for (f in fs) music[i] += (0.13 * sin(2 * PI * f * i / rate)).toFloat()
            }
            k += rate / 4
        }
        assertTrue(run(music, rate).fired)
    }

    @Test
    fun noiseAndOtherTonesNeverQuit() {
        val r = 48000
        val n = r * 30
        val rnd = Random(2)
        assertFalse("noise", run(FloatArray(n) { (rnd.nextGaussian() * 0.2).toFloat() }, r).fired)
        assertFalse("chirp", run(FloatArray(n) { val t = it.toDouble() / r; (0.5 * sin(2 * PI * (500 * t + 100 * t * t))).toFloat() }, r).fired)
        assertFalse("A only", run(FloatArray(n) { (0.5 * sin(2 * PI * BuffSignalDetector.FA * it / r)).toFloat() }, r).fired)
        val tones = doubleArrayOf(BuffSignalDetector.FA, BuffSignalDetector.FB, 1000.0, 1500.0, 2200.0, 3000.0)
        val piece = (r * 0.12).toInt()
        val random = FloatArray(n)
        var k = 0
        while (k < n) {
            val f = tones[rnd.nextInt(tones.size)]
            for (i in k until minOf(k + piece, n)) random[i] = (0.5 * sin(2 * PI * f * i / r)).toFloat()
            k += piece
        }
        assertFalse("random A/B tones", run(random, r).fired)
        assertFalse("silence", run(FloatArray(n), r).fired)
    }

    /** The whole path: stereo S16 buffers through GameAudioTap.offer, with no MotionTap client connected. */
    @Test
    fun gameAudioTapTellsTheListenerOnceWithoutMotionTap() {
        val mono = addonStream(signalWav(), rate)
        val calls = AtomicInteger()
        val latch = CountDownLatch(1)
        GameAudioTap.setBuffListener {
            calls.incrementAndGet()
            latch.countDown()
        }
        try {
            fun play(samples: FloatArray) {
                val frames = 1024
                var i = 0
                while (i < samples.size) {
                    val n = minOf(frames, samples.size - i)
                    val data = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN)
                    for (j in 0 until n) {
                        val v = (samples[i + j] * 32767).toInt().toShort()
                        data.putShort(v).putShort(v)
                    }
                    data.position(0).limit(n * 4)
                    GameAudioTap.offer(data, ALSAClient.DataType.S16LE, 2, rate)
                    i += n
                    Thread.sleep(1) // like a real audio thread, don't outrun the detector's queue
                }
            }
            play(mono)
            assertTrue(latch.await(5, TimeUnit.SECONDS))
            play(mono) // already told: the listener is not called again
            Thread.sleep(300)
            assertEquals(1, calls.get())
        } finally {
            GameAudioTap.setBuffListener(null)
        }
    }
}
