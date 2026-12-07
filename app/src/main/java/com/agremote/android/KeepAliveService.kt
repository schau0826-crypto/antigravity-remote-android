package com.agremote.android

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
import androidx.core.content.ContextCompat

class KeepAliveService : Service() {

    override fun onCreate() {
        super.onCreate()
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISABLE_FROM_NOTIFICATION) {
            runCatching {
                SettingsStore(this).setBackgroundKeepAlive(false)
            }.onFailure { throwable ->
                Log.w(TAG, "Failed to persist keep-alive disable state", throwable)
            }
            isRunning = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        isRunning = true
        ensureNotificationChannel(this)
        val notification = buildNotification()
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure { throwable ->
            Log.w(TAG, "Failed to promote KeepAliveService to foreground", throwable)
        }.isSuccess

        if (!started) {
            isRunning = false
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "KeepAliveService timed out (startId=$startId, fgsType=$fgsType), stopping")
        isRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, KeepAliveService::class.java).apply {
            action = ACTION_DISABLE_FROM_NOTIFICATION
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            REQ_STOP_SERVICE,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.keepalive_notif_title))
            .setContentText(getString(R.string.keepalive_notif_text))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(contentPendingIntent)
            .addAction(0, getString(R.string.keepalive_notif_stop), stopPendingIntent)
            .build()
    }

    companion object {
        private const val TAG = "KeepAliveService"
        private const val NOTIFICATION_ID = 2001
        private const val REQ_OPEN_APP = 2002
        private const val REQ_STOP_SERVICE = 2003
        const val CHANNEL_ID = "ag_remote_keepalive"
        const val ACTION_DISABLE_FROM_NOTIFICATION = "com.agremote.android.action.DISABLE_KEEP_ALIVE"

        @Volatile
        var isRunning: Boolean = false

        fun ensureNotificationChannel(context: Context) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.keepalive_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                enableVibration(false)
                enableLights(false)
                setSound(null, null)
            }
            manager.createNotificationChannel(channel)
        }

        fun sync(context: Context, enabled: Boolean) {
            val appContext = context.applicationContext
            val serviceIntent = Intent(appContext, KeepAliveService::class.java)
            runCatching {
                if (enabled) {
                    ContextCompat.startForegroundService(appContext, serviceIntent)
                } else {
                    appContext.stopService(serviceIntent)
                }
            }.onFailure { throwable ->
                Log.w(TAG, "Failed to sync KeepAliveService (enabled=$enabled)", throwable)
            }
        }
    }
}
