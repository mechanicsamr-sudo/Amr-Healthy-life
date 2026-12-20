package com.amr.micfeasibility

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Foreground service of type "microphone". It owns the AudioRecord, the WAV
 * files, the wake lock and all the listeners that produce test evidence.
 *
 * Privacy rules kept here on purpose:
 *  - It only records after the user pressed Start (or confirmed Resume) in the app.
 *  - A persistent notification with a STOP action is shown the whole time.
 *  - Audio stays in app storage. Nothing is uploaded.
 *  - Call audio is only what the public API gives an ordinary app; nothing is bypassed.
 */
class RecorderService : Service() {

    companion object {
        const val ACTION_START = "com.amr.micfeasibility.START"
        const val ACTION_STOP = "com.amr.micfeasibility.STOP"
        const val ACTION_PROBE = "com.amr.micfeasibility.PROBE"
        const val ACTION_FOCUS = "com.amr.micfeasibility.FOCUS"
        const val EXTRA_NEW_SESSION = "new_session"

        const val SAMPLE_RATE = 16_000
        private const val BLOCK = SAMPLE_RATE / 10           // 100 ms blocks
        private const val SEGMENT_MS = 15 * 60 * 1000L       // new WAV every 15 min
        private const val MIN_FREE_BYTES = 300L * 1024 * 1024
        private const val ZERO_EPISODE_BLOCKS = 10           // 1 s of exact zeros = OS silencing
        const val CONTINUOUS_TARGET_MS = 60 * 60 * 1000L

        fun start(ctx: Context, newSession: Boolean) {
            val i = Intent(ctx, RecorderService::class.java).setAction(ACTION_START)
                .putExtra(EXTRA_NEW_SESSION, newSession)
            ContextCompat.startForegroundService(ctx, i)
        }

        fun send(ctx: Context, action: String) {
            ctx.startService(Intent(ctx, RecorderService::class.java).setAction(action))
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var audioManager: AudioManager
    private lateinit var keyguard: KeyguardManager
    private var wakeLock: PowerManager.WakeLock? = null
    private var thread: Thread? = null
    @Volatile private var stopRequested = false
    private var focusRequest: AudioFocusRequest? = null
    private var telephonyCallback: TelephonyCallback? = null
    private var receiversRegistered = false
    private var lastBlockCall = false
    private var segmentNeeded = false
    private val nameFmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AudioManager::class.java)
        keyguard = getSystemService(KeyguardManager::class.java)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopTest("User pressed STOP"); return START_NOT_STICKY }
            ACTION_PROBE -> { if (TestState.running) Thread({ CallAudioProbe.run(this) }, "probe").start(); return START_STICKY }
            ACTION_FOCUS -> { applyFocusSetting(); return START_STICKY }
        }

        val stickyRestart = intent == null
        if (stickyRestart) {
            TestState.add(TestState.STICKY_RESTARTS)
            EventLog.log("SERVICE", "System re-created the service after killing the process (START_STICKY).")
        }

        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            EventLog.log("ERROR", "RECORD_AUDIO not granted. Cannot record.")
            TestState.add(TestState.INIT_FAILURES)
            stopSelf(); return START_NOT_STICKY
        }

        try {
            ServiceCompat.startForeground(this, Notifications.ID_RECORDING,
                Notifications.recording(this, "Starting…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            // Typical on Android 14+: a microphone service may not start while
            // the app is in the background (for example a system restart of the service).
            EventLog.log("ERROR", "startForeground(microphone) refused: ${e.javaClass.simpleName}: ${e.message}")
            TestState.add(TestState.INIT_FAILURES)
            TestState.persist()
            Notifications.showResume(this, "Android stopped the test and would not let it restart in the background.")
            stopSelf(); return START_NOT_STICKY
        }

        if (TestState.running) return START_STICKY

        if (intent?.getBooleanExtra(EXTRA_NEW_SESSION, false) == true) {
            TestState.resetSession()
            EventLog.log("SESSION", "New test session started by the user")
        } else {
            EventLog.log("SESSION", if (stickyRestart) "Session continues after system restart of the service"
                                    else "Session resumed by the user")
            if (TestState.testActive && !stickyRestart) TestState.add(TestState.RECOVERIES)
        }
        Notifications.cancelResume(this)
        begin()
        return START_STICKY
    }

    // ------------------------------------------------------------------ lifecycle

    private fun begin() {
        TestState.testActive = true
        TestState.running = true
        stopRequested = false
        logEnvironment()

        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MicFeasibility:recording").apply {
            setReferenceCounted(false)
            acquire(24 * 60 * 60 * 1000L)
        }
        TestState.wakeLockHeld = true

        registerListeners()
        applyFocusSetting()

        thread = Thread(::recordLoop, "recorder").also { it.start() }
        main.post(notificationUpdater)
    }

    private fun stopTest(reason: String) {
        EventLog.log("SESSION", "Test stopped: $reason")
        TestState.testActive = false
        TestState.bootResumePending = false
        stopRequested = true
        thread?.join(2000)
        thread = null
        cleanup()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun cleanup() {
        TestState.running = false
        TestState.levelDb = -90f
        main.removeCallbacks(notificationUpdater)
        unregisterListeners()
        abandonFocus()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        TestState.wakeLockHeld = false
        TestState.persist()
    }

    override fun onDestroy() {
        if (TestState.running) {
            // Destroyed without a user stop: the system or Samsung ended us.
            EventLog.log("SERVICE", "Service destroyed while recording (not a user stop)")
            TestState.add(TestState.INTERRUPTIONS)
            stopRequested = true
            thread?.join(2000)
            cleanup()
        }
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        EventLog.log("APP", "App swiped away from Recents; foreground service keeps running")
        super.onTaskRemoved(rootIntent)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Not expected for type microphone; logged in case a future Android version adds a limit.
        EventLog.log("ERROR", "System foreground-service timeout for type $fgsType")
        stopTest("System foreground-service timeout")
    }

    // ------------------------------------------------------------------ recording

    @SuppressLint("MissingPermission") // checked in onStartCommand
    private fun createRecord(): AudioRecord? {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val buf = max(minBuf * 4, SAMPLE_RATE * 2)  // >= 1 s of audio
        // VOICE_RECOGNITION is the source a speech assistant would use; fall back to MIC.
        for ((src, name) in listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION",
                                   MediaRecorder.AudioSource.MIC to "MIC")) {
            try {
                val r = AudioRecord.Builder().setAudioSource(src).setAudioFormat(format).setBufferSizeInBytes(buf).build()
                if (r.state == AudioRecord.STATE_INITIALIZED) {
                    TestState.audioSource = name
                    return r
                }
                r.release()
                EventLog.log("ERROR", "AudioRecord($name) not initialized")
            } catch (e: Exception) {
                EventLog.log("ERROR", "AudioRecord($name) failed: ${e.javaClass.simpleName}: ${e.message}")
            }
        }
        return null
    }

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            TestState.otherCaptureSessions = max(0, configs.size - 1)
            val mine = currentRecord?.activeRecordingConfiguration ?: return
            val silenced = mine.isClientSilenced
            if (silenced != TestState.silencedNow) {
                TestState.silencedNow = silenced
                if (silenced) {
                    TestState.add(TestState.SILENCED_EVENTS)
                    // Count once per episode if the zero-data detector already counted it.
                    if (!TestState.zeroDataNow) TestState.add(TestState.INTERRUPTIONS)
                    if (isCallActive()) TestState.add(TestState.CALL_SILENCED)
                    EventLog.log("INTERRUPT", "Android SILENCED this app's capture (another higher-priority capture or a call). Captures in system: ${configs.size}. Call state=${TestState.callState}, mode=${TestState.audioMode}")
                    endRun()
                } else {
                    TestState.add(TestState.RECOVERIES)
                    EventLog.log("RECOVER", "Capture un-silenced; audio flowing again")
                    TestState.currentRunStartMs = SystemClock.elapsedRealtime()
                }
            }
        }
    }

    @Volatile private var currentRecord: AudioRecord? = null

    private fun recordLoop() {
        val samples = ShortArray(BLOCK)
        var backoffMs = 1000L
        var writer: WavWriter? = null
        var segmentStart = 0L
        var lowStorageLogged = false

        while (!stopRequested) {
            val rec = createRecord()
            if (rec == null) {
                TestState.add(TestState.INIT_FAILURES)
                TestState.add(TestState.INTERRUPTIONS)
                EventLog.log("ERROR", "Could not open the microphone; retrying in ${backoffMs / 1000}s")
                sleepQuietly(backoffMs); backoffMs = minOf(backoffMs * 2, 30_000); continue
            }
            rec.registerAudioRecordingCallback(mainExecutor, recordingCallback)
            currentRecord = rec
            try {
                rec.startRecording()
            } catch (e: Exception) {
                EventLog.log("ERROR", "startRecording failed: ${e.message}")
            }
            if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                TestState.add(TestState.INIT_FAILURES)
                TestState.add(TestState.INTERRUPTIONS)
                EventLog.log("ERROR", "Microphone did not enter RECORDING state (busy?); retrying in ${backoffMs / 1000}s")
                release(rec); sleepQuietly(backoffMs); backoffMs = minOf(backoffMs * 2, 30_000); continue
            }
            EventLog.log("AUDIO", "Recording started: source=${TestState.audioSource}, ${SAMPLE_RATE}Hz mono PCM16, session=${rec.audioSessionId}")
            if (TestState.bootResumePending) {
                TestState.bootResumePending = false
                TestState.add(TestState.BOOT_RESUME_OK)
                EventLog.log("BOOT", "Recording resumed after the restart with user authorization")
            }
            backoffMs = 1000L
            TestState.currentRunStartMs = SystemClock.elapsedRealtime()
            val recStartElapsed = SystemClock.elapsedRealtime()
            var samplesRead = 0L
            var reportedLagMs = 0L
            var zeroRun = 0
            var lastPersist = SystemClock.elapsedRealtime()

            while (!stopRequested) {
                val n = rec.read(samples, 0, BLOCK)
                if (n <= 0) {
                    TestState.add(TestState.READ_ERRORS)
                    TestState.add(TestState.INTERRUPTIONS)
                    EventLog.log("INTERRUPT", "AudioRecord.read returned $n (${readError(n)}); re-opening the microphone")
                    endRun()
                    break
                }
                samplesRead += n
                val blockMs = n * 1000L / SAMPLE_RATE

                // --- level ---
                var sum = 0.0; var allZero = true
                for (i in 0 until n) { val s = samples[i].toInt(); if (s != 0) allZero = false; sum += s.toDouble() * s }
                val rms = sqrt(sum / n)
                val db = if (rms < 1) -90f else (20 * log10(rms / 32768.0)).toFloat()
                TestState.levelDb = db
                TestState.peakDb = max(TestState.peakDb - 0.5f, db)
                TestState.pushLevel(db)

                // --- digital silence (OS muting without a callback) ---
                if (allZero) {
                    zeroRun++
                    if (zeroRun == ZERO_EPISODE_BLOCKS && !TestState.silencedNow) {
                        TestState.zeroDataNow = true
                        TestState.add(TestState.ZERO_EPISODES)
                        TestState.add(TestState.INTERRUPTIONS)
                        EventLog.log("INTERRUPT", "Microphone is delivering exact digital silence (all-zero samples for 1 s). Call=${TestState.callState}, mode=${TestState.audioMode}")
                        endRun()
                    }
                } else {
                    if (TestState.zeroDataNow) {
                        TestState.zeroDataNow = false
                        TestState.add(TestState.RECOVERIES)
                        EventLog.log("RECOVER", "Real audio is back after a digital-silence period")
                        TestState.currentRunStartMs = SystemClock.elapsedRealtime()
                    }
                    zeroRun = 0
                }

                // --- classify block into scenarios ---
                val nz = if (allZero) 0L else 1L
                val cdb = if (allZero) 0L else (db * 100).toLong()
                val call = isCallActive()
                if (call != lastBlockCall) { segmentNeeded = true; lastBlockCall = call }
                TestState.add(TestState.REC_MS, blockMs)
                when {
                    call -> { TestState.add(TestState.CALL_MS, blockMs); TestState.add(TestState.CALL_BLOCKS); TestState.add(TestState.CALL_NZ, nz); TestState.add(TestState.CALL_DB, cdb) }
                    !TestState.screenOn || TestState.keyguardLocked -> { TestState.add(TestState.LOCK_MS, blockMs); TestState.add(TestState.LOCK_BLOCKS); TestState.add(TestState.LOCK_NZ, nz); TestState.add(TestState.LOCK_DB, cdb) }
                    !TestState.appInForeground -> { TestState.add(TestState.BG_MS, blockMs); TestState.add(TestState.BG_BLOCKS); TestState.add(TestState.BG_NZ, nz); TestState.add(TestState.BG_DB, cdb) }
                    else -> { TestState.add(TestState.FG_MS, blockMs); TestState.add(TestState.FG_BLOCKS); TestState.add(TestState.FG_NZ, nz); TestState.add(TestState.FG_DB, cdb) }
                }
                if (!TestState.silencedNow && !TestState.zeroDataNow) {
                    TestState.max(TestState.LONGEST_RUN_MS, SystemClock.elapsedRealtime() - TestState.currentRunStartMs)
                }

                // --- gap detection: audio delivered vs wall clock ---
                val lagMs = (SystemClock.elapsedRealtime() - recStartElapsed) - samplesRead * 1000 / SAMPLE_RATE
                if (lagMs - reportedLagMs > 1000) {
                    TestState.add(TestState.GAPS); TestState.add(TestState.GAP_MS, lagMs - reportedLagMs)
                    EventLog.log("GAP", "Audio delivery fell ${lagMs - reportedLagMs} ms behind the clock (CPU suspended or buffer overrun?)")
                    reportedLagMs = lagMs
                }

                // --- write WAV, rotate segments ---
                val now = System.currentTimeMillis()
                if (writer == null || segmentNeeded || now - segmentStart > SEGMENT_MS) {
                    writer?.let { closeWriter(it) }
                    writer = null
                    segmentNeeded = false
                    val dir = File(getExternalFilesDir(null), "recordings").apply { mkdirs() }
                    if (dir.usableSpace < MIN_FREE_BYTES) {
                        if (!lowStorageLogged) EventLog.log("STORAGE", "Less than 300 MB free: audio is no longer saved; measurements continue")
                        lowStorageLogged = true
                    } else {
                        val f = File(dir, "rec_${nameFmt.format(Date(now))}${if (call) "_CALL" else ""}.wav")
                        writer = WavWriter(f, SAMPLE_RATE)
                        segmentStart = now
                        TestState.currentFile = f.name
                        TestState.add(TestState.FILES)
                        EventLog.log("FILE", "New recording segment ${f.name}${if (call) " (during a phone call)" else ""}")
                    }
                }
                try { writer?.write(samples, n) } catch (e: Exception) {
                    EventLog.log("STORAGE", "Write failed: ${e.message}"); writer = null
                }

                if (SystemClock.elapsedRealtime() - lastPersist > 5000) {
                    TestState.set(TestState.BYTES, recordingsBytes())
                    TestState.persist(); lastPersist = SystemClock.elapsedRealtime()
                }
            }
            currentRecord = null
            release(rec)
            if (!stopRequested) sleepQuietly(500)
        }
        writer?.let { closeWriter(it) }
        TestState.set(TestState.BYTES, recordingsBytes())
        TestState.persist()
        EventLog.log("AUDIO", "Recorder thread finished")
    }

    private fun closeWriter(w: WavWriter) {
        try { w.close() } catch (_: Exception) {}
    }

    private fun recordingsBytes(): Long =
        File(getExternalFilesDir(null), "recordings").listFiles()?.sumOf { it.length() } ?: 0L

    private fun endRun() {
        TestState.max(TestState.LONGEST_RUN_MS, SystemClock.elapsedRealtime() - TestState.currentRunStartMs)
    }

    private fun release(r: AudioRecord) {
        try { r.unregisterAudioRecordingCallback(recordingCallback) } catch (_: Exception) {}
        try { if (r.recordingState == AudioRecord.RECORDSTATE_RECORDING) r.stop() } catch (_: Exception) {}
        r.release()
    }

    private fun readError(n: Int) = when (n) {
        AudioRecord.ERROR_INVALID_OPERATION -> "ERROR_INVALID_OPERATION"
        AudioRecord.ERROR_BAD_VALUE -> "ERROR_BAD_VALUE"
        AudioRecord.ERROR_DEAD_OBJECT -> "ERROR_DEAD_OBJECT (audio server lost the stream)"
        AudioRecord.ERROR -> "ERROR"
        0 -> "no data"
        else -> "code $n"
    }

    private fun sleepQuietly(ms: Long) {
        val end = SystemClock.elapsedRealtime() + ms
        while (!stopRequested && SystemClock.elapsedRealtime() < end) Thread.sleep(100)
    }

    fun isCallActive(): Boolean =
        TestState.callState == "OFFHOOK" || TestState.audioMode == "IN_CALL" || TestState.audioMode == "CALL_SCREENING"

    // ------------------------------------------------------------------ listeners

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> { TestState.screenOn = false; TestState.add(TestState.SCREEN_OFF); EventLog.log("SCREEN", "Screen OFF") }
                Intent.ACTION_SCREEN_ON -> { TestState.screenOn = true; TestState.add(TestState.SCREEN_ON); EventLog.log("SCREEN", "Screen ON (locked=${keyguard.isKeyguardLocked})") }
                Intent.ACTION_USER_PRESENT -> { TestState.add(TestState.UNLOCKS); EventLog.log("SCREEN", "Device unlocked by user") }
            }
            TestState.keyguardLocked = keyguard.isKeyguardLocked
        }
    }

    private val modeListener = AudioManager.OnModeChangedListener { mode ->
        val name = modeName(mode)
        val wasCall = isCallActive()
        TestState.audioMode = name
        EventLog.log("AUDIO", "Audio mode changed to $name")
        onCallMaybeChanged(wasCall)
    }

    private val keyguardPoll = object : Runnable {
        override fun run() {
            TestState.keyguardLocked = keyguard.isKeyguardLocked
            main.postDelayed(this, 1000)
        }
    }

    private fun registerListeners() {
        if (receiversRegistered) return
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, screenReceiver, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        TestState.screenOn = getSystemService(PowerManager::class.java).isInteractive
        TestState.keyguardLocked = keyguard.isKeyguardLocked
        main.post(keyguardPoll)

        audioManager.addOnModeChangedListener(mainExecutor, modeListener)
        TestState.audioMode = modeName(audioManager.mode)

        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            try {
                val tm = getSystemService(TelephonyManager::class.java)
                val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) {
                        val wasCall = isCallActive()
                        TestState.callState = when (state) {
                            TelephonyManager.CALL_STATE_RINGING -> "RINGING"
                            TelephonyManager.CALL_STATE_OFFHOOK -> "OFFHOOK"
                            else -> "IDLE"
                        }
                        EventLog.log("CALL", "Call state: ${TestState.callState}")
                        onCallMaybeChanged(wasCall)
                    }
                }
                tm.registerTelephonyCallback(mainExecutor, cb)
                telephonyCallback = cb
            } catch (e: Exception) {
                EventLog.log("CALL", "Call-state listener unavailable: ${e.message}")
            }
        } else {
            TestState.callState = "UNKNOWN (phone permission not granted; using audio mode only)"
            EventLog.log("CALL", "READ_PHONE_STATE not granted: call detection uses the audio mode only")
        }
        receiversRegistered = true
    }

    private fun onCallMaybeChanged(wasCall: Boolean) {
        val nowCall = isCallActive()
        if (nowCall == wasCall) return
        if (nowCall) {
            TestState.add(TestState.CALLS)
            EventLog.log("CALL", "Phone call ACTIVE. Recording continues; watch level and silencing. Consent of all parties required.")
        } else {
            val avg = TestState.avgDb(TestState.CALL_DB, TestState.CALL_NZ)
            EventLog.log("CALL", "Phone call ENDED. Call totals so far: ${TestState.get(TestState.CALL_MS) / 1000}s, non-silent blocks ${TestState.get(TestState.CALL_NZ)}/${TestState.get(TestState.CALL_BLOCKS)}, avg ${avg?.let { "%.1f dBFS".format(it) } ?: "n/a"}")
        }
    }

    private fun unregisterListeners() {
        if (!receiversRegistered) return
        try { unregisterReceiver(screenReceiver) } catch (_: Exception) {}
        main.removeCallbacks(keyguardPoll)
        try { audioManager.removeOnModeChangedListener(modeListener) } catch (_: Exception) {}
        telephonyCallback?.let { cb ->
            try { getSystemService(TelephonyManager::class.java).unregisterTelephonyCallback(cb) } catch (_: Exception) {}
        }
        telephonyCallback = null
        receiversRegistered = false
    }

    private fun modeName(m: Int) = when (m) {
        AudioManager.MODE_NORMAL -> "NORMAL"
        AudioManager.MODE_RINGTONE -> "RINGTONE"
        AudioManager.MODE_IN_CALL -> "IN_CALL"
        AudioManager.MODE_IN_COMMUNICATION -> "IN_COMMUNICATION (VoIP)"
        AudioManager.MODE_CALL_SCREENING -> "CALL_SCREENING"
        AudioManager.MODE_CALL_REDIRECT -> "CALL_REDIRECT"
        AudioManager.MODE_COMMUNICATION_REDIRECT -> "COMMUNICATION_REDIRECT"
        else -> "MODE_$m"
    }

    // ------------------------------------------------------------------ audio focus (optional)

    /**
     * Audio focus governs playback, not capture: a recorder does not need it, and
     * holding it would duck other apps for the whole test. It is therefore OFF by
     * default and only requested when the user switches it on, to observe focus
     * changes (calls, alarms, other media) in the log.
     */
    private fun applyFocusSetting() {
        if (!TestState.running) return
        if (TestState.holdAudioFocus) requestFocus() else abandonFocus()
    }

    private fun requestFocus() {
        if (focusRequest != null) return
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setOnAudioFocusChangeListener({ change ->
                val name = when (change) {
                    AudioManager.AUDIOFOCUS_GAIN -> "GAIN"
                    AudioManager.AUDIOFOCUS_LOSS -> "LOSS"
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> "LOSS_TRANSIENT"
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> "LOSS_TRANSIENT_CAN_DUCK"
                    else -> "change $change"
                }
                if (change < 0) TestState.add(TestState.FOCUS_LOSS)
                TestState.focusState = name
                EventLog.log("FOCUS", "Audio focus $name (capture continues; focus does not control the microphone)")
            }, main)
            .build()
        val r = audioManager.requestAudioFocus(req)
        TestState.focusState = when (r) {
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> "GRANTED"
            AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> "DELAYED"
            else -> "FAILED"
        }
        focusRequest = req
        EventLog.log("FOCUS", "Audio focus requested: ${TestState.focusState}")
    }

    private fun abandonFocus() {
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it); EventLog.log("FOCUS", "Audio focus released") }
        focusRequest = null
        TestState.focusState = "not requested"
    }

    // ------------------------------------------------------------------ notification + env

    private val notificationUpdater = object : Runnable {
        override fun run() {
            if (!TestState.running) return
            val dur = Format.duration(TestState.get(TestState.REC_MS))
            val status = when {
                TestState.silencedNow -> "SILENCED by Android"
                TestState.zeroDataNow -> "receiving silence"
                else -> "%.0f dBFS".format(TestState.levelDb)
            }
            try {
                NotificationManagerCompat.from(this@RecorderService)
                    .notify(Notifications.ID_RECORDING, Notifications.recording(this@RecorderService, "$dur · $status · tap STOP to end"))
            } catch (_: SecurityException) {}
            main.postDelayed(this, 5000)
        }
    }

    private fun logEnvironment() {
        val pm = getSystemService(PowerManager::class.java)
        val am = getSystemService(android.app.ActivityManager::class.java)
        EventLog.log("ENV", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT}), build ${android.os.Build.DISPLAY}")
        EventLog.log("ENV", "Battery optimization ignored=${pm.isIgnoringBatteryOptimizations(packageName)}, background restricted=${am.isBackgroundRestricted}, power save=${pm.isPowerSaveMode}")
    }
}
