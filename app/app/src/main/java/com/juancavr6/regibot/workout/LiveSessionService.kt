package com.juancavr6.regibot.workout

import com.juancavr6.regibot.R

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.juancavr6.regibot.NavigationActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.DecimalFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Keeps a live session going in the background, with a notification showing progress and a
 * Stop button. Every 20 seconds it writes each piece whose end time has passed.
 */
class LiveSessionService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loop: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            LiveSession.clear(this)
            Log.i(TAG, "live session stopped by the user")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val session = LiveSession.load(this)
        if (session == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        val note = buildNotification(session)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTE_ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTE_ID, note)
        }
        if (loop?.isActive != true) loop = scope.launch { run() }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun run() {
        val health = HealthRepository(this)
        while (scope.isActive) {
            var s = LiveSession.load(this) ?: break
            // Write every piece that has already finished, oldest first, with its real times.
            while (true) {
                val (km, endMs) = s.nextPiece() ?: break
                if (endMs > System.currentTimeMillis()) break
                try {
                    health.logPiece(s.kind, Instant.ofEpochMilli(s.loggedUntilMs), Instant.ofEpochMilli(endMs), km, s.speedKmh)
                    s = s.copy(loggedKm = s.loggedKm + km, loggedUntilMs = endMs, error = null)
                    Log.i(TAG, "logged %.2f km, %.2f of %.1f km".format(km, s.loggedKm, s.targetKm))
                } catch (e: Exception) {
                    Log.w(TAG, "could not write a piece, will retry", e)
                    s = s.copy(error = e.message ?: e.javaClass.simpleName)
                    LiveSession.save(this, s)
                    break
                }
                LiveSession.save(this, s)
            }
            if (s.done) {
                LiveSession.clear(this)
                notifyDone(s)
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf()
                return
            }
            getSystemService(NotificationManager::class.java).notify(NOTE_ID, buildNotification(s))
            delay(20_000)
        }
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.live_channel), NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, NavigationActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    private fun buildNotification(s: LiveSession): Notification {
        val stop = PendingIntent.getService(
            this, 1, Intent(this, LiveSessionService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.live_title, getString(s.kind.labelRes)))
            .setContentText(progressText(this, s))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .addAction(0, getString(R.string.live_stop), stop)
            .build()
    }

    private fun notifyDone(s: LiveSession) {
        val note = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.live_done, KM.format(s.loggedKm)))
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTE_ID + 1, note)
    }

    companion object {
        private const val TAG = "LiveSession"
        private const val CHANNEL = "live_session"
        private const val NOTE_ID = 4101
        const val ACTION_STOP = "com.weising26.pikabot.LIVE_STOP"
        private val KM = DecimalFormat("0.##")
        private val TIME = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault())

        /** "6 of 50 km logged · next 3 km at 10:42" (plus a retry note after a failed write). */
        fun progressText(context: Context, s: LiveSession): String {
            val next = s.nextPiece()
            val base = if (next == null) {
                context.getString(R.string.live_progress_done, KM.format(s.loggedKm), KM.format(s.targetKm))
            } else {
                context.getString(
                    R.string.live_progress, KM.format(s.loggedKm), KM.format(s.targetKm),
                    KM.format(next.first), TIME.format(Instant.ofEpochMilli(next.second))
                )
            }
            return if (s.error != null) base + "\n" + context.getString(R.string.live_retry, s.error) else base
        }

        fun start(context: Context) {
            context.startForegroundService(Intent(context, LiveSessionService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, LiveSessionService::class.java).setAction(ACTION_STOP))
        }
    }
}
