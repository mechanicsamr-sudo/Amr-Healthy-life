package com.amr.companion

import android.Manifest
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.amr.companion.data.AudioConversationEntity
import com.amr.companion.data.AudioStatus
import com.amr.companion.data.ListeningSessionEntity
import com.amr.companion.data.ListeningSettings
import com.amr.companion.data.Recognition
import com.amr.companion.data.TranscriptSegmentEntity
import com.amr.companion.voice.LongFormRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.text.DateFormat
import java.util.Date

/**
 * Listening mode (Phase 4): a foreground service of type "microphone".
 *
 * Rules kept here on purpose:
 * - Started only by the user from the app (Android 14+ also requires that).
 * - A persistent notification with a Stop action is shown the whole time,
 *   and Android shows its own microphone indicator.
 * - Only recognised text is stored, in the encrypted audio database. Audio is
 *   never written to storage.
 * - Recording pauses during phone and VoIP calls, and while the user talks to
 *   the assistant by voice.
 * - It stops by itself at the configured limit. If Android kills it, it is not
 *   restarted in the background (START_NOT_STICKY).
 */
class ListeningService : Service(), LongFormRecognizer.Listener {
    companion object {
        const val ACTION_START = "com.amr.companion.listening.START"
        const val ACTION_STOP = "com.amr.companion.listening.STOP"
        /** Audio conversations with fewer words are kept but not summarised. */
        private const val MIN_WORDS = 12

        fun start(ctx: Context) = ContextCompat.startForegroundService(ctx, Intent(ctx, ListeningService::class.java).setAction(ACTION_START))
        fun stop(ctx: Context) { ctx.startService(Intent(ctx, ListeningService::class.java).setAction(ACTION_STOP)) }
    }

    private val app get() = application as CompanionApp
    @OptIn(ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(1)      // keeps DB writes in order
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recognizer: LongFormRecognizer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioManager: AudioManager? = null
    private val modeListener = AudioManager.OnModeChangedListener { onAudioMode(it) }
    private var settings = ListeningSettings()
    private var sessionId = 0L
    private var conversation: AudioConversationEntity? = null
    private var lastSegmentEnd = 0L
    private var pausedSince = 0L
    private var pausedTotal = 0L
    private var stopping = false
    private val jobs = mutableListOf<Job>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { finish("user"); return START_NOT_STICKY }
            ACTION_START -> if (ListeningHub.state.value.running) return START_NOT_STICKY
            else -> { stopSelf(); return START_NOT_STICKY }   // never restarted by the system
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ListeningHub.set { ListeningHub.State(failure = ListeningHub.Failure.PERMISSION) }
            stopSelf(); return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(this, Notifications.ID_LISTENING, Notifications.listening(this, getString(R.string.n_starting)),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            // Android 14+ refuses a microphone service started while the app is not visible.
            ListeningHub.set { ListeningHub.State(failure = ListeningHub.Failure.START_REFUSED) }
            stopSelf(); return START_NOT_STICKY
        }
        begin()
        return START_NOT_STICKY
    }

    private fun begin() {
        val s = runBlocking { app.settings.settings.first() }
        settings = s.listening
        val now = System.currentTimeMillis()
        val windowLeft = ListeningSchedule.minutesLeftInWindow(java.time.LocalDateTime.now(), settings)
        val endsAt = minOf(now + settings.maxHours * 3_600_000L, windowLeft?.let { now + it * 60_000L } ?: Long.MAX_VALUE)
        sessionId = runBlocking(io) { app.audio.audio().insertSession(ListeningSessionEntity(startedAt = now, language = settings.language.tag)) }
        ListeningHub.set { ListeningHub.State(running = true, sessionId = sessionId, startedAt = now, endsAt = endsAt, recognizer = LongFormRecognizer.State.STARTING) }

        wakeLock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "companion:listening").apply {
            acquire(endsAt - now + 60_000)
        }
        audioManager = getSystemService(AudioManager::class.java).also { am ->
            am.addOnModeChangedListener(mainExecutor, modeListener)
            onAudioMode(am.mode)
        }
        recognizer = LongFormRecognizer(this, this).also {
            it.start(settings.language.tag, allowServiceFallback = s.voice.recognition == Recognition.ON_DEVICE_FIRST)
        }
        // Pause reasons from elsewhere (voice chat, spoken replies).
        jobs += scope.launch { ListeningHub.pauses.collect { applyPauses(it) } }
        // Time limit, and closing an audio conversation after a long silence.
        jobs += scope.launch {
            while (true) {
                delay(15_000)
                if (System.currentTimeMillis() >= endsAt) { finish("limit"); break }
                closeIfSilent()
            }
        }
    }

    private fun onAudioMode(mode: Int) {
        val inCall = mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION ||
            mode == AudioManager.MODE_CALL_SCREENING || mode == AudioManager.MODE_CALL_REDIRECT || mode == AudioManager.MODE_COMMUNICATION_REDIRECT
        if (inCall) ListeningHub.hold(ListeningHub.Pause.CALL) else ListeningHub.release(ListeningHub.Pause.CALL)
    }

    private fun applyPauses(p: Set<ListeningHub.Pause>) {
        ListeningHub.set { it.copy(pauses = p) }
        val r = recognizer ?: return
        if (p.isNotEmpty()) {
            if (pausedSince == 0L) pausedSince = System.currentTimeMillis()
            r.pause()
        } else {
            if (pausedSince != 0L) { pausedTotal += System.currentTimeMillis() - pausedSince; pausedSince = 0L }
            r.resume()
        }
        updateNotification()
    }

    // ---- LongFormRecognizer.Listener (main thread) -------------------------------------

    override fun onSegment(text: String, startedAt: Long, endedAt: Long, confidence: Float) {
        if (stopping) return
        ListeningHub.set { it.copy(segments = it.segments + 1, lastText = text) }
        val gapMs = settings.gapMinutes * 60_000L
        val lang = settings.language.tag
        scope.launch(io) {
            val dao = app.audio.audio()
            var c = conversation
            if (c != null && startedAt - lastSegmentEnd > gapMs) { closeConversation(c); c = null }
            if (c == null) {
                val id = dao.insertConversation(AudioConversationEntity(sessionId = sessionId, startedAt = startedAt, endedAt = endedAt))
                c = AudioConversationEntity(id = id, sessionId = sessionId, startedAt = startedAt, endedAt = endedAt)
            }
            dao.insertSegment(TranscriptSegmentEntity(conversationId = c.id, startedAt = startedAt, endedAt = endedAt, text = text,
                language = lang, confidence = confidence))
            c = c.copy(endedAt = endedAt, segmentCount = c.segmentCount + 1, wordCount = c.wordCount + text.split(Regex("\\s+")).count { it.isNotBlank() })
            dao.updateConversation(c)
            conversation = c
            lastSegmentEnd = endedAt
        }
        updateNotification()
    }

    override fun onLevel(level: Float) = ListeningHub.set { it.copy(level = level) }

    override fun onState(state: LongFormRecognizer.State, mode: LongFormRecognizer.Mode?) {
        ListeningHub.set { it.copy(recognizer = state, mode = mode) }
        if (mode != null) scope.launch(io) {
            app.audio.audio().session(sessionId)?.let { s ->
                if (!s.engine.contains(mode.name)) app.audio.audio().updateSession(s.copy(engine = (s.engine.split(',').filter { it.isNotBlank() } + mode.name).joinToString(",")))
            }
        }
        if (state == LongFormRecognizer.State.FAILED && !stopping) {
            ListeningHub.set { it.copy(failure = if (mode == null) ListeningHub.Failure.NO_RECOGNIZER else ListeningHub.Failure.ALL_PATHS_FAILED) }
            Notifications.stopped(this, getString(R.string.n_stopped_failed))
            finish("error")
        } else updateNotification()
    }

    override fun onModeFailed(mode: LongFormRecognizer.Mode, errorCode: Int, next: LongFormRecognizer.Mode?) {
        ListeningHub.set { it.copy(failedModes = it.failedModes + mode) }
    }

    // ------------------------------------------------------------------------------------

    private suspend fun closeConversation(c: AudioConversationEntity) {
        val status = if (c.wordCount < MIN_WORDS) AudioStatus.SHORT else AudioStatus.CLOSED
        app.audio.audio().updateConversation(c.copy(status = status))
        conversation = null
        if (status == AudioStatus.CLOSED && settings.autoSummarize) app.audioIntelligence.summarizeLater(c.id)
    }

    private fun closeIfSilent() {
        val gapMs = settings.gapMinutes * 60_000L
        scope.launch(io) {
            val c = conversation ?: return@launch
            if (System.currentTimeMillis() - lastSegmentEnd > gapMs) closeConversation(c)
        }
    }

    private fun updateNotification() {
        val st = ListeningHub.state.value
        if (!st.running) return
        val until = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(st.endsAt))
        val text = when {
            ListeningHub.Pause.CALL in st.pauses -> getString(R.string.n_paused_call)
            st.pauses.isNotEmpty() -> getString(R.string.n_paused_voice)
            st.recognizer == LongFormRecognizer.State.STARTING -> getString(R.string.n_starting)
            else -> getString(if (st.mode == LongFormRecognizer.Mode.MIC_SERVICE) R.string.n_listening_service else R.string.n_listening_on_device, st.segments, until)
        }
        getSystemService(NotificationManager::class.java).notify(Notifications.ID_LISTENING, Notifications.listening(this, text))
    }

    private fun finish(reason: String) {
        if (stopping) return
        stopping = true
        jobs.forEach { it.cancel() }
        recognizer?.stop(); recognizer = null
        audioManager?.removeOnModeChangedListener(modeListener)
        ListeningHub.release(ListeningHub.Pause.CALL)
        val endedAt = System.currentTimeMillis()
        if (pausedSince != 0L) pausedTotal += endedAt - pausedSince
        val sid = sessionId
        val paused = pausedTotal
        app.appScope.launch(io) {
            conversation?.let { closeConversation(it) }
            if (sid != 0L) app.audio.audio().session(sid)?.let { app.audio.audio().updateSession(it.copy(endedAt = endedAt, endReason = reason, pausedMs = paused)) }
        }
        if (reason == "limit") Notifications.stopped(this, getString(R.string.n_stopped_limit))
        ListeningHub.set { it.copy(running = false, recognizer = LongFormRecognizer.State.STOPPED, level = 0f, pauses = emptySet()) }
        wakeLock?.let { if (it.isHeld) it.release() }; wakeLock = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (!stopping && sessionId != 0L) finish("killed")
        scope.cancel()
        super.onDestroy()
    }
}
