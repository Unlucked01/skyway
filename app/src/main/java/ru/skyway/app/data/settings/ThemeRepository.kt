package ru.skyway.app.data.settings
import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map
private val Context.settings by preferencesDataStore("settings")
enum class ThemeMode { SYSTEM,LIGHT,DARK }
class ThemeRepository(private val context:Context) {
    private val key=stringPreferencesKey("theme")
    val theme=context.settings.data.map { p->runCatching { ThemeMode.valueOf(p[key]?:"SYSTEM") }.getOrDefault(ThemeMode.SYSTEM) }
    suspend fun setTheme(mode:ThemeMode) { context.settings.edit { it[key]=mode.name } }
}
