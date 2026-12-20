package com.amr.companion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

object Notifications {
    const val CH_LISTENING = "listening"
    const val CH_SCHEDULE = "listening_schedule"
    const val ID_LISTENING = 41
    const val ID_SCHEDULE = 42
    const val ID_STOPPED = 43
    const val EXTRA_OPEN = "open_route"

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_LISTENING, ctx.getString(R.string.n_ch_listening), NotificationManager.IMPORTANCE_LOW).apply {
            description = ctx.getString(R.string.n_ch_listening_desc)
            setShowBadge(false)
        })
        nm.createNotificationChannel(NotificationChannel(CH_SCHEDULE, ctx.getString(R.string.n_ch_schedule), NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun openApp(ctx: Context, route: String, code: Int): PendingIntent =
        PendingIntent.getActivity(ctx, code, Intent(ctx, MainActivity::class.java).putExtra(EXTRA_OPEN, route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** The persistent notification shown for the whole time Listening mode runs. */
    fun listening(ctx: Context, text: String): Notification {
        val stop = PendingIntent.getService(ctx, 1, Intent(ctx, ListeningService::class.java).setAction(ListeningService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(ctx, CH_LISTENING)
            .setSmallIcon(R.drawable.ic_mic_notification)
            .setContentTitle(ctx.getString(R.string.n_listening_title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(ctx, "dashboard", 2))
            .addAction(Notification.Action.Builder(null, ctx.getString(R.string.n_stop), stop).build())
            .build()
    }

    /** Shown once after listening stopped by itself (time limit, failure). */
    fun stopped(ctx: Context, text: String) {
        val n = Notification.Builder(ctx, CH_SCHEDULE)
            .setSmallIcon(R.drawable.ic_mic_notification)
            .setContentTitle(ctx.getString(R.string.n_stopped_title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, "timeline", 3))
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(ID_STOPPED, n)
    }

    /** Schedule reminder: Android does not allow starting the microphone from the background, so the user taps to start. */
    fun scheduleReminder(ctx: Context) {
        val n = Notification.Builder(ctx, CH_SCHEDULE)
            .setSmallIcon(R.drawable.ic_mic_notification)
            .setContentTitle(ctx.getString(R.string.n_schedule_title))
            .setContentText(ctx.getString(R.string.n_schedule_text))
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, "start_listening", 4))
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(ID_SCHEDULE, n)
    }
}
