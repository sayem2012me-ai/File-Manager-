package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.SortField
import com.example.data.model.SortOrder
import com.example.data.model.ThemeMode
import com.example.data.model.ViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "file_manager_prefs")

data class UserPrefs(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val sortField: SortField = SortField.NAME,
    val sortOrder: SortOrder = SortOrder.ASC,
    val viewMode: ViewMode = ViewMode.LIST,
    val showHidden: Boolean = false
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
    }

    val prefsFlow: Flow<UserPrefs> = context.dataStore.data.map { prefs ->
        UserPrefs(
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name)
            }.getOrDefault(ThemeMode.SYSTEM),
            sortField = runCatching {
                SortField.valueOf(prefs[Keys.SORT_FIELD] ?: SortField.NAME.name)
            }.getOrDefault(SortField.NAME),
            sortOrder = runCatching {
                SortOrder.valueOf(prefs[Keys.SORT_ORDER] ?: SortOrder.ASC.name)
            }.getOrDefault(SortOrder.ASC),
            viewMode = runCatching {
                ViewMode.valueOf(prefs[Keys.VIEW_MODE] ?: ViewMode.LIST.name)
            }.getOrDefault(ViewMode.LIST),
            showHidden = prefs[Keys.SHOW_HIDDEN] ?: false
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setSort(field: SortField, order: SortOrder) {
        context.dataStore.edit {
            it[Keys.SORT_FIELD] = field.name
            it[Keys.SORT_ORDER] = order.name
        }
    }

    suspend fun setViewMode(mode: ViewMode) {
        context.dataStore.edit { it[Keys.VIEW_MODE] = mode.name }
    }

    suspend fun setShowHidden(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_HIDDEN] = show }
    }
}
