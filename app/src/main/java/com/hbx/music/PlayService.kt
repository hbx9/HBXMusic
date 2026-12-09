package com.hbx.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.IBinder

class PlayService : Service() {

    companion object {
        const val CH = "hbx_play"
        const val A_PREV = "hbx.prev"
        const val A_TOGGLE = "hbx.toggle"
        const val A_NEXT = "hbx.next"
        const val A_STOP = "hbx.stop"

        fun start(ctx: Context) {
            try {
                ctx.startForegroundService(Intent(ctx, PlayService::class.java))
            } catch (e: Exception) { }
        }
    }

    private val listener: () -> Unit = { show() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH, "Playback", NotificationManager.IMPORTANCE_LOW)
        )
        Player.addListener(listener)
    }

    override fun onDestroy() {
        Player.removeListener(listener)
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            A_PREV -> Player.prev(this)
            A_TOGGLE -> Player.toggle(this)
            A_NEXT -> Player.next(this)
            A_STOP -> {
                Player.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        show()
        return START_NOT_STICKY
    }

    private fun pi(action: String, code: Int): PendingIntent =
        PendingIntent.getService(
            this, code,
            Intent(this, PlayService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun act(res: Int, label: String, action: String, code: Int): Notification.Action =
        Notification.Action.Builder(Icon.createWithResource(this, res), label, pi(action, code)).build()

    private fun show() {
        val t = Player.current
        val playing = Player.isPlaying
        val open = PendingIntent.getActivity(
            this, 9,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle(t?.title ?: "HBX Music")
            .setContentText(t?.artist ?: "")
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(playing)
            .addAction(act(R.drawable.ic_prev, "Prev", A_PREV, 1))
            .addAction(act(if (playing) R.drawable.ic_pause else R.drawable.ic_play, "Play", A_TOGGLE, 2))
            .addAction(act(R.drawable.ic_next, "Next", A_NEXT, 3))
            .setStyle(Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2))
            .setDeleteIntent(pi(A_STOP, 4))
            .build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        if (t == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }
}
