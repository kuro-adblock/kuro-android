package dev.kuro.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Everything Kuro saves. No screen content is ever stored. */
data class Settings(
    val skipEnabled: Boolean = true,
    val muteEnabled: Boolean = true,
    val adsSkipped: Long = 0,
    val adsMuted: Long = 0,
    /** Kuro muted the sound and has not restored it yet. Used to recover after a crash. */
    val kuroMuted: Boolean = false,
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Settings shared by the service and the screen (same process, one DataStore). */
class SettingsStore(context: Context) {
    private val store = context.applicationContext.dataStore

    val settings: Flow<Settings> = store.data.map { p ->
        Settings(
            skipEnabled = p[SKIP_ENABLED] ?: true,
            muteEnabled = p[MUTE_ENABLED] ?: true,
            adsSkipped = p[ADS_SKIPPED] ?: 0,
            adsMuted = p[ADS_MUTED] ?: 0,
            kuroMuted = p[KURO_MUTED] ?: false,
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun setSkipEnabled(value: Boolean) = store.edit { it[SKIP_ENABLED] = value }
    suspend fun setMuteEnabled(value: Boolean) = store.edit { it[MUTE_ENABLED] = value }
    suspend fun setKuroMuted(value: Boolean) = store.edit { it[KURO_MUTED] = value }
    suspend fun countSkipped() = store.edit { it[ADS_SKIPPED] = (it[ADS_SKIPPED] ?: 0) + 1 }
    suspend fun countMuted() = store.edit { it[ADS_MUTED] = (it[ADS_MUTED] ?: 0) + 1 }

    private companion object {
        val SKIP_ENABLED = booleanPreferencesKey("skip_enabled")
        val MUTE_ENABLED = booleanPreferencesKey("mute_enabled")
        val ADS_SKIPPED = longPreferencesKey("ads_skipped")
        val ADS_MUTED = longPreferencesKey("ads_muted")
        val KURO_MUTED = booleanPreferencesKey("kuro_muted")
    }
}
