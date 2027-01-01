package dev.sfg.orchard.mobile.playback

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

/**
 * Keeps SONIQRA video playback alive in background (20055): minimised,
 * PiP closed or screen off. A bare ExoPlayer in a paused activity gets
 * its process killed; a mediaPlayback foreground service does not.
 */
class SoniqraVideoService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL, "SONIQRA IA video",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        val open = packageManager.getLaunchIntentForPackage(packageName)
        val pending = open?.let {
            PendingIntent.getActivity(
                this, 0, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val notification: Notification =
            (if (Build.VERSION.SDK_INT >= 26) {
                Notification.Builder(this, CHANNEL)
            } else {
                @Suppress("DEPRECATION") Notification.Builder(this)
            })
                .setContentTitle("SONIQRA IA")
                .setContentText("Video reproduciéndose")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setOngoing(true)
                .setContentIntent(pending)
                .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(ID, notification)
        }
        return START_STICKY
    }

    companion object {
        private const val CHANNEL = "soniqra_video"
        private const val ID = 20055
        @Volatile private var running = false

        fun setActive(context: Context, active: Boolean) {
            if (active == running) return
            running = active
            val intent = Intent(context, SoniqraVideoService::class.java)
            runCatching {
                if (active) {
                    if (Build.VERSION.SDK_INT >= 26) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                } else {
                    context.stopService(intent)
                }
            }.onFailure { running = !active }
        }
    }
}
