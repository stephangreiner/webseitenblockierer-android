package com.webseitenblockierer.app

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
import android.os.PowerManager

/**
 * Keeps a pull-up session alive while the screen is off (phone in the trouser
 * pocket): a foreground service with a notification and a partial wake lock.
 * Without it Android delivers sensor data only ~5 times a second to an app in
 * the background (recordings 25.12.), far too little to count. The counting
 * itself stays in [TrainingActivity]; the service only keeps the process
 * awake and in the foreground, and shows the count.
 */
class TrainingService : Service() {

    companion object {
        private const val CHANNEL = "training"
        private const val ID = 7
        private const val EXTRA_TEXT = "text"
        private const val MAX_HOLD_MS = 60 * 60 * 1000L

        /** Set while the service should run; see [stop]. */
        @Volatile private var wanted = false
        @Volatile private var started = false

        fun start(context: Context, text: String) {
            wanted = true
            val intent = Intent(context, TrainingService::class.java).putExtra(EXTRA_TEXT, text)
            try {
                context.startForegroundService(intent)
            } catch (_: Exception) {
                // Counting with the screen on still works without the service.
            }
        }

        /** New text for the notification (the service must be running). */
        fun update(context: Context, text: String) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.notify(ID, build(context, text))
        }

        fun stop(context: Context) {
            wanted = false
            // Stopping before the service has shown its notification would crash
            // the app; it then stops itself in onStartCommand.
            if (started) context.stopService(Intent(context, TrainingService::class.java))
        }

        private fun build(context: Context, text: String): Notification {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager?.getNotificationChannel(CHANNEL) == null) {
                manager?.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL, context.getString(R.string.training_channel),
                        NotificationManager.IMPORTANCE_LOW
                    )
                )
            }
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, TrainingActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            return Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(context.getString(R.string.training_notification_title))
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .build()
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = build(this, intent?.getStringExtra(EXTRA_TEXT) ?: "")
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH)
            } else {
                startForeground(ID, notification)
            }
        } catch (_: Exception) {
            // Not allowed right now: counting goes on with the screen on.
            stopSelf()
            return START_NOT_STICKY
        }
        started = true
        if (!wanted) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "webseitenblockierer:training")
                ?.apply { acquire(MAX_HOLD_MS) }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        started = false
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }
}
