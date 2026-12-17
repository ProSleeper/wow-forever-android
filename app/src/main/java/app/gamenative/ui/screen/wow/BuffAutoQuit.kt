package app.gamenative.ui.screen.wow

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import app.gamenative.MainActivity
import app.gamenative.PluviaApp
import app.gamenative.R
import app.gamenative.events.AndroidEvent
import com.winlator.alsaserver.GameAudioTap
import com.winlator.inputcontrols.Binding
import java.io.File
import timber.log.Timber

/**
 * "Buff auto-quit": logs out to the character select screen when the BuffQuit add-on plays its quit signal (BQ1),
 * so world buffs are kept while the player is away, even with the screen off.
 *
 * An add-on can't log out itself (Quit and Logout are protected), so BuffQuit plays two alternating tones
 * every 2 seconds once both watched buffs are up, and this listens for them in the game sound
 * ([GameAudioTap] → [com.winlator.alsaserver.BuffSignalDetector]). The game sound only passes this app on the
 * ALSA driver, so it works only with "MotionTap sound: On".
 *
 * On the signal it types `/camp` into the chat as keystrokes (Enter, /camp, Enter), which the game takes as the
 * player's own command: a normal logout, at once in an inn or city, else after the game's 20 s countdown. The
 * add-on keeps playing the signal until the character has left the world, so after the countdown it listens again:
 * signal still there → type `/camp` again (moving or combat cancels the countdown), at most [MAX_ATTEMPTS] times,
 * then close the app as before; quiet for [QUIET_MS] → logged out, stop.
 *
 * AFK relog: the game itself logs an idle character out to the character select screen, which would end the wait
 * for the buffs. BuffQuit writes why the character left the world into its saved variables when it logs out
 * (`BuffQuitDB.logout = { reason = "afk" | "buff" | "manual", time = <epoch s> }`, the file is written at logout).
 * While armed this looks at `_forever_/WTF/Account/<account>/SavedVariables/BuffQuit.lua` every [POLL_MS]; on a fresh
 * "afk" record it presses Enter on the character select screen after [RELOG_DELAY_MS], which enters the world with
 * the selected character. "buff" and "manual" are left alone.
 *
 * While armed it holds a partial wake lock, so the CPU keeps running the game and the detector with the screen
 * off. The game session's foreground service keeps that wake lock honoured in Doze.
 */
internal object BuffAutoQuit {
    private const val PREFS = "buff_auto_quit"
    private const val CHANNEL_ID = "buff_auto_quit"
    private const val NOTIFICATION_ID = 1002
    private const val WAKE_LOCK_MAX_MS = 12L * 60 * 60 * 1000

    /** The chat command that logs out to the character select screen. */
    const val COMMAND = "/camp"

    /** How many times `/camp` is typed before giving up and closing the app. */
    const val MAX_ATTEMPTS = 3

    /** After typing: the game's 20 s logout countdown plus room, during which the signal is expected to go on. */
    const val COUNTDOWN_MS = 25_000L

    /** Listening this long after the countdown without hearing the signal means the character has left the world. */
    const val QUIET_MS = 20_000L

    /** How often the saved variables are looked at for an AFK logout. */
    const val POLL_MS = 3_000L

    /** After an AFK logout record: time for the character select screen to come up before Enter. */
    const val RELOG_DELAY_MS = 15_000L

    /** A logout record older than this (or this far ahead of the phone's clock) is not acted on. */
    const val RECORD_MAX_AGE_S = 120L

    /** Why BuffQuit's character left the world, from its saved variables. */
    data class LogoutRecord(val reason: String, val time: Long)

    /** A key going down or up, [delayMs] after the step before it. */
    data class KeyStep(val key: Binding, val down: Boolean, val delayMs: Long)

    @Volatile
    private var wakeLock: PowerManager.WakeLock? = null

    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** Presses or releases a key in the game; null when there is no game to type into. Set while armed. */
    @Volatile
    private var keys: ((Binding, Boolean) -> Unit)? = null

    @Volatile
    private var appContext: Context? = null

    private var attempts = 0

    /** The game folder (with `_forever_` in it), set when the game is prepared. */
    @Volatile
    var gameRoot: File? = null

    /** BuffQuit.lua files and when each was last seen written; a file that changes is read again. */
    private val seen = HashMap<File, Long>()
    private var lastRelogRecord: LogoutRecord? = null

    private val poll = object : Runnable {
        override fun run() {
            if (appContext == null) return
            checkLogout()
            main.postDelayed(this, POLL_MS)
        }
    }

    /** BuffQuit's saved variables for every account in [root]. */
    fun savedVariables(root: File): List<File> =
        File(root, "${WowClientDownloader.FLAVOR_DIR}/WTF/Account").listFiles()
            ?.mapNotNull { File(it, "SavedVariables/BuffQuit.lua").takeIf { file -> file.isFile } }
            .orEmpty()

    /** Reads `BuffQuitDB.logout` from a saved variables file; null when there is none. */
    fun parseLogout(text: String): LogoutRecord? {
        val block = Regex("""\["logout"]\s*=\s*\{([^{}]*)}""").find(text)?.groupValues?.get(1) ?: return null
        val reason = Regex("""\["reason"]\s*=\s*"([^"]*)"""").find(block)?.groupValues?.get(1) ?: return null
        val time = Regex("""\["time"]\s*=\s*(\d+)""").find(block)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        return LogoutRecord(reason, time)
    }

    /** Whether [record] calls for entering the world again, at [nowSeconds] (epoch). */
    fun shouldRelog(record: LogoutRecord?, nowSeconds: Long, last: LogoutRecord?): Boolean =
        record != null && record.reason == "afk" && record != last &&
            kotlin.math.abs(nowSeconds - record.time) <= RECORD_MAX_AGE_S

    private fun rememberSavedVariables() {
        seen.clear()
        gameRoot?.let { root -> savedVariables(root).forEach { seen[it] = it.lastModified() } }
    }

    private fun checkLogout() {
        val root = gameRoot ?: return
        val press = keys ?: return
        for (file in savedVariables(root)) {
            val modified = file.lastModified()
            if (seen[file] == modified) continue
            seen[file] = modified
            val record = runCatching { parseLogout(file.readText()) }.getOrNull()
            Timber.i("Buff auto-quit: %s written, logout record %s", file.path, record)
            // Logging out for the buffs (or being in the middle of it) is never undone.
            if (attempts > 0) continue
            if (!shouldRelog(record, System.currentTimeMillis() / 1000, lastRelogRecord)) continue
            lastRelogRecord = record
            Timber.i("Buff auto-quit: AFK logout, entering the world again in %d s", RELOG_DELAY_MS / 1000)
            main.postDelayed({
                if (keys === press && attempts == 0) {
                    press(Binding.KEY_ENTER, true)
                    main.postDelayed({ if (keys === press) press(Binding.KEY_ENTER, false) }, 50)
                }
            }, RELOG_DELAY_MS)
        }
    }

    private val loggedOut = Runnable {
        val app = appContext ?: return@Runnable
        Timber.i("Buff auto-quit: signal gone after /camp, the character has logged out")
        notify(app, "버프 감지로 캐릭터 선택 화면으로 나감", "BuffQuit 신호음을 듣고 캐릭터 선택 화면으로 나갔습니다.", "Logged out to the character select screen on BuffQuit's buff signal.")
        disarm()
    }

    /**
     * The keystrokes that type [command] into a new chat line and send it: Enter opens the chat line, then the
     * characters, then Enter sends it. Only lowercase letters, digits and '/' are needed.
     */
    fun typingSteps(command: String = COMMAND): List<KeyStep> {
        val steps = mutableListOf(KeyStep(Binding.KEY_ENTER, true, 0), KeyStep(Binding.KEY_ENTER, false, 50))
        command.forEachIndexed { i, char ->
            val key = when (char) {
                '/' -> Binding.KEY_SLASH
                in 'a'..'z', in '0'..'9' -> Binding.valueOf("KEY_" + char.uppercaseChar())
                else -> throw IllegalArgumentException("can't type '$char'")
            }
            // Give the chat line time to open before the first character.
            steps += KeyStep(key, true, if (i == 0) 400 else 60)
            steps += KeyStep(key, false, 40)
        }
        steps += KeyStep(Binding.KEY_ENTER, true, 200)
        steps += KeyStep(Binding.KEY_ENTER, false, 50)
        return steps
    }

    fun enabled(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getBoolean("enabled", true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply()
    }

    /** Whether the launcher already asked once for the notification permission on its own. */
    fun askedForNotifications(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getBoolean("asked_notifications", false)

    fun setAskedForNotifications(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("asked_notifications", true).apply()
    }

    fun canNotify(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /**
     * Starts listening for the signal, if turned on. Called when a game starts on the ALSA driver. [keys] presses
     * (true) or releases (false) a key in the game; without it the signal closes the app instead.
     */
    @Synchronized
    fun arm(context: Context, keys: ((Binding, Boolean) -> Unit)? = null) {
        disarm()
        if (!enabled(context)) return
        val app = context.applicationContext
        appContext = app
        this.keys = keys
        attempts = 0
        lastRelogRecord = null
        rememberSavedVariables()
        try {
            val power = app.getSystemService(PowerManager::class.java)
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WFA:BuffAutoQuit").apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_MAX_MS)
            }
        } catch (e: Exception) {
            Timber.w(e, "Buff auto-quit couldn't keep the CPU awake")
        }
        listen(app)
        main.postDelayed(poll, POLL_MS)
        Timber.i("Buff auto-quit armed")
    }

    /** Whether it is listening for the signal or busy logging out. */
    fun armed(): Boolean = appContext != null

    private fun listen(app: Context) {
        GameAudioTap.setBuffListener { main.post { onSignal(app) } }
    }

    private fun onSignal(app: Context) {
        main.removeCallbacks(loggedOut)
        val press = keys
        if (press == null || attempts >= MAX_ATTEMPTS) {
            quitGame(app, afterCamp = attempts > 0)
            return
        }
        attempts++
        Timber.i("Buff auto-quit: BuffQuit signal heard, typing %s (try %d of %d)", COMMAND, attempts, MAX_ATTEMPTS)
        if (attempts == 1) {
            notify(app, "버프 감지: 캐릭터 선택 화면으로 나가는 중", "BuffQuit 신호음을 듣고 /camp를 입력했습니다.", "Typed /camp on BuffQuit's buff signal.")
        }
        var at = 0L
        for (step in typingSteps()) {
            at += step.delayMs
            main.postDelayed({ if (keys === press) press(step.key, step.down) }, at)
        }
        // The signal goes on during the logout countdown: listen again only after it, then wait for quiet.
        main.postDelayed({
            if (keys === press) {
                listen(app)
                main.postDelayed(loggedOut, QUIET_MS)
            }
        }, at + COUNTDOWN_MS)
    }

    /** Stops listening and lets the CPU sleep again. Safe to call when not armed. */
    @Synchronized
    fun disarm() {
        GameAudioTap.setBuffListener(null)
        keys = null
        appContext = null
        main.removeCallbacksAndMessages(null)
        wakeLock?.let {
            try {
                if (it.isHeld) it.release()
            } catch (e: Exception) {
                Timber.w(e, "Couldn't release the buff auto-quit wake lock")
            }
        }
        wakeLock = null
    }

    private fun quitGame(context: Context, afterCamp: Boolean) {
        Timber.i("Buff auto-quit: closing the game (after /camp: %b)", afterCamp)
        if (afterCamp) {
            notify(context, "버프 감지로 게임 종료", "/camp로 나가지 못해 게임을 껐습니다.", "Couldn't log out with /camp, so closed the game.")
        } else {
            notify(context, "버프 감지로 게임 종료", "BuffQuit 신호음을 듣고 게임을 껐습니다.", "Closed the game on BuffQuit's buff signal.")
        }
        disarm()
        // The same path as cancelling a launch: XServerScreen runs its normal exit and the launcher won't relaunch.
        PluviaApp.events.emit(AndroidEvent.ForceCloseApp)
    }

    private fun notify(context: Context, title: String, korean: String, english: String) {
        if (!canNotify(context)) return
        try {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(CHANNEL_ID, "Buff auto-quit", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Shown when BuffQuit's buff signal was heard: logging out, or closing the game."
                }
                manager.createNotificationChannel(channel)
            }
            val openApp = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION") Notification.Builder(context)
            }
            val notification = builder
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText("$korean / $english")
                .setStyle(Notification.BigTextStyle().bigText("$korean\n$english"))
                .setContentIntent(openApp)
                .setAutoCancel(true)
                .setShowWhen(true)
                .build()
            manager.notify(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            Timber.w(e, "Couldn't show the buff auto-quit notification")
        }
    }
}
