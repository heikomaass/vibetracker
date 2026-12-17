package de.maass.zeiterfassung.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

data class NotebookSettings(
    val enabled: Boolean = false,
    val server: String = NotebookPreferences.DEFAULT_SERVER,
    val topic: String? = null,
    /** ntfy "since" as unix timestamp (see [de.maass.zeiterfassung.notebook.nextSince]). */
    val since: String? = null,
    /** Running entry started by the notebook (only that one is stopped by a lock). */
    val notebookEntryId: Long? = null,
    /** Last notebook entry stopped by a lock, to continue it after a short lock. */
    val stoppedEntryId: Long? = null,
    /** Last state reported by the notebook. */
    val lastUnlocked: Boolean? = null,
    val lastEventTime: Instant? = null,
    val lastSync: Instant? = null,
    /** Error of the last sync, null if it worked. */
    val lastError: String? = null,
)

private val Context.notebookDataStore by preferencesDataStore(name = "notebook_preferences")

/** Settings and sync state for automatic tracking via the work notebook (ntfy). Device-specific, not in the backup. */
@Singleton
class NotebookPreferences @Inject constructor(@ApplicationContext context: Context) {

    private val store = context.notebookDataStore

    val settings: Flow<NotebookSettings> = store.data.map { p ->
        NotebookSettings(
            enabled = p[ENABLED] ?: false,
            server = p[SERVER] ?: DEFAULT_SERVER,
            topic = p[TOPIC],
            since = p[SINCE],
            notebookEntryId = p[ENTRY_ID],
            stoppedEntryId = p[STOPPED_ENTRY_ID],
            lastUnlocked = p[LAST_UNLOCKED],
            lastEventTime = p[LAST_EVENT_TIME]?.let(Instant::ofEpochMilli),
            lastSync = p[LAST_SYNC]?.let(Instant::ofEpochMilli),
            lastError = p[LAST_ERROR],
        )
    }

    suspend fun current(): NotebookSettings = settings.first()

    suspend fun setEnabled(enabled: Boolean, since: String?) {
        store.edit {
            it[ENABLED] = enabled
            if (since != null) it[SINCE] = since
        }
    }

    /** A new topic starts from scratch: old messages and state belong to the old one. */
    suspend fun setConnection(server: String, topic: String, since: String) {
        store.edit {
            it[SERVER] = server
            it[TOPIC] = topic
            it[SINCE] = since
            it.remove(LAST_UNLOCKED)
            it.remove(LAST_EVENT_TIME)
            it.remove(LAST_ERROR)
        }
    }

    suspend fun saveSync(
        since: String?,
        notebookEntryId: Long?,
        stoppedEntryId: Long?,
        lastUnlocked: Boolean?,
        lastEventTime: Instant?,
        syncTime: Instant,
    ) {
        store.edit {
            if (since != null) it[SINCE] = since
            it.putOrRemove(ENTRY_ID, notebookEntryId)
            it.putOrRemove(STOPPED_ENTRY_ID, stoppedEntryId)
            if (lastUnlocked != null) it[LAST_UNLOCKED] = lastUnlocked
            if (lastEventTime != null) it[LAST_EVENT_TIME] = lastEventTime.toEpochMilli()
            it[LAST_SYNC] = syncTime.toEpochMilli()
            it.remove(LAST_ERROR)
        }
    }

    suspend fun saveError(message: String, syncTime: Instant) {
        store.edit {
            it[LAST_ERROR] = message
            it[LAST_SYNC] = syncTime.toEpochMilli()
        }
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.putOrRemove(key: Preferences.Key<Long>, value: Long?) {
        if (value == null) remove(key) else this[key] = value
    }

    companion object {
        const val DEFAULT_SERVER = "https://ntfy.sh"
        private val ENABLED = booleanPreferencesKey("enabled")
        private val SERVER = stringPreferencesKey("server")
        private val TOPIC = stringPreferencesKey("topic")
        private val SINCE = stringPreferencesKey("since")
        private val ENTRY_ID = longPreferencesKey("notebook_entry_id")
        private val STOPPED_ENTRY_ID = longPreferencesKey("stopped_entry_id")
        private val LAST_UNLOCKED = booleanPreferencesKey("last_unlocked")
        private val LAST_EVENT_TIME = longPreferencesKey("last_event_time")
        private val LAST_SYNC = longPreferencesKey("last_sync")
        private val LAST_ERROR = stringPreferencesKey("last_error")
    }
}
