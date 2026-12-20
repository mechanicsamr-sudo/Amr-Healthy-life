package com.amr.companion

import com.amr.companion.voice.LongFormRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Live state of Listening mode, shared by the service and the UI, and the
 * reasons it is paused right now. The service is the only writer of
 * [state]; anyone may add or remove a pause reason.
 */
object ListeningHub {
    enum class Pause { CALL, VOICE_CHAT }

    data class State(
        val running: Boolean = false,
        val sessionId: Long? = null,
        val startedAt: Long = 0,
        val endsAt: Long = 0,
        val recognizer: LongFormRecognizer.State = LongFormRecognizer.State.STOPPED,
        val mode: LongFormRecognizer.Mode? = null,
        val segments: Int = 0,
        val lastText: String = "",
        val level: Float = 0f,
        val pauses: Set<Pause> = emptySet(),
        /** Set when the last session ended because nothing could transcribe. */
        val failure: Failure? = null,
        /** Paths that failed in this session (shown to the user). */
        val failedModes: List<LongFormRecognizer.Mode> = emptyList(),
    )

    enum class Failure { NO_RECOGNIZER, PERMISSION, START_REFUSED, ALL_PATHS_FAILED }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    internal fun set(t: (State) -> State) = _state.update(t)

    private val _pauses = MutableStateFlow<Set<Pause>>(emptySet())
    val pauses: StateFlow<Set<Pause>> = _pauses

    fun hold(reason: Pause) = _pauses.update { it + reason }
    fun release(reason: Pause) = _pauses.update { it - reason }
}
