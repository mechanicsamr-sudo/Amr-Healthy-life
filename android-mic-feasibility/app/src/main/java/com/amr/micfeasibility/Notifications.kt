package com.amr.micfeasibility

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object Notifications {
    const val CH_RECORDING = "recording"
    const val CH_ALERTS = "alerts"
    const val ID_RECORDING = 1001
    const val ID_RESUME = 1002

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_RECORDING, "Recording status", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Always shown while the microphone test is recording"
            })
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERTS, "Test alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Asks you to resume the test after a restart or a stop by the system"
            })
    }

    private fun openApp(ctx: Context, resume: Boolean): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_ASK_RESUME, resume)
        return PendingIntent.getActivity(ctx, if (resume) 2 else 1, i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun recording(ctx: Context, text: String): Notification {
        val stop = PendingIntent.getService(ctx, 3,
            Intent(ctx, RecorderService::class.java).setAction(RecorderService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(ctx, CH_RECORDING)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("● Microphone test RECORDING")
            .setContentText(text)
            .setColor(0xFFE5484D.toInt())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(ctx, false))
            .addAction(0, "STOP RECORDING", stop)
            .build()
    }

    /** Shown after a restart or a system stop. Recording resumes only if the user taps it and confirms. */
    fun showResume(ctx: Context, why: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            EventLog.log("NOTIFY", "Cannot show resume notification: notification permission not granted")
            return
        }
        val n = NotificationCompat.Builder(ctx, CH_ALERTS)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Microphone test stopped")
            .setContentText("$why Tap to review and resume.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$why Recording is OFF. Tap to open the app; it will ask you before recording again."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, true))
            .build()
        NotificationManagerCompat.from(ctx).notify(ID_RESUME, n)
    }

    fun cancelResume(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(ID_RESUME)
}
