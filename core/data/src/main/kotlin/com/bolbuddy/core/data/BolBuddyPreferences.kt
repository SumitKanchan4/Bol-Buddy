package com.bolbuddy.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.bolBuddyDataStore: DataStore<Preferences> by preferencesDataStore(name = "bolbuddy_prefs")

/**
 * User practice preferences persisted locally via DataStore.
 */
data class UserPreferences(
    val waitOnMistakeDefault: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val debugTranscriptEnabled: Boolean = false,
    val noisyRoomFilterEnabled: Boolean = false,
    val parentLockEnabled: Boolean = false,
    /** Off until the parent turns it on: only then does the phone's Google backup get the children's work. */
    val cloudBackupEnabled: Boolean = false,
    val autoReadMistakesOnFinish: Boolean = false,
    val activeProfileId: Long? = null,
)

/**
 * Manages lightweight practice preferences in Jetpack DataStore.
 */
class BolBuddyPreferences(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.applicationContext.bolBuddyDataStore)

    val preferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
        UserPreferences(
            waitOnMistakeDefault = prefs[KEY_WAIT_ON_MISTAKE] ?: false,
            hapticsEnabled = prefs[KEY_HAPTICS_ENABLED] ?: true,
            debugTranscriptEnabled = prefs[KEY_DEBUG_TRANSCRIPT] ?: false,
            noisyRoomFilterEnabled = prefs[KEY_NOISY_ROOM_FILTER] ?: false,
            parentLockEnabled = prefs[KEY_PARENT_LOCK] ?: false,
            cloudBackupEnabled = prefs[KEY_CLOUD_BACKUP] ?: false,
            autoReadMistakesOnFinish = prefs[KEY_AUTO_READ_MISTAKES] ?: false,
            activeProfileId = prefs[KEY_ACTIVE_PROFILE_ID],
        )
    }

    suspend fun setWaitOnMistakeDefault(enabled: Boolean) {
        dataStore.edit { it[KEY_WAIT_ON_MISTAKE] = enabled }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_HAPTICS_ENABLED] = enabled }
    }

    suspend fun setDebugTranscriptEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_DEBUG_TRANSCRIPT] = enabled }
    }

    suspend fun setNoisyRoomFilterEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_NOISY_ROOM_FILTER] = enabled }
    }

    suspend fun setParentLockEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_PARENT_LOCK] = enabled }
    }

    suspend fun setCloudBackupEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_CLOUD_BACKUP] = enabled }
    }

    suspend fun setAutoReadMistakesOnFinish(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_READ_MISTAKES] = enabled }
    }

    suspend fun setActiveProfileId(profileId: Long) {
        dataStore.edit { it[KEY_ACTIVE_PROFILE_ID] = profileId }
    }

    private companion object {
        val KEY_WAIT_ON_MISTAKE = booleanPreferencesKey("wait_on_mistake_default")
        val KEY_HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val KEY_DEBUG_TRANSCRIPT = booleanPreferencesKey("debug_transcript_enabled")
        val KEY_NOISY_ROOM_FILTER = booleanPreferencesKey("noisy_room_filter_enabled")
        val KEY_PARENT_LOCK = booleanPreferencesKey("parent_lock_enabled")
        val KEY_CLOUD_BACKUP = booleanPreferencesKey("cloud_backup_enabled")
        val KEY_AUTO_READ_MISTAKES = booleanPreferencesKey("auto_read_mistakes_on_finish")
        val KEY_ACTIVE_PROFILE_ID = longPreferencesKey("active_profile_id")
    }
}
