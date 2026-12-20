package com.amr.companion.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Speech-to-text through Android's SpeechRecognizer. The microphone is open
 * only while a [listen] flow is being collected; Android shows its privacy
 * indicator during that time. No audio is stored by this app.
 *
 * Two engines:
 * - ON_DEVICE: the on-device recognizer; audio stays on the phone.
 * - SERVICE: the phone's default speech service (Google or Samsung), which may
 *   process audio on its provider's servers.
 */
class SpeechInput(context: Context) {
    private val ctx = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    enum class Engine { ON_DEVICE, SERVICE }
    enum class Support { INSTALLED, DOWNLOADING, DOWNLOADABLE, ONLINE_ONLY, UNSUPPORTED, UNKNOWN }

    sealed interface Event {
        data class Ready(val engine: Engine) : Event
        data class Level(val value: Float) : Event
        data class Partial(val text: String) : Event
        data object EndOfSpeech : Event
        data class Final(val text: String) : Event
        data class Failed(val code: Int, val engine: Engine) : Event
    }

    @Volatile private var current: SpeechRecognizer? = null

    fun onDeviceAvailable(): Boolean = SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)
    fun serviceAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(ctx)

    /** Opens the microphone and emits recognition events until a final result or an error. */
    fun listen(localeTag: String, engine: Engine): Flow<Event> = callbackFlow {
        val r = create(engine)
        current = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { trySend(Event.Ready(engine)) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) { trySend(Event.Level(rmsToLevel(rmsdB))) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { trySend(Event.EndOfSpeech) }
            override fun onError(error: Int) { trySend(Event.Failed(error, engine)); close() }
            override fun onResults(results: Bundle?) { trySend(Event.Final(best(results))); close() }
            override fun onPartialResults(partialResults: Bundle?) {
                best(partialResults).takeIf { it.isNotBlank() }?.let { trySend(Event.Partial(it)) }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(intent(localeTag))
        awaitClose {
            if (current === r) current = null
            r.cancel()
            r.destroy()
        }
    }.flowOn(Dispatchers.Main.immediate)

    /** "I finished talking": stops the microphone and asks for the final result. */
    fun finish() { main.post { current?.stopListening() } }

    /** Whether the on-device recognizer has (or can download) the language. */
    suspend fun onDeviceSupport(localeTag: String): Support = withContext(Dispatchers.Main.immediate) {
        if (!onDeviceAvailable()) return@withContext Support.UNSUPPORTED
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
        try {
            suspendCancellableCoroutine { cont ->
                r.checkRecognitionSupport(intent(localeTag), ctx.mainExecutor, object : RecognitionSupportCallback {
                    override fun onSupportResult(s: RecognitionSupport) { if (cont.isActive) cont.resume(map(s, localeTag)) }
                    override fun onError(error: Int) { if (cont.isActive) cont.resume(Support.UNKNOWN) }
                })
            }
        } finally {
            r.destroy()
        }
    }

    /** Asks the on-device recognizer to download the language model (the system shows progress). */
    fun downloadOnDevice(localeTag: String) {
        main.post {
            if (!onDeviceAvailable()) return@post
            val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
            r.triggerModelDownload(intent(localeTag))
            main.postDelayed({ r.destroy() }, 10_000)   // keep the connection long enough for the request
        }
    }

    private fun create(engine: Engine): SpeechRecognizer =
        if (engine == Engine.ON_DEVICE) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
        else SpeechRecognizer.createSpeechRecognizer(ctx)

    private fun intent(localeTag: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
    }

    private fun best(b: Bundle?): String =
        b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

    private fun map(s: RecognitionSupport, tag: String): Support {
        fun List<String>.has() = any { it.equals(tag, true) } ||
            any { it.substringBefore('-').equals(tag.substringBefore('-'), true) && it.length <= 3 }
        return when {
            s.installedOnDeviceLanguages.has() -> Support.INSTALLED
            s.pendingOnDeviceLanguages.has() -> Support.DOWNLOADING
            s.supportedOnDeviceLanguages.has() -> Support.DOWNLOADABLE
            s.onlineLanguages.has() -> Support.ONLINE_ONLY
            else -> Support.UNSUPPORTED
        }
    }

    companion object {
        /** Errors after which "on-device first" retries with the phone's speech service. */
        val LANGUAGE_ERRORS = setOf(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
    }
}
