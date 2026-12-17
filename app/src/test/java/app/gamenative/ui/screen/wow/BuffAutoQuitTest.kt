package app.gamenative.ui.screen.wow

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.winlator.alsaserver.ALSAClient
import com.winlator.alsaserver.GameAudioTap
import com.winlator.inputcontrols.Binding
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import java.util.Collections

/**
 * "Buff auto-quit" logs out with /camp: the BuffQuit signal (buffquit/signal.wav) goes through the real
 * GameAudioTap and detector, and the keystrokes it would send to the game are recorded.
 */
@RunWith(RobolectricTestRunner::class)
class BuffAutoQuitTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val rate = 44100
    private val pressed: MutableList<Pair<Binding, Boolean>> = Collections.synchronizedList(mutableListOf())

    @After
    fun tearDown() {
        BuffAutoQuit.disarm()
    }

    private fun signalWav(): FloatArray {
        val bytes = javaClass.classLoader!!.getResourceAsStream("buffquit/signal.wav")!!.use { it.readBytes() }
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var p = 12
        while (p + 8 <= bytes.size) {
            val id = String(bytes, p, 4, Charsets.US_ASCII)
            val size = b.getInt(p + 4)
            if (id == "data") return FloatArray(size / 2) { b.getShort(p + 8 + it * 2) / 32768f }
            p += 8 + size
        }
        error("no data chunk")
    }

    /** The add-on's signal three times, 2 s apart, like BuffQuit plays it. */
    private val addonSound: FloatArray by lazy {
        val sig = signalWav()
        val out = FloatArray(rate * 8)
        for (k in 0 until 3) {
            val s = rate * (1 + 2 * k)
            for (i in sig.indices) out[s + i] += sig[i]
        }
        out
    }

    private fun play(samples: FloatArray) {
        var i = 0
        while (i < samples.size) {
            val n = minOf(1024, samples.size - i)
            val data = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (j in 0 until n) {
                val v = (samples[i + j] * 32767).toInt().toShort()
                data.putShort(v).putShort(v)
            }
            data.position(0).limit(n * 4)
            GameAudioTap.offer(data, ALSAClient.DataType.S16LE, 2, rate)
            i += n
            Thread.sleep(1)
        }
    }

    private val looper get() = shadowOf(Looper.getMainLooper())

    /** Plays the signal, then runs the main thread until the app reacts: keys typed, or no longer armed. */
    private fun hearSignal() {
        val before = pressed.size
        play(addonSound)
        val until = System.currentTimeMillis() + 5000
        while (System.currentTimeMillis() < until) {
            looper.idle()
            if (pressed.size != before || !BuffAutoQuit.armed()) break
            Thread.sleep(20)
        }
        // Let the keystrokes, which are spread over about a second, all go out.
        looper.idleFor(Duration.ofSeconds(2))
    }

    private fun typedCommands(): Int = pressed.count { it == (Binding.KEY_SLASH to true) }

    @Test
    fun typingSteps_openTheChatLine_typeCamp_andSendIt() {
        val steps = BuffAutoQuit.typingSteps()
        assertEquals(
            listOf(Binding.KEY_ENTER, Binding.KEY_SLASH, Binding.KEY_C, Binding.KEY_A, Binding.KEY_M, Binding.KEY_P, Binding.KEY_ENTER),
            steps.filter { it.down }.map { it.key },
        )
        // Every key goes down and then up before the next one.
        steps.chunked(2).forEach { (down, up) ->
            assertEquals(down.key, up.key)
            assertTrue(down.down)
            assertFalse(up.down)
        }
        assertTrue(steps.all { it.delayMs >= 0 })
    }

    @Test
    fun signal_typesCamp_andStopsOnceTheSignalIsGone() {
        BuffAutoQuit.setEnabled(context, true)
        BuffAutoQuit.arm(context) { key, down -> pressed += key to down }

        hearSignal()
        assertEquals(BuffAutoQuit.typingSteps().map { it.key to it.down }, pressed.toList())
        assertTrue(BuffAutoQuit.armed())

        // The logout countdown passes, then no signal: the character has left the world, and it stops.
        looper.idleFor(Duration.ofMillis(BuffAutoQuit.COUNTDOWN_MS + BuffAutoQuit.QUIET_MS + 1000))
        assertFalse(BuffAutoQuit.armed())
        assertEquals(1, typedCommands())
    }

    @Test
    fun signalDuringTheCountdown_isNotASecondTry() {
        BuffAutoQuit.setEnabled(context, true)
        BuffAutoQuit.arm(context) { key, down -> pressed += key to down }

        hearSignal()
        // The add-on goes on beeping while the game counts down: that is expected, not a failure.
        hearSignal()
        assertEquals(1, typedCommands())
        assertTrue(BuffAutoQuit.armed())
    }

    @Test
    fun signalStillThereAfterTheCountdown_typesAgain_thenClosesTheGameAfterThreeTries() {
        BuffAutoQuit.setEnabled(context, true)
        BuffAutoQuit.arm(context) { key, down -> pressed += key to down }

        for (attempt in 1..BuffAutoQuit.MAX_ATTEMPTS) {
            hearSignal()
            assertEquals(attempt, typedCommands())
            assertTrue(BuffAutoQuit.armed())
            looper.idleFor(Duration.ofMillis(BuffAutoQuit.COUNTDOWN_MS))
        }
        // Still in the world after three tries: close the app as before, without typing a fourth time.
        hearSignal()
        assertEquals(BuffAutoQuit.MAX_ATTEMPTS, typedCommands())
        assertFalse(BuffAutoQuit.armed())
    }

    @Test
    fun withoutAGameToTypeInto_theSignalClosesTheGame() {
        BuffAutoQuit.setEnabled(context, true)
        BuffAutoQuit.arm(context, null)
        hearSignal()
        assertFalse(BuffAutoQuit.armed())
    }

    @Test
    fun turnedOff_itDoesNotArm() {
        BuffAutoQuit.setEnabled(context, false)
        BuffAutoQuit.arm(context) { key, down -> pressed += key to down }
        assertFalse(BuffAutoQuit.armed())
        BuffAutoQuit.setEnabled(context, true)
    }
}
