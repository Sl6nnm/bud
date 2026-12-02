package app.hub

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/** Keeps the process alive while downloads / AI requests run in the background. */
class WorkService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channelId = "hub_work"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(channelId, "Hub tasks", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, channelId)
            .setContentTitle("Hub is working")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(1, n)
        }
        return START_NOT_STICKY
    }

    companion object {
        private var count = 0

        @Synchronized
        fun begin(ctx: Context) {
            count++
            if (count == 1) {
                try {
                    ctx.startForegroundService(Intent(ctx, WorkService::class.java))
                } catch (e: Exception) {
                    // Not allowed from background; the job still runs while the app is alive.
                }
            }
        }

        @Synchronized
        fun end(ctx: Context) {
            count--
            if (count <= 0) {
                count = 0
                ctx.stopService(Intent(ctx, WorkService::class.java))
            }
        }
    }
}
