package com.amr.companion.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class Gender { FEMALE, MALE }
enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class AppLanguage(val tag: String) { ARABIC("ar-EG"), ENGLISH("en") }
/** Language the character replies in. */
enum class ReplyLanguage { EGYPTIAN_ARABIC, ENGLISH, MIXED }
enum class Personality { WARM, MOTIVATING, ANALYTICAL, CALM }
enum class SpeakingStyle { FRIENDLY, PROFESSIONAL, CONCISE }
enum class ReplyLength { SHORT, BALANCED, DETAILED }
enum class Effort(val wire: String) { LOW("low"), MEDIUM("medium"), HIGH("high") }
/** When replies are read aloud. */
enum class SpeakMode { VOICE_TURNS, ALWAYS, NEVER }
/** Which speech recognizer may be used. */
enum class Recognition { ON_DEVICE_FIRST, ON_DEVICE_ONLY }

data class VoiceSettings(
    val speakMode: SpeakMode = SpeakMode.VOICE_TURNS,
    /** After a spoken reply, start listening again automatically. */
    val handsFree: Boolean = false,
    val recognition: Recognition = Recognition.ON_DEVICE_FIRST,
    val rate: Float = 1.0f,
    val pitch: Float = 1.0f,
)

/**
 * The character is presentation only. It carries no memory of its own: all
 * conversations and (later) memory records belong to the user and are shared
 * by every character the user picks.
 */
data class CharacterProfile(
    val gender: Gender = Gender.FEMALE,
    /** "builtin" or "custom" (custom = portrait picked by the user, stored in app files). */
    val appearance: String = "builtin",
    val customImagePath: String? = null,
    val name: String = "",
    val personality: Personality = Personality.WARM,
    val speakingStyle: SpeakingStyle = SpeakingStyle.FRIENDLY,
    val replyLanguage: ReplyLanguage = ReplyLanguage.EGYPTIAN_ARABIC,
    val replyLength: ReplyLength = ReplyLength.BALANCED,
    /** Text-to-speech voice name for Arabic sentences ("default" = the phone's default voice). */
    val voiceId: String = "default",
    /** Text-to-speech voice name for English sentences. */
    val voiceIdEn: String = "default",
) {
    fun displayName(): String = name.ifBlank { if (gender == Gender.FEMALE) "Nour" else "Karim" }
}

data class AppSettings(
    val onboardingDone: Boolean = false,
    val language: AppLanguage = AppLanguage.ARABIC,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val model: String = DEFAULT_MODEL,
    val effort: Effort = Effort.LOW,
    val userName: String = "",
    val character: CharacterProfile = CharacterProfile(),
    val voice: VoiceSettings = VoiceSettings(),
) {
    companion object {
        const val DEFAULT_MODEL = "claude-opus-5-5"
    }
}

private val Context.dataStore by preferencesDataStore("settings")

class SettingsRepository(private val context: Context) {
    private object K {
        val onboarding = booleanPreferencesKey("onboarding_done")
        val language = stringPreferencesKey("language")
        val theme = stringPreferencesKey("theme")
        val model = stringPreferencesKey("model")
        val effort = stringPreferencesKey("effort")
        val userName = stringPreferencesKey("user_name")
        val gender = stringPreferencesKey("char_gender")
        val appearance = stringPreferencesKey("char_appearance")
        val image = stringPreferencesKey("char_image")
        val name = stringPreferencesKey("char_name")
        val personality = stringPreferencesKey("char_personality")
        val style = stringPreferencesKey("char_style")
        val replyLang = stringPreferencesKey("char_reply_lang")
        val replyLen = stringPreferencesKey("char_reply_len")
        val voice = stringPreferencesKey("char_voice")
        val voiceEn = stringPreferencesKey("char_voice_en")
        val speakMode = stringPreferencesKey("voice_speak_mode")
        val handsFree = booleanPreferencesKey("voice_hands_free")
        val recognition = stringPreferencesKey("voice_recognition")
        val rate = floatPreferencesKey("voice_rate")
        val pitch = floatPreferencesKey("voice_pitch")
    }

    private inline fun <reified E : Enum<E>> Preferences.enum(key: Preferences.Key<String>, def: E): E =
        this[key]?.let { v -> enumValues<E>().firstOrNull { it.name == v } } ?: def

    val settings: Flow<AppSettings> = context.dataStore.data.map { currentFrom(it) }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val cur = currentFrom(p)
            val n = transform(cur)
            p[K.onboarding] = n.onboardingDone
            p[K.language] = n.language.name
            p[K.theme] = n.theme.name
            p[K.model] = n.model
            p[K.effort] = n.effort.name
            p[K.userName] = n.userName
            p[K.gender] = n.character.gender.name
            p[K.appearance] = n.character.appearance
            if (n.character.customImagePath != null) p[K.image] = n.character.customImagePath else p.remove(K.image)
            p[K.name] = n.character.name
            p[K.personality] = n.character.personality.name
            p[K.style] = n.character.speakingStyle.name
            p[K.replyLang] = n.character.replyLanguage.name
            p[K.replyLen] = n.character.replyLength.name
            p[K.voice] = n.character.voiceId
            p[K.voiceEn] = n.character.voiceIdEn
            p[K.speakMode] = n.voice.speakMode.name
            p[K.handsFree] = n.voice.handsFree
            p[K.recognition] = n.voice.recognition.name
            p[K.rate] = n.voice.rate
            p[K.pitch] = n.voice.pitch
        }
    }

    private fun currentFrom(p: Preferences): AppSettings {
        val d = AppSettings(); val c = CharacterProfile()
        return AppSettings(
            onboardingDone = p[K.onboarding] ?: false,
            language = p.enum(K.language, d.language),
            theme = p.enum(K.theme, d.theme),
            model = p[K.model] ?: d.model,
            effort = p.enum(K.effort, d.effort),
            userName = p[K.userName] ?: "",
            character = CharacterProfile(
                gender = p.enum(K.gender, c.gender), appearance = p[K.appearance] ?: c.appearance,
                customImagePath = p[K.image], name = p[K.name] ?: "",
                personality = p.enum(K.personality, c.personality), speakingStyle = p.enum(K.style, c.speakingStyle),
                replyLanguage = p.enum(K.replyLang, c.replyLanguage), replyLength = p.enum(K.replyLen, c.replyLength),
                voiceId = p[K.voice] ?: c.voiceId, voiceIdEn = p[K.voiceEn] ?: c.voiceIdEn,
            ),
            voice = VoiceSettings(
                speakMode = p.enum(K.speakMode, d.voice.speakMode), handsFree = p[K.handsFree] ?: d.voice.handsFree,
                recognition = p.enum(K.recognition, d.voice.recognition),
                rate = p[K.rate] ?: d.voice.rate, pitch = p[K.pitch] ?: d.voice.pitch,
            ),
        )
    }
}
