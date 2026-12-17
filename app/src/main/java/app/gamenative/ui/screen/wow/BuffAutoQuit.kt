package app.gamenative.ui.screen.wow

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import app.gamenative.MainActivity
import app.gamenative.PluviaApp
import app.gamenative.R
import app.gamenative.events.AndroidEvent
import com.winlator.alsaserver.GameAudioTap
import com.winlator.inputcontrols.Binding
import java.io.File
import timber.log.Timber

/**
 * "Buff alarm" (named Buff auto-quit at first): when the BuffQuit add-on plays its signal (BQ1), rings an alarm on
 * the phone [RINGS] times, [RING_INTERVAL_MS] apart (so the last one starts exactly a minute after the first), then
 * closes the game. Stopping the alarm from its notification in that minute also calls off the closing: the player is
 * there and handles it. History, all 2026-12-17: it closed the game at once, then logged out with /camp, then (the
 * /camp logout sometimes didn't happen, reason not found) only rang until stopped; then the player asked for this.
 *
 * BuffQuit plays two alternating tones every 2 seconds once all watched buffs are up, and this listens for them in
 * the game sound ([GameAudioTap] → [com.winlator.alsaserver.BuffSignalDetector]). The game sound only passes this
 * app on the ALSA driver, so it works only with "MotionTap sound: On".
 *
 * Each ring is the phone's alarm sound on the alarm volume for [RING_MS], with vibration. The notification has a
 * stop button; opening the notification or swiping it away also stops it. After it is stopped the signal is
 * listened for again [RELISTEN_MS] later. The game is closed through [AndroidEvent.ForceCloseApp], the normal exit,
 * with no relaunch.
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
    private const val OLD_CHANNEL_ID = "buff_auto_quit"
    private const val CHANNEL_ID = "buff_alarm"
    private const val NOTIFICATION_ID = 1002
    private const val WAKE_LOCK_MAX_MS = 12L * 60 * 60 * 1000

    /** Intent extra (to [MainActivity]) and broadcast action that stop the alarm. */
    const val ACTION_STOP_ALARM = "app.wowforever.STOP_BUFF_ALARM"

    /** How many times the alarm rings before the game is closed. */
    const val RINGS = 5

    /** From the start of one ring to the start of the next. */
    const val RING_INTERVAL_MS = 15_000L

    /** How long each ring sounds. The game is closed when the last one ends. */
    const val RING_MS = 5_000L

    /** From the signal to closing the game: the last ring starts a minute after the first, then sounds [RING_MS]. */
    const val CLOSE_AFTER_MS = (RINGS - 1) * RING_INTERVAL_MS + RING_MS

    /** After the alarm is stopped, the signal is listened for again this much later. */
    const val RELISTEN_MS = 10L * 60 * 1000

    /** How often the saved variables are looked at for an AFK logout. */
    const val POLL_MS = 3_000L

    /** After an AFK logout record: time for the character select screen to come up before Enter. */
    const val RELOG_DELAY_MS = 15_000L

    /** A logout record older than this (or this far ahead of the phone's clock) is not acted on. */
    const val RECORD_MAX_AGE_S = 120L

    /** Why BuffQuit's character left the world, from its saved variables. */
    data class LogoutRecord(val reason: String, val time: Long)

    @Volatile
    private var wakeLock: PowerManager.WakeLock? = null

    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** Presses or releases a key in the game; null when there is no game to type into. Set while armed. */
    @Volatile
    private var keys: ((Binding, Boolean) -> Unit)? = null

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var ringing = false
    private var player: MediaPlayer? = null
    private var rings = 0

    /** The rings, their ends and the closing still to come; removed when the alarm is stopped. */
    private val alarmSteps = mutableListOf<Runnable>()

    private val relisten = Runnable { appContext?.let { listen(it) } }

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
            if (!shouldRelog(record, System.currentTimeMillis() / 1000, lastRelogRecord)) continue
            lastRelogRecord = record
            Timber.i("Buff auto-quit: AFK logout, entering the world again in %d s", RELOG_DELAY_MS / 1000)
            main.postDelayed({
                if (keys === press) {
                    press(Binding.KEY_ENTER, true)
                    main.postDelayed({ if (keys === press) press(Binding.KEY_ENTER, false) }, 50)
                }
            }, RELOG_DELAY_MS)
        }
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
     * Starts listening for the signal and watching for AFK logouts, if turned on. Called when a game starts on the
     * ALSA driver. [keys] presses (true) or releases (false) a key in the game, for the AFK relog.
     */
    @Synchronized
    fun arm(context: Context, keys: ((Binding, Boolean) -> Unit)? = null) {
        disarm()
        if (!enabled(context)) return
        val app = context.applicationContext
        appContext = app
        this.keys = keys
        lastRelogRecord = null
        rememberSavedVariables()
        try {
            val power = app.getSystemService(PowerManager::class.java)
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WFA:BuffAutoQuit").apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_MAX_MS)
            }
        } catch (e: Exception) {
            Timber.w(e, "Buff alarm couldn't keep the CPU awake")
        }
        listen(app)
        main.postDelayed(poll, POLL_MS)
        Timber.i("Buff alarm armed")
    }

    /** Whether it is listening for the signal and watching for AFK logouts. */
    fun armed(): Boolean = appContext != null

    /** Whether the alarm is ringing now. */
    fun alarmRinging(): Boolean = ringing

    private fun listen(app: Context) {
        GameAudioTap.setBuffListener { main.post { if (appContext != null) startAlarm(app) } }
    }

    private fun startAlarm(app: Context) {
        if (ringing) return
        ringing = true
        rings = 0
        Timber.i("Buff alarm: BuffQuit signal heard, %d rings then the game closes", RINGS)
        showAlarmNotification(app)
        for (i in 0 until RINGS) later(i * RING_INTERVAL_MS) { ring(app) }
        later(CLOSE_AFTER_MS) { closeGame(app) }
    }

    private fun later(delayMs: Long, step: () -> Unit) {
        val runnable = Runnable { if (ringing) step() }
        alarmSteps += runnable
        main.postDelayed(runnable, delayMs)
    }

    private fun ring(app: Context) {
        rings++
        Timber.i("Buff alarm: ring %d of %d", rings, RINGS)
        stopSound(app)
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                setDataSource(app, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            Timber.w(e, "Buff alarm couldn't play the alarm sound")
            player?.release()
            player = null
        }
        try {
            app.getSystemService(Vibrator::class.java)
                ?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0))
        } catch (e: Exception) {
            Timber.w(e, "Buff alarm couldn't vibrate")
        }
        later(RING_MS) { stopSound(app) }
    }

    /** How many times the alarm has rung since the signal. */
    fun ringCount(): Int = rings

    private fun closeGame(app: Context) {
        Timber.i("Buff alarm: not stopped within a minute, closing the game")
        ringing = false
        alarmSteps.clear()
        silence(app)
        notifyClosed(app)
        disarm()
        // The same path as cancelling a launch: XServerScreen runs its normal exit and the launcher won't relaunch.
        PluviaApp.events.emit(AndroidEvent.ForceCloseApp)
    }

    /** Stops the alarm and calls off closing the game (from the notification). Listens again later. */
    fun stopAlarm(context: Context) {
        main.post {
            if (!ringing) return@post
            ringing = false
            alarmSteps.forEach { main.removeCallbacks(it) }
            alarmSteps.clear()
            Timber.i("Buff alarm stopped after %d rings, the game stays", rings)
            silence(context.applicationContext)
            if (appContext != null) main.postDelayed(relisten, RELISTEN_MS)
        }
    }

    private fun stopSound(context: Context) {
        try {
            player?.stop()
        } catch (e: Exception) {
            Timber.w(e, "Couldn't stop the buff alarm sound")
        }
        player?.release()
        player = null
        try {
            context.getSystemService(Vibrator::class.java)?.cancel()
        } catch (e: Exception) {
            Timber.w(e, "Couldn't stop the buff alarm vibration")
        }
    }

    private fun silence(context: Context) {
        stopSound(context)
        try {
            context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        } catch (e: Exception) {
            Timber.w(e, "Couldn't remove the buff alarm notification")
        }
    }

    /** Stops listening (and a ringing alarm) and lets the CPU sleep again. Safe to call when not armed. */
    @Synchronized
    fun disarm() {
        GameAudioTap.setBuffListener(null)
        keys = null
        val app = appContext
        appContext = null
        main.removeCallbacksAndMessages(null)
        alarmSteps.clear()
        if (ringing) {
            ringing = false
            app?.let { silence(it) }
        }
        wakeLock?.let {
            try {
                if (it.isHeld) it.release()
            } catch (e: Exception) {
                Timber.w(e, "Couldn't release the buff alarm wake lock")
            }
        }
        wakeLock = null
    }

    private fun showAlarmNotification(context: Context) {
        if (!canNotify(context)) return
        try {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager.deleteNotificationChannel(OLD_CHANNEL_ID)
                val channel = NotificationChannel(CHANNEL_ID, "Buff alarm", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Rings 5 times when BuffQuit's buff signal is heard, then closes the game unless stopped."
                    // The alarm sound is played on its own, looping; the notification only shows and stops it.
                    setSound(null, null)
                    enableVibration(false)
                }
                manager.createNotificationChannel(channel)
            }
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val stop = PendingIntent.getBroadcast(
                context,
                1,
                Intent(context, BuffAlarmReceiver::class.java).setAction(ACTION_STOP_ALARM),
                flags,
            )
            val openApp = PendingIntent.getActivity(
                context,
                2,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(ACTION_STOP_ALARM, true),
                flags,
            )
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION") Notification.Builder(context)
            }
            val korean = "버프가 다 왔습니다. 1분 뒤 게임을 종료합니다. 직접 처리하려면 '알람 끄기'를 누르세요(종료 취소)."
            val english = "The buffs are up. The game closes in a minute; tap Stop to handle it yourself (no closing)."
            @Suppress("DEPRECATION")
            val notification = builder
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("버프 알람: 1분 뒤 게임 종료 / Buff alarm")
                .setContentText("$korean / $english")
                .setStyle(Notification.BigTextStyle().bigText("$korean\n$english"))
                .setContentIntent(openApp)
                .setDeleteIntent(stop)
                .addAction(Notification.Action.Builder(null, "알람 끄기(종료 취소) / Stop", stop).build())
                .setCategory(Notification.CATEGORY_ALARM)
                .setOngoing(true)
                .setAutoCancel(true)
                .setShowWhen(true)
                .build()
            manager.notify(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            Timber.w(e, "Couldn't show the buff alarm notification")
        }
    }

    private fun notifyClosed(context: Context) {
        if (!canNotify(context)) return
        try {
            val manager = context.getSystemService(NotificationManager::class.java)
            val openApp = PendingIntent.getActivity(
                context,
                3,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION") Notification.Builder(context)
            }
            val korean = "버프 알람을 끄지 않아 1분 뒤 게임을 종료했습니다."
            val english = "The buff alarm wasn't stopped, so the game was closed after a minute."
            val notification = builder
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("버프 감지로 게임 종료 / Game closed")
                .setContentText("$korean / $english")
                .setStyle(Notification.BigTextStyle().bigText("$korean\n$english"))
                .setContentIntent(openApp)
                .setAutoCancel(true)
                .setShowWhen(true)
                .build()
            manager.notify(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            Timber.w(e, "Couldn't show the buff alarm closed notification")
        }
    }
}

/** The buff alarm notification's stop button and swipe-away. */
class BuffAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == BuffAutoQuit.ACTION_STOP_ALARM) BuffAutoQuit.stopAlarm(context)
    }
}
