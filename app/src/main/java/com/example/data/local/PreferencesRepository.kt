package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.detection.PolicySettings
import com.example.detection.UserRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "qrshield_prefs")

data class UserPreferences(
    val isObsidianDark: Boolean = true,
    val reducedMotion: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val policy: PolicySettings = PolicySettings(),
    val elderModeEnabled: Boolean = false,
    val elderAutoReadAloud: Boolean = true,
    val voiceLanguageCode: String = "AUTO", // "AUTO" | "en" | "hi"
    val elderPinHash: String? = null,
    val elderPinSalt: String? = null,
    val scamCurrentStreak: Int = 0,
    val scamBestStreak: Int = 0,
    val scamTotalCorrect: Int = 0,
    val scamSessionsCompleted: Int = 0,
    val scamLookalikeSpots: Int = 0,
    val scamAtTrickSpots: Int = 0,
    val scamHardCasesSolved: Int = 0,
    val scamUnlockedBadges: Set<String> = emptySet(),
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val DARK_THEME = booleanPreferencesKey("obsidian_dark_theme")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val ROLE = stringPreferencesKey("policy_role")
        val STRICT_MODE = booleanPreferencesKey("policy_strict_mode")
        val BLOCK_NON_HTTPS = booleanPreferencesKey("policy_block_non_https")
        val BLOCK_SHORTENERS = booleanPreferencesKey("policy_block_shorteners")
        val KIOSK_MODE = booleanPreferencesKey("policy_kiosk_mode")
        val PRIVACY_LOCAL_ONLY = booleanPreferencesKey("policy_privacy_local_only")
        val ELDER_MODE_ENABLED = booleanPreferencesKey("elder_mode_enabled")
        val ELDER_AUTO_READ = booleanPreferencesKey("elder_auto_read_aloud")
        val VOICE_LANG_CODE = stringPreferencesKey("voice_lang_code")
        val ELDER_PIN_HASH = stringPreferencesKey("elder_pin_hash")
        val ELDER_PIN_SALT = stringPreferencesKey("elder_pin_salt")
        val SCAM_CUR_STREAK = androidx.datastore.preferences.core.intPreferencesKey("scam_cur_streak")
        val SCAM_BEST_STREAK = androidx.datastore.preferences.core.intPreferencesKey("scam_best_streak")
        val SCAM_TOTAL_CORRECT = androidx.datastore.preferences.core.intPreferencesKey("scam_total_correct")
        val SCAM_SESSIONS = androidx.datastore.preferences.core.intPreferencesKey("scam_sessions_completed")
        val SCAM_LOOKALIKE_SPOTS = androidx.datastore.preferences.core.intPreferencesKey("scam_lookalike_spots")
        val SCAM_AT_TRICK_SPOTS = androidx.datastore.preferences.core.intPreferencesKey("scam_at_trick_spots")
        val SCAM_HARD_SOLVED = androidx.datastore.preferences.core.intPreferencesKey("scam_hard_solved")
        val SCAM_BADGES = androidx.datastore.preferences.core.stringSetPreferencesKey("scam_unlocked_badges")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            isObsidianDark = prefs[Keys.DARK_THEME] ?: true,
            reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            policy = PolicySettings(
                role = prefs[Keys.ROLE] ?: UserRole.USER.name,
                strictMode = prefs[Keys.STRICT_MODE] ?: false,
                blockNonHttps = prefs[Keys.BLOCK_NON_HTTPS] ?: false,
                blockShorteners = prefs[Keys.BLOCK_SHORTENERS] ?: false,
                kioskAllowlistOnly = prefs[Keys.KIOSK_MODE] ?: false,
                privacyLocalOnly = prefs[Keys.PRIVACY_LOCAL_ONLY] ?: true,
            ),
            elderModeEnabled = prefs[Keys.ELDER_MODE_ENABLED] ?: false,
            elderAutoReadAloud = prefs[Keys.ELDER_AUTO_READ] ?: true,
            voiceLanguageCode = prefs[Keys.VOICE_LANG_CODE] ?: "AUTO",
            elderPinHash = prefs[Keys.ELDER_PIN_HASH],
            elderPinSalt = prefs[Keys.ELDER_PIN_SALT],
            scamCurrentStreak = prefs[Keys.SCAM_CUR_STREAK] ?: 0,
            scamBestStreak = prefs[Keys.SCAM_BEST_STREAK] ?: 0,
            scamTotalCorrect = prefs[Keys.SCAM_TOTAL_CORRECT] ?: 0,
            scamSessionsCompleted = prefs[Keys.SCAM_SESSIONS] ?: 0,
            scamLookalikeSpots = prefs[Keys.SCAM_LOOKALIKE_SPOTS] ?: 0,
            scamAtTrickSpots = prefs[Keys.SCAM_AT_TRICK_SPOTS] ?: 0,
            scamHardCasesSolved = prefs[Keys.SCAM_HARD_SOLVED] ?: 0,
            scamUnlockedBadges = prefs[Keys.SCAM_BADGES] ?: emptySet(),
        )
    }

    suspend fun setDarkTheme(isDark: Boolean) {
        context.dataStore.edit { it[Keys.DARK_THEME] = isDark }
    }

    suspend fun setReducedMotion(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REDUCED_MOTION] = enabled }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    suspend fun updatePolicy(policy: PolicySettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ROLE] = policy.role
            prefs[Keys.STRICT_MODE] = policy.strictMode
            prefs[Keys.BLOCK_NON_HTTPS] = policy.blockNonHttps
            prefs[Keys.BLOCK_SHORTENERS] = policy.blockShorteners
            prefs[Keys.KIOSK_MODE] = policy.kioskAllowlistOnly
            prefs[Keys.PRIVACY_LOCAL_ONLY] = policy.privacyLocalOnly
        }
    }

    suspend fun setElderPin(pinHashHex: String, pinSaltHex: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ELDER_PIN_HASH] = pinHashHex
            prefs[Keys.ELDER_PIN_SALT] = pinSaltHex
        }
    }

    suspend fun setElderModeEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ELDER_MODE_ENABLED] = enabled }
    }

    suspend fun setElderAutoReadAloud(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ELDER_AUTO_READ] = enabled }
    }

    suspend fun setVoiceLanguageCode(code: String) {
        context.dataStore.edit { it[Keys.VOICE_LANG_CODE] = code }
    }

    suspend fun recordScamGameRound(
        isCorrect: Boolean,
        spottedLookalike: Boolean,
        spottedAtTrick: Boolean,
        solvedHardCase: Boolean,
        sessionCompleted: Boolean,
    ) {
        context.dataStore.edit { prefs ->
            val nextStreak = if (isCorrect) (prefs[Keys.SCAM_CUR_STREAK] ?: 0) + 1 else 0
            val bestStreak = maxOf(prefs[Keys.SCAM_BEST_STREAK] ?: 0, nextStreak)
            val totalCorrect = (prefs[Keys.SCAM_TOTAL_CORRECT] ?: 0) + if (isCorrect) 1 else 0
            val sessions = (prefs[Keys.SCAM_SESSIONS] ?: 0) + if (sessionCompleted) 1 else 0
            val lookalikeSpots = (prefs[Keys.SCAM_LOOKALIKE_SPOTS] ?: 0) + if (isCorrect && spottedLookalike) 1 else 0
            val atSpots = (prefs[Keys.SCAM_AT_TRICK_SPOTS] ?: 0) + if (isCorrect && spottedAtTrick) 1 else 0
            val hardSolved = (prefs[Keys.SCAM_HARD_SOLVED] ?: 0) + if (isCorrect && solvedHardCase) 1 else 0

            val badges = (prefs[Keys.SCAM_BADGES] ?: emptySet()).toMutableSet()
            if (sessions >= 1) badges.add("first_session")
            if (lookalikeSpots >= 3) badges.add("lookalike_spotter")
            if (atSpots >= 1) badges.add("at_trick_catcher")
            if (bestStreak >= 5) badges.add("streak_5")
            if (hardSolved >= 3) badges.add("hard_case_pro")

            prefs[Keys.SCAM_CUR_STREAK] = nextStreak
            prefs[Keys.SCAM_BEST_STREAK] = bestStreak
            prefs[Keys.SCAM_TOTAL_CORRECT] = totalCorrect
            prefs[Keys.SCAM_SESSIONS] = sessions
            prefs[Keys.SCAM_LOOKALIKE_SPOTS] = lookalikeSpots
            prefs[Keys.SCAM_AT_TRICK_SPOTS] = atSpots
            prefs[Keys.SCAM_HARD_SOLVED] = hardSolved
            prefs[Keys.SCAM_BADGES] = badges
        }
    }

    suspend fun clearAllPrivacySensitivePrefs() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.ELDER_MODE_ENABLED)
            prefs.remove(Keys.ELDER_PIN_HASH)
            prefs.remove(Keys.ELDER_PIN_SALT)
            prefs.remove(Keys.SCAM_CUR_STREAK)
            prefs.remove(Keys.SCAM_BEST_STREAK)
            prefs.remove(Keys.SCAM_TOTAL_CORRECT)
            prefs.remove(Keys.SCAM_SESSIONS)
            prefs.remove(Keys.SCAM_LOOKALIKE_SPOTS)
            prefs.remove(Keys.SCAM_AT_TRICK_SPOTS)
            prefs.remove(Keys.SCAM_HARD_SOLVED)
            prefs.remove(Keys.SCAM_BADGES)
        }
    }
}
