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
 * The buff alarm: the BuffQuit signal (buffquit/signal.wav) goes through the real GameAudioTap and detector and
 * rings the alarm until stopped. AFK relog: BuffQuit's saved variables are read and the keys sent are recorded.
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

    /** Plays the signal, then runs the main thread until the alarm rings (or 5 s pass). */
    private fun hearSignal() {
        play(addonSound)
        val until = System.currentTimeMillis() + 5000
        while (System.currentTimeMillis() < until) {
            looper.idle()
            if (BuffAutoQuit.alarmRinging()) break
            Thread.sleep(20)
        }
        looper.idle()
    }

    private fun armWithKeys() {
        BuffAutoQuit.setEnabled(context, true)
        BuffAutoQuit.arm(context) { key, down -> pressed += key to down }
    }

    @Test
    fun signal_ringsFiveTimesFifteenSecondsApart_thenClosesTheGame() {
        armWithKeys()
        assertFalse(BuffAutoQuit.alarmRinging())

        hearSignal()
        assertTrue(BuffAutoQuit.alarmRinging())
        assertEquals(1, BuffAutoQuit.ringCount())
        assertTrue(pressed.isEmpty()) // no keys to the game

        // Rings 2..5 at 15, 30, 45 and 60 s: the last one exactly a minute after the first.
        for (ring in 2..BuffAutoQuit.RINGS) {
            looper.idleFor(Duration.ofMillis(BuffAutoQuit.RING_INTERVAL_MS - 1))
            assertEquals(ring - 1, BuffAutoQuit.ringCount())
            looper.idleFor(Duration.ofMillis(1))
            assertEquals(ring, BuffAutoQuit.ringCount())
        }
        assertEquals(60_000L, (BuffAutoQuit.RINGS - 1) * BuffAutoQuit.RING_INTERVAL_MS)
        assertTrue(BuffAutoQuit.armed())

        // The game closes when the last ring ends.
        looper.idleFor(Duration.ofMillis(BuffAutoQuit.RING_MS - 1))
        assertTrue(BuffAutoQuit.armed())
        looper.idleFor(Duration.ofMillis(1))
        assertFalse(BuffAutoQuit.armed())
        assertFalse(BuffAutoQuit.alarmRinging())
        assertEquals(BuffAutoQuit.RINGS, BuffAutoQuit.ringCount())
    }

    @Test
    fun stoppingTheAlarmWithinTheMinute_callsOffTheClosing() {
        armWithKeys()
        hearSignal()
        looper.idleFor(Duration.ofMillis(BuffAutoQuit.RING_INTERVAL_MS * 2)) // third ring
        assertEquals(3, BuffAutoQuit.ringCount())

        BuffAutoQuit.stopAlarm(context)
        looper.idle()
        assertFalse(BuffAutoQuit.alarmRinging())
        looper.idleFor(Duration.ofMinutes(2))
        assertEquals(3, BuffAutoQuit.ringCount()) // no more rings
        assertTrue(BuffAutoQuit.armed()) // and the game stays
    }

    @Test
    fun afterTheAlarmIsStopped_theSignalIsListenedForAgainLater() {
        armWithKeys()
        hearSignal()
        BuffAutoQuit.stopAlarm(context)
        looper.idle()

        // Right after stopping, the add-on still beeping doesn't ring it again.
        hearSignal()
        assertFalse(BuffAutoQuit.alarmRinging())

        looper.idleFor(Duration.ofMillis(BuffAutoQuit.RELISTEN_MS))
        hearSignal()
        assertTrue(BuffAutoQuit.alarmRinging())
    }

    @Test
    fun closingTheGame_stopsTheAlarm() {
        armWithKeys()
        hearSignal()
        assertTrue(BuffAutoQuit.alarmRinging())
        BuffAutoQuit.disarm()
        assertFalse(BuffAutoQuit.alarmRinging())
        assertFalse(BuffAutoQuit.armed())
    }

    @Test
    fun theStopButton_stopsTheAlarm() {
        armWithKeys()
        hearSignal()
        BuffAlarmReceiver().onReceive(context, android.content.Intent(BuffAutoQuit.ACTION_STOP_ALARM))
        looper.idle()
        assertFalse(BuffAutoQuit.alarmRinging())
    }

    @Test
    fun turnedOff_itDoesNotArm() {
        BuffAutoQuit.setEnabled(context, false)
        BuffAutoQuit.arm(context) { key, down -> pressed += key to down }
        assertFalse(BuffAutoQuit.armed())
        BuffAutoQuit.setEnabled(context, true)
    }

    // --- AFK relog -------------------------------------------------------------------------------------------

    private fun savedVariablesText(reason: String, time: Long) = """
BuffQuitDB = {
["watch"] = {
460939, -- [1]
22888, -- [2]
},
["logout"] = {
["time"] = $time,
["reason"] = "$reason",
},
["version"] = 6,
}
"""

    private fun now() = System.currentTimeMillis() / 1000

    private fun gameRootWithAccount(): Pair<java.io.File, java.io.File> {
        val root = java.io.File(context.cacheDir, "game-" + System.nanoTime())
        val file = java.io.File(root, "_forever_/WTF/Account/ABC123#1/SavedVariables/BuffQuit.lua")
        file.parentFile!!.mkdirs()
        return root to file
    }

    private fun write(file: java.io.File, text: String, modified: Long) {
        file.writeText(text)
        file.setLastModified(modified)
    }

    @Test
    fun parseLogout_readsTheReasonAndTime_inAnyOrder() {
        assertEquals(BuffAutoQuit.LogoutRecord("afk", 1734400000), BuffAutoQuit.parseLogout(savedVariablesText("afk", 1734400000)))
        assertEquals(
            BuffAutoQuit.LogoutRecord("buff", 5),
            BuffAutoQuit.parseLogout("BuffQuitDB = {\n[\"logout\"] = {\n[\"reason\"] = \"buff\",\n[\"time\"] = 5,\n},\n}\n"),
        )
        assertEquals(null, BuffAutoQuit.parseLogout("BuffQuitDB = {\n[\"version\"] = 6,\n}\n"))
        assertEquals(null, BuffAutoQuit.parseLogout("BuffQuitDB = {\n[\"logout\"] = {\n[\"reason\"] = \"afk\",\n},\n}\n"))
    }

    @Test
    fun shouldRelog_onlyForAFreshAfkRecord_once() {
        val t = 1_000_000L
        val afk = BuffAutoQuit.LogoutRecord("afk", t)
        assertTrue(BuffAutoQuit.shouldRelog(afk, t + 10, null))
        assertFalse(BuffAutoQuit.shouldRelog(BuffAutoQuit.LogoutRecord("buff", t), t + 10, null))
        assertFalse(BuffAutoQuit.shouldRelog(BuffAutoQuit.LogoutRecord("manual", t), t + 10, null))
        assertFalse(BuffAutoQuit.shouldRelog(afk, t + BuffAutoQuit.RECORD_MAX_AGE_S + 1, null))
        assertFalse(BuffAutoQuit.shouldRelog(afk, t + 10, afk))
        assertFalse(BuffAutoQuit.shouldRelog(null, t, null))
    }

    @Test
    fun afkLogout_pressesEnterOnTheCharacterSelectScreen() {
        val (root, file) = gameRootWithAccount()
        write(file, savedVariablesText("afk", now() - 3600), 1_000_000L) // an old one, there before the game
        BuffAutoQuit.gameRoot = root
        BuffAutoQuit.setEnabled(context, true)
        BuffAutoQuit.arm(context) { key, down -> pressed += key to down }

        looper.idleFor(Duration.ofMillis(BuffAutoQuit.POLL_MS * 3))
        assertTrue(pressed.isEmpty())

        write(file, savedVariablesText("afk", now()), 2_000_000L)
        looper.idleFor(Duration.ofMillis(BuffAutoQuit.POLL_MS + BuffAutoQuit.RELOG_DELAY_MS - 1000))
        assertTrue(pressed.isEmpty()) // gives the character select screen time to come up
        looper.idleFor(Duration.ofMillis(2000))
        assertEquals(listOf(Binding.KEY_ENTER to true, Binding.KEY_ENTER to false), pressed.toList())

        // The same record read again (the file touched without a new logout) doesn't press again.
        file.setLastModified(3_000_000L)
        looper.idleFor(Duration.ofMillis(BuffAutoQuit.POLL_MS + BuffAutoQuit.RELOG_DELAY_MS + 1000))
        assertEquals(2, pressed.size)
        assertTrue(BuffAutoQuit.armed())
    }

    @Test
    fun buffOrManualLogout_isLeftAlone() {
        val (root, file) = gameRootWithAccount()
        BuffAutoQuit.gameRoot = root
        BuffAutoQuit.setEnabled(context, true)
        BuffAutoQuit.arm(context) { key, down -> pressed += key to down }

        write(file, savedVariablesText("buff", now()), 2_000_000L)
        looper.idleFor(Duration.ofMillis(BuffAutoQuit.POLL_MS + BuffAutoQuit.RELOG_DELAY_MS + 1000))
        write(file, savedVariablesText("manual", now()), 3_000_000L)
        looper.idleFor(Duration.ofMillis(BuffAutoQuit.POLL_MS + BuffAutoQuit.RELOG_DELAY_MS + 1000))
        assertTrue(pressed.isEmpty())
    }
}
