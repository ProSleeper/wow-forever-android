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
import timber.log.Timber

/**
 * "Buff auto-quit": closes the game when the BuffQuit add-on plays its quit signal (BQ1), so world buffs are kept
 * while the player is away, even with the screen off.
 *
 * An add-on can't quit the game itself (Quit and Logout are protected), so BuffQuit plays two alternating tones
 * every 2 seconds once both watched buffs are up, and this listens for them in the game sound
 * ([GameAudioTap] → [com.winlator.alsaserver.BuffSignalDetector]). The game sound only passes this app on the
 * ALSA driver, so it works only with "MotionTap sound: On".
 *
 * While armed it holds a partial wake lock, so the CPU keeps running the game and the detector with the screen
 * off. The game session's foreground service keeps that wake lock honoured in Doze.
 */
internal object BuffAutoQuit {
    private const val PREFS = "buff_auto_quit"
    private const val CHANNEL_ID = "buff_auto_quit"
    private const val NOTIFICATION_ID = 1002
    private const val WAKE_LOCK_MAX_MS = 12L * 60 * 60 * 1000

    @Volatile
    private var wakeLock: PowerManager.WakeLock? = null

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

    /** Starts listening for the signal, if turned on. Called when a game starts on the ALSA driver. */
    @Synchronized
    fun arm(context: Context) {
        disarm()
        if (!enabled(context)) return
        val app = context.applicationContext
        try {
            val power = app.getSystemService(PowerManager::class.java)
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WFA:BuffAutoQuit").apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_MAX_MS)
            }
        } catch (e: Exception) {
            Timber.w(e, "Buff auto-quit couldn't keep the CPU awake")
        }
        GameAudioTap.setBuffListener { Handler(Looper.getMainLooper()).post { quitGame(app) } }
        Timber.i("Buff auto-quit armed")
    }

    /** Stops listening and lets the CPU sleep again. Safe to call when not armed. */
    @Synchronized
    fun disarm() {
        GameAudioTap.setBuffListener(null)
        wakeLock?.let {
            try {
                if (it.isHeld) it.release()
            } catch (e: Exception) {
                Timber.w(e, "Couldn't release the buff auto-quit wake lock")
            }
        }
        wakeLock = null
    }

    private fun quitGame(context: Context) {
        Timber.i("Buff auto-quit: BuffQuit signal heard, closing the game")
        notifyQuit(context)
        // The same path as cancelling a launch: XServerScreen runs its normal exit and the launcher won't relaunch.
        PluviaApp.events.emit(AndroidEvent.ForceCloseApp)
        disarm()
    }

    private fun notifyQuit(context: Context) {
        if (!canNotify(context)) return
        try {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(CHANNEL_ID, "Buff auto-quit", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Shown when the game was closed because BuffQuit's buff signal was heard."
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
                .setContentTitle("버프 감지로 게임 종료")
                .setContentText("BuffQuit 신호음을 듣고 게임을 껐습니다. / Closed the game on BuffQuit's buff signal.")
                .setStyle(Notification.BigTextStyle().bigText("BuffQuit 신호음을 듣고 게임을 껐습니다.\nClosed the game on BuffQuit's buff signal."))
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
