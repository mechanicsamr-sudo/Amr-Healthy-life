package com.amr.micfeasibility

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.os.Bundle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MicTestApp : Application() {
    private var startedActivities = 0

    override fun onCreate() {
        super.onCreate()
        EventLog.init(this)
        TestState.init(this)
        Notifications.createChannels(this)

        // A fresh process while a test was still marked active means the
        // previous process died (killed by Android/Samsung, crash, or restart).
        if (TestState.testActive && !TestState.running) {
            TestState.add(TestState.PROCESS_DEATHS)
            TestState.add(TestState.INTERRUPTIONS)
            TestState.persist()
            EventLog.log("PROCESS", "New process started while a test was active: the previous process ended. Last exit reason: ${lastExitReason()}")
        }

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) {
                startedActivities++
                if (startedActivities == 1) {
                    TestState.appInForeground = true
                    if (TestState.running) EventLog.log("APP", "App returned to foreground")
                }
            }
            override fun onActivityStopped(a: Activity) {
                startedActivities--
                if (startedActivities == 0) {
                    TestState.appInForeground = false
                    if (TestState.running) EventLog.log("APP", "App went to background (other apps / home / lock)")
                }
            }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }

    private fun lastExitReason(): String {
        val am = getSystemService(ActivityManager::class.java)
        val info = am.getHistoricalProcessExitReasons(packageName, 0, 1).firstOrNull() ?: return "unknown"
        return describeExit(info)
    }

    companion object {
        private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

        fun describeExit(i: ApplicationExitInfo): String {
            val reason = when (i.reason) {
                ApplicationExitInfo.REASON_ANR -> "ANR"
                ApplicationExitInfo.REASON_CRASH -> "CRASH"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
                ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
                ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
                ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
                ApplicationExitInfo.REASON_OTHER -> "OTHER"
                ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
                ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
                ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED (force stop / swipe-kill / Samsung cleanup)"
                ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
                ApplicationExitInfo.REASON_FREEZER -> "FREEZER"
                ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "PACKAGE_STATE_CHANGE"
                ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "PACKAGE_UPDATED"
                else -> "UNKNOWN(${i.reason})"
            }
            return "${fmt.format(Date(i.timestamp))} reason=$reason importance=${i.importance} desc=${i.description ?: "-"}"
        }
    }
}
