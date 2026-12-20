package com.amr.companion

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.amr.companion.data.ListeningSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Daily listening schedule. Android does not allow an app to open the
 * microphone from the background, so at the start time the user gets a
 * notification and taps it to start; the end time is applied by the service
 * (it stops at the window end or at the hour limit, whichever is first).
 *
 * The alarm is inexact (no special permission). It is re-armed whenever the
 * app starts or the settings change, not after a reboot until the app is opened.
 */
object ListeningSchedule {
    private const val ACTION = "com.amr.companion.listening.SCHEDULE"

    fun apply(ctx: Context, l: ListeningSettings) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = pending(ctx)
        am.cancel(pi)
        if (!l.scheduleEnabled || l.scheduleDays.isEmpty()) return
        val next = nextStart(LocalDateTime.now(), l) ?: return
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        am.setWindow(AlarmManager.RTC_WAKEUP, at, 5 * 60_000L, pi)
    }

    /** The next start time strictly after [now] on an enabled day, or null. */
    fun nextStart(now: LocalDateTime, l: ListeningSettings): LocalDateTime? {
        for (d in 0..7) {
            val day = now.toLocalDate().plusDays(d.toLong())
            if (day.dayOfWeek.value !in l.scheduleDays) continue
            val t = day.atStartOfDay().plusMinutes(l.scheduleStart.toLong())
            if (t.isAfter(now)) return t
        }
        return null
    }

    /** Minutes from [now] to today's window end, or null when [now] is outside an enabled window. */
    fun minutesLeftInWindow(now: LocalDateTime, l: ListeningSettings): Long? {
        if (!l.scheduleEnabled || now.dayOfWeek.value !in l.scheduleDays) return null
        val m = now.hour * 60 + now.minute
        return if (m in l.scheduleStart until l.scheduleEnd) (l.scheduleEnd - m).toLong() else null
    }

    private fun pending(ctx: Context) = PendingIntent.getBroadcast(ctx, 7, Intent(ctx, Receiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    class Receiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != ACTION) return
            val app = context.applicationContext as CompanionApp
            val l = runBlocking { app.settings.settings.first().listening }
            if (!ListeningHub.state.value.running) Notifications.scheduleReminder(context)
            apply(context, l)   // arm the next day
        }
    }
}
