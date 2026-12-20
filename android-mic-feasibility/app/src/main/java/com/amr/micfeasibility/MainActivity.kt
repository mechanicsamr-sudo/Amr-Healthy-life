package com.amr.micfeasibility

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.amr.micfeasibility.TestState as S

class MainActivity : Activity() {

    companion object {
        const val EXTRA_ASK_RESUME = "ask_resume"
        private const val REQ_PERMS = 10
        private const val GREEN = 0xFF30A46C.toInt()
        private const val RED = 0xFFE5484D.toInt()
        private const val AMBER = 0xFFF5A524.toInt()
        private const val GREY = 0xFF3A414D.toInt()
        private const val TEXT = 0xFFE6E9EF.toInt()
        private const val DIM = 0xFF8A93A3.toInt()
    }

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var tvMic: TextView
    private lateinit var tvDuration: TextView
    private lateinit var tvLevel: TextView
    private lateinit var tvSub: TextView
    private lateinit var tvBattery: TextView
    private lateinit var tvLog: TextView
    private lateinit var meter: LevelMeterView
    private lateinit var btnStart: Button
    private lateinit var btnStop: Button
    private val statusValues = HashMap<String, TextView>()
    private val scenarioEvidence = ArrayList<TextView>()
    private val scenarioVerdict = ArrayList<TextView>()
    private var tick = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val root = findViewById<View>(R.id.scroll)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(b.left, b.top, b.right, b.bottom); insets
        }

        tvMic = findViewById(R.id.tvMic)
        tvDuration = findViewById(R.id.tvDuration)
        tvLevel = findViewById(R.id.tvLevel)
        tvSub = findViewById(R.id.tvSub)
        tvBattery = findViewById(R.id.tvBattery)
        tvLog = findViewById(R.id.tvLog)
        meter = findViewById(R.id.meter)
        btnStart = findViewById(R.id.btnStart)
        btnStop = findViewById(R.id.btnStop)

        buildStatusRows()
        buildScenarioRows()

        btnStart.setOnClickListener { onStartPressed() }
        btnStop.setOnClickListener { onStopPressed() }
        findViewById<Button>(R.id.btnBattery).setOnClickListener { openBatteryExemption() }
        findViewById<Button>(R.id.btnAppInfo).setOnClickListener {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        findViewById<Button>(R.id.btnProbe).setOnClickListener { onProbePressed() }
        findViewById<Button>(R.id.btnExport).setOnClickListener { exportReport() }
        findViewById<Button>(R.id.btnReset).setOnClickListener { onResetPressed() }
        findViewById<CheckBox>(R.id.cbFocus).apply {
            isChecked = S.holdAudioFocus
            setOnCheckedChangeListener { _, c ->
                S.holdAudioFocus = c
                EventLog.log("FOCUS", "Hold audio focus option set to $c")
                if (S.running) RecorderService.send(this@MainActivity, RecorderService.ACTION_FOCUS)
            }
        }
        handleResumeIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleResumeIntent(intent)
    }

    override fun onResume() { super.onResume(); ui.post(refresh) }
    override fun onPause() { super.onPause(); ui.removeCallbacks(refresh) }

    // ------------------------------------------------------------------ actions

    private fun requiredPermissions(): Array<String> {
        val p = arrayListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
        return p.toTypedArray()
    }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun onStartPressed() {
        val missing = requiredPermissions().filter { !granted(it) }
        if (missing.isEmpty()) startTest() else requestPermissions(missing.toTypedArray(), REQ_PERMS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_PERMS) return
        permissions.forEachIndexed { i, p ->
            EventLog.log("PERM", "${p.substringAfterLast('.')} ${if (grantResults.getOrNull(i) == PackageManager.PERMISSION_GRANTED) "granted" else "DENIED"}")
        }
        when {
            !granted(Manifest.permission.RECORD_AUDIO) ->
                toast("Microphone permission is required for this test.")
            Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS) -> {
                // Without it the recording notification is hidden in the drawer; refuse to avoid "hidden" recording.
                AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Notification permission needed")
                    .setMessage("The test must always show a visible recording notification with a STOP button. Please allow notifications.")
                    .setPositiveButton("Open settings") { _, _ ->
                        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                    }
                    .setNegativeButton("Cancel", null).show()
            }
            else -> startTest()
        }
    }

    private fun startTest() {
        if (S.running) return
        val resume = S.testActive
        try {
            RecorderService.start(this, newSession = !resume)
            toast(if (resume) "Resuming test" else "Test started")
        } catch (e: Exception) {
            EventLog.log("ERROR", "Could not start the recording service: ${e.message}")
            toast("Could not start: ${e.message}")
        }
    }

    private fun onStopPressed() {
        if (S.running) {
            RecorderService.send(this, RecorderService.ACTION_STOP)
        } else if (S.testActive) {
            // Interrupted session with no live service: close it.
            S.testActive = false
            S.bootResumePending = false
            Notifications.cancelResume(this)
            EventLog.log("SESSION", "Interrupted session closed by the user")
        }
    }

    private fun handleResumeIntent(i: Intent?) {
        if (i?.getBooleanExtra(EXTRA_ASK_RESUME, false) != true) return
        i.removeExtra(EXTRA_ASK_RESUME)
        if (S.running || !S.testActive) return
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Resume microphone recording?")
            .setMessage("The test was stopped (restart or system stop). Recording is OFF now. Resume recording with the notification and STOP button shown?")
            .setPositiveButton("Resume recording") { _, _ ->
                EventLog.log("SESSION", "User authorized resume from the notification")
                onStartPressed()
            }
            .setNegativeButton("Not now", null)
            .show()
    }

    private fun onProbePressed() {
        if (!S.running) { toast("Start the test first, then place a consented call."); return }
        val inCall = S.callState == "OFFHOOK" || S.audioMode == "IN_CALL"
        if (inCall) RecorderService.send(this, RecorderService.ACTION_PROBE)
        else AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("No call detected")
            .setMessage("The probe is meant to run during a call. Run it now anyway (as a baseline)?")
            .setPositiveButton("Run") { _, _ -> RecorderService.send(this, RecorderService.ACTION_PROBE) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun onResetPressed() {
        if (S.running) { toast("Stop the test first."); return }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Reset counters and log?")
            .setMessage("Clears all evidence counters, verdicts and the event log. Recording files are kept.")
            .setPositiveButton("Reset") { _, _ ->
                S.resetSession(); S.testActive = false; S.bootResumePending = false
                Scenarios.titles.indices.forEach { S.setVerdict(it, "NOT TESTED") }
                EventLog.clear(); EventLog.log("SESSION", "Counters and log reset by the user")
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun openBatteryExemption() {
        val pm = getSystemService(PowerManager::class.java)
        val i = if (!pm.isIgnoringBatteryOptimizations(packageName))
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
        else Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        try { startActivity(i) } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    private fun exportReport() {
        try {
            val f = ReportBuilder.write(this)
            EventLog.log("REPORT", "Diagnostic report written: ${f.absolutePath}")
            val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_SUBJECT, "Mic feasibility diagnostic report")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(send, "Share diagnostic report"))
            toast("Saved: ${f.name}")
        } catch (e: Exception) {
            EventLog.log("ERROR", "Report export failed: ${e.message}")
            toast("Export failed: ${e.message}")
        }
    }

    // ------------------------------------------------------------------ UI building

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildStatusRows() {
        val box = findViewById<LinearLayout>(R.id.statusRows)
        listOf("Microphone", "Screen-lock test", "Background operation", "Phone call test",
               "Interruptions", "Battery optimization", "Wake lock", "Audio focus", "Other captures").forEach { label ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(4), 0, dp(4)) }
            row.addView(TextView(this).apply { text = label; setTextColor(DIM); textSize = 13f },
                LinearLayout.LayoutParams(dp(130), LinearLayout.LayoutParams.WRAP_CONTENT))
            val v = TextView(this).apply { setTextColor(TEXT); textSize = 13f }
            row.addView(v, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            box.addView(row)
            statusValues[label] = v
        }
    }

    private fun buildScenarioRows() {
        val box = findViewById<LinearLayout>(R.id.scenarioRows)
        Scenarios.titles.forEachIndexed { i, title ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(8)) }
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            head.addView(TextView(this).apply { text = title; setTextColor(TEXT); textSize = 14f; setTypeface(typeface, Typeface.BOLD) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val verdict = TextView(this).apply {
                textSize = 12f; setTextColor(0xFFFFFFFF.toInt()); setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(10), dp(4), dp(10), dp(4)); background = getDrawable(R.drawable.pill)
                setOnClickListener {
                    val cur = Scenarios.verdicts.indexOf(S.verdict(i)).coerceAtLeast(0)
                    val next = Scenarios.verdicts[(cur + 1) % Scenarios.verdicts.size]
                    S.setVerdict(i, next)
                    EventLog.log("VERDICT", "$title -> $next (tester)")
                    updateScenarios()
                }
            }
            head.addView(verdict)
            val ev = TextView(this).apply { setTextColor(DIM); textSize = 12f; setPadding(0, dp(3), 0, 0) }
            row.addView(head); row.addView(ev)
            box.addView(row)
            scenarioEvidence.add(ev); scenarioVerdict.add(verdict)
        }
    }

    // ------------------------------------------------------------------ refresh

    private val refresh = object : Runnable {
        override fun run() {
            updateLive()
            if (tick++ % 4 == 0) { updateStatus(); updateScenarios() }
            ui.postDelayed(this, 250)
        }
    }

    private fun setStatus(label: String, text: String, color: Int = TEXT) {
        statusValues[label]?.apply { this.text = text; setTextColor(color) }
    }

    private fun updateLive() {
        val running = S.running
        val (micText, micColor) = when {
            running && S.silencedNow -> "● MIC SILENCED" to AMBER
            running && S.zeroDataNow -> "● NO AUDIO" to AMBER
            running -> "● MIC ON · REC" to RED
            S.testActive -> "MIC OFF · INTERRUPTED" to AMBER
            else -> "MIC OFF" to GREY
        }
        tvMic.text = micText
        tvMic.background.mutate().setTint(micColor)
        tvDuration.text = Format.duration(S.get(S.REC_MS))
        tvDuration.setTextColor(if (running) TEXT else DIM)
        tvLevel.text = if (running) "Input level: %.1f dBFS   (peak %.1f)".format(S.levelDb, S.peakDb) else "Input level: – (not recording)"
        meter.invalidate()
        btnStart.isEnabled = !running
        btnStart.alpha = if (running) 0.4f else 1f
        btnStart.text = if (S.testActive && !running) "Resume Test" else "Start Test"
        tvSub.text = when {
            running -> "Source ${S.audioSource} · file ${S.currentFile}"
            S.testActive -> "The test was interrupted (restart or system stop). Press Resume Test to continue, or STOP to close it."
            else -> "Not recording. Press Start Test."
        }
    }

    private fun updateStatus() {
        val running = S.running
        setStatus("Microphone", when {
            !running -> "OFF"
            S.silencedNow -> "ON but SILENCED by Android"
            S.zeroDataNow -> "ON but receiving digital silence"
            else -> "ON, audio flowing"
        }, if (!running) DIM else if (S.silencedNow || S.zeroDataNow) AMBER else GREEN)

        setStatus("Screen-lock test", "Screen ${if (S.screenOn) "ON" else "OFF"}, locked ${if (S.keyguardLocked) "yes" else "no"} · locked audio ${Format.duration(S.get(S.LOCK_MS))} (${Format.pct(S.get(S.LOCK_NZ), S.get(S.LOCK_BLOCKS))} non-silent)")
        setStatus("Background operation", "App ${if (S.appInForeground) "in foreground" else "in background"} · other-apps audio ${Format.duration(S.get(S.BG_MS))} (${Format.pct(S.get(S.BG_NZ), S.get(S.BG_BLOCKS))} non-silent)")
        val inCall = S.callState == "OFFHOOK" || S.audioMode == "IN_CALL"
        setStatus("Phone call test", "${if (inCall) "IN CALL" else "no call"} · state ${S.callState.substringBefore(' ')} · mode ${S.audioMode.substringBefore(' ')} · calls ${S.get(S.CALLS)} · in-call audio ${Format.duration(S.get(S.CALL_MS))}",
            if (inCall) AMBER else TEXT)
        setStatus("Interruptions", "${S.get(S.INTERRUPTIONS)} (recovered ${S.get(S.RECOVERIES)}, process deaths ${S.get(S.PROCESS_DEATHS)}, gaps ${S.get(S.GAPS)})",
            if (S.get(S.INTERRUPTIONS) > 0) AMBER else TEXT)

        val pm = getSystemService(PowerManager::class.java)
        val am = getSystemService(android.app.ActivityManager::class.java)
        val ignoring = pm.isIgnoringBatteryOptimizations(packageName)
        val restricted = am.isBackgroundRestricted
        val bat = when {
            restricted -> "RESTRICTED – background work blocked"
            ignoring -> "Unrestricted (exempt)"
            else -> "Optimized – may stop long tests"
        }
        val batColor = if (restricted) RED else if (ignoring) GREEN else AMBER
        setStatus("Battery optimization", bat + if (pm.isPowerSaveMode) " · Power saving ON" else "", batColor)
        tvBattery.text = bat; tvBattery.setTextColor(batColor)
        setStatus("Wake lock", if (S.wakeLockHeld) "Partial wake lock held" else "not held", if (S.wakeLockHeld) GREEN else DIM)
        setStatus("Audio focus", if (S.holdAudioFocus) S.focusState else "not used (default)")
        setStatus("Other captures", if (running) "${S.otherCaptureSessions} other active capture session(s)" else "–")
        tvLog.text = EventLog.tail(30).reversed().joinToString("\n")
    }

    private fun updateScenarios() {
        Scenarios.titles.indices.forEach { i ->
            val e = Scenarios.evidence(i)
            scenarioEvidence[i].text = "[${e.status.label}] ${e.text}"
            scenarioEvidence[i].setTextColor(when (e.status) {
                Scenarios.Status.NO_DATA -> DIM
                Scenarios.Status.CAPTURED -> 0xFFB8C0CC.toInt()
                Scenarios.Status.ANOMALY -> AMBER
            })
            val v = S.verdict(i)
            scenarioVerdict[i].text = v
            scenarioVerdict[i].background.mutate().setTint(when (v) {
                "PASS" -> GREEN; "FAIL" -> RED; "PARTIAL" -> AMBER; else -> GREY
            })
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
