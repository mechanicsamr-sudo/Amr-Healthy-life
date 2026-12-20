package com.amr.companion.avatar

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The seven interaction states the character must show. */
enum class AvatarState { IDLE, LISTENING, PROCESSING, THINKING, SPEAKING, INTERRUPTED, ERROR }

sealed interface AvatarAppearance {
    val female: Boolean
    /** Built-in neutral placeholder bust (shipped until licensed realistic portraits are added). */
    data class Placeholder(override val female: Boolean) : AvatarAppearance
    /** A portrait image the user chose, stored in app-private files. */
    data class Portrait(override val female: Boolean, val filePath: String) : AvatarAppearance
}

/**
 * Pluggable avatar engine. Phase 1 ships [PortraitAvatarRenderer] (still image +
 * procedural motion). A real-time talking-head engine (streaming avatar
 * service, or pre-rendered video loops with visemes) can implement the same
 * interface later without changing any screen.
 *
 * @param speechLevel 0..1 loudness of the current speech, used for mouth/ring motion.
 */
interface AvatarRenderer {
    val id: String
    /** What the engine can really do, so the UI never over-promises. */
    val capabilities: Set<Capability>

    @Composable
    fun Avatar(appearance: AvatarAppearance, state: AvatarState, speechLevel: Float, modifier: Modifier)

    enum class Capability { STATE_ANIMATION, IDLE_MOTION, BLINKING, LIP_SYNC, FACIAL_EXPRESSIONS, PHOTOREALISTIC_VIDEO }
}
