package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.NexusThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "nexus_connect_prefs")

data class NexusPreferences(
    val onboardingCompleted: Boolean = false,
    val themeMode: NexusThemeMode = NexusThemeMode.DARK,
    val appLockEnabled: Boolean = false,
    val hideLockScreenContent: Boolean = true,
    val defaultSimId: String = "",
    val ringtoneUri: String = "",
    val languageTag: String = "en",
    val callerIdSpamWarnEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val typingSoundsEnabled: Boolean = true,
    val soundEffectsEnabled: Boolean = true,
    val speedDials: Map<String, String> = emptyMap()
)

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val HIDE_LOCK_CONTENT = booleanPreferencesKey("hide_lock_content")
        val DEFAULT_SIM_ID = stringPreferencesKey("default_sim_id")
        val RINGTONE_URI = stringPreferencesKey("ringtone_uri")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
        val CALLER_ID_SPAM_WARN = booleanPreferencesKey("caller_id_spam_warn")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val TYPING_SOUNDS_ENABLED = booleanPreferencesKey("typing_sounds_enabled")
        val SOUND_EFFECTS_ENABLED = booleanPreferencesKey("sound_effects_enabled")
        val SPEED_DIALS_JSON = stringPreferencesKey("speed_dials_json")
    }

    val preferences: Flow<NexusPreferences> = context.dataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: NexusThemeMode.DARK.name
        val themeMode = NexusThemeMode.entries.firstOrNull { it.name == themeStr } ?: NexusThemeMode.DARK
        val speedDialsMap = parseSpeedDials(prefs[Keys.SPEED_DIALS_JSON])
        NexusPreferences(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            themeMode = themeMode,
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            hideLockScreenContent = prefs[Keys.HIDE_LOCK_CONTENT] ?: true,
            defaultSimId = prefs[Keys.DEFAULT_SIM_ID] ?: "",
            ringtoneUri = prefs[Keys.RINGTONE_URI] ?: "",
            languageTag = prefs[Keys.LANGUAGE_TAG] ?: "en",
            callerIdSpamWarnEnabled = prefs[Keys.CALLER_ID_SPAM_WARN] ?: true,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            typingSoundsEnabled = prefs[Keys.TYPING_SOUNDS_ENABLED] ?: true,
            soundEffectsEnabled = prefs[Keys.SOUND_EFFECTS_ENABLED] ?: true,
            speedDials = speedDialsMap
        )
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setThemeMode(mode: NexusThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.APP_LOCK_ENABLED] = enabled }
    }

    suspend fun setHideLockScreenContent(hide: Boolean) {
        context.dataStore.edit { it[Keys.HIDE_LOCK_CONTENT] = hide }
    }

    suspend fun setDefaultSimId(simId: String) {
        context.dataStore.edit { it[Keys.DEFAULT_SIM_ID] = simId }
    }

    suspend fun setRingtoneUri(uri: String) {
        context.dataStore.edit { it[Keys.RINGTONE_URI] = uri }
    }

    suspend fun setLanguageTag(tag: String) {
        context.dataStore.edit { it[Keys.LANGUAGE_TAG] = tag }
    }

    suspend fun setCallerIdSpamWarn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CALLER_ID_SPAM_WARN] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setTypingSoundsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TYPING_SOUNDS_ENABLED] = enabled }
    }

    suspend fun setSoundEffectsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SOUND_EFFECTS_ENABLED] = enabled }
    }

    suspend fun setSpeedDial(digit: String, phoneNumber: String) {
        context.dataStore.edit { prefs ->
            val current = parseSpeedDials(prefs[Keys.SPEED_DIALS_JSON]).toMutableMap()
            if (phoneNumber.isBlank()) current.remove(digit) else current[digit] = phoneNumber
            prefs[Keys.SPEED_DIALS_JSON] = JSONObject(current as Map<*, *>).toString()
        }
    }

    private fun parseSpeedDials(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(json)
            val result = mutableMapOf<String, String>()
            obj.keys().forEach { key ->
                result[key] = obj.optString(key, "")
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
