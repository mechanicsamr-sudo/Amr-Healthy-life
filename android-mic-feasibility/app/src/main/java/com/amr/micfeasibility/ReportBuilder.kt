package com.amr.micfeasibility

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.amr.micfeasibility.TestState as S

object ReportBuilder {
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun write(ctx: Context): File {
        val dir = File(ctx.getExternalFilesDir(null), "reports").apply { mkdirs() }
        val f = File(dir, "mic_feasibility_report_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.txt")
        f.writeText(build(ctx))
        return f
    }

    private fun perm(ctx: Context, p: String) =
        if (ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED) "granted" else "NOT granted"

    fun build(ctx: Context): String = buildString {
        val pm = ctx.getSystemService(PowerManager::class.java)
        val am = ctx.getSystemService(ActivityManager::class.java)
        val pkg = ctx.packageManager.getPackageInfo(ctx.packageName, 0)

        appendLine("AI ALWAYS LISTENING – ANDROID MICROPHONE FEASIBILITY TEST – PHASE 1")
        appendLine("Diagnostic report generated ${fmt.format(Date())}")
        appendLine("App ${pkg.versionName} (${ctx.packageName})")
        appendLine("Evidence below was measured by the app. PASS/FAIL is the tester's verdict, not the app's.")
        appendLine()
        appendLine("== DEVICE ==")
        appendLine("Manufacturer / model : ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
        appendLine("Android version      : ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}${if (Build.VERSION.SDK_INT >= 36) ", full ${Build.VERSION.SDK_INT_FULL}" else ""})")
        appendLine("Security patch       : ${Build.VERSION.SECURITY_PATCH}")
        appendLine("Build / One UI build : ${Build.DISPLAY}")
        appendLine("Fingerprint          : ${Build.FINGERPRINT}")
        appendLine()
        appendLine("== PERMISSIONS AND POWER ==")
        appendLine("RECORD_AUDIO          : ${perm(ctx, android.Manifest.permission.RECORD_AUDIO)}")
        appendLine("POST_NOTIFICATIONS    : ${perm(ctx, android.Manifest.permission.POST_NOTIFICATIONS)}")
        appendLine("READ_PHONE_STATE      : ${perm(ctx, android.Manifest.permission.READ_PHONE_STATE)}")
        appendLine("Battery optimization  : ${if (pm.isIgnoringBatteryOptimizations(ctx.packageName)) "IGNORED (app exempt)" else "OPTIMIZED (may be restricted)"}")
        appendLine("Background restricted : ${am.isBackgroundRestricted} (Samsung 'Restricted' battery mode shows as true)")
        appendLine("Power save mode       : ${pm.isPowerSaveMode}")
        appendLine("Audio focus held      : ${S.holdAudioFocus}")
        appendLine()
        appendLine("== SESSION ==")
        val start = S.get(S.SESSION_START)
        appendLine("Session started       : ${if (start > 0) fmt.format(Date(start)) else "-"}")
        appendLine("Currently recording   : ${S.running}   test marked active: ${S.testActive}")
        appendLine("Audio source          : ${S.audioSource}, ${RecorderService.SAMPLE_RATE} Hz mono PCM16")
        appendLine("Total audio recorded  : ${Format.duration(S.get(S.REC_MS))}")
        appendLine("Recording files       : ${S.get(S.FILES)} segments, ${Format.mb(S.get(S.BYTES))}")
        appendLine("Interruptions         : ${S.get(S.INTERRUPTIONS)}   recoveries: ${S.get(S.RECOVERIES)}")
        appendLine("System service restarts (sticky): ${S.get(S.STICKY_RESTARTS)}   audio focus losses: ${S.get(S.FOCUS_LOSS)}")
        appendLine()
        appendLine("== SCENARIOS (automatic evidence | tester verdict) ==")
        for (i in Scenarios.titles.indices) {
            val e = Scenarios.evidence(i)
            appendLine("${Scenarios.titles[i]}")
            appendLine("   Evidence : [${e.status.label}] ${e.text.replace("\n", "\n              ")}")
            appendLine("   Verdict  : ${S.verdict(i)}")
        }
        appendLine()
        appendLine("== CALL AUDIO PROBE (public API only) ==")
        appendLine(S.text("probe").ifBlank { "Not run." })
        appendLine()
        appendLine("== RECENT PROCESS EXIT REASONS (Android ApplicationExitInfo) ==")
        val exits = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 10)
        if (exits.isEmpty()) appendLine("None recorded.")
        exits.forEach { appendLine(" - ${MicTestApp.describeExit(it)}") }
        appendLine()
        appendLine("== RECORDING FILES ==")
        val rec = File(ctx.getExternalFilesDir(null), "recordings")
        appendLine("Folder: ${rec.absolutePath}")
        rec.listFiles()?.sortedBy { it.name }?.takeLast(100)?.forEach { appendLine(" - ${it.name}  ${Format.mb(it.length())}") }
        appendLine()
        appendLine("== EVENT LOG ==")
        appendLine(EventLog.fullText())
    }
}
