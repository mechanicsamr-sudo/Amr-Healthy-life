package com.amr.micfeasibility

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock

/**
 * After a restart (or an app update) while a test was active, post a
 * notification asking the user to resume. It never starts the microphone:
 * Android 15+ blocks microphone foreground services started from
 * BOOT_COMPLETED, and resuming must be the user's decision anyway.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (!TestState.testActive) return
        val boot = intent.action == Intent.ACTION_BOOT_COMPLETED
        if (boot) {
            TestState.add(TestState.BOOTS_DURING_TEST)
            TestState.persist()
            TestState.bootResumePending = true
            TestState.setText("boot_time", System.currentTimeMillis().toString())
            EventLog.log("BOOT", "Device restarted while the test was active (uptime ${SystemClock.elapsedRealtime() / 1000}s). Recording is OFF until you resume it.")
        } else {
            EventLog.log("BOOT", "App was updated while the test was active. Recording is OFF until you resume it.")
        }
        Notifications.showResume(ctx, if (boot) "The phone restarted." else "The app was updated.")
    }
}
