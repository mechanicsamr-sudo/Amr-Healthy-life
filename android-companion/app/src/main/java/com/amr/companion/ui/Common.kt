package com.amr.companion.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.amr.companion.R
import com.amr.companion.avatar.AvatarAppearance
import com.amr.companion.avatar.AvatarState
import com.amr.companion.data.CharacterProfile
import com.amr.companion.data.Gender

fun CharacterProfile.appearance(): AvatarAppearance {
    val f = gender == Gender.FEMALE
    val path = customImagePath
    return if (appearance == "custom" && path != null) AvatarAppearance.Portrait(f, path) else AvatarAppearance.Placeholder(f)
}

@Composable
fun AvatarState.label(): String = stringResource(when (this) {
    AvatarState.IDLE -> R.string.state_idle
    AvatarState.LISTENING -> R.string.state_listening
    AvatarState.PROCESSING -> R.string.state_processing
    AvatarState.THINKING -> R.string.state_thinking
    AvatarState.SPEAKING -> R.string.state_speaking
    AvatarState.INTERRUPTED -> R.string.state_interrupted
    AvatarState.ERROR -> R.string.state_error
})
