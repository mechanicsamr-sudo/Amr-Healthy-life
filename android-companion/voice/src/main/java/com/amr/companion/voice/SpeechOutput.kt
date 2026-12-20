package com.amr.companion.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/**
 * Text-to-speech through the phone's TTS engine (Google or Samsung). Sentences
 * are queued as they arrive; [stop] silences everything immediately.
 */
class SpeechOutput(context: Context) {
    private val ctx = context.applicationContext
    private val ready = CompletableDeferred<Boolean>()
    private val tts = TextToSpeech(ctx) { status -> ready.complete(status == TextToSpeech.SUCCESS) }
    private val pending = ConcurrentHashMap<String, String>()   // utterance id -> text
    private val seq = AtomicLong()

    private val _active = MutableStateFlow(false)     // something queued or playing
    private val _speaking = MutableStateFlow(false)   // audio actually playing
    private val _level = MutableStateFlow(0f)
    private val _caption = MutableStateFlow("")
    val active: StateFlow<Boolean> = _active
    val speaking: StateFlow<Boolean> = _speaking
    val level: StateFlow<Float> = _level
    /** The sentence being spoken now (subtitles). */
    val caption: StateFlow<String> = _caption

    data class VoiceInfo(val name: String, val locale: String, val network: Boolean)
    enum class Result { OK, NOT_READY, LANGUAGE_MISSING, FAILED }

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val audio = ctx.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build()

    init {
        tts.setAudioAttributes(attrs)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {
                pending[id]?.let { _caption.value = it; _speaking.value = true; _level.value = 0.6f }
            }
            override fun onDone(id: String) = finished(id)
            @Deprecated("Deprecated in Java") override fun onError(id: String) = finished(id)
            override fun onError(id: String, errorCode: Int) = finished(id)
            override fun onStop(id: String, interrupted: Boolean) = finished(id)
            override fun onRangeStart(id: String, start: Int, end: Int, frame: Int) {
                // Word boundaries: a pulse per word drives the speaking ring (not lip-sync).
                _level.value = 0.45f + Random.nextFloat() * 0.55f
            }
        })
    }

    suspend fun awaitReady(): Boolean = ready.await()

    /** Queues one sentence. [voiceName] "default" or null uses the engine's voice for [localeTag]. */
    fun speak(text: String, localeTag: String, voiceName: String?, rate: Float, pitch: Float): Result {
        if (!ready.isCompleted || !ready.getCompleted()) return Result.NOT_READY
        val voice = voiceName?.takeIf { it != "default" }?.let { n -> runCatching { tts.voices }.getOrNull()?.firstOrNull { it.name == n } }
        if (voice != null && Locale.forLanguageTag(localeTag).language == voice.locale.language) {
            tts.voice = voice
        } else {
            var r = tts.setLanguage(Locale.forLanguageTag(localeTag))
            if (r < TextToSpeech.LANG_AVAILABLE) r = tts.setLanguage(Locale.forLanguageTag(localeTag.substringBefore('-')))
            if (r < TextToSpeech.LANG_AVAILABLE) return Result.LANGUAGE_MISSING
        }
        tts.setSpeechRate(rate)
        tts.setPitch(pitch)
        if (pending.isEmpty()) audio.requestAudioFocus(focus)
        val id = "u" + seq.incrementAndGet()
        pending[id] = text
        _active.value = true
        if (tts.speak(text, TextToSpeech.QUEUE_ADD, null, id) != TextToSpeech.SUCCESS) {
            finished(id)
            return Result.FAILED
        }
        return Result.OK
    }

    /** Suspends until everything queued has been spoken (or [stop] was called). */
    suspend fun awaitIdle() { _active.first { !it } }

    /** Immediate silence; drops the queue. */
    fun stop() {
        pending.clear()
        runCatching { tts.stop() }
        idle()
    }

    fun voices(language: String): List<VoiceInfo> = runCatching { tts.voices }.getOrNull().orEmpty()
        .filter { it.locale.language == language && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }
        .sortedWith(compareBy({ it.isNetworkConnectionRequired }, { it.name }))
        .map { VoiceInfo(it.name, it.locale.toLanguageTag(), it.isNetworkConnectionRequired) }

    private fun finished(id: String) {
        if (pending.remove(id) == null) return          // stale callback after stop()
        if (pending.isEmpty()) idle()
    }

    private fun idle() {
        _speaking.value = false
        _level.value = 0f
        _caption.value = ""
        _active.value = false
        audio.abandonAudioFocusRequest(focus)
    }
}
