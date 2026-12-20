package com.amr.companion.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.io.IOException
import java.io.OutputStream
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Long-form transcription for Listening mode (Phase 4). Must be used on the
 * main thread, from a running microphone foreground service.
 *
 * Paths, tried in this order:
 * 1. [Mode.PIPE_ON_DEVICE]: this app records the microphone with AudioRecord
 *    and streams the PCM through an in-memory pipe to the on-device
 *    recognizer in a segmented session (Android 13 API). Audio never touches
 *    the disk. The microphone is attributed to this app, so the privacy dot and
 *    the foreground-service notification match what is happening.
 * 2. [Mode.MIC_ON_DEVICE]: the on-device recognizer opens the microphone itself.
 * 3. [Mode.MIC_SERVICE]: the phone's default speech service, only if the user
 *    allows it (it may send audio to its provider's servers).
 *
 * A path is abandoned after repeated immediate failures without any result.
 * Whether a path works depends on the phone's recognizer and must be verified
 * on the device. Segment times are approximate (when the recogniser reported
 * the text, not exact word timings).
 */
class LongFormRecognizer(context: Context, private val listener: Listener) {
    private val ctx = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    enum class Mode { PIPE_ON_DEVICE, MIC_ON_DEVICE, MIC_SERVICE }
    enum class State { STOPPED, STARTING, LISTENING, PAUSED, FAILED }

    interface Listener {
        fun onSegment(text: String, startedAt: Long, endedAt: Long, confidence: Float)
        fun onLevel(level: Float)
        fun onState(state: State, mode: Mode?)
        /** A path was given up; [next] is the path tried now, or null when nothing is left. */
        fun onModeFailed(mode: Mode, errorCode: Int, next: Mode?)
    }

    private var localeTag = "ar-EG"
    private var allowService = false
    private var mode: Mode? = null
    private var running = false
    private var paused = false
    private var recognizer: SpeechRecognizer? = null
    private var recognizerMode: Mode? = null
    private var readFd: ParcelFileDescriptor? = null
    @Volatile private var out: OutputStream? = null
    private var audioThread: Thread? = null
    @Volatile private var audioRunning = false
    private var sessionStartedAt = 0L
    private var lastSegmentEnd = 0L
    private var fastFailures = 0
    private var lastStartAt = 0L
    private var gotResultThisMode = false
    private var generation = 0

    val currentMode: Mode? get() = mode

    /** Starts listening. [allowServiceFallback]: the user allows the phone's (possibly online) speech service. */
    fun start(localeTag: String, allowServiceFallback: Boolean) {
        this.localeTag = localeTag
        allowService = allowServiceFallback
        running = true
        paused = false
        fastFailures = 0
        val first = when {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx) -> Mode.PIPE_ON_DEVICE
            allowService && SpeechRecognizer.isRecognitionAvailable(ctx) -> Mode.MIC_SERVICE
            else -> null
        }
        if (first == null) {
            running = false
            listener.onState(State.FAILED, null)
            return
        }
        switchTo(first)
    }

    /** Stops recognition and the microphone (e.g. during a phone call). */
    fun pause() {
        if (!running || paused) return
        paused = true
        teardownSession()
        stopAudio()
        listener.onState(State.PAUSED, mode)
    }

    fun resume() {
        if (!running || !paused) return
        paused = false
        mode?.let { startSession(it) }
    }

    fun stop() {
        running = false
        paused = false
        generation++
        main.removeCallbacksAndMessages(null)
        teardownSession()
        stopAudio()
        recognizer?.destroy(); recognizer = null; recognizerMode = null
        listener.onState(State.STOPPED, mode)
    }

    // ------------------------------------------------------------------

    private fun switchTo(m: Mode) {
        mode = m
        gotResultThisMode = false
        fastFailures = 0
        if (m != Mode.PIPE_ON_DEVICE) stopAudio()
        startSession(m)
    }

    private fun startSession(m: Mode) {
        if (!running || paused) return
        listener.onState(State.STARTING, m)
        val r = recognizerFor(m)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
            if (m != Mode.MIC_SERVICE) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        if (m == Mode.PIPE_ON_DEVICE) {
            if (!ensureAudio()) { fail(m, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, fatal = true); return }
            val pipe = try { ParcelFileDescriptor.createPipe() } catch (e: IOException) { fail(m, SpeechRecognizer.ERROR_CLIENT); return }
            readFd = pipe[0]
            out = ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SAMPLE_RATE)
            // The session lasts as long as the audio source; results arrive per segment.
            intent.putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        } else {
            intent.putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS)
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, SESSION_MS)
        }
        val gen = ++generation
        r.setRecognitionListener(callbacks(gen, m))
        sessionStartedAt = System.currentTimeMillis()
        lastSegmentEnd = sessionStartedAt
        lastStartAt = SystemClock.elapsedRealtime()
        try {
            r.startListening(intent)
        } catch (e: Exception) {
            fail(m, SpeechRecognizer.ERROR_CLIENT)
        }
    }

    private fun recognizerFor(m: Mode): SpeechRecognizer {
        recognizer?.let { if (recognizerMode == m || (recognizerMode != Mode.MIC_SERVICE && m != Mode.MIC_SERVICE)) return it }
        recognizer?.destroy()
        val r = if (m == Mode.MIC_SERVICE) SpeechRecognizer.createSpeechRecognizer(ctx) else SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
        recognizer = r; recognizerMode = m
        return r
    }

    private fun callbacks(gen: Int, m: Mode) = object : RecognitionListener {
        private fun live() = gen == generation && running && !paused
        override fun onReadyForSpeech(params: Bundle?) { if (live()) listener.onState(State.LISTENING, m) }
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) { if (live() && m != Mode.PIPE_ON_DEVICE) listener.onLevel(rmsToLevel(rmsdB)) }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onSegmentResults(segmentResults: Bundle) { if (live()) deliver(segmentResults) }
        override fun onEndOfSegmentedSession() { if (live()) restartSoon(m, RESTART_MS) }
        override fun onResults(results: Bundle?) {
            // Recognisers without segmented sessions end after one utterance.
            if (!live()) return
            results?.let(::deliver)
            restartSoon(m, RESTART_MS)
        }
        override fun onError(error: Int) {
            if (!live()) return
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> restartSoon(m, RESTART_MS)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail(m, error, fatal = true)
                else -> fail(m, error)
            }
        }
    }

    private fun deliver(b: Bundle) {
        val text = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
        val conf = b.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull() ?: -1f
        val now = System.currentTimeMillis()
        if (text.isNotEmpty()) {
            gotResultThisMode = true
            fastFailures = 0
            listener.onSegment(text, lastSegmentEnd, now, conf)
        }
        lastSegmentEnd = now
    }

    private fun restartSoon(m: Mode, delay: Long) {
        teardownSession()
        val gen = generation
        main.postDelayed({ if (gen == generation && running && !paused && mode == m) startSession(m) }, delay)
    }

    /** A failure soon after starting, before any result, counts toward abandoning the path. */
    private fun fail(m: Mode, code: Int, fatal: Boolean = false) {
        teardownSession()
        val quick = SystemClock.elapsedRealtime() - lastStartAt < QUICK_FAIL_MS
        if (quick && !gotResultThisMode) fastFailures++ else fastFailures = 0
        val giveUp = fatal || code in SpeechInput.LANGUAGE_ERRORS || fastFailures >= MAX_FAST_FAILURES
        if (!giveUp) {
            restartSoon(m, (RESTART_MS * (1 shl fastFailures.coerceAtMost(4))).coerceAtMost(8_000))
            return
        }
        val next = if (fatal) null else when (m) {
            Mode.PIPE_ON_DEVICE -> Mode.MIC_ON_DEVICE
            Mode.MIC_ON_DEVICE -> if (allowService && SpeechRecognizer.isRecognitionAvailable(ctx)) Mode.MIC_SERVICE else null
            Mode.MIC_SERVICE -> null
        }
        listener.onModeFailed(m, code, next)
        if (next != null) {
            switchTo(next)
        } else {
            running = false
            stopAudio()
            listener.onState(State.FAILED, m)
        }
    }

    private fun teardownSession() {
        generation++
        recognizer?.cancel()
        try { out?.close() } catch (_: IOException) {}
        out = null
        try { readFd?.close() } catch (_: IOException) {}
        readFd = null
    }

    // ---- microphone capture for PIPE mode --------------------------------------------

    private fun ensureAudio(): Boolean {
        if (audioRunning) return true
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            @Suppress("MissingPermission")
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, BLOCK_BYTES * 4))
        } catch (e: Exception) { return false }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return false }
        audioRunning = true
        audioThread = Thread({
            val buf = ByteArray(BLOCK_BYTES)
            try {
                rec.startRecording()
                var lastLevel = 0L
                while (audioRunning) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n <= 0) continue
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastLevel > 150) {
                        lastLevel = now
                        val lvl = pcmLevel(buf, n)
                        main.post { if (audioRunning) listener.onLevel(lvl) }
                    }
                    val o = out ?: continue      // between sessions: audio is dropped, never stored
                    try { o.write(buf, 0, n) } catch (e: IOException) {
                        // The recogniser closed its end; the session callbacks restart it.
                        if (out === o) out = null
                    }
                }
            } finally {
                try { rec.stop() } catch (_: Exception) {}
                rec.release()
            }
        }, "listening-audio").apply { priority = Thread.MAX_PRIORITY; start() }
        return true
    }

    private fun stopAudio() {
        audioRunning = false
        audioThread?.let { if (it !== Thread.currentThread()) it.join(500) }
        audioThread = null
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val BLOCK_BYTES = SAMPLE_RATE / 10 * 2          // 100 ms of 16-bit mono
        private const val SESSION_MS = 60L * 60 * 1000
        private const val RESTART_MS = 250L
        private const val QUICK_FAIL_MS = 4_000L
        private const val MAX_FAST_FAILURES = 3

        /** 0..1 level from 16-bit little-endian PCM. */
        fun pcmLevel(buf: ByteArray, n: Int): Float {
            var sum = 0.0
            var count = 0
            var i = 0
            while (i + 1 < n) {
                val s = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xff)).toShort().toInt()
                sum += s.toDouble() * s
                count++
                i += 2
            }
            if (count == 0) return 0f
            val rms = sqrt(sum / count)
            if (rms < 1) return 0f
            val db = 20 * log10(rms / 32768.0)        // -90 .. 0 dBFS
            return ((db + 60) / 50).toFloat().coerceIn(0f, 1f)
        }
    }
}
