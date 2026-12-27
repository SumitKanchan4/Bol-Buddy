package com.bolbuddy.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.bolbuddy.core.domain.PoemTextNormalizer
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
    /** Pages and results are read aloud when they open, for children who cannot read yet. */
    val readPagesAloud: Boolean = false,
    /** The language of the KG picture pages. The child changes it on the page itself. */
    val littleLanguageTag: String = PoemTextNormalizer.LANG_ENGLISH,
    /** Reminders of planned lessons. `null` until the parent was asked, the first time the app opens. */
    val remindersEnabled: Boolean? = null,
    val activeProfileId: Long? = null,
)

/**
 * Manages lightweight practice preferences in Jetpack DataStore.
 */
class BolBuddyPreferences(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.applicationContext.bolBuddyDataStore)

    val preferences: Flow<UserPreferences> = dataStore.data.map(::read)

    private fun read(prefs: Preferences) = UserPreferences(
        waitOnMistakeDefault = prefs[KEY_WAIT_ON_MISTAKE] ?: false,
        hapticsEnabled = prefs[KEY_HAPTICS_ENABLED] ?: true,
        debugTranscriptEnabled = prefs[KEY_DEBUG_TRANSCRIPT] ?: false,
        noisyRoomFilterEnabled = prefs[KEY_NOISY_ROOM_FILTER] ?: false,
        parentLockEnabled = prefs[KEY_PARENT_LOCK] ?: false,
        cloudBackupEnabled = prefs[KEY_CLOUD_BACKUP] ?: false,
        readPagesAloud = prefs[KEY_READ_PAGES] ?: false,
        littleLanguageTag = prefs[KEY_LITTLE_LANGUAGE] ?: PoemTextNormalizer.LANG_ENGLISH,
        remindersEnabled = prefs[KEY_REMINDERS],
        activeProfileId = prefs[KEY_ACTIVE_PROFILE_ID],
    )

    /** Saves what [change] makes of the parent's choices. The child in use has its own function below. */
    suspend fun update(change: (UserPreferences) -> UserPreferences) {
        dataStore.edit { prefs ->
            val changed = change(read(prefs))
            prefs[KEY_WAIT_ON_MISTAKE] = changed.waitOnMistakeDefault
            prefs[KEY_HAPTICS_ENABLED] = changed.hapticsEnabled
            prefs[KEY_DEBUG_TRANSCRIPT] = changed.debugTranscriptEnabled
            prefs[KEY_NOISY_ROOM_FILTER] = changed.noisyRoomFilterEnabled
            prefs[KEY_PARENT_LOCK] = changed.parentLockEnabled
            prefs[KEY_CLOUD_BACKUP] = changed.cloudBackupEnabled
            prefs[KEY_READ_PAGES] = changed.readPagesAloud
            prefs[KEY_LITTLE_LANGUAGE] = changed.littleLanguageTag
            changed.remindersEnabled?.let { prefs[KEY_REMINDERS] = it }
        }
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
        val KEY_READ_PAGES = booleanPreferencesKey("read_pages_aloud")
        val KEY_LITTLE_LANGUAGE = stringPreferencesKey("little_language")
        val KEY_REMINDERS = booleanPreferencesKey("lesson_reminders")
        val KEY_ACTIVE_PROFILE_ID = longPreferencesKey("active_profile_id")
    }
}
