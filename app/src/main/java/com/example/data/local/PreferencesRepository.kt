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
}
