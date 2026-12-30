package com.kanz.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.kanz.domain.AppSettings
import com.kanz.domain.SettingsRepository
import com.kanz.platform.systemLanguage
import kotlinx.coroutines.flow.*

class LocalSettings(private val store: DataStore<Preferences>) : SettingsRepository {
    private val language = stringPreferencesKey("language"); private val hide = booleanPreferencesKey("hideAmounts"); private val hideOnOpen = booleanPreferencesKey("hideOnOpen")
    private val block = booleanPreferencesKey("blockScreenshots"); private val reminders = booleanPreferencesKey("reminders")
    private val state = MutableStateFlow(AppSettings(systemLanguage))
    override val settings: StateFlow<AppSettings> = state
    override suspend fun load() { val p = store.data.first(); state.value = AppSettings(p[language] ?: systemLanguage, p[hide] ?: false, p[hideOnOpen] ?: false, p[block] ?: true, p[reminders] ?: false) }
    override suspend fun change(edit: (AppSettings) -> AppSettings) {
        val next = state.updateAndGet(edit)
        store.edit { it[language] = next.language; it[hide] = next.hideAmounts; it[hideOnOpen] = next.hideOnOpen; it[block] = next.blockScreenshots; it[reminders] = next.reminders }
    }
}
