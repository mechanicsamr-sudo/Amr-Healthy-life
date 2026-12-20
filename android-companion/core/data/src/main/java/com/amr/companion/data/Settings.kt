package com.amr.companion.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class AppLanguage(val tag: String) { ARABIC("ar-EG"), ENGLISH("en") }
/** Language the assistant replies in. */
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

/** How the assistant talks. (Phase 1-2 had a visual character here; it was removed in Product Direction V2.) */
data class AssistantProfile(
    val personality: Personality = Personality.WARM,
    val speakingStyle: SpeakingStyle = SpeakingStyle.FRIENDLY,
    val replyLanguage: ReplyLanguage = ReplyLanguage.EGYPTIAN_ARABIC,
    val replyLength: ReplyLength = ReplyLength.BALANCED,
    /** Text-to-speech voice name for Arabic sentences ("default" = the phone's default voice). */
    val voiceId: String = "default",
    /** Text-to-speech voice name for English sentences. */
    val voiceIdEn: String = "default",
)

data class MemorySettings(
    /** After each completed reply, ask Claude for memory suggestions (they still need the user's approval). */
    val autoSuggest: Boolean = true,
)

/** Language Listening mode transcribes. The recogniser handles one language per session. */
enum class ListenLanguage(val tag: String) { ARABIC_EG("ar-EG"), ENGLISH("en-US") }

data class ListeningSettings(
    val language: ListenLanguage = ListenLanguage.ARABIC_EG,
    /** Summarise each audio conversation with Claude when it ends (one request each). */
    val autoSummarize: Boolean = true,
    /** A pause longer than this starts a new audio conversation. */
    val gapMinutes: Int = 3,
    /** Listening stops by itself after this many hours. */
    val maxHours: Int = 2,
    /** Daily reminder to start listening (Android does not let an app start the microphone by itself). */
    val scheduleEnabled: Boolean = false,
    /** Minutes after midnight. */
    val scheduleStart: Int = 9 * 60,
    val scheduleEnd: Int = 17 * 60,
    /** ISO days of week (1 = Monday … 7 = Sunday). Default: Sunday to Thursday. */
    val scheduleDays: Set<Int> = setOf(7, 1, 2, 3, 4),
)

data class AppSettings(
    val onboardingDone: Boolean = false,
    val language: AppLanguage = AppLanguage.ARABIC,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val model: String = DEFAULT_MODEL,
    val effort: Effort = Effort.LOW,
    val userName: String = "",
    val assistant: AssistantProfile = AssistantProfile(),
    val voice: VoiceSettings = VoiceSettings(),
    val memory: MemorySettings = MemorySettings(),
    val listening: ListeningSettings = ListeningSettings(),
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
        // Removed character settings (Phase 1-2); cleared on the next save.
        val legacy = listOf("char_gender", "char_appearance", "char_image", "char_name").map { stringPreferencesKey(it) }
        val autoSuggest = booleanPreferencesKey("memory_auto_suggest")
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
        val lLang = stringPreferencesKey("listen_language")
        val lAuto = booleanPreferencesKey("listen_auto_summary")
        val lGap = intPreferencesKey("listen_gap_minutes")
        val lMax = intPreferencesKey("listen_max_hours")
        val lSched = booleanPreferencesKey("listen_schedule")
        val lStart = intPreferencesKey("listen_schedule_start")
        val lEnd = intPreferencesKey("listen_schedule_end")
        val lDays = stringPreferencesKey("listen_schedule_days")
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
            K.legacy.forEach { p.remove(it) }
            p[K.personality] = n.assistant.personality.name
            p[K.style] = n.assistant.speakingStyle.name
            p[K.replyLang] = n.assistant.replyLanguage.name
            p[K.replyLen] = n.assistant.replyLength.name
            p[K.voice] = n.assistant.voiceId
            p[K.voiceEn] = n.assistant.voiceIdEn
            p[K.autoSuggest] = n.memory.autoSuggest
            p[K.speakMode] = n.voice.speakMode.name
            p[K.handsFree] = n.voice.handsFree
            p[K.recognition] = n.voice.recognition.name
            p[K.rate] = n.voice.rate
            p[K.pitch] = n.voice.pitch
            p[K.lLang] = n.listening.language.name
            p[K.lAuto] = n.listening.autoSummarize
            p[K.lGap] = n.listening.gapMinutes
            p[K.lMax] = n.listening.maxHours
            p[K.lSched] = n.listening.scheduleEnabled
            p[K.lStart] = n.listening.scheduleStart
            p[K.lEnd] = n.listening.scheduleEnd
            p[K.lDays] = n.listening.scheduleDays.sorted().joinToString(",")
        }
    }

    private fun currentFrom(p: Preferences): AppSettings {
        val d = AppSettings(); val c = AssistantProfile()
        return AppSettings(
            onboardingDone = p[K.onboarding] ?: false,
            language = p.enum(K.language, d.language),
            theme = p.enum(K.theme, d.theme),
            model = p[K.model] ?: d.model,
            effort = p.enum(K.effort, d.effort),
            userName = p[K.userName] ?: "",
            assistant = AssistantProfile(
                personality = p.enum(K.personality, c.personality), speakingStyle = p.enum(K.style, c.speakingStyle),
                replyLanguage = p.enum(K.replyLang, c.replyLanguage), replyLength = p.enum(K.replyLen, c.replyLength),
                voiceId = p[K.voice] ?: c.voiceId, voiceIdEn = p[K.voiceEn] ?: c.voiceIdEn,
            ),
            voice = VoiceSettings(
                speakMode = p.enum(K.speakMode, d.voice.speakMode), handsFree = p[K.handsFree] ?: d.voice.handsFree,
                recognition = p.enum(K.recognition, d.voice.recognition),
                rate = p[K.rate] ?: d.voice.rate, pitch = p[K.pitch] ?: d.voice.pitch,
            ),
            memory = MemorySettings(autoSuggest = p[K.autoSuggest] ?: d.memory.autoSuggest),
            listening = d.listening.let { l ->
                ListeningSettings(
                    language = p.enum(K.lLang, l.language), autoSummarize = p[K.lAuto] ?: l.autoSummarize,
                    gapMinutes = p[K.lGap] ?: l.gapMinutes, maxHours = p[K.lMax] ?: l.maxHours,
                    scheduleEnabled = p[K.lSched] ?: l.scheduleEnabled,
                    scheduleStart = p[K.lStart] ?: l.scheduleStart, scheduleEnd = p[K.lEnd] ?: l.scheduleEnd,
                    scheduleDays = p[K.lDays]?.split(',')?.mapNotNull { it.toIntOrNull()?.takeIf { d -> d in 1..7 } }?.toSet() ?: l.scheduleDays,
                )
            },
        )
    }
}
